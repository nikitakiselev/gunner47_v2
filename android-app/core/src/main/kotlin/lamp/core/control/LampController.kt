package lamp.core.control

import lamp.core.emulator.Defaults
import lamp.core.protocol.AlarmsState
import lamp.core.protocol.Commands
import lamp.core.protocol.EffectSetting
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.LampCurrent
import lamp.core.protocol.Protocol
import lamp.core.protocol.TimerState
import lamp.core.queue.CommandQueue
import lamp.core.queue.Expectation
import lamp.core.queue.LampCommand

enum class ConnectionState { DISCONNECTED, CONNECTING, ONLINE, NO_LINK }

data class LampState(
    val connection: ConnectionState = ConnectionState.DISCONNECTED,
    val host: String? = null,
    val port: Int = Protocol.UDP_PORT,
    val currentEffectId: Int = 0,
    val effect: EffectSetting = Defaults.EFFECTS[0],
    val on: Boolean = false,
    val buttonEnabled: Boolean = true,
    val timerRunning: Boolean = false,
    val lampTime: String? = null,
    val lampTimeReceivedAtMs: Long? = null,
    val wifiMode: Int = 1,
    val allSettings: Map<Int, EffectSetting> = emptyMap(),
    val alarms: AlarmsState? = null,
    val timer: TimerState? = null,
    val favorites: FavoritesState? = null,
)

/**
 * Lamp state + command orchestration.
 * Key rule (§4): local state is the UI source of truth; only the field the user touches is sent;
 * while a slider is held and for 1.5 s after release incoming CURR never moves any slider of that effect.
 */
