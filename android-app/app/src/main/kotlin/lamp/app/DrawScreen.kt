package lamp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

enum class DrawTool(val title: String) { BRUSH("Кисть"), ERASER("Ластик"), FILL("Заливка"), PICKER("Пипетка") }

val DRAW_PALETTE: List<Int> = listOf(
    0xFFFFFF, 0xFF3B30, 0xFF9500, 0xFFCC00, 0x34C759, 0x00C7BE, 0x0A84FF, 0xBF5AF2, 0xFF2D55,
    0x000000, 0xFFD60A, 0x30D158, 0x64D2FF, 0x5E5CE6, 0xA2845E, 0x8E8E93, 0x48484A, 0xFF9F0A,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrawScreen(vm: AppViewModel, foreground: Boolean) {
    val cs = MaterialTheme.colorScheme
    var tool by remember { mutableStateOf(DrawTool.BRUSH) }
    var lastX by remember { mutableStateOf(-1) }
    var lastY by remember { mutableStateOf(-1) }
    val progress = vm.uploadProgress
    val calibrationBusy = vm.calibrating || vm.colorTestRunning

    LaunchedEffect(foreground, vm.host, vm.port, vm.lamp.connection) {
        if (foreground) vm.enterDrawing() else vm.exitDrawing()
    }
    DisposableEffect(Unit) {
        onDispose { vm.exitDrawing() }
    }

    val pixels = remember(vm.drawing.pixels) { vm.drawing.pixels.toIntArray() }
    val strokeColor = if (tool == DrawTool.ERASER) 0 else vm.drawColor

    fun paintAndSend(x: Int, y: Int, pushHistory: Boolean) {
        if (x !in 0..15 || y !in 0..15) return
        val idx = y * 16 + x
        if (!pushHistory && vm.drawing.pixels[idx] == strokeColor) return
        vm.paintCell(x, y, strokeColor, pushHistory)
        vm.sendStrokePoint(x, y, strokeColor)
    }

    fun strokeStart(x: Int, y: Int) {
        lastX = x
        lastY = y
        paintAndSend(x, y, true)
    }

    // Bresenham line between the previous and the current finger cell, so fast strokes leave no holes.
    fun strokeMove(x: Int, y: Int) {
        val x0 = lastX
        val y0 = lastY
        if (x0 < 0 || y0 < 0) { strokeStart(x, y); return }
        if (x0 == x && y0 == y) return
        var cx = x0
        var cy = y0
        val dx = abs(x - x0)
        val dy = -abs(y - y0)
        val sx = if (x0 < x) 1 else -1
        val sy = if (y0 < y) 1 else -1
        var err = dx + dy
        while (cx != x || cy != y) {
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; cx += sx }
            if (e2 <= dx) { err += dx; cy += sy }
            paintAndSend(cx, cy, false)
        }
        lastX = x
        lastY = y
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Рисование", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground, modifier = Modifier.weight(1f))
            Text(if (vm.drawingActive) "Лампа рисует" else "Рисование выключено", fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Ведите пальцем по матрице — точки уходят на лампу по одной. При сворачивании приложения рисование выключится само.",
            fontSize = 12.sp, color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        LedMatrix(
            pixels = pixels,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            onTapCell = tap@ { x, y ->
                if (calibrationBusy) return@tap
                when (tool) {
                    DrawTool.BRUSH, DrawTool.ERASER -> { strokeStart(x, y); lastX = -1; lastY = -1 }
                    DrawTool.FILL -> vm.floodFill(x, y, vm.drawColor)
                    DrawTool.PICKER -> {
                        val c = vm.drawing.pixels[y * 16 + x]
                        if (c != 0) { vm.chooseDrawColor(c); tool = DrawTool.BRUSH } else vm.showMessage("Клетка пустая — брать нечего")
                    }
                }
            },
            onDragCell = { x, y, isStart ->
                if (!calibrationBusy && (tool == DrawTool.BRUSH || tool == DrawTool.ERASER)) {
                    if (isStart) strokeStart(x, y) else strokeMove(x, y)
                }
            },
        )
        Spacer(Modifier.height(10.dp))

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in DrawTool.values()) PillButton(t.title, selected = tool == t, onClick = { tool = t })
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Отмена", onClick = { vm.undo() }, enabled = !calibrationBusy && vm.drawing.undo.isNotEmpty(), modifier = Modifier.weight(1f))
            ActionButton("Повтор", onClick = { vm.redo() }, enabled = !calibrationBusy && vm.drawing.redo.isNotEmpty(), modifier = Modifier.weight(1f))
            ActionButton("Очистить", onClick = { vm.clearCanvas() }, enabled = !calibrationBusy, modifier = Modifier.weight(1f))
        }

        SectionTitle("Цвет")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in DRAW_PALETTE) {
                val selected = vm.drawColor == c && tool != DrawTool.ERASER
                DrawingSwatch(c, selected, false) {
                    if (tool == DrawTool.ERASER) tool = DrawTool.BRUSH
                    vm.chooseDrawColor(c)
                }
            }
        }
        if (vm.recentColors.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Последние цвета", fontSize = 12.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in vm.recentColors) {
                    DrawingSwatch(c, vm.drawColor == c && tool != DrawTool.ERASER, true) {
                        if (tool == DrawTool.ERASER) tool = DrawTool.BRUSH
                        vm.chooseDrawColor(c)
                    }
                }
            }
        }

        SectionTitle("Мои рисунки")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Сохранить", onClick = { vm.saveDrawing() }, modifier = Modifier.weight(1f))
            ActionButton(
                text = if (progress != null) "Отправляем… $progress%" else "Отправить на лампу",
                onClick = vm::sendDrawingToLamp,
                enabled = progress == null && !vm.calibrating && !vm.colorTestRunning,
                primary = true,
                modifier = Modifier.weight(1.4f),
            )
        }
        val p = progress
        if (p != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        if (vm.savedDrawings.isEmpty()) {
            Text("Сохранённых рисунков пока нет. Нарисуйте что-нибудь и нажмите «Сохранить».", fontSize = 13.sp, color = cs.onSurfaceVariant)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in vm.savedDrawings) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(cs.surfaceVariant).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(d.name, fontSize = 13.sp, color = cs.onSurface, modifier = Modifier.clickable { vm.loadDrawing(d.id) })
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "×", fontSize = 16.sp, color = cs.onSurfaceVariant,
                            modifier = Modifier.clip(CircleShape).clickable { vm.deleteDrawing(d.id) }.padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }

        SectionTitle("Проверка цветов")
        Text(
            "Если на лампе цвета перепутаны, проверьте порядок: приложение нарисует зелёный квадрат, а вы ответите, зелёный ли он. Настройка запомнится для этой лампы.",
            fontSize = 13.sp, color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        ActionButton("Проверить цвета на лампе", onClick = vm::startColorTest,
            enabled = !vm.calibrating && !vm.colorTestRunning && progress == null, modifier = Modifier.fillMaxWidth())
        if (vm.calibrating) Text("Ждём подтверждения точек от лампы…", color = cs.onSurfaceVariant)
        if (vm.colorTestRunning) {
            Text("Он зелёный?", color = cs.onSurface, fontWeight = FontWeight.SemiBold)
            Text("Посмотрите на квадрат в центре лампы. Если он другого цвета, нажмите «Нет» и проверьте ещё раз.", color = cs.onSurfaceVariant)
            FlowRow {
                TextButton(onClick = { vm.answerColorTest(true) }) { Text("Да, зелёный") }
                TextButton(onClick = { vm.answerColorTest(false) }) { Text("Нет") }
                TextButton(onClick = vm::cancelColorTest) { Text("Отмена") }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private val swatchNames = listOf("Белый", "Красный", "Оранжевый", "Золотой", "Зелёный", "Бирюзовый", "Синий",
    "Фиолетовый", "Розовый", "Чёрный", "Жёлтый", "Салатовый", "Голубой", "Индиго", "Коричневый",
    "Серый", "Тёмно-серый", "Янтарный")

@Composable
private fun DrawingSwatch(rgb: Int, selected: Boolean, recent: Boolean, click: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val name = swatchNames.getOrNull(DRAW_PALETTE.indexOf(rgb)) ?: String.format(Locale.ROOT, "#%06X", rgb)
    Box(Modifier.size(48.dp).selectable(selected, role = Role.RadioButton, onClick = click)
        .semantics { contentDescription = if (recent) "Недавний цвет: $name" else "Цвет: $name" },
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (recent) 28.dp else 38.dp).clip(CircleShape)
            .background(Color(0xFF000000L or rgb.toLong()))
            .border(if (selected) 2.5.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant, CircleShape))
    }
}
