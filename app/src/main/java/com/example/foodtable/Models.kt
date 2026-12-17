package com.example.foodtable

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.*


// 1. MÔ HÌNH DỮ LIỆU MÓN ĂN

data class Food(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val price: Long = 0,
    val imageUrl: String = "",
    val description: String = "",
    val available: Boolean = true
)


// 2. MÔ HÌNH DỮ LIỆU BÀN ĂN

data class DiningTable(
    val id: String,
    val seats: Long,
    val active: Boolean
)


// 3. MÔ HÌNH DỮ LIỆU ĐẶT BÀN

data class Booking(
    val id: String,
    val userId: String,
    val tableId: String,
    val date: String,
    val hour: Int,
    val guests: Long,
    val startsAt: Timestamp,
    val status: String,
    val hasOrders: Boolean,
    val name: String,
    val slotId: String,
    val payment: String
)


// 4. MÔ HÌNH DỮ LIỆU ĐƠN HÀNG

data class Order(
    val id: String,
    val userId: String,
    val bookingId: String,
    val foodId: String,
    val name: String,
    val price: Long,
    val quantity: Long,
    val status: String
) {
    val total
        get() = price * quantity
}


// 5. MÔ HÌNH KHUNG GIỜ ĐẶT BÀN

data class Slot(
    val id: String
)


// 6. CẤU HÌNH THỜI GIAN

val HOURS = listOf(
    11,
    13,
    17,
    19,
    21
)

val TZ = TimeZone.getTimeZone(
    "Asia/Ho_Chi_Minh"
)


// 7. XỬ LÝ NGÀY ĐẶT BÀN

fun day(offset: Int = 0): String {

    val c = Calendar.getInstance(TZ)

    c.add(Calendar.DATE, offset)

    return SimpleDateFormat(
        "yyyy-MM-dd",
        Locale.US
    ).apply {

        timeZone = TZ

    }.format(c.time)
}


// 8. CHUYỂN NGÀY GIỜ THÀNH TIMESTAMP

fun start(
    date: String,
    hour: Int
): Timestamp {

    return Timestamp(
        SimpleDateFormat(
            "yyyy-MM-dd HH:mm",
            Locale.US
        ).apply {

            timeZone = TZ
            isLenient = false

        }.parse(
            "$date %02d:00".format(
                Locale.US,
                hour
            )
        )!!
    )
}


// 9. TẠO MÃ KHUNG GIỜ ĐẶT BÀN

fun slotId(
    table: String,
    date: String,
    hour: Int
): String {

    return table + "_" +

            date.split("-")
                .joinToString("_") {
                    it.toInt().toString()
                } +

            "_" + hour
}


// 10. ĐỊNH DẠNG TIỀN TỆ

fun money(n: Long) = String.format(
    Locale("vi", "VN"),
    "%,d đ",
    n
)


// 11. ĐỊNH DẠNG GIỜ

fun hourText(h: Int) = "%02d:00".format(h)


// 12. CHUYỂN ĐỔI TRẠNG THÁI SANG TIẾNG VIỆT

fun state(s: String) = when (s) {

    "pending" -> "Chờ xác nhận"

    "confirmed" -> "Đã xác nhận"

    "arrived" -> "Đã nhận bàn"

    "cancelled" -> "Đã hủy"

    "payment_requested" -> "Chờ thanh toán"

    "completed" -> "Hoàn tất"

    "new" -> "Đã gửi bếp"

    "cooking" -> "Đang chế biến"

    "served" -> "Đã phục vụ"

    "paid" -> "Đã thanh toán"

    else -> s
}


// 13. ĐỌC DỮ LIỆU MÓN ĂN TỪ FIREBASE

fun DocumentSnapshot.food() = Food(

    id = id,

    name = getString("name").orEmpty(),

    category = getString("category").orEmpty(),

    price = getLong("price") ?: 0,

    imageUrl = getString("imageUrl").orEmpty(),

    description = getString("description").orEmpty(),

    available = getBoolean("available") ?: false
)


// 14. ĐỌC DỮ LIỆU BÀN ĂN TỪ FIREBASE

fun DocumentSnapshot.table() = DiningTable(

    id = id,

    seats = getLong("seats") ?: 0,

    active = getBoolean("active") ?: false
)


// 15. ĐỌC DỮ LIỆU ĐẶT BÀN TỪ FIREBASE

fun DocumentSnapshot.booking() = Booking(

    id = id,

    userId = getString("userId").orEmpty(),

    tableId = getString("tableId").orEmpty(),

    date = getString("date").orEmpty(),

    hour = (getLong("hour") ?: 0).toInt(),

    guests = getLong("guests") ?: 0,

    startsAt = getTimestamp("startsAt")
        ?: Timestamp(0, 0),

    status = getString("status").orEmpty(),

    hasOrders = getBoolean("hasOrders") ?: false,

    name = getString("name").orEmpty(),

    slotId = getString("slotId").orEmpty(),

    payment = getString("payment").orEmpty()
)


// 16. ĐỌC DỮ LIỆU ĐƠN HÀNG TỪ FIREBASE

fun DocumentSnapshot.order() = Order(

    id = id,

    userId = getString("userId").orEmpty(),

    bookingId = getString("bookingId").orEmpty(),

    foodId = getString("foodId").orEmpty(),

    name = getString("name").orEmpty(),

    price = getLong("price") ?: 0,

    quantity = getLong("quantity") ?: 0,

    status = getString("status").orEmpty()
)


// 17. DANH SÁCH MÓN ĂN MẪU

val sampleFoods = listOf(

    Food(
        id = "",
        name = "Cơm gà Hội An",
        category = "Món chính",
        price = 65000,
        imageUrl = "",
        description = "Cơm vàng, gà xé và rau thơm"
    ),

    Food(
        id = "",
        name = "Bún bò Huế",
        category = "Món chính",
        price = 59000,
        imageUrl = "",
        description = "Nước dùng thơm sả"
    ),

    Food(
        id = "",
        name = "Mì Quảng",
        category = "Món chính",
        price = 55000,
        imageUrl = "",
        description = "Tôm, thịt và bánh tráng"
    ),

    Food(
        id = "",
        name = "Gỏi cuốn",
        category = "Khai vị",
        price = 39000,
        imageUrl = "",
        description = "Dùng kèm nước chấm"
    ),

    Food(
        id = "",
        name = "Khoai tây chiên",
        category = "Khai vị",
        price = 35000
    ),

    Food(
        id = "",
        name = "Pizza hải sản",
        category = "Món chính",
        price = 129000
    ),

    Food(
        id = "",
        name = "Trà đào",
        category = "Đồ uống",
        price = 35000
    ),

    Food(
        id = "",
        name = "Cà phê sữa",
        category = "Đồ uống",
        price = 29000
    ),

    Food(
        id = "",
        name = "Bánh flan",
        category = "Tráng miệng",
        price = 25000
    )
)