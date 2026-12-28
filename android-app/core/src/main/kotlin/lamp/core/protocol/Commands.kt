package lamp.core.protocol

class ForbiddenCommandException(message: String) : IllegalArgumentException(message)

/** Only complete, canonical app packets may reach the firmware's permissive parser. */
object CommandGuard {
    private val fixed = setOf(
        "P_ON", "P_OFF", "SETS2", "RND_0", "RND_1", "RND_ON", "RND_OFF",
        "ALM_GET", "TMR_GET", "TMR_SET 0 1 0", "FAV_GET", "BTN ON", "BTN OFF", "DISCOVER",
    )
    private val SERVICE_TEXT_PREFIXES = listOf(
        "time=", "alarm", "dawn=", "timer=", "random=", "reset=", "esp_mode=",
    )

    // Round-trip enforces ASCII decimal, without a sign, leading zeroes or ignored suffix.
    private fun String.uint(max: Long, min: Long = 0): Boolean {
        val value = toLongOrNull() ?: return false
        return value in min..max && this == value.toString()
    }

    private fun String.bit(): Boolean = this == "0" || this == "1"

    /** A caller-provided echo label is not authority to send other command families. */
    fun isDrawingCommand(packet: String): Boolean {
        if (packet == "DRAWON" || packet == "DRAWOFF" || packet == "CLR") return true
        if (packet.length > Protocol.MAX_PACKET_BYTES) return false
        if (!packet.startsWith("DRW;") && !packet.startsWith("COL;")) return false
        val args = packet.split(';')
        return when (args[0]) {
            "DRW" -> args.size == 3 && args[1].uint(15) && args[2].uint(15)
            "COL" -> args.size == 4 && args.drop(1).all { it.uint(255) }
            else -> false
        }
    }

    private fun allowed(packet: String): Boolean {
        // Every allowed packet is ASCII. Reject oversize input before splitting or parsing it.
        if (packet.length > Protocol.MAX_PACKET_BYTES) return false
        return when {
            packet in fixed || isDrawingCommand(packet) -> true
            packet.startsWith("GET ") -> packet.substring(4).uint(Long.MAX_VALUE)
            packet.startsWith("EFF") -> packet.substring(3).uint((Protocol.EFFECT_COUNT - 1).toLong())
            packet.startsWith("BRI") -> packet.substring(3).uint(255, min = 1)
            packet.startsWith("SPD") || packet.startsWith("SCA") -> packet.substring(3).uint(255)
            packet.startsWith("DAWN") -> packet.substring(4).uint(9, min = 1)
            packet.startsWith("ALM_SET") -> {
                val args = packet.substring(7).split(' ')
                args.size == 2 && args[0].uint(7, min = 1) &&
                    (args[1] == "ON" || args[1] == "OFF" || args[1].uint(1439))
            }
            packet.startsWith("TMR_SET 1 ") -> {
                val args = packet.removePrefix("TMR_SET 1 ").split(' ')
                args.size == 2 && args[0].uint(9) && args[1].uint(Int.MAX_VALUE.toLong())
            }
            packet.startsWith("FAV_SET ") -> {
                val args = packet.removePrefix("FAV_SET ").split(' ')
                args.size == 4 + Protocol.EFFECT_COUNT && args[0].bit() &&
                    args[1].uint(65535) && args[2].uint(65535) && args.drop(3).all { it.bit() }
            }
            else -> false // Includes all LIST, GBR and TXT variants, irrespective of firmware spelling.
        }
    }

    fun isForbiddenCommand(command: String): Boolean = !allowed(command)

    /** Returns a human-readable reason if [text] must not be sent as a plain running-text line, else null. */
    fun textBlockReason(text: String): String? {
        val normalized = text.trimStart().lowercase()
        val hit = SERVICE_TEXT_PREFIXES.firstOrNull { normalized.startsWith(it) }
        return if (hit != null) {
            "Текст не может начинаться с «$hit»: лампа примет его за служебную команду"
        } else null
    }

    fun checkPacket(packet: String): String? {
        return if (allowed(packet)) null else "Команда не входит в список разрешённых"
    }
}

enum class ColorOrder { RBG, RGB }

object Commands {
    const val MAX_TEXT_BYTES = 12

