package lamp.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lamp.core.catalog.Slider as SliderSpec
import lamp.core.catalog.SliderMode
import lamp.core.sim.PreviewPlayer
import kotlin.math.ln
import kotlin.math.roundToInt

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFE9B44C),
    onPrimary = Color(0xFF1B1405),
    primaryContainer = Color(0xFF3A2E12),
    onPrimaryContainer = Color(0xFFFFDFA3),
    secondary = Color(0xFF9DB2C8),
    background = Color(0xFF0D0E11),
    onBackground = Color(0xFFECEDEF),
    surface = Color(0xFF15171B),
    onSurface = Color(0xFFECEDEF),
    surfaceVariant = Color(0xFF1E2127),
    onSurfaceVariant = Color(0xFFA9AFB8),
    outline = Color(0xFF3A3F48),
    outlineVariant = Color(0xFF272B32),
    error = Color(0xFFFF8A80),
)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF9A6400),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE2B0),
    onPrimaryContainer = Color(0xFF2E1F00),
    secondary = Color(0xFF4F6175),
    background = Color(0xFFF5F3EE),
    onBackground = Color(0xFF1B1C1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1C1F),
    surfaceVariant = Color(0xFFECE9E1),
    onSurfaceVariant = Color(0xFF5B5F66),
    outline = Color(0xFFC9C5BA),
    outlineVariant = Color(0xFFE0DCD2),
    error = Color(0xFFB3261E),
)

@Composable
fun LampTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 0.4.sp,
    )
}

@Composable
fun PillButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) cs.primaryContainer else cs.surfaceVariant)
            .border(0.5.dp, if (selected) cs.primary else cs.outlineVariant, RoundedCornerShape(50))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 14.sp,
            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.onPrimary, checkedTrackColor = MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
