package lamp.app

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lamp.core.control.ConnectionState
import lamp.core.protocol.Protocol
import java.util.Locale
import kotlin.math.roundToInt

private val moreDays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val moreTimers = listOf(
    Triple("10 мин", 600, 1), Triple("30 мин", 1800, 2), Triple("1 час", 3600, 3),
    Triple("2 часа", 7200, 4), Triple("3 часа", 10800, 5),
)

@Composable
fun MoreScreen(vm: AppViewModel) {
    val cs = MaterialTheme.colorScheme
    LaunchedEffect(vm.host, vm.port, vm.lamp.connection) {
        if (vm.lamp.connection != ConnectionState.ONLINE) return@LaunchedEffect
        vm.controller.refreshAlarms()
        vm.controller.refreshTimer()
        vm.controller.refreshFavorites()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Ещё", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            ConnectionPill(vm)
        }
        LampSettings(vm)
        TickerSettings(vm)
        AlarmSettings(vm)
        TimerSettings(vm)
        FavoriteCycleSettings(vm)

        SectionTitle("Кнопка на корпусе")
        ToggleRow(
            "Кнопка на корпусе", "Нажатие на лампе переключает эффекты или яркость",
            checked = vm.lamp.buttonEnabled, onChange = vm.controller::setButtonEnabled,
        )
        SectionTitle("Оформление")
        ToggleRow("Тёмная тема", checked = vm.darkTheme, onChange = vm::setDarkTheme)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LampSettings(vm: AppViewModel) {
    val cs = MaterialTheme.colorScheme
    var searched by rememberSaveable { mutableStateOf(vm.discovering) }
    SectionTitle("Лампа")
    Text(
        vm.host?.let { "Сейчас: $it:${vm.port}" } ?: "Лампа не подключена",
        Modifier.fillMaxWidth().background(cs.surface, RoundedCornerShape(12.dp)).padding(14.dp),
        color = cs.onSurface,
    )
    ActionButton(
        "Найти лампу", onClick = { searched = true; vm.discover() },
        modifier = Modifier.alpha(if (vm.discovering) 0.5f else 1f), enabled = !vm.discovering,
    )
    if (vm.discovering) MoreHint("Ищем лампу в сети…")
    vm.foundLamps.forEach { lamp ->
        ActionButton(
            lamp.name?.let { "${lamp.ip} · $it" } ?: lamp.ip,
            onClick = { vm.connectTo(lamp.ip, lamp.port) }, modifier = Modifier.fillMaxWidth(),
        )
    }
    if (searched && !vm.discovering && vm.foundLamps.isEmpty()) {
        MoreHint("Если лампа не нашлась, введите её адрес вручную")
    }
    OutlinedTextField(
        value = vm.manualIp, onValueChange = { vm.manualIp = it }, modifier = Modifier.fillMaxWidth(),
        label = { Text("Адрес лампы") }, placeholder = { Text("192.168.1.55 или 192.168.1.55:8888") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
    )
    ActionButton("Подключить", onClick = {
        if (vm.manualIp.isBlank()) vm.showMessage("Введите адрес лампы") else vm.connectTo(vm.manualIp)
    })
}

@Composable
private fun TickerSettings(vm: AppViewModel) {
    val bytes = remember(vm.tickerText) { vm.tickerText.toByteArray(Charsets.UTF_8).size }
    val canSend = vm.tickerText.isNotBlank()
    var confirmLong by rememberSaveable { mutableStateOf(false) }
    SectionTitle("Бегущая строка")
    OutlinedTextField(
        value = vm.tickerText, onValueChange = { vm.tickerText = it }, modifier = Modifier.fillMaxWidth(),
        label = { Text("Текст для лампы") }, minLines = 2, maxLines = 4,
    )
    MoreHint("$bytes байт")
    if (bytes > 12) {
        MoreHint("Лампа хранит только 12 байт — примерно 6 русских букв. Длинный текст может сбить её с толку.")
    }
    ActionButton(
        "Отправить строку", onClick = {
            if (bytes > 12 && !vm.textWarningShown) confirmLong = true else vm.sendTickerText()
        },
        modifier = Modifier.alpha(if (canSend) 1f else 0.5f), enabled = canSend, primary = true,
    )
    if (confirmLong) {
        AlertDialog(
            onDismissRequest = { confirmLong = false },
            title = { Text("Длинный текст") },
            text = { Text("В памяти лампы для строки отведено 12 байт. Более длинный текст может нарушить её работу. Отправить всё равно?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLong = false
                    vm.markTextWarningShown()
                    vm.sendTickerText()
                }) { Text("Отправить") }
            },
            dismissButton = { TextButton(onClick = { confirmLong = false }) { Text("Отмена") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmSettings(vm: AppViewModel) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val alarms = vm.lamp.alarms
    SectionTitle("Будильники")
    if (alarms == null) {
        MoreHint("Нажмите «Обновить», чтобы прочитать будильники с лампы")
    } else {
        moreDays.forEachIndexed { day, name ->
            val alarm = alarms.alarms[day]
            val validTime = alarm.minutes in 0 until 24 * 60
            val time = if (validTime) moreClock(alarm.minutes) else "Задать время"
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surface)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.width(40.dp), color = cs.onSurface, fontWeight = FontWeight.Medium)
                TextButton(onClick = {
                    val start = if (validTime) alarm.minutes else 0
                    TimePickerDialog(context, { _, h, m -> vm.controller.setAlarm(day + 1, h * 60 + m) },
                        start / 60, start % 60, true).show()
                }, modifier = Modifier.semantics { contentDescription = "Время будильника: $name, $time" }) {
                    Text(time)
                }
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = alarm.on,
                    onCheckedChange = { enabled ->
                        if (enabled) vm.controller.setAlarmOn(day + 1) else vm.controller.setAlarmOff(day + 1)
                    },
                    modifier = Modifier.semantics { contentDescription = "Будильник: $name" },
                    colors = SwitchDefaults.colors(checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary),
                )
            }
        }
        Text("Рассвет перед будильником", color = cs.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Protocol.DAWN_OPTIONS.forEachIndexed { index, minutes ->
                PillButton("$minutes мин", selected = alarms.dawnOption == index + 1, onClick = { vm.controller.setDawn(index + 1) })
            }
        }
    }
    ActionButton("Обновить", onClick = vm.controller::refreshAlarms)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerSettings(vm: AppViewModel) {
    val lamp = vm.lamp
    val timer = lamp.timer
    SectionTitle("Таймер выключения")
    when {
        lamp.timerRunning -> {
            if (timer == null) MoreHint("Таймер включён. Уточняем оставшееся время…")
            else Text("Осталось ${moreClock(timer.secondsLeft)}", color = MaterialTheme.colorScheme.onSurface)
            ActionButton("Отключить", onClick = vm.controller::turnTimerOff)
        }
        timer == null && lamp.connection != ConnectionState.ONLINE -> MoreHint("Нажмите «Обновить», чтобы прочитать таймер")
        else -> MoreHint("Таймер выключен")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        moreTimers.forEach { (label, seconds, option) ->
            PillButton(label, selected = false, onClick = { vm.controller.setTimer(seconds, option) })
        }
    }
    ActionButton("Обновить", onClick = vm.controller::refreshTimer)
}

@Composable
private fun FavoriteCycleSettings(vm: AppViewModel) {
    val state = vm.lamp.favorites
    var run by remember { mutableStateOf(false) }
    var iv by remember { mutableStateOf(vm.cycleIntervalSec) }
    var dv by remember { mutableStateOf(vm.cycleDispersionSec) }
    var save by remember { mutableStateOf(vm.cycleSaveRunning) }
    LaunchedEffect(vm.host, vm.port, state, vm.favoriteReadRevision) {
        if (state != null) {
            run = state.running
            iv = state.intervalSec
            dv = state.dispersionSec
            save = state.saveRunning
        } else {
            run = false; iv = vm.cycleIntervalSec; dv = vm.cycleDispersionSec; save = vm.cycleSaveRunning
        }
    }

    SectionTitle("Цикл избранного")
    ToggleRow("Цикл избранного", "Лампа сама перебирает отмеченные эффекты", checked = run, onChange = { run = it })
    DurationControl("Интервал смены", iv, 10f..3600f) { iv = it }
    DurationControl("Разброс", dv, 0f..600f) { dv = it }
    ToggleRow("Возобновлять цикл после включения", checked = save, onChange = { save = it })
    ToggleRow("Случайные настройки в цикле", "Лампа сама подбирает скорость и масштаб",
        checked = vm.randomInCycle, onChange = vm::setRandomInCycle)
    Text("Отмечено эффектов: ${vm.favorites.size}", color = MaterialTheme.colorScheme.onSurface)
    MoreHint("Отмечайте эффекты звёздочкой в каталоге — в цикл попадут только они.")
    ActionButton("Применить цикл", primary = true, onClick = {
        vm.setCycleInterval(iv)
        vm.setCycleDispersion(dv)
        vm.setCycleSave(save)
        vm.applyFavoritesCycle(run)
    })
    ActionButton("Прочитать с лампы", onClick = vm::readFavoritesFromLamp)
}

@Composable
private fun DurationControl(title: String, seconds: Int, range: ClosedFloatingPointRange<Float>, onChange: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = "$title: ${moreDuration(seconds)}"
    Column(Modifier.fillMaxWidth().background(cs.surface, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(label, color = cs.onSurface)
        Slider(value = seconds.toFloat().coerceIn(range.start, range.endInclusive), valueRange = range,
            onValueChange = { onChange(it.roundToInt()) }, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun MoreHint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
}

private fun moreClock(total: Int): String = String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60)

private fun moreDuration(seconds: Int): String = when {
    seconds < 60 -> "$seconds с"
    seconds % 60 == 0 -> "${seconds / 60} мин"
    else -> "${seconds / 60} мин ${seconds % 60} с"
}
