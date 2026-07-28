package com.cargoflow.driver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cargoflow.core.AnimatedRoute
import com.cargoflow.core.Api
import com.cargoflow.core.CargoTheme
import com.cargoflow.core.GlassCard
import com.cargoflow.core.HolographicBackground
import com.cargoflow.core.PulseDot
import com.cargoflow.core.ScreenTitle
import com.cargoflow.core.ShimmerBlock
import com.cargoflow.core.StarkBlue
import com.cargoflow.core.StarkButton
import com.cargoflow.core.StarkCyan
import com.cargoflow.core.StarkGreen
import com.cargoflow.core.StarkMuted
import com.cargoflow.core.StarkRed
import com.cargoflow.core.StarkText
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CargoTheme {
                HolographicBackground {
                    DriverRoot()
                }
            }
        }
    }
}

private enum class DriverScreen {
    COCKPIT, MARKET, ACTIVE, ORDER, EARNINGS, PROFILE
}

@Composable
private fun DriverRoot() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("cargoflow_driver", android.content.Context.MODE_PRIVATE)
    }
    val api = remember { Api(BuildConfig.API_BASE_URL) }

    var token by rememberSaveable { mutableStateOf(prefs.getString("token", "") ?: "") }
    var screen by rememberSaveable { mutableStateOf(DriverScreen.COCKPIT) }
    var selectedOrderId by rememberSaveable { mutableLongStateOf(-1L) }

    if (token.isBlank()) {
        DriverLogin(
            api = api,
            onLoggedIn = {
                token = it
                prefs.edit().putString("token", it).apply()
            }
        )
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            DriverBottomBar(
                selected = screen,
                onSelect = {
                    screen = it
                    if (it != DriverScreen.ORDER) selectedOrderId = -1L
                }
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                (slideInHorizontally { it / 5 } + fadeIn())
                    .togetherWith(slideOutHorizontally { -it / 5 } + fadeOut())
            },
            label = "driverNavigation",
            modifier = Modifier.padding(innerPadding)
        ) { current ->
            when (current) {
                DriverScreen.COCKPIT -> DriverCockpit(
                    api,
                    token,
                    onMarket = { screen = DriverScreen.MARKET },
                    onActive = { screen = DriverScreen.ACTIVE }
                )
                DriverScreen.MARKET -> DriverMarket(api, token) {
                    selectedOrderId = it
                    screen = DriverScreen.ORDER
                }
                DriverScreen.ACTIVE -> DriverActive(api, token) {
                    selectedOrderId = it
                    screen = DriverScreen.ORDER
                }
                DriverScreen.ORDER -> DriverOrderDetails(
                    api,
                    token,
                    selectedOrderId,
                    onBack = { screen = DriverScreen.MARKET }
                )
                DriverScreen.EARNINGS -> DriverEarnings(api, token)
                DriverScreen.PROFILE -> DriverProfile(
                    onLogout = {
                        prefs.edit().clear().apply()
                        token = ""
                    }
                )
            }
        }
    }
}

@Composable
private fun DriverPage(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        content()
    }
}

@Composable
private fun DriverLogin(api: Api, onLoggedIn: (String) -> Unit) {
    var phone by rememberSaveable { mutableStateOf("+373") }
    var name by rememberSaveable { mutableStateOf("") }
    var vehicle by rememberSaveable { mutableStateOf("Volvo FH") }
    var plate by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    DriverPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(20.dp))
            ScreenTitle(
                "Driver OS",
                "Профессиональная кабина",
                "Вход в тестовый водительский контур."
            )
            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                PulseDot()
                Text("Sandbox KYC активен", color = StarkGreen)
                OutlinedTextField(
                    phone,
                    { phone = it },
                    label = { Text("Телефон") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text("Имя") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    vehicle,
                    { vehicle = it },
                    label = { Text("Автомобиль") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    plate,
                    { plate = it },
                    label = { Text("Госномер") },
                    modifier = Modifier.fillMaxWidth()
                )
                StarkButton(
                    text = if (loading) "Подключение…" else "Запустить Driver OS",
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading
                ) {
                    loading = true
                    error = ""
                    scope.launch {
                        val body = JSONObject()
                            .put("phone", phone)
                            .put("name", name.ifBlank { "Водитель" })
                            .put("vehicle", vehicle)
                            .put("plate", plate)
                            .put("vehicle_type", "truck")
                            .put("capacity_kg", 20000)
                            .put("volume_m3", 82)
                        val (code, json) = api.call("POST", "/driver/auth/demo", body = body)
                        loading = false
                        if (code == 200) onLoggedIn(json.optString("token"))
                        else error = json.optString("detail", "Ошибка подключения")
                    }
                }
                if (error.isNotBlank()) Text(error, color = StarkRed)
            }
        }
    }
}

