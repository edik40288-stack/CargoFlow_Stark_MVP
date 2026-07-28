package com.cargoflow.client

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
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
                    ClientRoot()
                }
            }
        }
    }
}

private enum class ClientScreen {
    HOME, CREATE, ORDERS, ORDER, NOTIFICATIONS, PROFILE
}

@Composable
private fun ClientRoot() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("cargoflow_client", android.content.Context.MODE_PRIVATE)
    }
    val api = remember { Api(BuildConfig.API_BASE_URL) }

    var token by rememberSaveable { mutableStateOf(prefs.getString("token", "") ?: "") }
    var screen by rememberSaveable { mutableStateOf(ClientScreen.HOME) }
    var selectedOrderId by rememberSaveable { mutableLongStateOf(-1L) }

    if (token.isBlank()) {
        ClientLogin(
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
            ClientBottomBar(
                selected = screen,
                onSelect = {
                    screen = it
                    if (it != ClientScreen.ORDER) selectedOrderId = -1L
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
            label = "clientNavigation",
            modifier = Modifier.padding(innerPadding)
        ) { current ->
            when (current) {
                ClientScreen.HOME -> ClientHome(
                    api = api,
                    token = token,
                    onCreate = { screen = ClientScreen.CREATE },
                    onOrders = { screen = ClientScreen.ORDERS }
                )
                ClientScreen.CREATE -> CreateOrderScreen(
                    api = api,
                    token = token,
                    onCreated = {
                        selectedOrderId = it
                        screen = ClientScreen.ORDER
                    }
                )
                ClientScreen.ORDERS -> ClientOrders(
                    api = api,
                    token = token,
                    onOpen = {
                        selectedOrderId = it
                        screen = ClientScreen.ORDER
                    }
                )
                ClientScreen.ORDER -> ClientOrderDetails(
                    api = api,
                    token = token,
                    orderId = selectedOrderId,
                    onBack = { screen = ClientScreen.ORDERS }
                )
                ClientScreen.NOTIFICATIONS -> ClientNotifications(api, token)
                ClientScreen.PROFILE -> ClientProfile(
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
private fun ClientPage(content: @Composable () -> Unit) {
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
private fun ClientLogin(api: Api, onLoggedIn: (String) -> Unit) {
    var phone by rememberSaveable { mutableStateOf("+373") }
    var name by rememberSaveable { mutableStateOf("") }
    var company by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    ClientPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(20.dp))
            ScreenTitle(
                kicker = "CargoFlow intelligence",
                title = "Логистика нового поколения",
                subtitle = "Вход в тестовый клиентский контур."
            )
            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                PulseDot()
                Text("Локальный backend готов к работе", color = StarkGreen)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Телефон") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = company,
                    onValueChange = { company = it },
                    label = { Text("Компания — необязательно") },
                    modifier = Modifier.fillMaxWidth()
                )
                StarkButton(
                    text = if (loading) "Подключение…" else "Войти",
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading
                ) {
                    loading = true
                    error = ""
                    scope.launch {
                        val body = JSONObject()
                            .put("phone", phone)
                            .put("name", name.ifBlank { "Клиент" })
                            .put("company", company)
                            .put("email", "")
                        val (code, json) = api.call("POST", "/client/auth/demo", body = body)
                        loading = false
                        if (code == 200) {
                            onLoggedIn(json.optString("token"))
                        } else {
                            error = json.optString("detail", "Ошибка подключения")
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = StarkRed)
            }
        }
    }
}

@Composable
private fun ClientBottomBar(
    selected: ClientScreen,
    onSelect: (ClientScreen) -> Unit
) {
    val tabs = listOf(
        ClientScreen.HOME to "Главная",
        ClientScreen.CREATE to "Создать",
        ClientScreen.ORDERS to "Заказы",
        ClientScreen.NOTIFICATIONS to "События",
        ClientScreen.PROFILE to "Профиль"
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
                    (selected == ClientScreen.ORDER && screen == ClientScreen.ORDERS)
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
                            .then(
                                Modifier
                            )
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    if (isSelected) StarkCyan else StarkMuted,
                                    CircleShape
                                )
                        )
                    }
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
private fun ClientHome(
    api: Api,
    token: String,
    onCreate: () -> Unit,
    onOrders: () -> Unit
) {
    var dashboard by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(token) {
        val (_, json) = api.call("GET", "/client/dashboard", token)
        dashboard = json
    }

    ClientPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScreenTitle(
                    "CargoFlow core",
                    "Перевозки под контролем",
                    "Создавайте заказы и наблюдайте живую связку с водителем."
                )
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), glow = true) {
                    Text(
                        "Новая перевозка",
                        fontSize = 27.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Маршрут, предложения, оплата и движение груза — в одной системе.",
                        color = StarkMuted
                    )
                    AnimatedRoute(0.38f)
                    StarkButton("Создать заказ", Modifier.fillMaxWidth(), onClick = onCreate)
                }
            }
            item {
                if (dashboard == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShimmerBlock(110.dp, Modifier.weight(1f))
                        ShimmerBlock(110.dp, Modifier.weight(1f))
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            label = "Активных",
                            value = dashboard!!.optInt("active").toString(),
                            color = StarkCyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCard(
                            label = "Оплачено",
                            value = String.format(
                                Locale.US,
                                "%.0f ₽",
                                dashboard!!.optDouble("spent")
                            ),
                            color = StarkGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            item {
                StarkButton(
                    "Открыть мои заказы",
                    Modifier.fillMaxWidth(),
                    secondary = true,
                    onClick = onOrders
                )
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, color: Color, modifier: Modifier) {
    GlassCard(modifier) {
        Text(label, color = StarkMuted, fontSize = 12.sp)
        Text(value, color = color, fontSize = 23.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CreateOrderScreen(
    api: Api,
    token: String,
    onCreated: (Long) -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }
    var cargo by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    var volume by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var quote by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun body(includeOrderFields: Boolean): JSONObject {
        val json = JSONObject()
            .put("from_address", from)
            .put("to_address", to)
            .put("weight_kg", weight.toDoubleOrNull() ?: 0.0)
            .put("volume_m3", volume.toDoubleOrNull() ?: 0.0)
            .put("vehicle_type", "truck")
            .put("storage", false)
            .put("insurance", true)
            .put("urgent", false)
            .put("fragile", false)
            .put("loaders", false)
            .put("promo_code", "START10")

        if (includeOrderFields) {
            json
                .put("from_contact", "")
                .put("to_contact", "")
                .put("cargo_type", cargo)
                .put("description", cargo)
                .put("pieces", 1)
                .put("pickup_at", "")
                .put("delivery_by", "")
                .put("note", note)
                .put("service_type", "door_to_door")
                .put("declared_value", 0)
                .put("quoted_price", quote?.optDouble("total") ?: 0.0)
        }
        return json
    }

    ClientPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ScreenTitle(
                "Shipment builder",
                "Новая перевозка",
                "Шаг ${step + 1} из 3"
            )
            AnimatedRoute((step + 1) / 3f)

            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                when (step) {
                    0 -> {
                        OutlinedTextField(
                            from,
                            { from = it },
                            label = { Text("Откуда") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            to,
                            { to = it },
                            label = { Text("Куда") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    1 -> {
                        OutlinedTextField(
                            cargo,
                            { cargo = it },
                            label = { Text("Что перевозим") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            weight,
                            { weight = it },
                            label = { Text("Вес, кг") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            volume,
                            { volume = it },
                            label = { Text("Объём, м³") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> {
                        OutlinedTextField(
                            note,
                            { note = it },
                            label = { Text("Комментарий") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (quote == null) {
                            StarkButton(
                                "Рассчитать стоимость",
                                Modifier.fillMaxWidth(),
                                enabled = !loading
                            ) {
                                loading = true
                                error = ""
                                scope.launch {
                                    val (code, json) =
                                        api.call("POST", "/client/quotes", token, body(false))
                                    loading = false
                                    if (code == 200) quote = json
                                    else error = json.optString("detail", "Ошибка расчёта")
                                }
                            }
                        } else {
                            Text(
                                String.format(
                                    Locale.US,
                                    "%.0f ₽ · %d км · %d дн.",
                                    quote!!.optDouble("total"),
                                    quote!!.optInt("distance_km"),
                                    quote!!.optInt("eta_days")
                                ),
                                color = StarkGreen,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.Bold
                            )
                            StarkButton(
                                "Опубликовать заказ",
                                Modifier.fillMaxWidth(),
                                enabled = !loading
                            ) {
                                loading = true
                                scope.launch {
                                    val (code, json) =
                                        api.call("POST", "/client/orders", token, body(true))
                                    loading = false
                                    if (code == 201) onCreated(json.optLong("id"))
                                    else error = json.optString("detail", "Ошибка создания")
                                }
                            }
                        }
                    }
                }
                if (loading) CircularProgressIndicator(color = StarkCyan)
                if (error.isNotBlank()) Text(error, color = StarkRed)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 0) {
                    StarkButton(
                        "Назад",
                        Modifier.weight(1f),
                        secondary = true
                    ) { step-- }
                }
                if (step < 2) {
                    StarkButton(
                        "Далее",
                        Modifier.weight(1f),
                        enabled = when (step) {
                            0 -> from.isNotBlank() && to.isNotBlank()
                            else -> cargo.isNotBlank() &&
                                weight.toDoubleOrNull() != null &&
                                volume.toDoubleOrNull() != null
                        }
                    ) { step++ }
                }
            }
        }
    }
}

@Composable
private fun ClientOrders(api: Api, token: String, onOpen: (Long) -> Unit) {
    var orders by remember { mutableStateOf<List<JSONObject>?>(null) }

    LaunchedEffect(token) {
        val (_, json) = api.call("GET", "/client/orders", token)
        val array = json.optJSONArray("items")
        orders = if (array == null) emptyList()
        else (0 until array.length()).map { array.getJSONObject(it) }
    }

    ClientPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenTitle(
                    "Shipment archive",
                    "Мои перевозки",
                    "Все данные загружаются из общего backend."
                )
            }
            when {
                orders == null -> items(4) {
                    ShimmerBlock(130.dp, Modifier.fillMaxWidth())
                }
                orders!!.isEmpty() -> item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Заказов пока нет", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Создайте первую перевозку.", color = StarkMuted)
                    }
                }
                else -> items(orders!!, key = { it.optLong("id") }) { order ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(order.optLong("id")) },
                        glow = order.optInt("urgent") == 1
                    ) {
                        Text(
                            "#${order.optLong("id")} · ${order.optString("status")}",
                            color = StarkCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${order.optString("from_address")} → ${order.optString("to_address")}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${order.optString("cargo_type")} · ${order.optDouble("weight_kg")} кг",
                            color = StarkMuted
                        )
                        Text(
                            String.format(Locale.US, "%.0f ₽", order.optDouble("price")),
                            color = StarkGreen,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientOrderDetails(
    api: Api,
    token: String,
    orderId: Long,
    onBack: () -> Unit
) {
    var order by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        if (orderId <= 0) return
        loading = true
        scope.launch {
            val (code, json) = api.call("GET", "/client/orders/$orderId", token)
            loading = false
            if (code == 200) order = json
            else error = json.optString("detail", "Ошибка загрузки")
        }
    }

    LaunchedEffect(orderId) { load() }

    ClientPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("← Назад", color = StarkCyan, modifier = Modifier.clickable { onBack() })
                ScreenTitle("Mission control", "Заказ #$orderId", "Живая карточка перевозки.")
            }

            when {
                loading && order == null -> item {
                    ShimmerBlock(320.dp, Modifier.fillMaxWidth())
                }
                order != null -> {
                    item {
                        GlassCard(Modifier.fillMaxWidth(), glow = true) {
                            Text(
                                "${order!!.optString("from_address")} → ${order!!.optString("to_address")}",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(order!!.optString("status"), color = StarkCyan)
                            AnimatedRoute(statusProgress(order!!.optString("status")))
                            Text(
                                String.format(Locale.US, "%.0f ₽", order!!.optDouble("price")),
                                color = StarkGreen,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    val offers = order!!.optJSONArray("offers")
                    if (offers != null && offers.length() > 0) {
                        item {
                            Text(
                                "Предложения водителей",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(offers.length()) { index ->
                            val offer = offers.getJSONObject(index)
                            if (offer.optString("status") == "PENDING") {
                                GlassCard(Modifier.fillMaxWidth()) {
                                    Text(
                                        offer.optString("driver_name"),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${offer.optString("vehicle")} · ★${offer.optDouble("rating")}",
                                        color = StarkMuted
                                    )
                                    Text(
                                        String.format(
                                            Locale.US,
                                            "%.0f ₽",
                                            offer.optDouble("price")
                                        ),
                                        color = StarkGreen,
                                        fontSize = 23.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    StarkButton("Принять предложение", Modifier.fillMaxWidth()) {
                                        scope.launch {
                                            val body = JSONObject().put("offer_id", offer.optLong("id"))
                                            val (code, json) = api.call(
                                                "POST",
                                                "/client/orders/$orderId/accept-offer",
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

                    if (order!!.optInt("paid") == 0) {
                        item {
                            StarkButton("Оплатить sandbox-картой", Modifier.fillMaxWidth()) {
                                scope.launch {
                                    val body = JSONObject()
                                        .put("card_number", "4242424242424242")
                                        .put("amount", order!!.optDouble("price"))
                                        .put("method", "card")
                                    val (code, json) = api.call(
                                        "POST",
                                        "/client/orders/$orderId/payments",
                                        token,
                                        body
                                    )
                                    if (code == 201) load()
                                    else error = json.optString("detail")
                                }
                            }
                        }
                    }

                    if (order!!.optString("status") == "DELIVERED") {
                        item {
                            StarkButton("Подтвердить получение", Modifier.fillMaxWidth()) {
                                scope.launch {
                                    val (code, json) = api.call(
                                        "POST",
                                        "/client/orders/$orderId/complete",
                                        token,
                                        JSONObject()
                                    )
                                    if (code == 200) load()
                                    else error = json.optString("detail")
                                }
                            }
                        }
                    }

                    item {
                        StarkButton(
                            "Обновить",
                            Modifier.fillMaxWidth(),
                            secondary = true,
                            onClick = { load() }
                        )
                    }
                }
            }

            if (error.isNotBlank()) {
                item { Text(error, color = StarkRed) }
            }
        }
    }
}

private fun statusProgress(status: String): Float = when (status) {
    "RECEIVING_OFFERS" -> 0.10f
    "DRIVER_SELECTED", "CONFIRMED" -> 0.20f
    "DRIVER_TO_PICKUP" -> 0.34f
    "DRIVER_AT_PICKUP" -> 0.46f
    "CARGO_LOADED" -> 0.58f
    "IN_TRANSIT" -> 0.75f
    "AT_DESTINATION" -> 0.90f
    "DELIVERED", "COMPLETED" -> 1f
    else -> 0.05f
}

@Composable
private fun ClientNotifications(api: Api, token: String) {
    var notifications by remember { mutableStateOf<List<JSONObject>?>(null) }

    LaunchedEffect(token) {
        val (_, json) = api.call("GET", "/client/notifications", token)
        val array = json.optJSONArray("items")
        notifications = if (array == null) emptyList()
        else (0 until array.length()).map { array.getJSONObject(it) }
    }

    ClientPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenTitle("Event stream", "Уведомления", "Предложения, оплата и статусы.")
            }
            when {
                notifications == null -> items(4) {
                    ShimmerBlock(100.dp, Modifier.fillMaxWidth())
                }
                notifications!!.isEmpty() -> item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Событий пока нет", color = StarkMuted)
                    }
                }
                else -> items(notifications!!, key = { it.optLong("id") }) { item ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            item.optString("title"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(item.optString("body"), color = StarkMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientProfile(onLogout: () -> Unit) {
    ClientPage {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ScreenTitle("Client identity", "Профиль", "Тестовая учётная запись CargoFlow.")
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), glow = true) {
                    PulseDot()
                    Text("Аккаунт подключён", color = StarkGreen)
                    Text("CargoFlow Client", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            item {
                StarkButton(
                    "Выйти",
                    Modifier.fillMaxWidth(),
                    secondary = true,
                    onClick = onLogout
                )
            }
        }
    }
}
