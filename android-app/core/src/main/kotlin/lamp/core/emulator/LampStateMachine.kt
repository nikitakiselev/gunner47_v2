package lamp.core.emulator

import lamp.core.protocol.EffectSetting
import lamp.core.protocol.Protocol
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Random

/** Default settings table from Constants.h (brightness, speed, scale), index = effect id. */
object Defaults {
    val EFFECTS: List<EffectSetting> = listOf(
        EffectSetting(9, 207, 26), EffectSetting(9, 180, 99), EffectSetting(10, 252, 32), EffectSetting(11, 33, 58),
        EffectSetting(8, 4, 34), EffectSetting(8, 9, 24), EffectSetting(11, 19, 59), EffectSetting(11, 13, 60),
        EffectSetting(11, 5, 12), EffectSetting(7, 8, 21), EffectSetting(7, 8, 95), EffectSetting(7, 6, 12),
        EffectSetting(24, 255, 26), EffectSetting(18, 11, 70), EffectSetting(19, 32, 16), EffectSetting(9, 46, 3),
        EffectSetting(17, 100, 2), EffectSetting(12, 44, 17), EffectSetting(22, 53, 3), EffectSetting(9, 51, 11),
        EffectSetting(55, 127, 100), EffectSetting(39, 77, 1), EffectSetting(15, 77, 95), EffectSetting(15, 136, 4),
        EffectSetting(15, 128, 80), EffectSetting(11, 53, 87), EffectSetting(7, 61, 100), EffectSetting(9, 96, 31),
        EffectSetting(19, 60, 20), EffectSetting(9, 85, 85), EffectSetting(7, 89, 83), EffectSetting(7, 85, 3),
        EffectSetting(12, 73, 38), EffectSetting(8, 59, 18), EffectSetting(23, 203, 1), EffectSetting(11, 63, 1),
        EffectSetting(11, 124, 39), EffectSetting(23, 71, 59), EffectSetting(27, 186, 23), EffectSetting(9, 225, 59),
        EffectSetting(57, 225, 15), EffectSetting(9, 220, 20), EffectSetting(22, 225, 1), EffectSetting(9, 240, 1),
        EffectSetting(9, 240, 86), EffectSetting(9, 198, 20), EffectSetting(7, 240, 18), EffectSetting(5, 212, 54),
        EffectSetting(7, 197, 22), EffectSetting(8, 222, 63), EffectSetting(12, 185, 6), EffectSetting(11, 185, 31),
        EffectSetting(9, 179, 11), EffectSetting(8, 208, 100), EffectSetting(15, 233, 77), EffectSetting(19, 212, 44),
        EffectSetting(16, 220, 28), EffectSetting(14, 212, 69), EffectSetting(27, 186, 19), EffectSetting(24, 186, 9),
        EffectSetting(21, 203, 65), EffectSetting(26, 206, 15), EffectSetting(26, 190, 15), EffectSetting(12, 178, 1),
        EffectSetting(16, 142, 63), EffectSetting(25, 236, 4), EffectSetting(9, 157, 100), EffectSetting(9, 157, 30),
        EffectSetting(9, 189, 43), EffectSetting(9, 236, 80), EffectSetting(9, 195, 80), EffectSetting(10, 222, 92),
        EffectSetting(10, 231, 89), EffectSetting(30, 233, 2), EffectSetting(20, 236, 25), EffectSetting(15, 198, 99),
        EffectSetting(15, 225, 1), EffectSetting(9, 180, 90), EffectSetting(20, 199, 54), EffectSetting(24, 203, 5),
        EffectSetting(15, 157, 23), EffectSetting(21, 198, 93), EffectSetting(14, 223, 40), EffectSetting(11, 236, 7),
        EffectSetting(8, 196, 56), EffectSetting(4, 5, 100), EffectSetting(10, 99, 38),
    )
}

data class EmulatorAlarm(var on: Boolean = false, var minutes: Int = 0)

/**
 * Faithful-enough reimplementation of the firmware command handling (parsing.ino) used by tests and the UDP emulator.
 * State is mutated only through [handle] and [tick]; [handle] returns the reply text exactly like processInputBuffer.
 */