    fun get(localEpochSeconds: Long): String = "GET $localEpochSeconds"
    fun powerOn(): String = "P_ON"
    fun powerOff(): String = "P_OFF"
    fun effect(id: Int): String {
        require(id in 0 until Protocol.EFFECT_COUNT) { "Неверный номер эффекта: $id" }
        return "EFF$id"
    }
    fun brightness(v: Int): String = "BRI${v.coerceIn(1, 255)}"
    fun speed(v: Int): String = "SPD${v.coerceIn(0, 255)}"
    fun scale(v: Int): String = "SCA${v.coerceIn(0, 255)}"
    fun resetToDefaults(): String = "RND_0"
    fun randomSettings(): String = "RND_1"
    fun randomInCycle(on: Boolean): String = if (on) "RND_ON" else "RND_OFF"
    fun setsRead(): String = "SETS2"
    fun discover(): String = "DISCOVER"

    fun alarmSet(day1to7: Int, minutesOfDay: Int): String {
        require(day1to7 in 1..7) { "День недели должен быть 1..7" }
        return "ALM_SET$day1to7 ${minutesOfDay.coerceIn(0, 24 * 60 - 1)}"
    }
    fun alarmOn(day1to7: Int): String {
        require(day1to7 in 1..7)
        return "ALM_SET$day1to7 ON"
    }
    fun alarmOff(day1to7: Int): String {
        require(day1to7 in 1..7)
        return "ALM_SET$day1to7 OFF"
    }
    fun alarmsGet(): String = "ALM_GET"
    /** option 1..9 maps to 5..60 minutes. */
    fun dawn(option1to9: Int): String {
        require(option1to9 in 1..9) { "Номер рассвета должен быть 1..9" }
        return "DAWN$option1to9"
    }

    fun timerSet(seconds: Int, option: Int = 3): String =
        "TMR_SET 1 ${option.coerceIn(0, 9)} ${seconds.coerceAtLeast(0)}"
    fun timerOff(): String = "TMR_SET 0 1 0"
    fun timerGet(): String = "TMR_GET"

    fun favoritesSet(state: FavoritesState): String {
        require(state.flags.size == Protocol.EFFECT_COUNT) { "Нужно ровно ${Protocol.EFFECT_COUNT} флагов избранного" }
        val sb = StringBuilder("FAV_SET ")
        sb.append(if (state.running) 1 else 0).append(' ')
        sb.append(state.intervalSec.coerceIn(0, 65535)).append(' ')
        sb.append(state.dispersionSec.coerceIn(0, 65535)).append(' ')
        sb.append(if (state.saveRunning) 1 else 0)
        for (f in state.flags) sb.append(' ').append(if (f) 1 else 0)
        return sb.toString()
    }
    fun favoritesGet(): String = "FAV_GET"

    fun button(on: Boolean): String = if (on) "BTN ON" else "BTN OFF"

    /** Constructs a short payload, not permission to send it. TXT is unsafe even when short on v2.87in1. */
    fun text(text: String): String {
        CommandGuard.textBlockReason(text)?.let { throw ForbiddenCommandException(it) }
        if (text.length > MAX_TEXT_BYTES || text.toByteArray(Charsets.UTF_8).size > MAX_TEXT_BYTES) {
            throw ForbiddenCommandException("Текст длиннее $MAX_TEXT_BYTES байт в UTF-8")
        }
        return "TXT-$text"
    }

    fun drawOn(): String = "DRAWON"
    fun drawOff(): String = "DRAWOFF"

    /** Firmware default expects COL;R;B;G (GRB LED order on the wire). Legacy builds expect COL;R;G;B. */
    fun color(r: Int, g: Int, b: Int, order: ColorOrder = ColorOrder.RBG): String {
        val rr = r.coerceIn(0, 255); val gg = g.coerceIn(0, 255); val bb = b.coerceIn(0, 255)
        return when (order) {
            ColorOrder.RBG -> "COL;$rr;$bb;$gg"
            ColorOrder.RGB -> "COL;$rr;$gg;$bb"
        }
    }
    fun pixel(x: Int, y: Int): String {
        require(x in 0..15 && y in 0..15) { "Координаты должны быть 0..15" }
        return "DRW;$x;$y"
    }
    fun clearCanvas(): String = "CLR"
}