class LampController(
    private val queue: CommandQueue,
    private val clock: () -> Long = System::currentTimeMillis,
    private val post: (() -> Unit) -> Unit = { it() },
    private val tzOffsetSeconds: () -> Long = { 0L },
    private val monotonicMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    var state: LampState = LampState()
        private set

    var foreground: Boolean = true

    /** Short user-facing messages (toasts/snackbars). */
    var onMessage: ((String) -> Unit)? = null

    private val lock = Any()
    private val listeners = ArrayList<(LampState) -> Unit>()

    private var dragging = false
    private var lockUntil = 0L
    private var confirmed = EffectSetting(9, 207, 26)
    private var pendingBri: Int? = null
    private var lastBriSentAt = 0L
    private var spdDirty = false
    private var scaDirty = false
    private var pendingEffectId: Int? = null
    private var pendingDelayedGetAt: Long? = null
    private var lastPollAt = 0L
    private var heldBrightnessFailure: Int? = null
    private var lastLampId = 0
    private var lastLampSetting = Defaults.EFFECTS[0]
    private var timerDeadlineMs: Long? = null
    private var timerReadPending = false

    val lockUntilMs: Long get() = synchronized(lock) { lockUntil }
    val isDragging: Boolean get() = synchronized(lock) { dragging }
    val confirmedSetting: EffectSetting get() = synchronized(lock) { confirmed }

    fun addListener(l: (LampState) -> Unit) { synchronized(lock) { listeners.add(l); post { l(state) } } }
    fun removeListener(l: (LampState) -> Unit) { synchronized(lock) { listeners.remove(l) } }

    private fun notifyState() {
        val s = state
        val ls = synchronized(lock) { listeners.toList() }
        post { ls.forEach { it(s) } }
    }

    private fun emit(msg: String) {
        val cb = onMessage ?: return
        post { cb(msg) }
    }

    private fun update(transform: (LampState) -> LampState) {
        state = transform(state)
        notifyState()
    }

    // ---------------------------------------------------------------- connection

    fun connect(host: String, port: Int = Protocol.UDP_PORT) {
        synchronized(lock) {
            val now = monotonicMs()
            val changed = state.host != host || state.port != port
            if (changed) {
                timerDeadlineMs = null
                state = LampState(host = host, port = port, connection = ConnectionState.CONNECTING)
            } else {
                state = state.copy(connection = ConnectionState.CONNECTING)
            }
            queue.clear()
            timerReadPending = false
            pendingBri = null
            spdDirty = false
            scaDirty = false
            pendingEffectId = null
            pendingDelayedGetAt = null
            dragging = false
            lockUntil = 0
            lastPollAt = now
            heldBrightnessFailure = null
            lastLampId = state.currentEffectId
            lastLampSetting = state.effect
            sendGet()
            notifyState()
        }
    }

    fun disconnect() {
        synchronized(lock) {
            queue.clear()
            timerReadPending = false
            timerDeadlineMs = null
            state = LampState()
            notifyState()
        }
    }

    /** Reject replies from old connections before they can retire any command. Discovery is separate. */
    fun onPacketFrom(raw: String, address: String, port: Int) {
        synchronized(lock) {
            if (address == state.host && port == state.port) onPacket(raw)
        }
    }

    /** For a transport which has already associated a packet with this lamp (e.g. a test harness). */
    fun onPacket(raw: String, now: Long = monotonicMs()) {
        synchronized(lock) {
            val consumed = queue.onPacket(raw, now)
            if (!consumed && state.host != null && queue.inFlight?.expect != Expectation.Curr && pendingEffectId == null) {
                // Unsolicited / late CURR (e.g. a delayed reply to a command that already timed out).
                val curr = Protocol.parseCurrent(raw)
                if (curr != null) applyCurr(curr, now)
            }
        }
    }

    /** Drives timeouts, throttled sends and background polling. Call every ~30-50 ms. */
    fun tick() {
        synchronized(lock) {
            val now = monotonicMs()
            queue.tick(now)
            tickTimer()

            val dg = pendingDelayedGetAt
            if (dg != null && now >= dg) {
                pendingDelayedGetAt = null
                sendGet()
            }

            // background poll: every 2.5 s while online, retry every 1.5 s while offline
            if (foreground && state.host != null && queue.isIdle) {
                when (state.connection) {
                    ConnectionState.ONLINE -> if (now - lastPollAt >= 2500L) { lastPollAt = now; sendGet() }
                    ConnectionState.NO_LINK, ConnectionState.CONNECTING, ConnectionState.DISCONNECTED -> {
                        if (now - lastPollAt >= 1500L) { lastPollAt = now; sendGet() }
                    }
                }
            }

            if (state.connection == ConnectionState.ONLINE) {
                // Brightness: at most once per 100 ms, only the latest value. Enqueue only when the queue is
                // idle, otherwise high-RTT links accumulate a backlog of stale BRIs that replays old brightness
                // values after release and starves background GET polling.
                // Writes are fenced while an effect selection is unconfirmed: otherwise a lost EFF would
                // send BRI/SPD/SCA to the effect the lamp is still showing. Pending edits wait for EFF.
                if (pendingEffectId == null) {
                    val pb = pendingBri
                    if (pb != null && now - lastBriSentAt >= 100L && queue.isIdle) {
                        pendingBri = null
                        lastBriSentAt = now
                        sendBri(pb)
                    }
                    if (spdDirty) {
                        spdDirty = false
                        sendSpd(state.effect.speed)
                    }
                    if (scaDirty) {
                        scaDirty = false
                        sendSca(state.effect.scale)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- commands

    private fun localEpochSeconds(now: Long): Long = now / 1000L + tzOffsetSeconds()

    private fun sendGet() {
        queue.enqueue(
            LampCommand(
                text = Commands.get(localEpochSeconds(clock())),
                expect = Expectation.Curr,
                label = "GET",
                onSuccess = { text -> handleCurrText(text, fromGet = true) },
                onFailure = { handleGetFailed() },
            )
        )
    }

    private fun target(predicate: (LampCurrent) -> Boolean): (String) -> Boolean {
        val id = state.currentEffectId
        return { raw -> Protocol.parseCurrent(raw)?.let { it.effectId == id && predicate(it) } == true }
    }

    private fun sendBri(value: Int) {
        val editedId = state.currentEffectId
        queue.enqueue(
            LampCommand(
                text = Commands.brightness(value),
                expect = Expectation.Curr,
                label = "BRI",
                accepts = target { it.brightness == value },
                onStart = { lastBriSentAt = monotonicMs() },
                onSuccess = { text -> handleCurrText(text, fromGet = false) },
                onFailure = { if (pendingEffectId == null && state.currentEffectId == editedId) handleParamFail("BRI", value) },
            )
        )
    }

    private fun sendSpd(value: Int) {
        val editedId = state.currentEffectId
        queue.enqueue(
            LampCommand(
                text = Commands.speed(value),
                expect = Expectation.Curr,
                label = "SPD",
                accepts = target { it.speed == value },
                onSuccess = { text -> handleCurrText(text, fromGet = false) },
                onFailure = { if (pendingEffectId == null && state.currentEffectId == editedId) handleParamFail("SPD", value) },
            )
        )
    }

    private fun sendSca(value: Int) {
        val editedId = state.currentEffectId
        queue.enqueue(
            LampCommand(
                text = Commands.scale(value),
                expect = Expectation.Curr,
                label = "SCA",
                accepts = target { it.scale == value },
                onSuccess = { text -> handleCurrText(text, fromGet = false) },
                onFailure = { if (pendingEffectId == null && state.currentEffectId == editedId) handleParamFail("SCA", value) },
            )
        )
    }

    private fun handleCurrText(text: String, fromGet: Boolean) {
        val curr = Protocol.parseCurrent(text) ?: return
        applyCurr(curr, monotonicMs(), fromGet)
    }

    private fun handleGetFailed() {
        if (state.connection == ConnectionState.ONLINE || state.connection == ConnectionState.CONNECTING) {
            state = state.copy(connection = ConnectionState.NO_LINK)
            notifyState()
        }
    }

    private fun applyCurr(curr: LampCurrent, now: Long, fromGet: Boolean = false, fromSelection: Boolean = false) {
        lastLampId = curr.effectId
        lastLampSetting = EffectSetting(curr.brightness, curr.speed, curr.scale)
        // CURR contains only the running bit. Never reuse an old duration for a new timer.
        val timer = if (curr.timerRunning) {
            val known = state.timer?.takeIf { it.running }
            if (known == null || (fromGet && timerDeadlineMs == null)) refreshTimer()
            known
        } else {
            timerDeadlineMs = null
            state.timer?.let { if (it.running) it.copy(running = false, secondsLeft = 0) else it }
        }
        var s = state.copy(
            connection = ConnectionState.ONLINE,
            on = curr.on,
            buttonEnabled = curr.buttonEnabled,
            timerRunning = curr.timerRunning,
            timer = timer,
            lampTime = curr.time,
            lampTimeReceivedAtMs = if (curr.time != null) now else null,
            wifiMode = curr.wifiMode,
        )

        val pending = pendingEffectId
        if (pending != null) {
            if (fromSelection && curr.effectId == pending) {
                val eff = EffectSetting(curr.brightness, curr.speed, curr.scale)
                pendingEffectId = null
                // The user may have started dragging before the EFF acknowledgement arrived:
                // keep those newer local edits, the lamp's values become the confirmed baseline.
                val newerEdits = dragging || pendingBri != null || spdDirty || scaDirty || now < lockUntil
                confirmed = eff
                if (newerEdits) {
                    s = s.copy(currentEffectId = curr.effectId, allSettings = s.allSettings + (curr.effectId to eff))
                } else {
                    pendingBri = null
                    spdDirty = false
                    scaDirty = false
                    dragging = false
                    lockUntil = 0
                    s = s.copy(currentEffectId = curr.effectId, effect = eff, allSettings = s.allSettings + (curr.effectId to eff))
                }
            }
            state = s
            notifyState()
            return
        }

        if (curr.effectId != state.currentEffectId) {
            // Effect changed externally (button or favorites cycle): switch the whole screen once.
            val eff = EffectSetting(curr.brightness, curr.speed, curr.scale)
            confirmed = eff
            pendingBri = null
            spdDirty = false
            scaDirty = false
            dragging = false
            lockUntil = 0
            s = s.copy(currentEffectId = curr.effectId, effect = eff, allSettings = s.allSettings + (curr.effectId to eff))
            state = s
            notifyState()
            return
        }

        val lampEff = EffectSetting(curr.brightness, curr.speed, curr.scale)
        val locked = dragging || now < lockUntil
        if (locked) {
            // Sliders stay put; lamp truth is remembered for reconciliation/revert.
            confirmed = lampEff
        } else {
            val cur = state.effect
            val merged = EffectSetting(
                if (lampEff.brightness != cur.brightness) lampEff.brightness else cur.brightness,
                if (lampEff.speed != cur.speed) lampEff.speed else cur.speed,
                if (lampEff.scale != cur.scale) lampEff.scale else cur.scale,
            )
            confirmed = lampEff
            s = s.copy(effect = merged, allSettings = s.allSettings + (curr.effectId to lampEff))
        }
        state = s
        notifyState()
    }

    private fun handleParamFail(kind: String, sentValue: Int) {
        val now = monotonicMs()
        when (kind) {
            "BRI" -> {
                if (dragging && pendingBri == null && state.effect.brightness == sentValue) heldBrightnessFailure = sentValue
                if (pendingBri == null && !dragging && state.effect.brightness == sentValue) {
                    state = state.copy(effect = state.effect.copy(brightness = confirmed.brightness))
                    notifyState()
                    emit("Лампа не подтвердила яркость")
                }
            }
            "SPD" -> {
                if (!spdDirty && !dragging && state.effect.speed == sentValue) {
                    state = state.copy(effect = state.effect.copy(speed = confirmed.speed))
                    notifyState()
                    emit("Лампа не подтвердила скорость")
                }
            }
            "SCA" -> {
                if (!scaDirty && !dragging && state.effect.scale == sentValue) {
                    state = state.copy(effect = state.effect.copy(scale = confirmed.scale))
                    notifyState()
                    emit("Лампа не подтвердила масштаб")
                }
            }
        }
        lockUntil = minOf(lockUntil, now)
    }

    // ---------------------------------------------------------------- user actions

    fun setPower(on: Boolean) {
        synchronized(lock) {
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            val prev = state.on
            if (prev == on) return
            update { it.copy(on = on) }
            queue.enqueue(
                LampCommand(
                    text = if (on) Commands.powerOn() else Commands.powerOff(),
                    expect = Expectation.Curr,
                    label = "POWER",
                    attemptLimit = 1, // During sunrise, the first press only cancels dawn. Do not press again.
                    accepts = { Protocol.parseCurrent(it)?.on == on },
                    onSuccess = { text -> handleCurrText(text, fromGet = false) },
                    onFailure = {
                        if (state.on == on) {
                            update { it.copy(on = prev) }
                            emit("Лампа не подтвердила питание")
                        }
                        sendGet()
                    },
                )
            )
        }
    }

    fun selectEffect(id: Int) {
        require(id in 0 until Protocol.EFFECT_COUNT) { "Неверный номер эффекта: $id" }
        synchronized(lock) {
            // Superseded edits were never sent; do not let them escape across a selection.
            queue.dropPending(setOf("EFF", "BRI", "SPD", "SCA", "RND_0", "RND_1"))
            heldBrightnessFailure = null
            val eff = state.allSettings[id] ?: Defaults.EFFECTS[id]
            if (state.connection != ConnectionState.ONLINE) {
                confirmed = eff
                pendingEffectId = null
                update { it.copy(currentEffectId = id, effect = eff) }
                return
            }
            pendingEffectId = id
            dragging = false
            lockUntil = 0
            pendingBri = null
            spdDirty = false
            scaDirty = false
            confirmed = eff
            update { it.copy(currentEffectId = id, effect = eff) }
            queue.enqueue(
                LampCommand(
                    text = Commands.effect(id),
                    expect = Expectation.Curr,
                    label = "EFF",
                    accepts = { Protocol.parseCurrent(it)?.effectId == id },
                    onSuccess = { text ->
                        val curr = checkNotNull(Protocol.parseCurrent(text))
                        applyCurr(curr, monotonicMs(), fromSelection = pendingEffectId == id)
                    },
                    onFailure = {
                        if (pendingEffectId == id) {
                            revertSelection()
                            sendGet() // The request may have arrived even when every reply was lost.
                        }
                    },
                )
            )
        }
    }

    /** The lamp never confirmed the selected effect: drop the queued edits and return to the previous one. */
    private fun revertSelection() {
        pendingEffectId = null
        pendingBri = null
        spdDirty = false
        scaDirty = false
        dragging = false
        lockUntil = 0
        confirmed = lastLampSetting
        update { it.copy(currentEffectId = lastLampId, effect = lastLampSetting) }
        emit("Лампа не переключила эффект")
    }

    // sliders ---------------------------------------------------------------

    fun updateBrightness(value: Int) {
        synchronized(lock) {
            val v = value.coerceIn(1, 255)
            val now = monotonicMs()
            dragging = true
            lockUntil = now + 1500L
            heldBrightnessFailure = null
            pendingBri = v
            update { it.copy(effect = it.effect.copy(brightness = v)) }
        }
    }

    private fun settleHeldBrightness() {
        val failed = heldBrightnessFailure ?: return
        heldBrightnessFailure = null
        if (pendingBri == null && state.effect.brightness == failed && confirmed.brightness != failed) {
            update { it.copy(effect = it.effect.copy(brightness = confirmed.brightness)) }
            emit("Лампа не подтвердила яркость")
        }
    }

    fun commitBrightness() {
        synchronized(lock) {
            dragging = false
            settleHeldBrightness()
            lockUntil = monotonicMs() + 1500L
        }
    }

    fun updateSpeed(value: Int) {
        synchronized(lock) {
            val v = value.coerceIn(0, 255)
            val now = monotonicMs()
            dragging = true
            lockUntil = now + 1500L
            update { it.copy(effect = it.effect.copy(speed = v)) }
        }
    }

    fun commitSpeed() {
        synchronized(lock) {
            dragging = false
            lockUntil = monotonicMs() + 1500L
            spdDirty = true
        }
    }

    fun updateScale(value: Int) {
        synchronized(lock) {
            val v = value.coerceIn(0, 255)
            val now = monotonicMs()
            dragging = true
            lockUntil = now + 1500L
            update { it.copy(effect = it.effect.copy(scale = v)) }
        }
    }

    fun commitScale() {
        synchronized(lock) {
            dragging = false
            lockUntil = monotonicMs() + 1500L
            scaDirty = true
        }
    }

    /** Generic commit when the UI does not distinguish which slider was released. */
    fun commitSliders() {
        synchronized(lock) {
            dragging = false
            settleHeldBrightness()
            lockUntil = monotonicMs() + 1500L
            if (state.effect.speed != confirmed.speed) spdDirty = true
            if (state.effect.scale != confirmed.scale) scaDirty = true
        }
    }

    // settings & other features -------------------------------------------

    fun refreshAllSettings() {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(
                    text = Commands.setsRead(),
                    expect = Expectation.Sets,
                    label = "SETS",
                    onSuccess = { text -> handleSets(text) },
                    onFailure = { emit("Не удалось прочитать настройки эффектов") },
                )
            )
        }
    }

    private fun handleSets(text: String) {
        val map = Protocol.parseSetsBlock(text)
        if (map.isEmpty()) return
        val now = monotonicMs()
        val curId = state.currentEffectId
        val locked = dragging || now < lockUntil
        var s = state.copy(allSettings = state.allSettings + map)
        val lampCur = map[curId]
        if (lampCur != null && !locked && pendingEffectId == null) {
            confirmed = lampCur
            val cur = s.effect
            s = s.copy(
                effect = EffectSetting(
                    if (lampCur.brightness != cur.brightness) lampCur.brightness else cur.brightness,
                    if (lampCur.speed != cur.speed) lampCur.speed else cur.speed,
                    if (lampCur.scale != cur.scale) lampCur.scale else cur.scale,
                )
            )
        }
        state = s
        notifyState()
    }

    fun resetEffectToDefaults() {
        synchronized(lock) {
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            queue.enqueue(
                LampCommand(
                    text = Commands.resetToDefaults(),
                    expect = Expectation.Curr,
                    label = "RND_0",
                    accepts = target { it.speed == Defaults.EFFECTS[it.effectId].speed && it.scale == Defaults.EFFECTS[it.effectId].scale },
                    onSuccess = { text -> handleCurrText(text, fromGet = false) },
                    onFailure = { emit("Лампа не сбросила настройки") },
                )
            )
        }
    }

    fun randomSettings() {
        synchronized(lock) {
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            queue.enqueue(
                LampCommand(
                    text = Commands.randomSettings(),
                    expect = Expectation.Echo(Commands.randomSettings()),
                    label = "RND_1",
                    attemptLimit = 1,
                    onSuccess = { pendingDelayedGetAt = monotonicMs() + 300L },
                    onFailure = { pendingDelayedGetAt = monotonicMs() + 300L; emit("Лампа не подтвердила случайные настройки") },
                )
            )
        }
    }

    fun setRandomInCycle(on: Boolean, onSaved: (() -> Unit)? = null) {
        synchronized(lock) {
            val cmd = Commands.randomInCycle(on)
            queue.enqueue(
                LampCommand(
                    text = cmd,
                    expect = Expectation.Echo(cmd),
                    label = "RND_CYCLE",
                    timeoutOverrideMs = 3000L, // Firmware signals this change with a blocking 2 s blink.
                    attemptLimit = 1,
                    onSuccess = { post { onSaved?.invoke() } },
                    onFailure = { emit("Лампа не ответила") },
                )
            )
        }
    }

    fun setButtonEnabled(on: Boolean) {
        synchronized(lock) {
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            queue.enqueue(
                LampCommand(
                    text = Commands.button(on),
                    expect = Expectation.Curr,
                    label = "BTN",
                    accepts = { Protocol.parseCurrent(it)?.buttonEnabled == on },
                    onSuccess = { text -> handleCurrText(text, fromGet = false) },
                    onFailure = { emit("Лампа не ответила") },
                )
            )
        }
    }

    fun sendText(text: String, onAccepted: (() -> Unit)? = null) {
        synchronized(lock) {
            val cmd = try { Commands.text(text) } catch (e: IllegalArgumentException) { emit(e.message ?: "Нельзя отправить этот текст"); return }
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            queue.enqueue(
                LampCommand(
                    text = cmd,
                    expect = Expectation.Echo(cmd),
                    label = "TXT",
                    onSuccess = { post { onAccepted?.invoke() } },
                    onFailure = { emit("Лампа не приняла текст") },
                )
            )
        }
    }

    // alarms ---------------------------------------------------------------

    fun refreshAlarms() {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(Commands.alarmsGet(), Expectation.Alarms, "ALM_GET",
                    onSuccess = { t -> Protocol.parseAlarms(t)?.let { a -> update { it.copy(alarms = a) } } },
                    onFailure = { emit("Не удалось прочитать будильники") })
            )
        }
    }

    fun setAlarm(day1to7: Int, minutesOfDay: Int) = sendAlarmCommand(Commands.alarmSet(day1to7, minutesOfDay)) { it.alarms[day1to7 - 1].minutes == minutesOfDay.coerceIn(0, 1439) }
    fun setAlarmOn(day1to7: Int) = sendAlarmCommand(Commands.alarmOn(day1to7)) { it.alarms[day1to7 - 1].on }
    fun setAlarmOff(day1to7: Int) = sendAlarmCommand(Commands.alarmOff(day1to7)) { !it.alarms[day1to7 - 1].on }

    private fun sendAlarmCommand(cmd: String, accepts: (AlarmsState) -> Boolean) {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(cmd, Expectation.Alarms, "ALM_SET",
                    accepts = { Protocol.parseAlarms(it)?.let(accepts) == true },
                    onSuccess = { t -> Protocol.parseAlarms(t)?.let { a -> update { it.copy(alarms = a) } } },
                    onFailure = { emit("Лампа не сохранила будильник") })
            )
        }
    }

    fun setDawn(option1to9: Int) {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(Commands.dawn(option1to9), Expectation.Alarms, "DAWN",
                    accepts = { Protocol.parseAlarms(it)?.dawnOption == option1to9 },
                    onSuccess = { t -> Protocol.parseAlarms(t)?.let { a -> update { it.copy(alarms = a) } } },
                    onFailure = { emit("Лампа не ответила") })
            )
        }
    }

    // timer ----------------------------------------------------------------

    private fun acceptTimer(text: String) {
        val timer = Protocol.parseTimer(text) ?: return
        val seconds = if (timer.running) timer.secondsLeft.coerceAtLeast(0) else 0
        timerDeadlineMs = if (seconds > 0) monotonicMs() + seconds * 1000L else null
        update { it.copy(timer = timer.copy(secondsLeft = seconds), timerRunning = timer.running) }
    }

    private fun tickTimer() {
        val deadline = timerDeadlineMs ?: return
        val timer = state.timer ?: return
        val leftMs = (deadline - monotonicMs()).coerceAtLeast(0L)
        val seconds = ((leftMs + 999L) / 1000L).toInt()
        if (seconds == 0) {
            // Expiry can be deferred during painting. Ask once; only the lamp confirms OFF.
            timerDeadlineMs = null
            refreshTimer()
        }
        if (seconds != timer.secondsLeft) update { it.copy(timer = timer.copy(secondsLeft = seconds)) }
    }

    fun refreshTimer() {
        synchronized(lock) {
            if (timerReadPending) return
            timerReadPending = true
            queue.enqueue(
                LampCommand(Commands.timerGet(), Expectation.Timer, "TMR_GET",
                    onSuccess = { t -> timerReadPending = false; acceptTimer(t) },
                    onFailure = { timerReadPending = false; emit("Не удалось прочитать таймер") })
            )
        }
    }

    fun setTimer(seconds: Int, option: Int = 3) {
        synchronized(lock) {
            var started = 0L
            queue.enqueue(
                LampCommand(Commands.timerSet(seconds, option), Expectation.Timer, "TMR_SET",
                    attemptLimit = 1, // Relative to receipt: retrying would restart the timer.
                    onStart = { started = monotonicMs() },
                    accepts = { raw ->
                        val desired = seconds.coerceAtLeast(0)
                        val earliest = (desired - (monotonicMs() - started) / 1000L - 1).coerceAtLeast(0)
                        Protocol.parseTimer(raw)?.let {
                            it.running && it.option == option.coerceIn(0, 9) && it.secondsLeft.toLong() in earliest..desired.toLong()
                        } == true
                    },
                    onSuccess = ::acceptTimer,
                    onFailure = { refreshTimer(); emit("Нет подтверждения запуска таймера") })
            )
        }
    }

    fun turnTimerOff() {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(Commands.timerOff(), Expectation.Timer, "TMR_OFF",
                    accepts = { Protocol.parseTimer(it)?.running == false },
                    onSuccess = ::acceptTimer,
                    onFailure = { emit("Лампа не выключила таймер") })
            )
        }
    }

    // favorites cycle --------------------------------------------------------

    fun refreshFavorites(onRead: ((FavoritesState) -> Unit)? = null) {
        synchronized(lock) {
            queue.enqueue(
                LampCommand(Commands.favoritesGet(), Expectation.Favorites, "FAV_GET",
                    onSuccess = { t -> Protocol.parseFavorites(t)?.let { v -> update { it.copy(favorites = v) }; post { onRead?.invoke(v) } } },
                    onFailure = { emit("Не удалось прочитать цикл избранного") })
            )
        }
    }

    fun setFavorites(fav: FavoritesState, onSaved: (() -> Unit)? = null) {
        synchronized(lock) {
            val cmd = try { Commands.favoritesSet(fav) } catch (e: IllegalArgumentException) { emit(e.message ?: "Ошибка"); return }
            queue.enqueue(
                LampCommand(cmd, Expectation.Favorites, "FAV_SET",
                    accepts = { Protocol.parseFavorites(it) == fav.copy(intervalSec = fav.intervalSec.coerceIn(0, 65535), dispersionSec = fav.dispersionSec.coerceIn(0, 65535)) },
                    onSuccess = { t -> Protocol.parseFavorites(t)?.let { v -> update { it.copy(favorites = v) }; post { onSaved?.invoke() } } },
                    onFailure = { emit("Лампа не сохранила цикл избранного") })
            )
        }
    }

    // drawing / echo commands -------------------------------------------------

    /** Drops pending (not in-flight) commands with the given labels, e.g. unfinished drawing points. */
    fun cancelPending(vararg labels: String): Int {
        synchronized(lock) { return queue.dropPending(labels.toSet()) }
    }

    /**
     * Sends an echo-expected command (drawing, text) through the same single queue.
     * [urgent] puts it ahead of pending commands (still behind the one in flight), e.g. DRAWOFF must not wait
     * behind a long drawing batch.
     */
    fun sendEchoCommand(cmd: String, label: String, onFailureMessage: String = "Лампа не ответила", onSuccess: (() -> Unit)? = null, onFailure: (() -> Unit)? = null, urgent: Boolean = false, attempts: Int? = null) {
        synchronized(lock) {
            val c = LampCommand(
                text = cmd,
                expect = Expectation.Echo(cmd),
                label = label,
                attemptLimit = attempts,
                onSuccess = { onSuccess?.invoke() },
                onFailure = {
                    onFailure?.invoke()
                    if (onFailureMessage.isNotEmpty()) emit(onFailureMessage)
                },
            )
            if (urgent) queue.enqueueFront(c) else queue.enqueue(c)
        }
    }

    /** One-shot discovery helper: returns the command to broadcast. */
    fun discoveryPacket(): String = Commands.discover()
}