@Composable
private fun DriverBottomBar(
    selected: DriverScreen,
    onSelect: (DriverScreen) -> Unit
) {
    val tabs = listOf(
        DriverScreen.COCKPIT to "Кабина",
        DriverScreen.MARKET to "Заказы",
        DriverScreen.ACTIVE to "Рейс",
        DriverScreen.EARNINGS to "Доход",
        DriverScreen.PROFILE to "Профиль"
    )

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            tabs.forEach { (screen, label) ->
                val isSelected = selected == screen ||
                    (selected == DriverScreen.ORDER &&
                        (screen == DriverScreen.MARKET || screen == DriverScreen.ACTIVE))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(screen) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(if (isSelected) 9.dp else 6.dp)
                            .background(
                                if (isSelected) StarkCyan else StarkMuted,
                                CircleShape
                            )
                    )
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        color = if (isSelected) StarkText else StarkMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun DriverCockpit(
    api: Api,
    token: String,
    onMarket: () -> Unit,
    onActive: () -> Unit
) {
    var dashboard by remember { mutableStateOf<JSONObject?>(null) }
    var online by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            val (code, json) = api.call("GET", "/driver/dashboard", token)
            if (code == 200) {
                dashboard = json
                online = json.optBoolean("online", true)
            } else {
                error = json.optString("detail")
            }
        }
    }

    LaunchedEffect(token) { load() }

    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScreenTitle(
                    "Driver intelligence",
                    "Командная кабина",
                    "Смена, рынок заказов и доход в одном интерфейсе."
                )
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), glow = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulseDot(if (online) StarkGreen else StarkMuted)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            if (online) "Вы онлайн" else "Вы офлайн",
                            color = if (online) StarkGreen else StarkMuted,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        Switch(
                            checked = online,
                            onCheckedChange = { value ->
                                online = value
                                scope.launch {
                                    val (code, json) = api.call(
                                        "POST",
                                        "/driver/online",
                                        token,
                                        JSONObject().put("online", value)
                                    )
                                    if (code != 200) error = json.optString("detail")
                                    load()
                                }
                            }
                        )
                    }
                    Text("Готовы к новым маршрутам", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Система показывает реальные заказы клиентского приложения.",
                        color = StarkMuted
                    )
                    AnimatedRoute(if (online) 0.42f else 0.05f)
                }
            }
            item {
                if (dashboard == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShimmerBlock(112.dp, Modifier.weight(1f))
                        ShimmerBlock(112.dp, Modifier.weight(1f))
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DriverMetric(
                            "Доступно",
                            dashboard!!.optInt("available").toString(),
                            StarkCyan,
                            Modifier.weight(1f)
                        )
                        DriverMetric(
                            "Баланс",
                            String.format(
                                Locale.US,
                                "%.0f ₽",
                                dashboard!!.optDouble("balance")
                            ),
                            StarkGreen,
                            Modifier.weight(1f)
                        )
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Быстрые действия", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    StarkButton(
                        "Открыть рынок заказов",
                        Modifier.fillMaxWidth(),
                        onClick = onMarket
                    )
                    StarkButton(
                        "Активные рейсы",
                        Modifier.fillMaxWidth(),
                        secondary = true,
                        onClick = onActive
                    )
                }
            }
            if (error.isNotBlank()) item { Text(error, color = StarkRed) }
        }
    }
}