class LampStateMachine(seed: Long = 42L, private val effectNames: Boolean = false, private val resetOnList3: Boolean = true) {
    private val rnd = Random(seed)
    private val presets = FirmwarePresets(rnd)
    val modes: Array<EffectSetting> = Array(Protocol.EFFECT_COUNT) { Defaults.EFFECTS[it].copy() }
    var currentMode: Int = 0
    var on: Boolean = false
    var wifiMode: Int = 1
    var ntp: Boolean = false
    var buttonEnabled: Boolean = true
    var timeSynched: Boolean = false
    var phoneTimeLastSync: Long = 0
    var manualTimeShift: Long = 0
    val alarms: Array<EmulatorAlarm> = Array(7) { EmulatorAlarm() }
    var dawnMode: Int = 0
    var timerRunning: Boolean = false
    var timerOption: Int = 1
    var timerHasFired: Boolean = false
    var timeToFire: Long = 0
    var favoritesRunning: Boolean = false
    var favInterval: Int = 300
    var favDispersion: Int = 0
    var favUseSaved: Boolean = false
    val favFlags: BooleanArray = BooleanArray(Protocol.EFFECT_COUNT)
    var nextModeAt: Long = 0
    var randomInCycle: Boolean = true
    var painting: Boolean = false
    var drawingR: Int = 255
    var drawingG: Int = 255
    var drawingB: Int = 255
    var text: String = "Датути"
    /** 16x16 canvas of last drawn pixels (0 = empty), index y*16+x with y bottom-up. */
    val canvas: Array<Array<IntArray>> = Array(16) { Array(16) { IntArray(3) } }
    var lampName: String? = null
    /** Used only by direct, socket-free command tests; UDP discovery supplies the real endpoint. */
    var lampIp: String = "127.0.0.1"
    /** When true, SETS2 is split into several datagrams (some firmware builds exceed one datagram). */
    var setsChunkSize: Int = 0
    var lastSetsDatagrams: List<String> = emptyList()

