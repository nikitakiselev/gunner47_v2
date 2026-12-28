package lamp.core.protocol

/** Parsed models of lamp responses. All parsers are tolerant: extra tail tokens, blank lines and unknown fields are ignored. */

data class LampCurrent(
    val effectId: Int,
    val brightness: Int,
    val speed: Int,
    val scale: Int,
    val on: Boolean,
    val wifiMode: Int,
    val ntp: Boolean,
    val timerRunning: Boolean,
    val buttonEnabled: Boolean,
    val time: String?,
)

data class EffectSetting(val brightness: Int, val speed: Int, val scale: Int)

data class Alarm(val on: Boolean, val minutes: Int)

data class AlarmsState(val alarms: List<Alarm>, val dawnOption: Int)

data class TimerState(val running: Boolean, val option: Int, val secondsLeft: Int)

data class FavoritesState(
    val running: Boolean,
    val intervalSec: Int,
    val dispersionSec: Int,
    val saveRunning: Boolean,
    val flags: List<Boolean>,
)

data class DiscoveredLamp(val ip: String, val port: Int, val name: String?)

object Protocol {
    const val UDP_PORT = 8888
    const val MAX_PACKET_BYTES = 254
    const val EFFECT_COUNT = 87
    val DAWN_OPTIONS: IntArray = intArrayOf(5, 10, 15, 20, 25, 30, 40, 50, 60)

    private fun tokens(text: String): List<String> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun intOrNull(s: String?): Int? = s?.trim()?.toIntOrNull()

    fun parseCurrent(raw: String): LampCurrent? {
        val t = tokens(raw)
        if (t.isEmpty() || t[0] != "CURR") return null
        // CURR id bri spd sca on wifi ntp timer button HH:MM:SS [tail...]
        // Mandatory fields are validated: a truncated or foreign line like "CURR 3" must not become a zero state.
        val id = intOrNull(t.getOrNull(1))?.takeIf { it in 0 until Protocol.EFFECT_COUNT } ?: return null
        val bri = intOrNull(t.getOrNull(2))?.takeIf { it in 0..255 } ?: return null
        val spd = intOrNull(t.getOrNull(3))?.takeIf { it in 0..255 } ?: return null
        val sca = intOrNull(t.getOrNull(4))?.takeIf { it in 0..255 } ?: return null
        val flags = ints(t, 5, 5)?.takeIf { bits -> bits.all { it in 0..1 } } ?: return null
        val (on, wifi, ntp, timer, button) = flags
        val time = t.getOrNull(10)?.takeIf { Regex("\\d{1,2}:\\d{2}(:\\d{2})?").matches(it) }
        return LampCurrent(id, bri, spd, sca, on != 0, wifi, ntp != 0, timer != 0, button != 0, time)
    }

    fun isIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        return parts.size == 4 && parts.all {
            it.length in 1..3 && it.all { c -> c in '0'..'9' } &&
                it.toInt() in 0..255 && (it == "0" || !it.startsWith("0"))
        }
    }

    fun parseDiscover(raw: String): DiscoveredLamp? {
        val s = raw.trim()
        if (!s.startsWith("IP ")) return null
        val rest = s.removePrefix("IP ").trim()
        val parts = rest.split(':')
        if (parts.size < 2) return null
        val ip = parts[0].trim()
        val port = parts[1].trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val name = if (parts.size >= 3) parts.drop(2).joinToString(":").trim().ifEmpty { null } else null
        if (!isIpv4(ip)) return null
        return DiscoveredLamp(ip, port, name)
    }

    /** One line of SETS2 output: "id;brightness;speed;scale". */
    fun parseSetsLine(line: String): Pair<Int, EffectSetting>? {
        val s = line.trim()
        if (s.isEmpty()) return null
        val p = s.split(';')
        if (p.size < 4) return null
        val id = intOrNull(p[0]) ?: return null
        if (id !in 0 until EFFECT_COUNT) return null
        val bri = intOrNull(p[1])?.takeIf { it in 0..255 } ?: return null
        val spd = intOrNull(p[2])?.takeIf { it in 0..255 } ?: return null
        val sca = intOrNull(p[3])?.takeIf { it in 0..255 } ?: return null
        return id to EffectSetting(bri, spd, sca)
    }

    /** Parses a whole SETS2 datagram (may contain several lines, possibly without trailing newline). */
    fun parseSetsBlock(raw: String): Map<Int, EffectSetting> {
        val out = LinkedHashMap<Int, EffectSetting>()
        for (line in raw.split('\n', '\r')) {
            val e = parseSetsLine(line) ?: continue
            out[e.first] = e.second
        }
        return out
    }

    /** Strict positional integers: a non-numeric token must not silently shift later fields. */
    private fun ints(t: List<String>, from: Int, count: Int): List<Int>? {
        if (t.size < from + count) return null
        val out = ArrayList<Int>(count)
        for (i in from until from + count) out.add(intOrNull(t[i]) ?: return null)
        return out
    }

    fun parseAlarms(raw: String): AlarmsState? {
        val t = tokens(raw)
        if (t.isEmpty() || t[0] != "ALMS") return null
        val nums = ints(t, 1, 15) ?: return null
        // 7 state flags, 7 times, 1 dawn option
        if (nums.take(7).any { it !in 0..1 } || nums.slice(7..13).any { it !in 0..1439 } || nums[14] !in 1..9) return null
        val alarms = (0 until 7).map { i -> Alarm(on = nums[i] != 0, minutes = nums[7 + i]) }
        val dawn = nums[14]
        return AlarmsState(alarms, dawn)
    }

    fun parseTimer(raw: String): TimerState? {
        val t = tokens(raw)
        if (t.isEmpty() || t[0] != "TMR") return null
        val nums = ints(t, 1, 3) ?: return null
        if (nums[0] !in 0..1 || nums[1] !in 0..255 || nums[2] < 0) return null
        return TimerState(running = nums[0] != 0, option = nums[1], secondsLeft = nums[2])
    }

    fun parseFavorites(raw: String): FavoritesState? {
        val t = tokens(raw)
        if (t.isEmpty() || t[0] != "FAV") return null
        if (t.size < 5 + EFFECT_COUNT) return null
        val nums = ints(t, 1, 4 + EFFECT_COUNT) ?: return null
        if (nums[0] !in 0..1 || nums[1] !in 0..65535 || nums[2] !in 0..65535 || nums.drop(3).any { it !in 0..1 }) return null
        return FavoritesState(
            running = nums[0] != 0,
            intervalSec = nums[1],
            dispersionSec = nums[2],
            saveRunning = nums[3] != 0,
            flags = (0 until EFFECT_COUNT).map { nums[4 + it] != 0 },
        )
    }
}
