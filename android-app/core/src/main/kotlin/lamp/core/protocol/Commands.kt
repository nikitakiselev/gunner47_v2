package lamp.core.protocol

class ForbiddenCommandException(message: String) : IllegalArgumentException(message)

/**
 * Firmware traps from parsing.ino:
 *  - LIST3 makes the lamp reset all 87 effects to factory defaults and persist them;
 *  - GBR overwrites brightness of all effects;
 *  - TXT-<text> whose text starts with a service prefix is executed as a service command.
 */
object CommandGuard {
    private val FORBIDDEN_PREFIXES = listOf("LIST3", "GBR")
    private val SERVICE_TEXT_PREFIXES = listOf(
        "time=", "alarm", "dawn=", "timer=", "random=", "reset=", "esp_mode=",
    )

    fun isForbiddenCommand(command: String): Boolean {
        val c = command.trim().uppercase()
        return FORBIDDEN_PREFIXES.any { c.startsWith(it) }
    }

    /** Returns a human-readable reason if [text] must not be sent as a plain running-text line, else null. */
    fun textBlockReason(text: String): String? {
        val normalized = text.trimStart().lowercase()
        val hit = SERVICE_TEXT_PREFIXES.firstOrNull { normalized.startsWith(it) }
        return if (hit != null) {
            "Текст не может начинаться с «$hit»: лампа примет его за служебную команду"
        } else null
    }

    fun checkPacket(packet: String): String? {
        if (isForbiddenCommand(packet)) return "Команда ${packet.take(8)} запрещена"
        val bytes = packet.toByteArray(Charsets.UTF_8).size
        if (bytes > Protocol.MAX_PACKET_BYTES) return "Слишком длинная команда: $bytes байт (максимум ${Protocol.MAX_PACKET_BYTES})"
        return null
    }
}

enum class ColorOrder { RBG, RGB }

object Commands {
    const val TEXT_MAX_BYTES = 120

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

    /** Running text line. Throws if the text would be taken as a service command. */
    fun text(text: String): String {
        CommandGuard.textBlockReason(text)?.let { throw ForbiddenCommandException(it) }
        val packet = "TXT-$text"
        val bytes = packet.toByteArray(Charsets.UTF_8).size
        if (bytes > Protocol.MAX_PACKET_BYTES) {
            throw ForbiddenCommandException("Текст не помещается в один пакет ($bytes байт)")
        }
        return packet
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