    @Synchronized
    fun handle(raw: String, nowMs: Long): String? {
        val cmd = raw
        if (cmd.isEmpty()) return null
        return when {
            cmd.startsWith("GET") -> {
                if (cmd.length > 7) {
                    val t = cmd.substring(4).trim().toLongOrNull()
                    if (t != null) {
                        phoneTimeLastSync = t
                        manualTimeShift = t - nowMs / 1000
                        timeSynched = true
                    }
                }
                current(nowMs)
            }
            cmd.startsWith("EFF") -> {
                val id = cmd.substring(3).trim().toIntOrNull() ?: currentMode
                if (id in 0 until Protocol.EFFECT_COUNT) currentMode = id
                current(nowMs)
            }
            cmd.startsWith("BRI") -> {
                val v = (cmd.substring(3).trim().toIntOrNull() ?: 0).coerceIn(1, 255)
                modes[currentMode] = modes[currentMode].copy(brightness = v)
                current(nowMs)
            }
            cmd.startsWith("SPD") -> {
                val v = cmd.substring(3).trim().toIntOrNull() ?: 0
                modes[currentMode] = modes[currentMode].copy(speed = v)
                current(nowMs)
            }
            cmd.startsWith("SCA") -> {
                val v = cmd.substring(3).trim().toIntOrNull() ?: 0
                modes[currentMode] = modes[currentMode].copy(scale = v)
                current(nowMs)
            }
            cmd.startsWith("P_ON") -> {
                changePower(true)
                current(nowMs)
            }
            cmd.startsWith("P_OFF") -> {
                changePower(false)
                current(nowMs)
            }
            cmd.startsWith("ALM_SET") -> {
                val n = (cmd.getOrNull(7) ?: '0') - '0' - 1
                if (n in 0..6) {
                    when {
                        cmd.length > 9 && cmd.substring(9).trim().startsWith("ON") -> alarms[n].on = true
                        cmd.length > 9 && cmd.substring(9).trim().startsWith("OFF") -> alarms[n].on = false
                        else -> {
                            val m = cmd.substring(8).trim().toIntOrNull() ?: 0
                            alarms[n].minutes = m
                        }
                    }
                }
                alarmsReply()
            }
            cmd.startsWith("ALM_") -> alarmsReply()
            cmd.startsWith("DAWN") -> {
                val n = (cmd.substring(4).trim().toIntOrNull() ?: 1) - 1
                dawnMode = n.coerceIn(0, 8)
                alarmsReply()
            }
            cmd.startsWith("DISCOVER") -> discoveryReply(lampIp, Protocol.UDP_PORT)
            cmd.startsWith("TMR_SET") -> {
                timerRunning = (cmd.substring(8, 10).trim().toIntOrNull() ?: 0) != 0
                timerOption = cmd.substring(10, 12).trim().toIntOrNull() ?: 1
                val secs = cmd.substring(12).trim().toLongOrNull() ?: 0L
                timeToFire = nowMs + secs * 1000
                timerHasFired = false
                timerReply(nowMs)
            }
            cmd.startsWith("TMR_") -> timerReply(nowMs)
            cmd.startsWith("FAV_SET") -> {
                configureFavorites(cmd)
                favReply()
            }
            cmd.startsWith("FAV_") -> favReply()
            cmd.startsWith("BTN") -> {
                buttonEnabled = cmd.trim().endsWith("ON")
                current(nowMs)
            }
            cmd.startsWith("GBR") -> {
                val v = (cmd.substring(3).trim().toIntOrNull() ?: 1).coerceIn(1, 255)
                for (i in 0 until Protocol.EFFECT_COUNT) modes[i] = modes[i].copy(brightness = v)
                null
            }
            cmd.startsWith("RND_0") -> {
                val d = Defaults.EFFECTS[currentMode]
                modes[currentMode] = modes[currentMode].copy(speed = d.speed, scale = d.scale)
                current(nowMs)
            }
            cmd.startsWith("RND_Z") -> {
                for (i in 0 until Protocol.EFFECT_COUNT) modes[i] = Defaults.EFFECTS[i].copy()
                current(nowMs)
            }
            cmd == "RND_1" -> { randomizeCurrentSettings(); cmd }
            cmd == "RND_ON" -> { randomInCycle = true; cmd }
            cmd == "RND_OFF" -> { randomInCycle = false; cmd }
            cmd.startsWith("RND_") -> cmd
            cmd.startsWith("LIST") -> {
                val n = cmd.substring(4).trim().toIntOrNull() ?: 0
                when (n) {
                    1, 2 -> "LIST$n;" // registry listing is not needed by the new app
                    3 -> {
                        // Firmware trap: LIST3 resets all effects to factory defaults.
                        if (resetOnList3) {
                            for (i in 0 until Protocol.EFFECT_COUNT) modes[i] = Defaults.EFFECTS[i].copy()
                        }
                        "LIST3;"
                    }
                    else -> null
                }
            }
            cmd.startsWith("TXT-") -> {
                val body = cmd.substring(4)
                text = body
                cmd
            }
            cmd.startsWith("DRW") -> {
                val p = cmd.split(';')
                val x = p.getOrNull(1)?.trim()?.toIntOrNull() ?: -1
                val y = p.getOrNull(2)?.trim()?.toIntOrNull() ?: -1
                if (x in 0..15 && y in 0..15) {
                    canvas[y][x][0] = drawingR; canvas[y][x][1] = drawingG; canvas[y][x][2] = drawingB
                }
                cmd
            }
            cmd.startsWith("CLR") -> {
                for (row in canvas) for (px in row) { px[0] = 0; px[1] = 0; px[2] = 0 }
                cmd
            }
            cmd.startsWith("COL") -> {
                val p = cmd.split(';')
                val a = p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                val b = p.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
                val c = p.getOrNull(3)?.trim()?.toIntOrNull() ?: 0
                // default build: CRGB(arg1, arg3, arg2) -> COL;R;B;G
                drawingR = a.coerceIn(0, 255); drawingG = c.coerceIn(0, 255); drawingB = b.coerceIn(0, 255)
                cmd
            }
            cmd.startsWith("DRAWON") -> { painting = true; cmd }
            cmd.startsWith("DRAWOFF") -> { painting = false; cmd }
            cmd.startsWith("DRAWO") -> { painting = false; cmd }
            cmd.startsWith("RESET") -> cmd
            cmd.startsWith("SETS") -> handleSets(cmd, nowMs)
            else -> null
        }
    }

    private fun handleSets(cmd: String, nowMs: Long): String? {
        val kind = cmd.getOrNull(4)
        return when (kind) {
            '1' -> {
                val p = cmd.substring(5).split(';').map { it.trim().toIntOrNull() ?: 0 }
                if (p.size >= 4) {
                    val eff = p[0]
                    if (eff in 0 until Protocol.EFFECT_COUNT) {
                        modes[eff] = EffectSetting(p[1].coerceIn(0, 255), p[2].coerceIn(0, 255), p[3].coerceIn(0, 255))
                    }
                }
                null
            }
            '2' -> {
                val lines = (0 until Protocol.EFFECT_COUNT).map { i ->
                    val m = modes[i]
                    "$i;${m.brightness};${m.speed};${m.scale}\n"
                }
                val chunks = if (setsChunkSize > 0) {
                    lines.chunked(setsChunkSize).map { it.joinToString("") }
                } else listOf(lines.joinToString(""))
                lastSetsDatagrams = chunks
                chunks.first()
            }
            else -> null
        }
    }

    /** Additional datagrams for multi-packet replies (SETS2 when chunked). */
    fun extraDatagrams(lastReply: String?): List<String> =
        if (lastReply != null && lastReply.startsWith("0;") && lastSetsDatagrams.size > 1) lastSetsDatagrams.drop(1) else emptyList()

