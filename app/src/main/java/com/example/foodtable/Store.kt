package com.example.foodtable

import android.content.Context
import androidx.compose.runtime.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import java.util.UUID

class Store(private val context: Context) {

    val auth = FirebaseAuth.getInstance()
    val db = FirebaseFirestore.getInstance()

    var uid by mutableStateOf("")
        private set

    var role by mutableStateOf("")
        private set

    var name by mutableStateOf("")
        private set

    var foods by mutableStateOf(emptyList<Food>())
        private set

    var tables by mutableStateOf(emptyList<DiningTable>())
        private set

    var bookings by mutableStateOf(emptyList<Booking>())
        private set

    var orders by mutableStateOf(emptyList<Order>())
        private set

    var slots by mutableStateOf(emptySet<String>())
        private set

    var error by mutableStateOf("")

    var ready by mutableStateOf(false)
        private set

    val cart = mutableStateMapOf<String, Int>()
    private val listeners = mutableListOf<ListenerRegistration>()
    private var profileListener: ListenerRegistration? = null

    private fun clearData() {
        listeners.forEach { it.remove() }
        listeners.clear()
        foods = emptyList()
        tables = emptyList()
        bookings = emptyList()
        orders = emptyList()
        slots = emptySet()
        cart.clear()
    }

    fun detach() {
        profileListener?.remove()
        profileListener = null
        clearData()
    }

    suspend fun register(email: String, password: String, display: String) {
        require(display.isNotBlank() && display.length <= 80) {
            "Nhập họ tên (tối đa 80 ký tự)"
        }

        val u = auth.createUserWithEmailAndPassword(email.trim(), password).await().user!!

        // Persist profile even if auth listener is already initializing it.
        val ref = db.collection("users").document(u.uid)

        db.runTransaction { tx ->
            val old = tx.get(ref)
            if (!old.exists()) tx.set(
                ref,
                mapOf(
                    "name" to display.trim(),
                    "email" to (u.email ?: email.trim()),
                    "role" to "customer"
                )
            ) else tx.update(ref, "name", display.trim())
            Unit
        }.await()
    }

