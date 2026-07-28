package com.cargoflow.core

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlin.math.sin

val StarkBg = Color(0xFF050B14)
val StarkPanel = Color(0xCC0B1726)
val StarkPanel2 = Color(0xE514263B)
val StarkBlue = Color(0xFF4A8DFF)
val StarkCyan = Color(0xFF35E8E0)
val StarkGreen = Color(0xFF4BE0A0)
val StarkRed = Color(0xFFFF6577)
val StarkText = Color(0xFFF4F8FF)
val StarkMuted = Color(0xFF8FA6C3)

@Composable
fun CargoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = StarkBlue,
            secondary = StarkCyan,
            background = StarkBg,
            surface = StarkPanel,
            onPrimary = Color.White,
            onBackground = StarkText,
            onSurface = StarkText
        ),
        typography = Typography(),
        content = content
    )
}

@Composable
fun HolographicBackground(content: @Composable BoxScope.() -> Unit) {
    val transition = rememberInfiniteTransition(label = "background")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "phase"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StarkBg)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF050B14), Color(0xFF071425), Color(0xFF050B14))
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(StarkBlue.copy(alpha = 0.26f), Color.Transparent)
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(size.width * (0.18f + 0.55f * phase), size.height * 0.15f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(StarkCyan.copy(alpha = 0.16f), Color.Transparent)
                    ),
                    radius = size.maxDimension * 0.52f,
                    center = Offset(size.width * (0.85f - 0.5f * phase), size.height * 0.76f)
                )

                val gap = 42.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.025f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 0.6f
                    )
                    x += gap
                }

                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.02f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.6f
                    )
                    y += gap
                }
            },
        content = content
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    glow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val transition = rememberInfiniteTransition(label = "cardGlow")
    val glowAlpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(StarkPanel2, StarkPanel)))
            .border(
                width = 1.dp,
                color = if (glow) StarkCyan.copy(alpha = glowAlpha)
                else Color.White.copy(alpha = 0.09f),
                shape = RoundedCornerShape(28.dp)
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
fun StarkButton(
    text: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "buttonScale"
    )

    val brush = if (secondary) {
        Brush.horizontalGradient(listOf(Color(0xFF14273E), Color(0xFF102033)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF286DFF), Color(0xFF38D5E7)))
    }

    Box(
        modifier = modifier
            .height(58.dp)
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .background(brush)
            .border(
                width = if (secondary) 1.dp else 0.dp,
                color = if (secondary) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                shape = RoundedCornerShape(20.dp)
            )
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        if (!enabled) return@detectTapGestures
                        pressed = true
                        val released = tryAwaitRelease()
                        pressed = false
                        if (released) onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.45f),
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun PulseDot(color: Color = StarkGreen) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Box(
        Modifier
            .size(12.dp)
            .scale(scale)
            .shadow(12.dp, CircleShape)
            .background(color, CircleShape)
    )
}

@Composable
fun AnimatedRoute(progress: Float, modifier: Modifier = Modifier) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "routeProgress"
    )

    Canvas(modifier = modifier.fillMaxWidth().height(150.dp)) {
        val start = Offset(26.dp.toPx(), size.height * 0.72f)
        val end = Offset(size.width - 26.dp.toPx(), size.height * 0.25f)
        val path = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(
                size.width * 0.28f,
                size.height * 0.20f,
                size.width * 0.58f,
                size.height * 0.92f,
                end.x,
                end.y
            )
        }

        drawPath(
            path = path,
            color = Color.White.copy(alpha = 0.10f),
            style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = path,
            brush = Brush.linearGradient(listOf(StarkBlue, StarkCyan)),
            alpha = 0.85f,
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
        )
        drawCircle(StarkBlue, 9.dp.toPx(), start)
        drawCircle(StarkCyan, 9.dp.toPx(), end)

        val x = start.x + (end.x - start.x) * animatedProgress
        val y = start.y +
            (end.y - start.y) * animatedProgress +
            sin(animatedProgress * 3.14159f) * (-size.height * 0.28f)

        drawCircle(StarkCyan.copy(alpha = 0.22f), 20.dp.toPx(), Offset(x, y))
        drawCircle(StarkText, 7.dp.toPx(), Offset(x, y))
        drawCircle(StarkCyan, 4.dp.toPx(), Offset(x, y))
    }
}

@Composable
fun ShimmerBlock(height: Dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing)
        ),
        label = "shimmerPhase"
    )

    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(StarkPanel, Color.White.copy(alpha = 0.10f), StarkPanel),
                    start = Offset(phase * 400f, 0f),
                    end = Offset(phase * 400f + 180f, 180f)
                )
            )
    )
}

@Composable
fun ScreenTitle(kicker: String, title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = kicker.uppercase(),
            color = StarkCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp
        )
        Text(text = title, color = StarkText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(text = subtitle, color = StarkMuted, fontSize = 14.sp)
    }
}

class Api(private val base: String) {
    suspend fun call(
        method: String,
        path: String,
        token: String? = null,
        body: JSONObject? = null
    ): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null

        try {
            connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 7000
                readTimeout = 12000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
                if (body != null) {
                    doOutput = true
                    outputStream.use {
                        it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
                    }
                }
            }

            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val raw = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            val json = if (raw.trim().startsWith("{")) JSONObject(raw)
            else JSONObject().put("raw", raw)

            code to json
        } catch (error: Exception) {
            0 to JSONObject().put(
                "detail",
                "${error.javaClass.simpleName}: ${error.message}"
            )
        } finally {
            connection?.disconnect()
        }
    }
}