    private fun configureFavorites(cmd: String) {
        val t = cmd.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        // tokens: FAV_SET running interval dispersion useSaved f0..f86
        if (t.size < 5 + Protocol.EFFECT_COUNT) return
        val nums = t.drop(1).mapNotNull { it.toIntOrNull() }
        if (nums.size < 4 + Protocol.EFFECT_COUNT) return
        favoritesRunning = nums[0] != 0
        if (!favoritesRunning) nextModeAt = 0
        favInterval = nums[1]
        favDispersion = nums[2]
        favUseSaved = nums[3] != 0
        for (i in 0 until Protocol.EFFECT_COUNT) favFlags[i] = nums[4 + i] != 0
    }

    private fun favReply(): String {
        val sb = StringBuilder("FAV ")
        sb.append(if (favoritesRunning) 1 else 0).append(' ')
        sb.append(favInterval).append(' ')
        sb.append(favDispersion).append(' ')
        sb.append(if (favUseSaved) 1 else 0)
        for (i in 0 until Protocol.EFFECT_COUNT) sb.append(' ').append(if (favFlags[i]) 1 else 0)
        return sb.toString()
    }

    private fun alarmsReply(): String {
        val sb = StringBuilder("ALMS")
        for (a in alarms) sb.append(' ').append(if (a.on) 1 else 0)
        for (a in alarms) sb.append(' ').append(a.minutes)
        sb.append(' ').append(dawnMode + 1)
        return sb.toString()
    }

    private fun timerReply(nowMs: Long): String {
        val left = if (timerRunning) ((timeToFire - nowMs) / 1000).coerceAtLeast(0) else 0
        return "TMR ${if (timerRunning) 1 else 0} $timerOption $left"
    }

    private fun current(nowMs: Long): String {
        val m = modes[currentMode]
        val time = formatLocalTime(nowMs)
        return "CURR $currentMode ${m.brightness} ${m.speed} ${m.scale} ${if (on) 1 else 0} $wifiMode ${if (ntp) 1 else 0} " +
            "${if (timerRunning) 1 else 0} ${if (buttonEnabled) 1 else 0} $time"
    }

    private fun formatLocalTime(nowMs: Long): String {
        val sec = if (timeSynched) (nowMs / 1000 + manualTimeShift) else nowMs / 1000
        return TIME_FMT.format(Instant.ofEpochSecond(sec))
    }

    internal fun discoveryReply(ip: String, port: Int): String {
        val suffix = if (effectNames) lampName?.let { ":$it" }.orEmpty() else ""
        return "IP $ip:$port$suffix"
    }

    private fun randomizeCurrentSettings() {
        modes[currentMode] = presets.next(currentMode, modes[currentMode])
    }

    // effectTicker.ino::changePower, default build (no AUTOMATIC_OFF_TIME).
    private fun changePower(newPower: Boolean) {
        on = newPower
        timerRunning = false
        timerHasFired = false
        timeToFire = 0
        if (!favUseSaved) {
            favoritesRunning = false
            nextModeAt = 0
        }
    }

    /** Processes timer expiry and favorites cycling. Call periodically (e.g. every 100 ms) from the UDP server or tests. */
    @Synchronized
    fun tick(nowMs: Long) {
        // The painting loop skips both handlers, but their deadlines still elapse.
        if (painting) return
        if (!timerHasFired && timerRunning && nowMs >= timeToFire) {
            changePower(!on)
        }
        if (favoritesRunning && on && (currentMode != 0 || favFlags[0])) {
            if (nextModeAt == 0L) {
                nextModeAt = nowMs + favInterval * 1000L + rnd.nextInt(favDispersion + 1) * 1000L
            } else if (nowMs >= nextModeAt) {
                currentMode = nextFavoriteMode(currentMode)
                if (randomInCycle) randomizeCurrentSettings()
                nextModeAt = nowMs + favInterval * 1000L + rnd.nextInt(favDispersion + 1) * 1000L
            }
        } else if (!favoritesRunning) {
            nextModeAt = 0
        }
    }

    private fun nextFavoriteMode(current: Int): Int {
        if (favFlags.none { it }) return current
        var r = current
        var attempt = 0
        // The firmware rolls the loop limit again at each test (default non-shuffle build).
        while (attempt++ <= rnd.nextInt(Protocol.EFFECT_COUNT)) {
            for (step in 1..Protocol.EFFECT_COUNT) {
                val i = (r + step) % Protocol.EFFECT_COUNT
                if (favFlags[i]) { r = i; break }
            }
        }
        return r
    }

    companion object {
        private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC)
    }
}