fun ActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    // A disabled button must look disabled: otherwise an unavailable primary action reads as tappable.
    val bg = if (enabled && primary) cs.primary else cs.surfaceVariant
    val border = if (enabled && primary) cs.primary else cs.outlineVariant
    val fg = when {
        !enabled -> cs.onSurface.copy(alpha = 0.38f)
        primary -> cs.onPrimary
        else -> cs.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(0.5.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}

/**
 * Slider bound to a catalog control: supports step, REVERSED (already handled by codec: state is the display value)
 * and LOG_FRAME (position is proportional to the logarithm of the frame pause 256 - speed).
 */
@Composable
fun ControlSlider(
    spec: SliderSpec,
    value: Int,
    onChange: (Int) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    wireValue: Int = value,
) {
    val count = ((spec.max - spec.min) / spec.step).coerceAtLeast(1)
    val logMode = spec.mode == SliderMode.LOG_FRAME
    val pauseMin = (256 - spec.max).coerceAtLeast(1).toDouble()
    val pauseMax = (256 - spec.min).coerceAtLeast(2).toDouble()
    fun valueToPos(v: Int): Float {
        return if (logMode) {
            val pause = (256 - v).toDouble().coerceIn(pauseMin, pauseMax)
            (1000.0 * (ln(pauseMax) - ln(pause)) / (ln(pauseMax) - ln(pauseMin))).toFloat().coerceIn(0f, 1000f)
        } else ((v - spec.min).toFloat() / spec.step).coerceIn(0f, count.toFloat())
    }
    var pos by remember(spec.id, spec.min, spec.max) { mutableStateOf(valueToPos(value)) }
    // keep position in sync when the value changes externally (e.g. effect switch or preset)
    if (!logMode) {
        val expected = valueToPos(value)
        if (kotlin.math.abs(expected - pos) > 0.51f) pos = expected
    } else if (kotlin.math.abs(valueToPos(value) - pos) > 12f) {
        pos = valueToPos(value)
    }
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(spec.label, fontSize = 14.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
            Text(displayValue(spec, if (logMode) wireValue else value), fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Slider(
            value = pos,
            onValueChange = { p ->
                pos = p
                val v = spec.valueAtPosition(p)
                if (v != value) onChange(v)
            },
            onValueChangeFinished = { onFinished() },
            valueRange = if (logMode) 0f..1000f else 0f..count.toFloat(),
            steps = if (logMode) 0 else (count - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = cs.primary,
                activeTrackColor = cs.primary,
                inactiveTrackColor = cs.outlineVariant,
            ),
        )
    }
}

private fun displayValue(spec: SliderSpec, value: Int): String {
    return when {
        spec.mode == SliderMode.LOG_FRAME -> {
            val pause = 256 - value
            "$value · кадр $pause мс"
        }
        spec.label.contains("мс") -> "$value"
        else -> "$value"
    }
}

/** 16x16 LED matrix rendered as soft glowing dots under a matte shade. */
@Composable
fun LedMatrix(
    pixels: IntArray,
    modifier: Modifier = Modifier,
    onSize: ((Float, Float) -> Unit)? = null,
    onTapCell: ((Int, Int) -> Unit)? = null,
    onDragCell: ((Int, Int, Boolean) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF08090B))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(22.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
                .then(
                    if (onTapCell != null || onDragCell != null) Modifier.pointerInput(onTapCell, onDragCell) {
                        detectTapGestures { off ->
                            val cw = size.width / 16f
                            val ch = size.height / 16f
                            val x = (off.x / cw).toInt().coerceIn(0, 15)
                            val y = 15 - (off.y / ch).toInt().coerceIn(0, 15)
                            onTapCell?.invoke(x, y)
                        }
                    } else Modifier
                )
                .then(
                    if (onDragCell != null) Modifier.pointerInput(onDragCell) {
                        detectDragGestures(
                            onDragStart = { off ->
                                val cw = size.width / 16f
                                val ch = size.height / 16f
                                val x = (off.x / cw).toInt().coerceIn(0, 15)
                                val y = 15 - (off.y / ch).toInt().coerceIn(0, 15)
                                onDragCell.invoke(x, y, true)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val off = change.position
                                val cw = size.width / 16f
                                val ch = size.height / 16f
                                val x = (off.x / cw).toInt().coerceIn(0, 15)
                                val y = 15 - (off.y / ch).toInt().coerceIn(0, 15)
                                onDragCell.invoke(x, y, false)
                            },
                        )
                    } else Modifier
                ),
        ) {
            val w = size.width
            val h = size.height
            val cell = minOf(w, h) / 16f
            val ox = (w - cell * 16f) / 2f
            val oy = (h - cell * 16f) / 2f
            // matte shade tint
            drawRoundRect(color = Color(0xFF101216), topLeft = Offset(ox - 4.dp.toPx(), oy - 4.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(cell * 16f + 8.dp.toPx(), cell * 16f + 8.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()))
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val rgb = pixels[y * 16 + x]
                    if (rgb == 0) continue
                    val r = (rgb shr 16) and 0xFF
                    val g = (rgb shr 8) and 0xFF
                    val b = rgb and 0xFF
                    val c = Color(r, g, b)
                    val cx = ox + (x + 0.5f) * cell
                    val cy = oy + (15 - y + 0.5f) * cell
                    val glowR = cell * 1.15f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(c.copy(alpha = 0.55f), c.copy(alpha = 0.22f), c.copy(alpha = 0f)),
                            center = Offset(cx, cy),
                            radius = glowR,
                        ),
                        radius = glowR,
                        center = Offset(cx, cy),
                    )
                    drawCircle(color = c.copy(alpha = 0.92f), radius = cell * 0.46f, center = Offset(cx, cy))
                    drawCircle(color = Color.White.copy(alpha = 0.20f * (r + g + b) / 765f + 0.06f), radius = cell * 0.22f, center = Offset(cx, cy))
                }
            }
        }
    }
}

/** The core player ticks at firmware speed independently of thumbnail display updates. */
@Composable
fun SimPreview(
    effectId: Int,
    speed: Int,
    scale: Int,
    brightness: Int,
    on: Boolean,
    modifier: Modifier = Modifier,
    thumbnail: Boolean = false,
    tickerText: String? = null,
    lampTime: String? = null,
    lampTimeReceivedAtMs: Long? = null,
    onTapCell: ((Int, Int) -> Unit)? = null,
    onDragCell: ((Int, Int, Boolean) -> Unit)? = null,
) {
    val player = remember(effectId) { PreviewPlayer(effectId) }
    val clock by rememberUpdatedState(lampTime)
    val clockAt by rememberUpdatedState(lampTimeReceivedAtMs)
    var pixels by remember(player) { mutableStateOf(IntArray(256)) }
    LaunchedEffect(player, speed, scale, brightness, on, thumbnail, tickerText) {
        if (!on) {
            player.frame(0L, speed, scale, brightness, false, thumbnail, tickerText)?.let { pixels = it }
            return@LaunchedEffect
        }
        while (true) withFrameNanos { now ->
            player.frame(now, speed, scale, brightness, true, thumbnail, tickerText, clock, clockAt)?.let { pixels = it }
        }
    }
    LedMatrix(pixels, modifier, onTapCell = onTapCell, onDragCell = onDragCell)
}
