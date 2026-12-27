package lamp.app

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import lamp.core.catalog.Catalog
import lamp.core.catalog.EffectSpec
import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.control.LampState
import lamp.core.emulator.Defaults
import lamp.core.protocol.ColorOrder
import lamp.core.protocol.Commands
import lamp.core.protocol.DiscoveredLamp
import lamp.core.protocol.EffectSetting
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.ForbiddenCommandException
import lamp.core.protocol.Protocol
import lamp.core.queue.CommandQueue
import lamp.core.transport.UdpLampTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.TimeZone

data class DrawingDoc(
    val pixels: List<Int> = List(256) { 0 },
    val undo: List<List<Int>> = emptyList(),
    val redo: List<List<Int>> = emptyList(),
)

data class SavedDrawing(val id: Long, val name: String, val pixels: List<Int>)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("lamp_prefs", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val transport = UdpLampTransport()
    // UDP sends are dispatched from a single background thread: controller.tick() runs on the main
    // dispatcher and Android throws NetworkOnMainThreadException for socket I/O on the UI thread.
    private val sender = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "lamp-udp-tx").apply { isDaemon = true } }
    private val queue: CommandQueue
    val controller: LampController

    var lamp by mutableStateOf(LampState())
        private set

    var message by mutableStateOf<String?>(null)
        private var messageSeq = 0

    // ---- lamp selection ----
    var host by mutableStateOf<String?>(null)
        private set
    var port by mutableStateOf(Protocol.UDP_PORT)
        private set
    var foundLamps by mutableStateOf(listOf<DiscoveredLamp>())
        private set
    var discovering by mutableStateOf(false)
        private set
    private var endpoint: LampEndpoint? = null
    private var persistedEndpoint: LampEndpoint? = null
    private var favoritesDraft = FavoriteChoice()
    private var starsRevision = 0L
    var favoriteReadRevision by mutableStateOf(0L)
        private set
    private lateinit var stream: DrawingStream
    var confirmedTickerText by mutableStateOf<String?>(null)
        private set
    var uploadProgress by mutableStateOf<Int?>(null)
        private set
    var calibrating by mutableStateOf(false)
        private set
    private var calibrationOrder = ColorOrder.RBG
    var manualIp by mutableStateOf("")

    // ---- local app data ----
    var favorites by mutableStateOf(setOf<Int>())
        private set
    var recents by mutableStateOf(listOf<Int>())
        private set
    var presets by mutableStateOf(mapOf<Int, EffectSetting>())
        private set
    var lastVariants by mutableStateOf(mapOf<String, Int>())
        private set
    private val darkThemeState = mutableStateOf(true)
    val darkTheme: Boolean get() = darkThemeState.value
    var colorOrder by mutableStateOf(ColorOrder.RBG)
        private set
    var cycleIntervalSec by mutableStateOf(300)
        private set
    var cycleDispersionSec by mutableStateOf(0)
        private set
    var cycleSaveRunning by mutableStateOf(false)
        private set
    private val randomInCycleState = mutableStateOf(true)
    val randomInCycle: Boolean get() = randomInCycleState.value
    var tickerText by mutableStateOf("Привет")
    var textWarningShown by mutableStateOf(false)
        private set

    // ---- drawing ----
    var drawing by mutableStateOf(DrawingDoc())
        private set
    var drawingActive by mutableStateOf(false)
        private set
    var drawColor by mutableStateOf(0xFFFFFF)
    var recentColors by mutableStateOf(listOf(0xFF3B30, 0x34C759, 0x0A84FF, 0xFFD60A, 0x5AC8FA, 0xBF5AF2, 0xFFFFFF))
        private set
    var savedDrawings by mutableStateOf(listOf<SavedDrawing>())
        private set
    var colorTestRunning by mutableStateOf(false)
        private set

    init {
        loadPrefs()
        queue = CommandQueue { text ->
            val h = host
            if (h != null) {
                val p = port
                sender.execute {
                    runCatching { transport.send(text, h, p) }.onFailure {
                        main.post { if (host == h && port == p) showMessage("Не удалось отправить команду. Проверьте адрес и соединение с лампой") }
                    }
                }
            }
        }
        controller = LampController(
            queue = queue,
            post = { block -> if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block) },
            tzOffsetSeconds = { TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000L },
        )
        stream = DrawingStream(
            send = { cmd, label, reply ->
                controller.sendEchoCommand(cmd, label, onFailureMessage = "",
                    onSuccess = { reply(true) }, onFailure = { reply(false) },
                    attempts = if (label == "DRW" || label == "COL") 1 else null)
            },
            dropPending = { controller.cancelPending("DRAWON", "COL", "DRW", "CLR") },
            sendOff = { ack ->
                controller.sendEchoCommand(Commands.drawOff(), "DRAWOFF", onFailureMessage = "",
                    onSuccess = { ack(true) }, onFailure = { ack(false) }, urgent = true)
            },
            failed = ::showMessage,
            activeChanged = { drawingActive = it },
        )
        controller.addListener { s ->
            lamp = s
            val ep = endpoint
            if (ep != null && s.host == ep.ip && s.port == ep.port && s.connection == ConnectionState.ONLINE) {
                if (persistedEndpoint != ep) {
                    prefs.edit().putString("host", ep.ip).putInt("port", ep.port).apply()
                    persistedEndpoint = ep
                }
                val f = s.favorites
                if (f != null) updateStars(favoritesDraft.observed(f.flags))
            }
        }
        controller.onMessage = ::showMessage
        transport.startFrom { text, address, port -> main.post { handleIncoming(text, address, port) } }
        viewModelScope.launch {
            while (isActive) {
                controller.tick()
                delay(35)
            }
        }
        val savedHost = prefs.getString("host", null)
        if (!savedHost.isNullOrBlank()) {
            connectTo(savedHost, prefs.getInt("port", Protocol.UDP_PORT))
        }
    }

    private fun handleIncoming(text: String, address: String, port: Int) {
        if (text.trim().startsWith("IP ")) {
            val d = Protocol.parseDiscover(text)
            if (d != null && discovering) {
                if (foundLamps.none { it.ip == d.ip && it.port == d.port }) foundLamps = foundLamps + d
            }
            return
        }
        controller.onPacketFrom(text, address, port)
    }

    fun showMessage(m: String) {
        message = m
        val seq = ++messageSeq
        main.postDelayed({ if (messageSeq == seq) message = null }, 2800)
    }

    // ---------------------------------------------------------------- prefs

    private fun loadPrefs() {
        restoreStars(null)
        recents = prefs.getString("recents", "")!!.split(',').mapNotNull { it.toIntOrNull() }.filter { it in 0..86 }
        presets = prefs.getString("presets", "")!!.split(';').mapNotNull { part ->
            val p = part.split(':')
            if (p.size == 4) {
                val id = p[0].toIntOrNull(); val b = p[1].toIntOrNull(); val s = p[2].toIntOrNull(); val sc = p[3].toIntOrNull()
                if (id != null && b != null && s != null && sc != null) id to EffectSetting(b, s, sc) else null
            } else null
        }.toMap()
        lastVariants = prefs.getString("variants", "")!!.split(';').mapNotNull { part ->
            val p = part.split(':')
            if (p.size == 2) p[1].toIntOrNull()?.let { p[0] to it } else null
        }.toMap()
        darkThemeState.value = prefs.getBoolean("darkTheme", true)
        cycleIntervalSec = prefs.getInt("cycleInterval", 300)
        cycleDispersionSec = prefs.getInt("cycleDispersion", 0)
        cycleSaveRunning = prefs.getBoolean("cycleSave", false)
        randomInCycleState.value = prefs.getBoolean("randomInCycle", true)
        tickerText = prefs.getString("tickerText", "Привет")!!
        textWarningShown = prefs.getBoolean("textWarningShown", false)
        savedDrawings = prefs.getString("drawings", "")!!.split(';').mapNotNull { part ->
            val p = part.split('|')
            if (p.size == 3) {
                val id = p[0].toLongOrNull()
                val px = p[2].split(',').mapNotNull { it.toIntOrNull() }
                if (id != null && px.size == 256) SavedDrawing(id, p[1], px) else null
            } else null
        }
        recentColors = prefs.getString("recentColors", "")!!.split(',').mapNotNull { it.toIntOrNull(16) }
            .ifEmpty { listOf(0xFF3B30, 0x34C759, 0x0A84FF, 0xFFD60A, 0x5AC8FA, 0xBF5AF2, 0xFFFFFF) }
    }

    private fun save(key: String, value: Any) {
        when (value) {
            is Boolean -> prefs.edit().putBoolean(key, value).apply()
            is Int -> prefs.edit().putInt(key, value).apply()
            is String -> prefs.edit().putString(key, value).apply()
        }
    }

    // ---------------------------------------------------------------- connection

    fun discover() {
        if (discovering) return
        foundLamps = emptyList()
        discovering = true
        sender.execute { runCatching { transport.broadcast(Commands.discover(), Protocol.UDP_PORT) } }
        viewModelScope.launch {
            delay(3000)
            discovering = false
            if (foundLamps.isEmpty()) showMessage("Лампа не найдена. Проверьте, что телефон в той же сети, или введите адрес вручную.")
        }
    }

    fun connectTo(ip: String, p: Int = Protocol.UDP_PORT) {
        val ep = LampEndpoint.parse(ip, p)
        if (ep == null) { showMessage("Введите IPv4-адрес лампы и порт от 1 до 65535, если он указан"); return }
        stream.beforeSwitch {
            stream.forgetEndpoint()
            endpoint = ep
            host = ep.ip
            port = ep.port
            restoreStars(ep)
            val legacy = if (ep.port == Protocol.UDP_PORT) prefs.getString("order_${ep.ip}", "RBG") else "RBG"
            colorOrder = if (prefs.getString("order_${ep.key}", legacy) == "RGB") ColorOrder.RGB else ColorOrder.RBG
            confirmedTickerText = prefs.getString("ticker_${ep.key}", null)
            randomInCycleState.value = prefs.getBoolean("random_${ep.key}", true)
            controller.connect(ep.ip, ep.port)
            controller.sendEchoCommand(Commands.drawOff(), "DRAWOFF_INIT", onFailureMessage = "Лампа не подтвердила выход из рисования")
        }
    }

    fun disconnectLamp() {
        stream.beforeSwitch {
            stream.forgetEndpoint()
            controller.disconnect()
            endpoint = null; host = null; confirmedTickerText = null
            restoreStars(null)
        }
    }

    fun onAppBackgrounded() {
        controller.foreground = false
        exitDrawing()
    }

    fun onAppForegrounded() {
        controller.foreground = true
        stream.retryOff()
    }

    // ---------------------------------------------------------------- catalog & effects

    private fun restoreStars(ep: LampEndpoint?) {
        val key = ep?.key ?: "local"
        fun read(part: String): Set<Int> = prefs.getString("stars_${key}_$part", "")!!.split(',')
            .mapNotNull { it.toIntOrNull() }.filter { it in 0 until Protocol.EFFECT_COUNT }.toSet()
        // Only the previous default endpoint is a valid owner for legacy unsuffixed local stars.
        val legacyOwner = ep == null || (prefs.getString("host", null) == ep.ip && prefs.getInt("port", Protocol.UDP_PORT) == ep.port)
        val legacy = if (legacyOwner && !prefs.contains("stars_${key}_base"))
            prefs.getString("favorites", "")!!.split(',').mapNotNull { it.toIntOrNull() }.filter { it in 0 until Protocol.EFFECT_COUNT }.toSet()
        else emptySet()
        favoritesDraft = FavoriteChoice(read("base") + legacy, read("add"), read("remove"))
        favorites = favoritesDraft.selected
        starsRevision++
    }

    private fun updateStars(next: FavoriteChoice) {
        if (next == favoritesDraft) return
        favoritesDraft = next
        favorites = next.selected
        val key = endpoint?.key ?: "local"
        prefs.edit().putString("stars_${key}_base", next.remote.joinToString(","))
            .putString("stars_${key}_add", next.added.joinToString(","))
            .putString("stars_${key}_remove", next.removed.joinToString(",")).apply()
    }

    fun toggleFavorite(id: Int) {
        starsRevision++
        updateStars(favoritesDraft.toggle(id))
    }

    fun markRecent(id: Int) {
        recents = (listOf(id) + recents.filter { it != id }).take(8)
        save("recents", recents.joinToString(","))
    }

    fun selectEffect(id: Int) {
        val spec = Catalog.byId[id] ?: return
        markRecent(id)
        lastVariants = lastVariants + (spec.cardId to id)
        save("variants", lastVariants.entries.joinToString(";") { "${it.key}:${it.value}" })
        controller.selectEffect(id)
    }

    fun variantForCard(cardId: String, effectIds: List<Int>): Int {
        val saved = lastVariants[cardId]
        return if (saved != null && saved in effectIds) saved else effectIds.first()
    }

    fun savePreset(id: Int) {
        val eff = if (id == controller.state.currentEffectId) controller.state.effect else (controller.state.allSettings[id] ?: Defaults.EFFECTS[id])
        presets = presets + (id to eff)
        save("presets", presets.entries.joinToString(";") { "${it.key}:${it.value.brightness}:${it.value.speed}:${it.value.scale}" })
        showMessage("Пресет сохранён")
    }

    fun applyPreset(id: Int) {
        val p = presets[id] ?: return
        if (id != controller.state.currentEffectId) controller.selectEffect(id)
        controller.updateBrightness(p.brightness)
        controller.commitBrightness()
        controller.updateSpeed(p.speed)
        controller.commitSpeed()
        controller.updateScale(p.scale)
        controller.commitScale()
        showMessage("Пресет применён")
    }

    fun resetEffect(id: Int) {
        val d = Defaults.EFFECTS[id]
        if (id != controller.state.currentEffectId) controller.selectEffect(id)
        controller.updateBrightness(d.brightness)
        controller.commitBrightness()
        controller.updateSpeed(d.speed)
        controller.commitSpeed()
        controller.updateScale(d.scale)
        controller.commitScale()
        showMessage("Сброшено к заводским настройкам")
    }

    // ---------------------------------------------------------------- simple settings

    fun setDarkTheme(v: Boolean) { darkThemeState.value = v; save("darkTheme", v) }

    fun setCycleInterval(v: Int) { cycleIntervalSec = v; save("cycleInterval", v) }
    fun setCycleDispersion(v: Int) { cycleDispersionSec = v; save("cycleDispersion", v) }
    fun setCycleSave(v: Boolean) { cycleSaveRunning = v; save("cycleSave", v) }

    fun readFavoritesFromLamp() {
        if (!isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        val rev = starsRevision
        controller.refreshFavorites { f ->
            if (starsRevision == rev) {
                starsRevision++
                updateStars(favoritesDraft.observed(f.flags, replace = true))
                // Reading the same remote value again must still restore any locally edited sliders.
                favoriteReadRevision++
            }
        }
    }

    fun applyFavoritesCycle(running: Boolean) {
        val ep = endpoint
        if (ep == null || !isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        val interval = cycleIntervalSec; val dispersion = cycleDispersionSec; val saveRunning = cycleSaveRunning
        val rev = starsRevision
        // Even interval-only writes carry all 87 flags. Read them afresh rather than using an old local snapshot.
        controller.refreshFavorites { remote ->
            if (ep == endpoint && rev == starsRevision) {
                val draft = favoritesDraft.observed(remote.flags)
                val ids = draft.selected
                val flags = List(Protocol.EFFECT_COUNT) { it in ids }
                controller.setFavorites(FavoritesState(running, interval, dispersion, saveRunning, flags)) {
                    if (ep == endpoint) {
                        updateStars(favoritesDraft.observed(flags, replace = rev == starsRevision))
                        showMessage("Цикл сохранён")
                    }
                }
            } else if (ep == endpoint) showMessage("Состав избранного изменился. Нажмите «Применить цикл» ещё раз")
        }
    }

    fun setRandomInCycle(v: Boolean) {
        val ep = endpoint
        if (ep == null || !isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        controller.setRandomInCycle(v) {
            if (ep == endpoint) {
                randomInCycleState.value = v
                save("random_${ep.key}", v)
            }
        }
    }

    fun markTextWarningShown() { textWarningShown = true; save("textWarningShown", true) }

    fun sendTickerText() {
        try {
            Commands.text(tickerText)
        } catch (e: ForbiddenCommandException) {
            showMessage(e.message ?: "Такой текст отправить нельзя")
            return
        }
        val ep = endpoint
        if (ep == null || !isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        val text = tickerText
        save("tickerText", text)
        controller.sendText(text) {
            if (ep == endpoint) {
                confirmedTickerText = text
                save("ticker_${ep.key}", text)
                controller.selectEffect(86)
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    private fun pushUndo() {
        val d = drawing
        drawing = d.copy(undo = (d.undo + listOf(d.pixels)).take(30), redo = emptyList())
    }

    fun enterDrawing() {
        if (endpoint != null && isOnline()) stream.enter()
    }

    fun exitDrawing() {
        calibrating = false
        colorTestRunning = false
        stream.leave()
        uploadProgress = null
    }

    fun onWindowFocusLost() = exitDrawing()

    fun chooseDrawColor(rgb: Int) {
        drawColor = rgb
        recentColors = (listOf(rgb) + recentColors.filter { it != rgb }).take(8)
        save("recentColors", recentColors.joinToString(",") { it.toHex() })
    }

    fun paintCell(x: Int, y: Int, rgb: Int, pushHistory: Boolean = true) {
        if (x !in 0..15 || y !in 0..15) return
        if (pushHistory) pushUndo()
        val idx = y * 16 + x
        val px = drawing.pixels.toMutableList()
        px[idx] = rgb
        drawing = drawing.copy(pixels = px)
    }

    fun sendStrokePoint(x: Int, y: Int, rgb: Int) {
        if (!calibrating && !colorTestRunning) stream.stroke(x, y, rgb, colorOrder)
    }

    fun clearCanvas() {
        pushUndo()
        drawing = drawing.copy(pixels = List(256) { 0 })
        if (!calibrating && !colorTestRunning) stream.clear()
    }

    fun undo() {
        val d = drawing
        if (d.undo.isEmpty()) return
        val prev = d.undo.last()
        drawing = d.copy(undo = d.undo.dropLast(1), redo = d.redo + listOf(d.pixels), pixels = prev)
    }

    fun redo() {
        val d = drawing
        if (d.redo.isEmpty()) return
        val next = d.redo.last()
        drawing = d.copy(redo = d.redo.dropLast(1), undo = d.undo + listOf(d.pixels), pixels = next)
    }

    fun floodFill(x: Int, y: Int, rgb: Int) {
        if (x !in 0..15 || y !in 0..15) return
        val px = drawing.pixels.toMutableList()
        val target = px[y * 16 + x]
        if (target == rgb) return
        pushUndo()
        val stack = ArrayDeque<Int>()
        stack.add(y * 16 + x)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (px[i] != target) continue
            px[i] = rgb
            val cx = i % 16; val cy = i / 16
            if (cx > 0) stack.add(i - 1)
            if (cx < 15) stack.add(i + 1)
            if (cy > 0) stack.add(i - 16)
            if (cy < 15) stack.add(i + 16)
        }
        drawing = drawing.copy(pixels = px)
    }

    fun saveDrawing() {
        val doc = SavedDrawing(System.currentTimeMillis(), "Рисунок ${savedDrawings.size + 1}", drawing.pixels)
        savedDrawings = savedDrawings + doc
        persistDrawings()
        showMessage("Рисунок сохранён")
    }

    fun loadDrawing(id: Long) {
        val d = savedDrawings.firstOrNull { it.id == id } ?: return
        pushUndo()
        drawing = drawing.copy(pixels = d.pixels)
        showMessage("Рисунок загружен")
    }

    fun deleteDrawing(id: Long) {
        savedDrawings = savedDrawings.filter { it.id != id }
        persistDrawings()
    }

    private fun persistDrawings() {
        save("drawings", savedDrawings.joinToString(";") { "${it.id}|${it.name}|${it.pixels.joinToString(",")}" })
    }

    fun sendDrawingToLamp() {
        if (!isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        if (uploadProgress != null || calibrating || colorTestRunning) return
        enterDrawing()
        val points = drawing.pixels.mapIndexedNotNull { i, rgb ->
            if (rgb == 0) null else DrawingStream.Pixel(i % 16, i / 16, rgb)
        }
        uploadProgress = 0
        val accepted = stream.frame(points, colorOrder, true, { uploadProgress = it }) { ok ->
            uploadProgress = null
            showMessage(if (ok) "Рисунок отправлен" else "Отправка прервана. Рисунок можно отправить ещё раз")
        }
        if (!accepted) uploadProgress = null
    }

    fun startColorTest() {
        if (!isOnline()) { showMessage("Сначала подключитесь к лампе"); return }
        if (calibrating || colorTestRunning || uploadProgress != null) return
        calibrationOrder = colorOrder
        enterDrawing()
        sendColorTestPixels()
    }

    private fun sendColorTestPixels() {
        calibrating = true
        val square = (6..8).flatMap { y -> (6..8).map { x -> DrawingStream.Pixel(x, y, 0x00FF00) } }
        if (!stream.frame(square, calibrationOrder, false, {}, { ok ->
            calibrating = false
            colorTestRunning = ok
            if (!ok) showMessage("Квадрат не подтверждён. Проверку цветов можно повторить")
        })) calibrating = false
    }

    fun answerColorTest(isGreen: Boolean) {
        if (!colorTestRunning) return
        colorTestRunning = false
        if (isGreen) {
            colorOrder = calibrationOrder
            endpoint?.let { save("order_${it.key}", colorOrder.name) }
            showMessage("Порядок цветов сохранён")
            restoreCalibrationSquare()
        } else {
            calibrationOrder = if (calibrationOrder == ColorOrder.RBG) ColorOrder.RGB else ColorOrder.RBG
            sendColorTestPixels()
        }
    }

    private fun restoreCalibrationSquare() {
        calibrating = true
        if (!stream.restoreCenter(drawing.pixels, colorOrder) { ok ->
            calibrating = false
            if (!ok) showMessage("Не удалось восстановить центр. Исходный рисунок сохранён в приложении")
        }) calibrating = false
    }

    fun cancelColorTest() {
        if (colorTestRunning) { colorTestRunning = false; restoreCalibrationSquare() }
    }

    fun isOnline(): Boolean = controller.state.connection == ConnectionState.ONLINE

    override fun onCleared() {
        super.onCleared()
        runCatching { transport.close() }
        sender.shutdownNow()
    }

    companion object {
        fun Int.toHex(): String = "%06X".format(this and 0xFFFFFF)
    }
}