@Composable
private fun DriverMetric(label: String, value: String, color: Color, modifier: Modifier) {
    GlassCard(modifier) {
        Text(label, color = StarkMuted, fontSize = 12.sp)
        Text(value, color = color, fontSize = 23.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DriverMarket(api: Api, token: String, onOpen: (Long) -> Unit) {
    var orders by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(token) {
        val (code, json) = api.call("GET", "/driver/orders/available", token)
        if (code == 200) {
            val array = json.optJSONArray("items")
            orders = if (array == null) emptyList()
            else (0 until array.length()).map { array.getJSONObject(it) }
        } else {
            error = json.optString("detail")
            orders = emptyList()
        }
    }

    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenTitle(
                    "Smart marketplace",
                    "Рынок заказов",
                    "Только реальные заявки из клиентского приложения."
                )
            }
            when {
                orders == null -> items(4) {
                    ShimmerBlock(142.dp, Modifier.fillMaxWidth())
                }
                orders!!.isEmpty() -> item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Новых заказов пока нет", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Создайте заказ в клиентском приложении.", color = StarkMuted)
                    }
                }
                else -> items(orders!!, key = { it.optLong("id") }) { order ->
                    GlassCard(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(order.optLong("id")) },
                        glow = order.optInt("urgent") == 1
                    ) {
                        Row {
                            Text(
                                "#${order.optLong("id")}",
                                color = StarkCyan,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            if (order.optInt("urgent") == 1) {
                                Text(
                                    "СРОЧНО",
                                    color = StarkRed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Text(
                            "${order.optString("from_address")} → ${order.optString("to_address")}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${order.optString("cargo_type")} · " +
                                "${order.optDouble("weight_kg")} кг · " +
                                "${order.optDouble("volume_m3")} м³",
                            color = StarkMuted
                        )
                        Text(
                            String.format(Locale.US, "%.0f ₽", order.optDouble("price")),
                            fontSize = 24.sp,
                            color = StarkGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (error.isNotBlank()) item { Text(error, color = StarkRed) }
        }
    }
}

@Composable
private fun DriverActive(api: Api, token: String, onOpen: (Long) -> Unit) {
    var orders by remember { mutableStateOf<List<JSONObject>?>(null) }

    LaunchedEffect(token) {
        val (_, json) = api.call("GET", "/driver/orders/active", token)
        val array = json.optJSONArray("items")
        orders = if (array == null) emptyList()
        else (0 until array.length()).map { array.getJSONObject(it) }
    }

    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenTitle(
                    "Active mission",
                    "Текущий рейс",
                    "Крупные статусы и минимум отвлечения."
                )
            }
            when {
                orders == null -> item {
                    ShimmerBlock(260.dp, Modifier.fillMaxWidth())
                }
                orders!!.isEmpty() -> item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Активных рейсов нет", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("Принятый клиентом заказ появится здесь.", color = StarkMuted)
                    }
                }
                else -> items(orders!!, key = { it.optLong("id") }) { order ->
                    GlassCard(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(order.optLong("id")) },
                        glow = true
                    ) {
                        Text(
                            "#${order.optLong("id")} · ${order.optString("status")}",
                            color = StarkCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${order.optString("from_address")} → ${order.optString("to_address")}",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        AnimatedRoute(driverProgress(order.optString("status")))
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverOrderDetails(
    api: Api,
    token: String,
    orderId: Long,
    onBack: () -> Unit
) {
    var order by remember { mutableStateOf<JSONObject?>(null) }
    var price by rememberSaveable { mutableStateOf("") }
    var eta by rememberSaveable { mutableStateOf("2") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        if (orderId <= 0) return
        loading = true
        scope.launch {
            val (code, json) = api.call("GET", "/driver/orders/$orderId", token)
            loading = false
            if (code == 200) order = json
            else error = json.optString("detail")
        }
    }

    LaunchedEffect(orderId) { load() }

    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("← Назад", color = StarkCyan, modifier = Modifier.clickable { onBack() })
                ScreenTitle(
                    "Mission control",
                    "Заказ #$orderId",
                    "Предложение и управление этапами."
                )
            }

            if (loading && order == null) {
                item { ShimmerBlock(340.dp, Modifier.fillMaxWidth()) }
            }

            order?.let { current ->
                item {
                    GlassCard(Modifier.fillMaxWidth(), glow = true) {
                        Text(
                            "${current.optString("from_address")} → " +
                                current.optString("to_address"),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${current.optString("cargo_type")} · " +
                                "${current.optDouble("weight_kg")} кг",
                            color = StarkMuted
                        )
                        AnimatedRoute(driverProgress(current.optString("status")))
                        Text(
                            String.format(
                                Locale.US,
                                "Бюджет %.0f ₽",
                                current.optDouble("price")
                            ),
                            fontSize = 25.sp,
                            color = StarkGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (current.optBoolean("can_offer")) {
                    item {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(
                                "Ваше предложение",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                price,
                                { price = it },
                                label = { Text("Цена, ₽") },
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                eta,
                                { eta = it },
                                label = { Text("Срок, дней") },
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            StarkButton("Отправить клиенту", Modifier.fillMaxWidth()) {
                                scope.launch {
                                    val body = JSONObject()
                                        .put("price", price.toDoubleOrNull() ?: 0.0)
                                        .put("eta_days", eta.toIntOrNull() ?: 2)
                                        .put("comment", "Готов выполнить заказ")
                                    val (code, json) = api.call(
                                        "POST",
                                        "/driver/orders/$orderId/offers",
                                        token,
                                        body
                                    )
                                    if (code == 201) load()
                                    else error = json.optString("detail")
                                }
                            }
                        }
                    }
                }

                if (current.optBoolean("assigned_to_me")) {
                    nextStatus(current.optString("status"))?.let { next ->
                        item {
                            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                                Text("Следующий этап", color = StarkMuted)
                                Text(next, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                StarkButton("Подтвердить этап", Modifier.fillMaxWidth()) {
                                    scope.launch {
                                        val body = JSONObject()
                                            .put("status", next)
                                            .put("note", "Подтверждено водителем")
                                        val (code, json) = api.call(
                                            "POST",
                                            "/driver/orders/$orderId/status",
                                            token,
                                            body
                                        )
                                        if (code == 200) load()
                                        else error = json.optString("detail")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    StarkButton(
                        "Обновить данные",
                        Modifier.fillMaxWidth(),
                        secondary = true,
                        onClick = { load() }
                    )
                }
            }

            if (loading && order != null) item {
                CircularProgressIndicator(color = StarkCyan)
            }
            if (error.isNotBlank()) item { Text(error, color = StarkRed) }
        }
    }
}

private fun nextStatus(status: String): String? = when (status) {
    "DRIVER_SELECTED", "CONFIRMED" -> "DRIVER_TO_PICKUP"
    "DRIVER_TO_PICKUP" -> "DRIVER_AT_PICKUP"
    "DRIVER_AT_PICKUP" -> "CARGO_LOADED"
    "CARGO_LOADED", "AT_WAREHOUSE" -> "IN_TRANSIT"
    "IN_TRANSIT" -> "AT_DESTINATION"
    "AT_DESTINATION" -> "DELIVERED"
    else -> null
}

private fun driverProgress(status: String): Float = when (status) {
    "DRIVER_SELECTED", "CONFIRMED" -> 0.18f
    "DRIVER_TO_PICKUP" -> 0.32f
    "DRIVER_AT_PICKUP" -> 0.45f
    "CARGO_LOADED" -> 0.57f
    "IN_TRANSIT" -> 0.72f
    "AT_DESTINATION" -> 0.90f
    "DELIVERED", "COMPLETED" -> 1f
    else -> 0.08f
}

@Composable
private fun DriverEarnings(api: Api, token: String) {
    var earnings by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(token) {
        val (_, json) = api.call("GET", "/driver/earnings", token)
        earnings = json
    }

    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScreenTitle(
                    "Revenue core",
                    "Доход",
                    "Прозрачная экономика завершённых рейсов."
                )
            }
            item {
                if (earnings == null) {
                    ShimmerBlock(260.dp, Modifier.fillMaxWidth())
                } else {
                    GlassCard(Modifier.fillMaxWidth(), glow = true) {
                        Text("Доступный баланс", color = StarkMuted)
                        Text(
                            String.format(
                                Locale.US,
                                "%.0f ₽",
                                earnings!!.optDouble("balance")
                            ),
                            fontSize = 40.sp,
                            color = StarkGreen,
                            fontWeight = FontWeight.Bold
                        )
                        AnimatedRoute(0.82f)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DriverMetric(
                                "Валовый",
                                String.format(
                                    Locale.US,
                                    "%.0f ₽",
                                    earnings!!.optDouble("gross")
                                ),
                                StarkText,
                                Modifier.weight(1f)
                            )
                            DriverMetric(
                                "Комиссия",
                                String.format(
                                    Locale.US,
                                    "%.0f ₽",
                                    earnings!!.optDouble("commission")
                                ),
                                StarkCyan,
                                Modifier.weight(1f)
                            )
                        }
                        Text(
                            "Завершено рейсов: ${earnings!!.optInt("completed")}",
                            color = StarkMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverProfile(onLogout: () -> Unit) {
    DriverPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScreenTitle(
                    "Driver identity",
                    "Профиль водителя",
                    "Автомобиль, документы и репутация."
                )
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), glow = true) {
                    Box(
                        Modifier
                            .size(76.dp)
                            .background(
                                Brush.linearGradient(listOf(StarkBlue, StarkCyan)),
                                CircleShape
                            )
                    )
                    Text(
                        "CargoFlow Driver",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulseDot()
                        Spacer(Modifier.size(10.dp))
                        Text("Профиль проверен", color = StarkGreen)
                    }
                }
            }
            item {
                StarkButton(
                    "Выйти из Driver OS",
                    Modifier.fillMaxWidth(),
                    secondary = true,
                    onClick = onLogout
                )
            }
        }
    }
}
