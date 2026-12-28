package lamp.core.control

import lamp.core.emulator.Defaults
import lamp.core.protocol.AlarmsState
import lamp.core.protocol.CommandGuard
import lamp.core.protocol.Commands
import lamp.core.protocol.EffectSetting
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.LampCurrent
import lamp.core.protocol.Protocol
import lamp.core.protocol.TimerState
import lamp.core.queue.CommandQueue
import lamp.core.queue.EffectOwner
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
    val confirmedPowerOn: Boolean? = null,
)

/**
 * Lamp state + command orchestration.
 * Key rule (§4): local state is the UI source of truth; only the field the user touches is sent;
 * an edited field is protected during its gesture, pending write and 1.5 s after release.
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

    private enum class Field { BRI, SPD, SCA }

    /** One gesture and at most one outstanding write per field. An older ACK never consumes a newer edit. */
    private class Edit {
        var held = false
        var holdUntil = 0L
        var pending = false
        var sent: Int? = null
        var failedWhileHeld: Int? = null
        fun protected(now: Long) = held || pending || sent != null || now < holdUntil
    }

    private val edits = Field.entries.associateWith { Edit() }.toMutableMap()
    private var generation = 0L
    private val owner get() = EffectOwner(state.currentEffectId, generation)
    private var pendingPowerWrites = 0

    // v2.87in1 writes TXT into an unsafe firmware buffer; there is no supported enabled profile.
    val textTickerSafe: Boolean get() = false

    /** Serialize revocation against the short physical UDP send, not merely executor submission. */
    fun dispatchIfCurrent(ticket: CommandQueue.DispatchTicket, send: () -> Unit): Boolean =
        synchronized(lock) { queue.dispatchIfCurrent(ticket, monotonicMs(), send) }

    private var confirmed = EffectSetting(9, 207, 26)
    private var lastBriSentAt = 0L
    private var pendingEffectId: Int? = null
    private var pendingDelayedGetAt: Long? = null
    private var lastPollAt = 0L
    private var lastLampId = 0
    private var lastLampSetting = Defaults.EFFECTS[0]
    private var timerDeadlineMs: Long? = null
    private var timerReadPending = false

    val lockUntilMs: Long get() = synchronized(lock) { edits.values.maxOf { it.holdUntil } }
    val isDragging: Boolean get() = synchronized(lock) { edits.values.any { it.held } }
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

    private fun invalidateEffect() {
        queue.cancelOwner(owner)
        generation++
        Field.entries.forEach { edits[it] = Edit() }
        pendingEffectId = null
        pendingDelayedGetAt = null
    }

    // ---------------------------------------------------------------- connection

    fun connect(host: String, port: Int = Protocol.UDP_PORT) {
        synchronized(lock) {
            val now = monotonicMs()
            invalidateEffect()
            pendingPowerWrites = 0
            val changed = state.host != host || state.port != port
            if (changed) {
                timerDeadlineMs = null
                state = LampState(host = host, port = port, connection = ConnectionState.CONNECTING)
            } else {
                state = state.copy(connection = ConnectionState.CONNECTING, confirmedPowerOn = null)
            }
            queue.clear()
            timerReadPending = false
            lastPollAt = now
            lastLampId = state.currentEffectId
            lastLampSetting = state.effect
            sendGet()
            notifyState()
        }
    }

    fun disconnect() {
        synchronized(lock) {
            invalidateEffect()
            pendingPowerWrites = 0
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
            if (state.host == null) return
            val curr = Protocol.parseCurrent(raw)
            // Do this BEFORE onPacket: a successful ACK pumps the next command synchronously.
            val external = curr != null && pendingEffectId == null && curr.effectId != state.currentEffectId
            val resync = external && (queue.hasOwner(owner) || edits.values.any { it.protected(now) })
            if (external) invalidateEffect()
            val awaiting = queue.inFlight
            val consumed = queue.onPacket(raw, now)
            if (!consumed && curr != null && pendingEffectId == null &&
                (external || awaiting?.expect != Expectation.Curr || awaiting.owner != null)) {
                applyCurr(curr, now)
            }
            if (resync) sendGet()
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

            if (state.connection == ConnectionState.ONLINE && pendingEffectId == null) {
                for (field in Field.entries) {
                    val edit = edits.getValue(field)
                    if (!edit.pending || edit.sent != null) continue
                    // Coalesce brightness while dragging; leave room for periodic polling.
                    if (field == Field.BRI && (now - lastBriSentAt < 100L || !queue.isIdle)) continue
                    sendField(field, edit)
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

    private fun EffectSetting.value(field: Field) = when (field) {
        Field.BRI -> brightness; Field.SPD -> speed; Field.SCA -> scale
    }

    private fun EffectSetting.withField(field: Field, value: Int) = when (field) {
        Field.BRI -> copy(brightness = value); Field.SPD -> copy(speed = value); Field.SCA -> copy(scale = value)
    }

    private fun sendField(field: Field, edit: Edit) {
        val scope = owner
        val value = state.effect.value(field)
        edit.pending = false
        edit.sent = value
        val command = when (field) {
            Field.BRI -> Commands.brightness(value); Field.SPD -> Commands.speed(value); Field.SCA -> Commands.scale(value)
        }
        queue.enqueue(LampCommand(
            text = command, expect = Expectation.Curr, label = field.name, owner = scope,
            accepts = target { when (field) {
                Field.BRI -> it.brightness; Field.SPD -> it.speed; Field.SCA -> it.scale
            } == value },
            onStart = { if (field == Field.BRI) lastBriSentAt = monotonicMs() },
            onSuccess = { text ->
                if (owner == scope) {
                    edit.sent = null
                    handleCurrText(text, fromGet = false)
                }
            },
            onFailure = {
                if (owner == scope) {
                    edit.sent = null
                    if (!edit.pending && state.effect.value(field) == value) {
                        if (edit.held) edit.failedWhileHeld = value else revertField(field, edit)
                    }
                }
            },
        ))
    }

    private fun revertField(field: Field, edit: Edit) {
        edit.holdUntil = 0L
        update { it.copy(effect = it.effect.withField(field, confirmed.value(field))) }
        emit(when (field) {
            Field.BRI -> "Лампа не подтвердила яркость"
            Field.SPD -> "Лампа не подтвердила скорость"
            Field.SCA -> "Лампа не подтвердила масштаб"
        })
    }

    private fun mergeTruth(truth: EffectSetting, now: Long): EffectSetting {
        confirmed = truth
        return Field.entries.fold(truth) { merged, field ->
            if (edits.getValue(field).protected(now)) merged.withField(field, state.effect.value(field)) else merged
        }
    }

    private fun handleCurrText(text: String, fromGet: Boolean) {
        val curr = Protocol.parseCurrent(text) ?: return
        applyCurr(curr, monotonicMs(), fromGet)
    }

    private fun handleGetFailed() {
        if (state.connection == ConnectionState.ONLINE || state.connection == ConnectionState.CONNECTING) {
            state = state.copy(connection = ConnectionState.NO_LINK, confirmedPowerOn = null)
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
            on = if (pendingPowerWrites > 0) state.on else curr.on,
            confirmedPowerOn = curr.on.takeUnless { pendingPowerWrites > 0 },
            buttonEnabled = curr.buttonEnabled,
            timerRunning = curr.timerRunning,
            timer = timer,
            lampTime = curr.time,
            lampTimeReceivedAtMs = if (curr.time != null) now else null,
            wifiMode = curr.wifiMode,
        )

        if (pendingEffectId == null || (fromSelection && curr.effectId == pendingEffectId)) {
            pendingEffectId = null
            val truth = lastLampSetting
            s = s.copy(currentEffectId = curr.effectId, effect = mergeTruth(truth, now),
                allSettings = s.allSettings + (curr.effectId to truth))
        }
        state = s
        notifyState()
    }

    // ---------------------------------------------------------------- user actions

    fun setPower(on: Boolean) {
        synchronized(lock) {
            if (state.connection != ConnectionState.ONLINE) { emit("Нет связи с лампой"); return }
            val prev = state.on
            if (prev == on) return
            pendingPowerWrites++
            update { it.copy(on = on, confirmedPowerOn = null) }
            queue.enqueue(
                LampCommand(
                    text = if (on) Commands.powerOn() else Commands.powerOff(),
                    expect = Expectation.Curr,
                    label = "POWER",
                    attemptLimit = 1, // During sunrise, the first press only cancels dawn. Do not press again.
                    accepts = { Protocol.parseCurrent(it)?.on == on },
                    onSuccess = { text -> pendingPowerWrites--; handleCurrText(text, fromGet = false) },
                    onFailure = {
                        pendingPowerWrites--
                        if (pendingPowerWrites == 0 && state.on == on) {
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
            invalidateEffect()
            val eff = state.allSettings[id] ?: Defaults.EFFECTS[id]
            if (state.connection != ConnectionState.ONLINE) {
                confirmed = eff
                pendingEffectId = null
                update { it.copy(currentEffectId = id, effect = eff) }
                return
            }
            pendingEffectId = id
            confirmed = eff
            state = state.copy(currentEffectId = id, effect = eff)
            queue.enqueue(
                LampCommand(
                    text = Commands.effect(id),
                    expect = Expectation.Curr,
                    label = "EFF", owner = owner,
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
            // Subscribers may act synchronously. Register EFF before any dependent work they request.
            notifyState()
        }
    }

    /** The lamp never confirmed the selected effect: drop the queued edits and return to the previous one. */
    private fun revertSelection() {
        invalidateEffect()
        confirmed = lastLampSetting
        update { it.copy(currentEffectId = lastLampId, effect = lastLampSetting) }
        emit("Лампа не переключила эффект")
    }

    // sliders ---------------------------------------------------------------

    private fun editField(field: Field, value: Int) = synchronized(lock) {
        val edit = edits.getValue(field)
        edit.held = true
        edit.holdUntil = monotonicMs() + 1500L
        edit.failedWhileHeld = null
        if (field == Field.BRI) edit.pending = true
        update { it.copy(effect = it.effect.withField(field, value)) }
    }

    fun updateBrightness(value: Int) = editField(Field.BRI, value.coerceIn(1, 255))
    fun updateSpeed(value: Int) = editField(Field.SPD, value.coerceIn(0, 255))
    fun updateScale(value: Int) = editField(Field.SCA, value.coerceIn(0, 255))

    private fun release(field: Field) {
        val edit = edits.getValue(field)
        if (!edit.held) return
        edit.held = false
        edit.holdUntil = monotonicMs() + 1500L
        val value = state.effect.value(field)
        if (edit.failedWhileHeld == value && !edit.pending) revertField(field, edit)
        else if (field != Field.BRI) edit.pending = true
        edit.failedWhileHeld = null
    }

    fun commitBrightness() = synchronized(lock) { release(Field.BRI) }
    fun commitSpeed() = synchronized(lock) { release(Field.SPD) }
    fun commitScale() = synchronized(lock) { release(Field.SCA) }

    /** Generic release touches only fields for which the UI actually delivered an edit. */
    fun commitSliders() = synchronized(lock) { Field.entries.forEach(::release) }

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
        var s = state.copy(allSettings = state.allSettings + map)
        val lampCur = map[curId]
        if (lampCur != null) s = s.copy(effect = mergeTruth(lampCur, now))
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
                    label = "RND_0", owner = owner,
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
                    label = "RND_1", owner = owner,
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
            if (!textTickerSafe) { emit("Отправка текста отключена для прошивки v2.87in1"); return }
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
     * Sends a validated drawing command through the same single queue.
     * [urgent] puts it ahead of pending commands (still behind the one in flight), e.g. DRAWOFF must not wait
     * behind a long drawing batch.
     */
    fun sendEchoCommand(cmd: String, label: String, onFailureMessage: String = "Лампа не ответила", onSuccess: (() -> Unit)? = null, onFailure: (() -> Unit)? = null, urgent: Boolean = false, attempts: Int? = null) {
        synchronized(lock) {
            require(CommandGuard.isDrawingCommand(cmd)) { "Разрешены только команды рисования" }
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