    suspend fun login(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun reset(email: String) {
        require(email.isNotBlank()) { "Nhập email trước" }
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun connect(userId: String) {
        detach()
        uid = userId
        role = ""
        name = ""
        ready = false
        error = ""

        if (userId.isBlank()) {
            ready = true
            return
        }

        val ref = db.collection("users").document(userId)
        db.runTransaction { tx ->
            if (!tx.get(ref).exists()) tx.set(
                ref,
                mapOf(
                    "name" to (auth.currentUser?.email?.substringBefore('@')?.take(80)?.ifBlank { "Khách hàng" } ?: "Khách hàng"),
                    "email" to (auth.currentUser?.email ?: ""),
                    "role" to "customer"
                )
            )
            Unit
        }.await()

        if (auth.currentUser?.uid != userId) return

        profileListener = ref.addSnapshotListener { snap, e ->
            if (e != null) {
                error = e.localizedMessage ?: "Không đọc được tài khoản"
                return@addSnapshotListener
            }
            if (snap == null || !snap.exists()) return@addSnapshotListener

            val newRole = snap.getString("role").orEmpty()
            name = snap.getString("name").orEmpty()

            if (newRole !in listOf("customer", "admin")) {
                clearData()
                role = ""
                error = "Tài khoản chưa được cấp quyền"
                return@addSnapshotListener
            }

            if (role != newRole) {
                clearData()
                role = newRole
                subscribe(userId, newRole)
            }
            ready = true
        }

        if (BuildConfig.SERVER_REMINDERS) {
            try {
                registerToken(FirebaseMessaging.getInstance().token.await())
            } catch (e: Exception) {
                error = "Không đăng ký được thông báo: ${e.localizedMessage}"
            }
        }
    }

    private fun subscribe(userId: String, userRole: String) {
        fun listen(q: Query, apply: (QuerySnapshot) -> Unit) {
            listeners += q.addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Lỗi đọc dữ liệu"
                else if (snap != null && uid == userId && role == userRole) apply(snap)
            }
        }

        listen(db.collection("foods")) {
            foods = it.documents.map { d -> d.food() }.sortedBy { f -> f.name }
        }

        listen(db.collection("tables")) {
            tables = it.documents.map { d -> d.table() }.sortedBy { t -> t.id }
        }

        listen(db.collection("slots")) {
            slots = it.documents.map { d -> d.id }.toSet()
        }

        val b = db.collection("reservations")
        val o = db.collection("orders")

        listen(if (userRole == "admin") b else b.whereEqualTo("userId", userId)) { snap ->
            bookings = snap.documents.map { it.booking() }.sortedByDescending { it.startsAt }
            if (userRole == "customer" && !BuildConfig.SERVER_REMINDERS && !snap.metadata.isFromCache) Reminders.sync(context, userId, bookings)
        }

        listen(if (userRole == "admin") o else o.whereEqualTo("userId", userId)) {
            orders = it.documents.map { d -> d.order() }
        }
    }

    suspend fun logout() {
        if (BuildConfig.SERVER_REMINDERS) {
            try {
                FirebaseMessaging.getInstance().deleteToken().await()
            } catch (_: Exception) {
            }
        }
        Reminders.clear(context)
        auth.signOut()
    }

    suspend fun reserve(table: DiningTable, date: String, hour: Int, guests: Int) {
        val userId = uid
        val who = name
        val at = start(date, hour)
        require(at.toDate().time > System.currentTimeMillis()) {
            "Giờ đặt phải ở tương lai"
        }

        val key = slotId(table.id, date, hour)
        val lock = db.collection("slots").document(key)
        val booking = db.collection("reservations").document()
        val tableRef = db.collection("tables").document(table.id)
        val parts = date.split("-").map { it.toInt() }

        db.runTransaction { tx ->
            val t = tx.get(tableRef)
            val l = tx.get(lock)

            require(t.exists() && t.getBoolean("active") == true && (t.getLong("seats") ?: 0) >= guests) {
                "Bàn không phù hợp"
            }
            require(!l.exists()) { "Bàn đã được đặt. Chọn bàn khác." }

            tx.set(
                booking,
                mapOf(
                    "userId" to userId,
                    "name" to who,
                    "tableId" to table.id,
                    "date" to date,
                    "year" to parts[0],
                    "month" to parts[1],
                    "day" to parts[2],
                    "hour" to hour,
                    "guests" to guests,
                    "startsAt" to at,
                    "slotId" to key,
                    "status" to "pending",
                    "hasOrders" to false,
                    "payment" to ""
                )
            )
            tx.set(
                lock,
                mapOf(
                    "bookingId" to booking.id,
                    "tableId" to table.id,
                    "startsAt" to at
                )
            )
            Unit
        }.await()
    }

    suspend fun bookingStatus(b: Booking, next: String) {
        val ref = db.collection("reservations").document(b.id)
        val lock = db.collection("slots").document(b.slotId)

        db.runTransaction { tx ->
            val live = tx.get(ref).booking()
            require(live.status == b.status) {
                "Trạng thái đã thay đổi, vui lòng thử lại"
            }

            if (next == "cancelled") {
                require(!live.hasOrders) { "Đã có món, không thể hủy" }
                val s = tx.get(lock)
                require(s.getString("bookingId") == b.id) { "Lịch đã thay đổi" }
                tx.delete(lock)
            }

            tx.update(ref, "status", next)
            Unit
        }.await()
    }

    suspend fun submit(booking: Booking) {
        val requested = cart.toMap().filterValues { it > 0 }
        require(requested.isNotEmpty() && requested.size <= 10) {
            "Chọn từ 1–10 loại món"
        }

        val ref = db.collection("reservations").document(booking.id)
        val orderRefs = requested.mapValues { db.collection("orders").document() }

        db.runTransaction { tx ->
            val b = tx.get(ref).booking()
            require(b.userId == uid && b.status in listOf("confirmed", "arrived")) {
                "Cần có bàn đã xác nhận hoặc đã nhận"
            }

            val entries = requested.map { (id, qty) ->
                val f = tx.get(db.collection("foods").document(id)).food()
                require(f.available && f.price > 0 && qty in 1..20) {
                    "Món không còn khả dụng: ${f.name}"
                }
                Triple(f, qty, orderRefs.getValue(id))
            }

            tx.update(ref, "hasOrders", true)

            entries.forEach { (f, qty, o) ->
                tx.set(
                    o,
                    mapOf(
                        "userId" to uid,
                        "bookingId" to b.id,
                        "foodId" to f.id,
                        "name" to f.name,
                        "price" to f.price,
                        "quantity" to qty,
                        "status" to "new"
                    )
                )
            }
            Unit
        }.await()
        cart.clear()
    }

    suspend fun requestPayment(b: Booking, method: String) {
        db.runTransaction { tx ->
            val ref = db.collection("reservations").document(b.id)
            val live = tx.get(ref).booking()
            require(live.status == "arrived" && live.hasOrders) {
                "Cần nhận bàn và có món"
            }
            tx.update(ref, mapOf("status" to "payment_requested", "payment" to method))
            Unit
        }.await()
    }

    suspend fun orderStatus(o: Order, next: String) {
        db.collection("orders").document(o.id).update("status", next).await()
    }

    suspend fun finish(b: Booking) {
        // No new orders can be created once payment_requested. Re-read all orders from server.
        val list = db.collection("orders").whereEqualTo("bookingId", b.id)
            .get(Source.SERVER).await().documents.map { it.order() }

        require(list.isNotEmpty() && list.all { it.status == "served" || it.status == "paid" }) {
            "Cần phục vụ đủ món trước khi xác nhận tiền"
        }
        require(list.size <= 499) { "Quá nhiều món trong lượt" }

        val batch = db.batch()
        list.forEach {
            batch.update(db.collection("orders").document(it.id), "status", "paid")
        }
        batch.update(db.collection("reservations").document(b.id), "status", "completed")
        batch.commit().await()
    }

    suspend fun saveFood(f: Food) {
        require(f.name.isNotBlank() && f.price in 1..100000000 && f.category.isNotBlank()) {
            "Tên, danh mục và giá không hợp lệ"
        }
        require(f.imageUrl.isBlank() || f.imageUrl.startsWith("https://")) {
            "Link ảnh phải là HTTPS"
        }

        val col = db.collection("foods")
        val ref = if (f.id.isBlank()) col.document() else col.document(f.id)
        ref.set(
            mapOf(
                "name" to f.name.trim(),
                "category" to f.category.trim(),
                "price" to f.price,
                "imageUrl" to f.imageUrl.trim(),
                "description" to f.description.trim(),
                "available" to f.available
            )
        ).await()
    }

    suspend fun saveTable(id: String, seats: Long, active: Boolean) {
        require(id.matches(Regex("[0-9]{2}")) && seats in 1..30) {
            "Số bàn gồm 2 chữ số, sức chứa 1–30"
        }
        db.collection("tables").document(id)
            .set(mapOf("seats" to seats, "active" to active)).await()
    }

    suspend fun seed() {
        val batch = db.batch()
        sampleFoods.forEachIndexed { i, f ->
            batch.set(
                db.collection("foods").document("sample_${i+1}"),
                mapOf(
                    "name" to f.name,
                    "category" to f.category,
                    "price" to f.price,
                    "imageUrl" to "",
                    "description" to f.description,
                    "available" to true
                )
            )
        }
        listOf(2, 2, 4, 4, 4, 4, 6, 6, 8).forEachIndexed { i, n ->
            batch.set(
                db.collection("tables").document("%02d".format(i + 1)),
                mapOf("seats" to n, "active" to true)
            )
        }
        batch.commit().await()
    }

    suspend fun updateName(n: String) {
        require(n.isNotBlank() && n.length <= 80) { "Tên không hợp lệ" }
        db.collection("users").document(uid).update("name", n.trim()).await()
    }

    private suspend fun registerToken(token: String) {
        if (uid.isNotBlank()) db.collection("users").document(uid)
            .collection("devices").document(deviceId(context))
            .set(mapOf("token" to token)).await()
    }
}

fun deviceId(c: Context): String {
    val p = c.getSharedPreferences("device", 0)
    return p.getString("id", null) ?: UUID.randomUUID().toString().also {
        p.edit().putString("id", it).apply()
    }
}
