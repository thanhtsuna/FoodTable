
package com.example.foodtable

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource

// VỊ POS — đỏ ớt, nền xám sáng, bố cục bán hàng gọn gàng.
// Giữ tên biến Orange để tương thích với các thành phần giao diện cũ.
private val Orange = Color(0xFFB52C25)
private val Cream = Color(0xFFF4F5F7)
private val Ink = Color(0xFF20242A)
private val Muted = Color(0xFF656C76)
private val Green = Color(0xFF287C45)
private val Accent = Color(0xFFB52C25)
private val Line = Color(0xFFE2E5E9)
private val Soft = Color(0xFFF9E8E6)
private val Paper = Color.White
private val palette = lightColorScheme(
    primary = Orange,
    onPrimary = Color.White,
    background = Cream,
    surface = Color.White,
    onSurface = Ink,
    secondary = Green,
    onSecondary = Color.White,
    secondaryContainer = Soft,
    onSecondaryContainer = Orange,
    primaryContainer = Soft,
    onPrimaryContainer = Orange,
    surfaceVariant = Soft,
    onSurfaceVariant = Muted,
    outline = Color(0xFFB9BEC6),
    outlineVariant = Line,
    onBackground = Ink
)
private typealias RunAction = (suspend () -> Unit) -> Unit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Reminders.channel(this)
        val configured = FirebaseApp.getApps(this).isNotEmpty()
        setContent {
            MaterialTheme(colorScheme = palette) {
                if (!configured) Surface(Modifier.fillMaxSize(), color = Cream) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Heading(
                            "Chưa kết nối Firebase",
                            "Thêm app/google-services.json đúng package com.example.foodtable, sau đó Sync và Run lại. Xem README.md."
                        )
                    }
                } else {
                    val s = remember { Store(applicationContext) }
                    Root(
                        s,
                        {
                            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                        },
                        {
                            if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    android.net.Uri.parse("package:$packageName")
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun Root(s: Store, requestNotifications: () -> Unit, requestExact: () -> Unit) {
    var userId by remember { mutableStateOf(s.auth.currentUser?.uid.orEmpty()) }
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    DisposableEffect(s) {
        val listener = FirebaseAuth.AuthStateListener { userId = it.currentUser?.uid.orEmpty() }
        s.auth.addAuthStateListener(listener)
        onDispose {
            s.auth.removeAuthStateListener(listener)
            s.detach()
        }
    }
    LaunchedEffect(userId, retry) {
        notice = ""
        try {
            s.connect(userId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            s.error = e.localizedMessage ?: "Không kết nối được Firebase"
        }
    }
    val run: RunAction = { action ->
        if (!busy) {
            busy = true
            notice = ""
            scope.launch {
                try {
                    action()
                    notice = "Thao tác thành công"
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notice = e.localizedMessage ?: "Có lỗi, thử lại"
                } finally {
                    busy = false
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = Cream) {
        Column(Modifier.fillMaxSize()) {
            if (notice.isNotBlank()) Surface(color = Color(0xFFFFE9D9)) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, Modifier.weight(1f), fontSize = 13.sp)
                    TextButton(onClick = { notice = "" }) { Text("Đóng") }
                }
            }
            if (s.error.isNotBlank()) Text(
                s.error,
                Modifier.padding(10.dp),
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (userId.isBlank()) AuthScreen(s, run, busy)
            else if (!s.ready || s.uid != userId || s.role.isBlank()) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Heading("Kết nối tài khoản", "Đang tải quyền từ Firebase.")
                    OutlinedButton(onClick = { retry++ }) { Text("Thử lại") }
                    TextButton(onClick = {
                        run { s.logout() }
                    }) { Text("Đăng xuất") }
                }
            } else key(userId, s.role) {
                if (s.role == "admin") Admin(s, run, busy) else Customer(s, run, busy, requestNotifications, requestExact)
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
        colors = CardDefaults.cardColors(containerColor = Paper)
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun Heading(title: String, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(sub, fontSize = 14.sp, lineHeight = 21.sp, color = Muted)
    }
}

@Composable
private fun Action(label: String, enabled: Boolean = true, click: () -> Unit) {
    Button(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun Field(
    value: String,
    change: (String) -> Unit,
    label: String,
    password: Boolean = false,
    numeric: Boolean = false
) {
    OutlinedTextField(
        value,
        change,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        shape = RoundedCornerShape(6.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Orange, unfocusedBorderColor = Line,
            focusedContainerColor = Paper, unfocusedContainerColor = Paper
        ),
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else if (numeric) KeyboardType.Number else if (label == "Email") KeyboardType.Email else KeyboardType.Text
        )
    )
}

@Composable
private fun AuthScreen(
    s: Store,
    run: RunAction,
    busy: Boolean
) {
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("login") }
    var show by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        Spacer(Modifier.height(20.dp))

        // LOGO VÀ TÊN ỨNG DỤNG
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.img),
                contentDescription = "Logo VỊ",
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Fit
            )

            Column {
                Text(
                    text = "VỊ",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Orange
                )

                Text(
                    text = "Cay mà ngon",
                    fontSize = 13.sp,
                    color = Muted
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // KHUNG ĐĂNG NHẬP
        Panel {
            Heading(
                when (mode) {
                    "register" -> "Tạo tài khoản"
                    "reset" -> "Quên mật khẩu"
                    else -> "Chào mừng trở lại"
                },
                when (mode) {
                    "register" ->
                        "Tạo tài khoản để đặt bàn."

                    "reset" ->
                        "Nhập email đã đăng ký để nhận liên kết đặt lại mật khẩu."

                    else ->
                        "Đăng nhập để tiếp tục đặt bàn và gọi món."
                }
            )

            // HỌ VÀ TÊN
            if (mode == "register") {
                Field(
                    name,
                    { name = it },
                    "Họ và tên"
                )
            }

            // EMAIL
            Field(
                email,
                { email = it },
                "Email"
            )

            // MẬT KHẨU
            if (mode != "reset") {

                Field(
                    pass,
                    { pass = it },
                    "Mật khẩu",
                    !show
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = show,
                        onCheckedChange = { show = it }
                    )

                    Text("Hiện mật khẩu")
                }
            }

            // NÚT XÁC NHẬN
            Action(
                when (mode) {
                    "register" -> "Đăng ký khách hàng"
                    "reset" -> "Gửi email đặt lại mật khẩu"
                    else -> "Đăng nhập"
                },

                !busy &&
                        email.isNotBlank() &&
                        (mode == "reset" || pass.length >= 6) &&
                        (mode != "register" || name.isNotBlank())

            ) {
                run {
                    when (mode) {
                        "register" -> s.register(email, pass, name)
                        "reset" -> s.reset(email)
                        else -> s.login(email, pass)
                    }
                }
            }

            // CHUYỂN MÀN HÌNH
            if (mode == "login") {

                TextButton(
                    onClick = { mode = "reset" }
                ) {
                    Text("Quên mật khẩu?")
                }

                OutlinedButton(
                    onClick = { mode = "register" },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tạo tài khoản mới")
                }

            } else {

                TextButton(
                    onClick = { mode = "login" }
                ) {
                    Text("Quay lại đăng nhập")
                }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(
    title: String,
    subtitle: String,
    nav: List<String>,
    page: String,
    go: (String) -> Unit,
    extra: @Composable RowScope.() -> Unit = { },
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = Cream,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.img),
                            contentDescription = "Logo Vị",
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.Fit
                        )
                        Column {
                            Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(subtitle, fontSize = 11.sp, color = Color(0xFFFFDAD6))
                        }
                    }
                },
                actions = extra,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Orange, actionIconContentColor = Color.White)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Paper, tonalElevation = 0.dp) {
                nav.forEachIndexed { i, n ->
                    NavigationBarItem(
                        selected = page == n,
                        onClick = { go(n) },
                        icon = { LineIcon(navIcon(n), if (page == n) Orange else Muted) },
                        label = { Text(n, fontSize = 10.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Orange, selectedTextColor = Orange,
                            indicatorColor = Soft, unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        key(page) {
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

@Composable
private fun Customer(s: Store, run: RunAction, busy: Boolean, notify: () -> Unit, exact: () -> Unit) {
    var page by remember { mutableStateOf("Trang chủ") }
    val nav = listOf("Trang chủ", "Đặt bàn", "Thực đơn", "Đơn hàng", "Tài khoản")
    Shell(
        "VỊ",
        "Cay mà ngon",
        nav,
        page,
        { page = it },
        extra = {
            TextButton(onClick = { page = "Giỏ hàng" }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LineIcon("cart", Color.White)
                    Text("${s.cart.values.sum()}", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) {
        when (page) {
            "Trang chủ" -> {
                Heading("Xin chào, ${s.name}!", "Chọn món ngon, đặt bàn thuận tiện.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Đặt bàn", "calendar", "Chọn chỗ ngồi", Modifier.weight(1f)) { page = "Đặt bàn" }
                    QuickTile("Thực đơn", "food", "Khám phá món", Modifier.weight(1f)) { page = "Thực đơn" }
                }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lịch đặt của bạn", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("${s.bookings.count { it.status in listOf("pending", "confirmed", "arrived") }} lượt đang hoạt động", color = Muted, fontSize = 12.sp)
                        }
                        TextButton(onClick = { page = "Đặt bàn" }) { Text("Xem lịch") }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Món nổi bật", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { page = "Thực đơn" }) { Text("Xem tất cả") }
                }
                FoodGrid(s.foods.filter { it.available }.take(6), s)
                CartStrip(s) { page = "Giỏ hàng" }
            }

            "Đặt bàn" -> BookingScreen(s, run, busy, notify)
            "Thực đơn" -> MenuScreen(s) { page = "Giỏ hàng" }
            "Giỏ hàng" -> CartScreen(s, run, busy) { page = "Đơn hàng" }
            "Đơn hàng" -> CustomerOrders(s, run, busy)
            "Tài khoản" -> {
                var n by remember(s.name) { mutableStateOf(s.name) }
                Heading("Tài khoản", "Thông tin cá nhân và cài đặt")
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(56.dp).background(Soft, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                            Text(s.name.take(1).uppercase().ifBlank { "K" }, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Orange)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Text(s.auth.currentUser?.email.orEmpty(), color = Muted, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = Line)
                    Field(n, { n = it }, "Họ và tên")
                    Action("Lưu thông tin", !busy) {
                        run { s.updateName(n) }
                    }
                }
                Panel {
                    Text("Hoạt động", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    DetailRow("Lượt đặt bàn", s.bookings.size.toString())
                    DetailRow("Đã thanh toán", money(s.orders.filter { it.status == "paid" }.sumOf { it.total }))
                }
                Panel {
                    Text("Thông báo", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Nhận lời nhắc khi đến giờ nhận bàn.", color = Muted, fontSize = 13.sp)

                }
                OutlinedButton(onClick = { run { s.logout() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Đăng xuất") }
            }
        }
    }
}

@Composable
private fun QuickTile(title: String, icon: String, sub: String, modifier: Modifier, click: () -> Unit) {
    Card(modifier.clickable(onClick = click), shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = Paper),
        border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(40.dp).background(Soft, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                LineIcon(icon, Orange, 24)
            }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(sub, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FoodThumbnail(f: Food, size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(6.dp)).background(Soft), contentAlignment = Alignment.Center) {
        if (f.imageUrl.isNotBlank()) AsyncImage(f.imageUrl, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else LineIcon("food", Orange, 32)
    }
}

@Composable
private fun QtyControl(qty: Int, minus: () -> Unit, plus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(onClick = minus, enabled = qty > 0, modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(0.dp)) {
            Text("−", fontSize = 19.sp)
        }
        Text(qty.toString(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Button(onClick = plus, enabled = qty < 20, modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(0.dp)) {
            Text("+", fontSize = 19.sp)
        }
    }
}

@Composable
private fun FoodGrid(foods: List<Food>, s: Store) {
    var detailId by remember { mutableStateOf<String?>(null) }

    foods.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { f ->
                val qty = s.cart[f.id] ?: 0
                Card(Modifier.weight(1f).clickable { detailId = f.id }, shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = Paper),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.45f).background(Soft), contentAlignment = Alignment.Center) {
                        if (f.imageUrl.isNotBlank()) AsyncImage(f.imageUrl, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else LineIcon("food", Orange, 42)
                    }
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(f.category, fontSize = 11.sp, color = Muted, maxLines = 1)
                        Text(f.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(money(f.price), color = Orange, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        if (f.description.isNotBlank()) Text(f.description, fontSize = 12.sp, color = Muted,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(
                            "Xem chi tiết  →",
                            color = Orange,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        QtyControl(qty, {
                            if (qty <= 1) s.cart.remove(f.id) else s.cart[f.id] = qty - 1
                        }, {
                            s.cart[f.id] = (qty + 1).coerceAtMost(20)
                        }, Modifier.fillMaxWidth())
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    detailId?.let { id ->
        // Lấy món từ danh sách Firebase hiện tại, không dùng dữ liệu cũ.
        val food = s.foods.firstOrNull { it.id == id }
        if (food == null) {
            AlertDialog(
                onDismissRequest = { detailId = null },
                title = { Text("Món không còn khả dụng") },
                text = { Text("Món này đã được cập nhật hoặc xóa khỏi thực đơn.") },
                confirmButton = {
                    TextButton(onClick = { detailId = null }) { Text("Đóng") }
                }
            )
        } else {
            FoodDetailDialog(
                f = food,
                inCart = s.cart[id] ?: 0,
                close = { detailId = null },
                add = { quantity ->
                    val current = s.foods.firstOrNull { it.id == id }
                    if (current != null && current.available && current.price > 0L) {
                        val previous = s.cart[id] ?: 0
                        val toAdd = quantity.coerceIn(0, (20 - previous).coerceAtLeast(0))
                        if (toAdd > 0) {
                            s.cart[id] = previous + toAdd
                            detailId = null
                        }
                    }
                }
            )
        }
    }
}

// Chi tiết món: dùng chung cho Trang chủ và Thực đơn.
@Composable
private fun FoodDetailDialog(
    f: Food,
    inCart: Int,
    close: () -> Unit,
    add: (Int) -> Unit
) {
    var requested by remember(f.id) { mutableIntStateOf(1) }
    val remaining = (20 - inCart).coerceAtLeast(0)
    val quantity = if (remaining > 0) requested.coerceIn(1, remaining) else 0
    val canAdd = f.available && f.price > 0L && quantity > 0

    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(12.dp),
        containerColor = Paper,
        title = {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Chi tiết món ăn", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = close) { Text("Đóng") }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.4f)
                        .clip(RoundedCornerShape(8.dp)).background(Soft),
                    contentAlignment = Alignment.Center
                ) {
                    if (f.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = f.imageUrl,
                            contentDescription = f.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        LineIcon("food", Orange, 58)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.category, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(
                        if (f.available) "Đang bán" else "Ngừng bán",
                        color = if (f.available) Green else Orange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(f.name, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(money(f.price), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Orange)
                HorizontalDivider(color = Line)
                Text("Mô tả món ăn", fontWeight = FontWeight.SemiBold, color = Ink)
                Text(
                    f.description.ifBlank { "Nhà hàng chưa cập nhật mô tả cho món này." },
                    color = Muted, fontSize = 14.sp, lineHeight = 21.sp
                )
                HorizontalDivider(color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Số lượng", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { requested = quantity - 1 },
                        enabled = canAdd && quantity > 1,
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("−", fontSize = 20.sp) }
                    Text(quantity.toString(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Button(
                        onClick = { requested = quantity + 1 },
                        enabled = canAdd && quantity < remaining,
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("+", fontSize = 20.sp) }
                }
                if (inCart > 0) Text("Đã có $inCart phần trong giỏ hàng", fontSize = 12.sp, color = Muted)
                if (remaining == 0) Text("Đã đạt giới hạn 20 phần cho món này.", fontSize = 12.sp, color = Orange)
                if (!f.available) Text("Món này hiện không nhận gọi món.", fontSize = 12.sp, color = Orange)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tạm tính", modifier = Modifier.weight(1f), color = Muted)
                    Text(money(f.price * quantity), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Orange)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { add(quantity) },
                enabled = canAdd,
                shape = RoundedCornerShape(8.dp)
            ) { Text("Thêm vào giỏ") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Quay lại") } }
    )
}

@Composable
private fun CartStrip(s: Store, open: () -> Unit) {
    val count = s.cart.values.sum()
    val total = s.cart.entries.sumOf { (id, qty) -> (s.foods.firstOrNull { it.id == id }?.price ?: 0L) * qty }
    Surface(onClick = open, color = Orange, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LineIcon("cart", Color.White, 26)
            Column(Modifier.weight(1f)) {
                Text("$count phần", color = Color(0xFFFFDAD6), fontSize = 12.sp)
                Text(money(total), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
            Text("Xem giỏ hàng →", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun MenuScreen(s: Store, openCart: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Tất cả") }
    Heading("Thực đơn", "Chọn món và số lượng")
    Field(q, { q = it }, "Tìm tên món ăn")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf("Tất cả") + s.foods.filter { it.available }.map { it.category }.distinct()).forEach { c ->
            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) },
                shape = RoundedCornerShape(6.dp),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Orange, selectedLabelColor = Color.White))
        }
    }
    val list = s.foods.filter { it.available && (cat == "Tất cả" || it.category == cat) && it.name.contains(q, true) }
    Text("${list.size} món đang bán", color = Muted, fontSize = 12.sp)
    CartStrip(s, openCart)
    if (list.isEmpty()) EmptyMessage("food", "Không tìm thấy món", "Thử tìm tên khác hoặc đổi danh mục.")
    FoodGrid(list, s)
    if (list.isNotEmpty()) CartStrip(s, openCart)
}

@Composable
private fun BookingScreen(s: Store, run: RunAction, busy: Boolean, notify: () -> Unit) {
    var date by remember { mutableStateOf(day(1)) }
    var hour by remember { mutableIntStateOf(19) }
    var guests by remember { mutableIntStateOf(4) }
    var selected by remember { mutableStateOf("") }
    val availableTime = start(date, hour).toDate().time > System.currentTimeMillis()
    val freeCount = s.tables.count { it.active && availableTime && it.seats >= guests && slotId(it.id, date, hour) !in s.slots }
    Heading("Đặt bàn", "Chọn lịch dùng bữa và vị trí ngồi")
    Panel {
        Text("Ngày đến", fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..13).forEach { i ->
                val d = day(i)
                FilterChip(selected = date == d, onClick = { date = d; selected = "" },
                    label = { Text(if (i == 0) "Hôm nay" else d.substring(8) + "/" + d.substring(5, 7)) },
                    shape = RoundedCornerShape(6.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Orange, selectedLabelColor = Color.White))
            }
        }
        Text("Giờ đến", fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HOURS.forEach { h ->
                FilterChip(selected = hour == h, onClick = { hour = h; selected = "" }, label = { Text(hourText(h)) },
                    enabled = start(date, h).toDate().time > System.currentTimeMillis(), shape = RoundedCornerShape(6.dp),
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Orange, selectedLabelColor = Color.White))
            }
        }
        HorizontalDivider(color = Line)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Số khách", fontWeight = FontWeight.Bold)
                Text("Mỗi lượt giữ bàn 2 giờ", fontSize = 12.sp, color = Muted)
            }
            OutlinedButton(onClick = { guests--; selected = "" }, enabled = guests > 1, modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(6.dp)) { Text("−") }
            Text("$guests", Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { guests++; selected = "" }, enabled = guests < 30, modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(6.dp)) { Text("+") }
        }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sơ đồ bàn", fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("$freeCount bàn phù hợp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Green)
        }
        Box(Modifier.fillMaxWidth().background(Color(0xFFE7E9ED), RoundedCornerShape(4.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
            Text("KHU VỰC BẾP", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Muted)
        }
        if (s.tables.isEmpty()) Text("Admin chưa tạo bàn.")
        s.tables.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val free = t.active && availableTime && slotId(t.id, date, hour) !in s.slots
                    val enabled = free && t.seats >= guests
                    val isSelected = selected == t.id && enabled
                    val bg = when { isSelected -> Orange; !free -> Color(0xFFFDE8E7); !enabled -> Color(0xFFE9EBEE); else -> Color(0xFFE2F3E7) }
                    val fg = when { isSelected -> Color.White; !free -> Color(0xFFAA302B); !enabled -> Color(0xFF626B75); else -> Color(0xFF236C3D) }
                    val status = when { isSelected -> "Đang chọn"; !t.active -> "Đã khóa"; !availableTime -> "Quá giờ"; !free -> "Đã đặt"; !enabled -> "Thiếu chỗ"; else -> "Còn trống" }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(bg)
                        .border(if (isSelected) 2.dp else 1.dp, fg, RoundedCornerShape(6.dp))
                        .clickable(enabled = enabled) { selected = t.id }.padding(vertical = 12.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LineIcon("table", fg, 25)
                        Text("Bàn ${t.id}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = fg)
                        Text("${t.seats} chỗ", fontSize = 12.sp, color = fg)
                        Text(status, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("LỐI VÀO", modifier = Modifier.align(Alignment.CenterHorizontally), color = Muted, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LegendDot(Color(0xFFE2F3E7), "Trống")
            LegendDot(Color(0xFFFDE8E7), "Bận/khóa")
            LegendDot(Color(0xFFE9EBEE), "Thiếu chỗ")
            LegendDot(Orange, "Đã chọn")
        }
        HorizontalDivider(color = Line)
        val t = s.tables.firstOrNull { it.id == selected && it.active && it.seats >= guests && slotId(it.id, date, hour) !in s.slots }
        DetailRow("Bàn đang chọn", if (t != null && availableTime) "Bàn ${t.id}" else "Chưa chọn")
        DetailRow("Lịch đến", "$date · ${hourText(hour)}")
        Action("Gửi yêu cầu đặt bàn", !busy && t != null && availableTime) {
            if (t != null) { notify(); run { s.reserve(t, date, hour, guests); selected = "" } }
        }
    }
    Text("Lịch đặt của bạn", fontWeight = FontWeight.Bold, fontSize = 20.sp)
    if (s.bookings.isEmpty()) EmptyMessage("calendar", "Chưa có lịch đặt", "Lịch đặt bàn của bạn sẽ xuất hiện tại đây.")
    s.bookings.forEach { b ->
        Panel {
            BookingInfo(b)
            if (b.status in listOf("pending", "confirmed") && !b.hasOrders) {
                OutlinedButton(onClick = { run { s.bookingStatus(b, "cancelled") } }, enabled = !busy) { Text("Hủy đặt bàn") }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)).border(1.dp, Line, RoundedCornerShape(2.dp)))
        Text(label, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun BookingInfo(b: Booking) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Bàn ${b.tableId}", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        StatusLabel(b.status)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LineIcon("calendar", Muted, 18)
        Text("${b.date} · ${hourText(b.hour)} · ${b.guests} khách", fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
    Text("${b.name} · #${b.id.take(8)}", fontSize = 12.sp, color = Muted)
}

@Composable
private fun CartScreen(s: Store, run: RunAction, busy: Boolean, done: () -> Unit) {
    var selected by remember { mutableStateOf("") }
    Heading("Giỏ hàng", "Kiểm tra món trước khi gửi bếp")
    if (s.cart.isEmpty()) EmptyMessage("cart", "Giỏ hàng trống", "Chọn món trong thực đơn để bắt đầu.")
    else Panel {
        Text("Chi tiết món", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        s.cart.toMap().entries.forEachIndexed { i, entry ->
            val (id, qty) = entry
            val f = s.foods.firstOrNull { it.id == id }
            if (i > 0) HorizontalDivider(color = Line)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (f != null) FoodThumbnail(f, 56)
                Column(Modifier.weight(1f)) {
                    Text(f?.name ?: "Món đã xóa", fontWeight = FontWeight.SemiBold)
                    Text("${money(f?.price ?: 0L)}/phần", fontSize = 12.sp, color = Muted)
                }
                Text(money((f?.price ?: 0L) * qty), fontWeight = FontWeight.Bold, color = Orange)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { s.cart.remove(id) }) { Text("Xóa") }
                Spacer(Modifier.weight(1f))
                QtyControl(qty, { if (qty <= 1) s.cart.remove(id) else s.cart[id] = qty - 1 },
                    { s.cart[id] = (qty + 1).coerceAtMost(20) }, Modifier.width(124.dp))
            }
        }
        HorizontalDivider(color = Line)
        DetailRow("Số phần", s.cart.values.sum().toString())
        DetailRow("Tạm tính", money(s.cart.entries.sumOf { (id, q) -> (s.foods.firstOrNull { it.id == id }?.price ?: 0L) * q }))
    }
    val eligible = s.bookings.filter { it.status in listOf("confirmed", "arrived") }
    Panel {
        Text("Chọn lượt đặt bàn", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (eligible.isEmpty()) Text("Chưa có bàn đã xác nhận.", color = Muted)
        eligible.forEach { b ->
            Row(Modifier.fillMaxWidth().clickable { selected = b.id }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected == b.id, { selected = b.id })
                Column(Modifier.weight(1f)) {
                    Text("Bàn ${b.tableId}", fontWeight = FontWeight.SemiBold)
                    Text("${b.date} · ${hourText(b.hour)}", fontSize = 12.sp, color = Muted)
                }
                StatusLabel(b.status)
            }
        }
    }
    Action("Gửi món đến bếp", !busy && s.cart.isNotEmpty() && eligible.any { it.id == selected }) {
        val b = eligible.first { it.id == selected }
        run { s.submit(b); done() }
    }
}

@Composable
private fun CustomerOrders(s: Store, run: RunAction, busy: Boolean) {
    Heading("Đơn hàng & hóa đơn", "Theo dõi món và thanh toán tại quầy")
    val bs = s.bookings.filter { b -> s.orders.any { it.bookingId == b.id } }
    if (bs.isEmpty()) EmptyMessage("receipt", "Chưa có đơn hàng", "Món đã gọi và hóa đơn sẽ xuất hiện tại đây.")
    bs.forEach { b ->
        val orders = s.orders.filter { it.bookingId == b.id }
        var method by remember(b.id) { mutableStateOf("cash") }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineIcon("receipt", Orange, 26)
                Text("HÓA ĐƠN #${b.id.take(6).uppercase()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            BookingInfo(b)
            HorizontalDivider(color = Line)
            Row {
                Text("Món / số lượng", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("Thành tiền", fontSize = 12.sp, color = Muted)
            }
            orders.forEach { o ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${o.name} × ${o.quantity}", fontWeight = FontWeight.Medium)
                        StatusLabel(o.status)
                    }
                    Text(money(o.total), fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = Line)
            }
            DetailRow("Tiền hàng", money(orders.sumOf { it.total }))
            Row(Modifier.fillMaxWidth().background(Soft, RoundedCornerShape(6.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Thành tiền", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(money(orders.sumOf { it.total }), fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Orange)
            }
            if (b.status == "confirmed") Text("Nhà hàng cần xác nhận bạn đã nhận bàn trước khi thanh toán.", color = Muted, fontSize = 12.sp)
            if (b.status == "arrived") {
                Text("Phương thức thanh toán", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(method == "cash", { method = "cash" })
                    Text("Tiền mặt", Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(method == "transfer", { method = "transfer" })
                    Text("Chuyển khoản tại quầy", Modifier.weight(1f))
                }
                Action("Yêu cầu thanh toán", !busy) { run { s.requestPayment(b, method) } }
            }
            if (b.payment.isNotBlank()) {
                Text("Phương thức: ${if (b.payment == "cash") "Tiền mặt" else "Chuyển khoản tại quầy"}.", fontSize = 12.sp, color = Muted)
                if (b.status == "payment_requested") Text("Đang chờ quản trị viên xác nhận đã nhận tiền.", fontSize = 12.sp, color = Muted)
            }
            if (b.status == "completed") Text("Hóa đơn đã hoàn tất", fontWeight = FontWeight.Bold, color = Green)
        }
    }
}

@Composable
private fun Admin(s: Store, run: RunAction, busy: Boolean) {
    var page by remember { mutableStateOf("Tổng quan") }
    val nav = listOf("Tổng quan", "Món ăn", "Bàn ăn", "Đặt bàn", "Đơn hàng")
    Shell(
        "VỊ",
        "QUẢN LÝ BÁN HÀNG",
        nav,
        page,
        { page = it },
        extra = {
            TextButton(onClick = {
                run { s.logout() }
            }, enabled = !busy) { Text("Thoát", color = Color.White) }
        }
    ) {
        when (page) {
            "Tổng quan" -> {
                Heading("Xin chào, ${s.name}", "Quản lý nhà hàng trực tuyến")
                Column(Modifier.fillMaxWidth().background(Orange, RoundedCornerShape(8.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("DOANH THU ĐÃ XÁC NHẬN", color = Color(0xFFFFDAD6), fontSize = 11.sp, letterSpacing = 1.sp)
                    Text(money(s.orders.filter { it.status == "paid" }.sumOf { it.total }), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text("Tổng giá trị các món đã thanh toán", color = Color(0xFFFFE6E3), fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Metric("Món ăn", s.foods.size.toString(), "food", Modifier.weight(1f))
                    Metric("Bàn ăn", s.tables.size.toString(), "table", Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Đặt bàn", "calendar", "Xác nhận lịch", Modifier.weight(1f)) { page = "Đặt bàn" }
                    QuickTile("Đơn hàng", "receipt", "Bếp & phục vụ", Modifier.weight(1f)) { page = "Đơn hàng" }
                }
                Panel {
                    Text("Cần xử lý", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    DetailRow("Lịch chờ xác nhận", s.bookings.count { it.status == "pending" }.toString())
                    HorizontalDivider(color = Line)
                    DetailRow("Món chờ chế biến", s.orders.count { it.status == "new" }.toString())
                    HorizontalDivider(color = Line)
                    DetailRow("Lượt chờ thanh toán", s.bookings.count { it.status == "payment_requested" }.toString())
                }
                if (s.foods.isEmpty() && s.tables.isEmpty()) Action("Tạo 9 món và 9 bàn mẫu", !busy) {
                    run { s.seed() }
                }
            }
            "Món ăn" -> AdminFoods(s, run, busy)
            "Bàn ăn" -> AdminTables(s, run, busy)
            "Đặt bàn" -> {
                Heading("Quản lý đặt bàn", "Xác nhận yêu cầu và nhận bàn")
                if (s.bookings.isEmpty()) EmptyMessage("calendar", "Chưa có lịch đặt", "Yêu cầu của khách sẽ xuất hiện tại đây.")
                s.bookings.forEach { b ->
                    Panel {
                        BookingInfo(b)
                        if (b.status == "pending") Action("Xác nhận đặt bàn", !busy) {
                            run { s.bookingStatus(b, "confirmed") }
                        }
                        if (b.status == "confirmed") Action("Khách đã nhận bàn", !busy) {
                            run { s.bookingStatus(b, "arrived") }
                        }
                        if (b.status in listOf("pending", "confirmed") && !b.hasOrders) OutlinedButton(onClick = {
                            run { s.bookingStatus(b, "cancelled") }
                        }, enabled = !busy) { Text("Hủy / từ chối đặt bàn") }
                        if (b.status == "arrived" && !b.hasOrders) OutlinedButton(onClick = {
                            run { s.bookingStatus(b, "completed") }
                        }, enabled = !busy) { Text("Kết thúc lượt không gọi món") }
                        if (b.status == "payment_requested") Action("Xác nhận đã nhận tiền", !busy) {
                            run { s.finish(b) }
                        }
                    }
                }
            }
            "Đơn hàng" -> {
                Heading("Quản lý gọi món", "Cập nhật tiến độ phục vụ")
                if (s.orders.isEmpty()) Text("Chưa có đơn gọi món.")
                s.orders.sortedBy { it.status == "paid" }.forEach { o ->
                    Panel {
                        val b = s.bookings.firstOrNull { it.id == o.bookingId }
                        Text("Bàn ${b?.tableId?:"?"} · ${b?.name.orEmpty()}", fontSize = 12.sp, color = Muted)
                        Text("${o.name} × ${o.quantity}", fontWeight = FontWeight.Bold)
                        DetailRow("Thành tiền", money(o.total))
                        StatusLabel(o.status)
                        if (o.status == "new") Action("Bắt đầu chế biến", !busy) {
                            run { s.orderStatus(o, "cooking") }
                        }
                        if (o.status == "cooking") Action("Đã phục vụ", !busy) {
                            run { s.orderStatus(o, "served") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminFoods(s: Store, run: RunAction, busy: Boolean) {
    var edit by remember { mutableStateOf<Food?>(null) }
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Tất cả") }
    Heading("Quản lý món ăn", "Danh sách món, giá bán và tình trạng")
    Action("+ Thêm món", !busy) { edit = Food() }
    Field(q, { q = it }, "Tìm món ăn")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Tất cả", "Đang bán", "Đã ẩn").forEach { label ->
            FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) }, shape = RoundedCornerShape(6.dp))
        }
    }
    val list = s.foods.filter { it.name.contains(q, true) && (filter == "Tất cả" || (filter == "Đang bán" && it.available) || (filter == "Đã ẩn" && !it.available)) }
    Text("${list.size} món", color = Muted, fontSize = 12.sp)
    if (list.isEmpty()) EmptyMessage("food", "Không có món", "Thêm món mới hoặc đổi bộ lọc.")
    list.forEach { f ->
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoodThumbnail(f, 66)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(f.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(f.category, color = Muted, fontSize = 12.sp)
                    Text(money(f.price), color = Orange, fontWeight = FontWeight.Bold)
                }
                StatusLabel(if (f.available) "available" else "hidden")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { edit = f }, enabled = !busy) { Text("Sửa") }
                OutlinedButton(onClick = { run { s.saveFood(f.copy(available = !f.available)) } }, enabled = !busy, shape = RoundedCornerShape(6.dp)) { Text(if (f.available) "Ẩn món" else "Mở bán") }
            }
        }
    }
    edit?.let { f -> FoodEditor(f, busy, { edit = null }) { new -> run { s.saveFood(new); edit = null } } }
}

@Composable
private fun FoodEditor(f: Food, busy: Boolean, close: () -> Unit, save: (Food) -> Unit) {
    var n by remember { mutableStateOf(f.name) }
    var cat by remember { mutableStateOf(f.category) }
    var p by remember { mutableStateOf(if (f.price > 0) f.price.toString() else "") }
    var url by remember { mutableStateOf(f.imageUrl) }
    var desc by remember { mutableStateOf(f.description) }
    var available by remember { mutableStateOf(f.available) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (f.id.isBlank())"Thêm món ăn" else "Sửa món ăn") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Field(n, { n = it }, "Tên món")
                Field(cat, { cat = it }, "Danh mục")
                Field(p, { p = it }, "Giá (VND)", numeric = true)
                Field(url, { url = it }, "Link ảnh HTTPS")
                Field(desc, { desc = it }, "Mô tả")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(available, { available = it })
                    Text("Đang bán")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    save(
                        f.copy(
                            name = n,
                            category = cat,
                            price = p.toLongOrNull() ?: 0,
                            imageUrl = url,
                            description = desc,
                            available = available
                        )
                    )
                },
                enabled = !busy && n.isNotBlank() && cat.isNotBlank() && (p.toLongOrNull() ?: 0) > 0
            ) { Text("Lưu") }
        },
        dismissButton = {
            TextButton(onClick = close) { Text("Hủy") }
        }
    )
}

@Composable
private fun AdminTables(s: Store, run: RunAction, busy: Boolean) {
    var edit by remember { mutableStateOf<DiningTable?>(null) }
    Heading("Quản lý bàn", "Tạo bàn và thay đổi sức chứa")
    Action("+ Thêm bàn", !busy) { edit = DiningTable("", 4, true) }
    s.tables.forEach { t ->
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(54.dp).background(Soft, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) { LineIcon("table", Orange, 28) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Bàn ${t.id}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${t.seats} chỗ ngồi", color = Muted, fontSize = 13.sp)
                }
                StatusLabel(if (t.active) "active" else "locked")
            }
            TextButton(onClick = { edit = t }, enabled = !busy) { Text("Sửa bàn") }
        }
    }
    edit?.let { t ->
        var id by remember { mutableStateOf(t.id) }
        var seats by remember { mutableStateOf(t.seats.toString()) }
        var active by remember { mutableStateOf(t.active) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text("Thông tin bàn") },
            text = {
                Column {
                    if (t.id.isBlank()) Field(id, { id = it }, "Số bàn (VD 01)", numeric = true) else Text("Bàn ${t.id}")
                    Field(seats, { seats = it }, "Sức chứa", numeric = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(active, { active = it })
                        Text("Nhận lịch mới")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        run {
                            s.saveTable(id.padStart(2, '0'), seats.toLongOrNull() ?: 0, active)
                            edit = null
                        }
                    },
                    enabled = !busy
                ) { Text("Lưu") }
            },
            dismissButton = {
                TextButton(onClick = { edit = null }) { Text("Hủy") }
            }
        )
    }
}


// Các thành phần giao diện dùng chung. Không chứa nghiệp vụ Firebase.
@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = Muted, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Text(value, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable
private fun StatusLabel(status: String) {
    val positive = status in listOf("confirmed", "arrived", "served", "paid", "completed", "active", "available")
    val waiting = status in listOf("pending", "new", "cooking", "payment_requested")
    val foreground = if (positive) Green else if (waiting) Color(0xFF8A531A) else if (status in listOf("cancelled", "locked", "hidden")) Color(0xFFAA302B) else Muted
    val background = if (positive) Color(0xFFE2F3E7) else if (waiting) Color(0xFFFFF0D9) else if (status in listOf("cancelled", "locked", "hidden")) Color(0xFFFDE8E7) else Color(0xFFE9EBEE)
    val label = when (status) { "active" -> "Hoạt động"; "locked" -> "Đã khóa"; "available" -> "Đang bán"; "hidden" -> "Đã ẩn"; else -> state(status) }
    Text(label, color = foreground, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.background(background, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 5.dp))
}

@Composable
private fun EmptyMessage(icon: String, title: String, subtitle: String) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).background(Soft, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) { LineIcon(icon, Orange, 27) }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(subtitle, color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun Metric(label: String, value: String, icon: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(8.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Line), colors = CardDefaults.cardColors(containerColor = Paper)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LineIcon(icon, Orange)
            Text(value, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 13.sp, color = Muted)
        }
    }
}

private fun navIcon(label: String): String = when (label) {
    "Trang chủ", "Tổng quan" -> "home"
    "Đặt bàn" -> "calendar"
    "Thực đơn", "Món ăn" -> "food"
    "Bàn ăn" -> "table"
    "Đơn hàng" -> "receipt"
    else -> "user"
}

// Icon nét đơn giản, tự vẽ bằng Compose Canvas; không cần thêm thư viện.
@Composable
private fun LineIcon(name: String, color: Color, iconSize: Int = 24) {
    Canvas(Modifier.size(iconSize.dp)) {
        val u = size.width / 24f
        val w = 1.7f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1*u,y1*u), Offset(x2*u,y2*u), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun rect(x: Float, y: Float, width: Float, height: Float) = drawRoundRect(color, Offset(x*u,y*u), Size(width*u,height*u), androidx.compose.ui.geometry.CornerRadius(2*u), style = Stroke(w))
        fun circle(x: Float, y: Float, radius: Float) = drawCircle(color, radius*u, Offset(x*u,y*u), style = Stroke(w))
        when(name) {
            "home" -> { line(3f,11f,12f,3f); line(12f,3f,21f,11f); line(5f,10f,5f,21f); line(19f,10f,19f,21f); line(5f,21f,19f,21f); line(10f,21f,10f,15f); line(10f,15f,14f,15f); line(14f,15f,14f,21f) }
            "calendar" -> { rect(3f,5f,18f,16f); line(7f,3f,7f,8f); line(17f,3f,17f,8f); line(3f,10f,21f,10f); line(8f,15f,11f,15f); line(14f,15f,17f,15f) }
            "food" -> { circle(14f,12f,7f); circle(14f,12f,4f); line(2f,4f,2f,10f); line(5f,4f,5f,10f); line(2f,10f,5f,10f); line(3.5f,10f,3.5f,21f) }
            "table" -> { rect(5f,6f,14f,12f); line(9f,2f,15f,2f); line(9f,22f,15f,22f); line(2f,9f,2f,15f); line(22f,9f,22f,15f) }
            "receipt" -> { rect(5f,3f,14f,18f); line(8f,8f,16f,8f); line(8f,12f,16f,12f); line(8f,16f,13f,16f) }
            "cart" -> { line(2f,4f,5f,4f); line(5f,4f,8f,16f); line(8f,16f,19f,16f); line(6f,7f,21f,7f); line(21f,7f,19f,13f); line(19f,13f,7f,13f); circle(9f,20f,1.4f); circle(18f,20f,1.4f) }
            "plus" -> { line(5f,12f,19f,12f); line(12f,5f,12f,19f) }
            else -> { circle(12f,7f,4f); drawArc(color, 180f, 180f, false, Offset(4*u,13*u), Size(16*u,16*u), style = Stroke(w)) }
        }
    }
}
