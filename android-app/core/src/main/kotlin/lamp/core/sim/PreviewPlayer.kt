package lamp.core.sim

import java.util.Calendar
import lamp.core.sim.effects.Sim085_Clock
import lamp.core.sim.effects.Sim086_RunningText

/** One simulated lamp. Output is 0xRRGGBB indexed by y*WIDTH+x, y up. */
class PreviewPlayer(
    effectId: Int,
    private val localSeconds: () -> Int = {
        val t = Calendar.getInstance()
        t[Calendar.HOUR_OF_DAY] * 3600 + t[Calendar.MINUTE] * 60 + t[Calendar.SECOND]
    },
) {
    private val sim = EffectSims.create(effectId)
    private var last: Long? = null
    private var presentation: Long? = null
    private var pending = 0L
    private var priorSpeed: Int? = null
    private var priorScale: Int? = null
    private var needsPaint = false
    private var powered: Boolean? = null
    private var priorText: String? = null
    private var priorThumbnail: Boolean? = null

    /** Null means keep the preceding frame. Call once on power-off, not once per off-screen vsync. */
    fun frame(
        nowNanos: Long, speed: Int, scale: Int, brightness: Int, on: Boolean,
        thumbnail: Boolean = false, tickerText: String? = null,
        lampTime: String? = null, lampTimeReceivedAtMs: Long? = null,
    ): IntArray? {
        val powerChanged = powered != on
        powered = on
        if (!on) {
            last = null
            presentation = null
            return if (powerChanged) IntArray(WIDTH * HEIGHT) else null
        }

        val settingsChanged = speed != priorSpeed || scale != priorScale
        val textChanged = sim is Sim086_RunningText && priorText != tickerText
        val dirty = powerChanged || settingsChanged || textChanged ||
            sim.brightness != brightness || priorThumbnail != thumbnail
        val elapsed = last?.let { (nowNanos - it).coerceAtLeast(0L) } ?: 0L
        last = nowNanos
        // A long lifecycle discontinuity is not hundreds of frames to compute on the UI thread.
        pending = if (settingsChanged || textChanged) 0L else pending + elapsed.coerceAtMost(500_000_000L)
        priorThumbnail = thumbnail
        sim.brightness = brightness
        if (settingsChanged) {
            priorSpeed = speed; priorScale = scale
            sim.speed = speed; sim.scale = scale; sim.loadingFlag = true
        }
        if (sim is Sim086_RunningText && textChanged) sim.setPreviewText(tickerText)
        priorText = tickerText

        val dueForThumbnail = presentation?.let { nowNanos - it >= 70_000_000L } ?: true

        // The firmware blocks inside fillString; only its inner Speed-ms timer advances the text.
        val period = when (sim.id) {
            86 -> speed.coerceAtLeast(1)
            in 0..11 -> 50
            in 12..37 -> 15
            else -> (256 - speed).coerceAtLeast(1)
        }
        val periodNs = period * 1_000_000L
        var drew = false
        if (settingsChanged || textChanged || pending >= periodNs) {
            if (sim is Sim085_Clock) {
                sim.localSecondOfDay = extrapolatedLampTime(lampTime, lampTimeReceivedAtMs) ?: localSeconds()
            }
            if (settingsChanged || textChanged) {
                sim.timeMs = sim.timeMs // Select this effect's FastLED clock.
                sim.draw()
                drew = true
            }
            while (pending >= periodNs) {
                sim.timeMs += period.toLong()
                sim.draw()
                pending -= periodNs
                drew = true
            }
        }
        // Advance in small vsync batches; throttle only publication, not simulated motion.
        needsPaint = needsPaint || dirty || drew
        if (!needsPaint || (thumbnail && !dirty && !dueForThumbnail)) return null
        needsPaint = false
        presentation = nowNanos
        return pixels()
    }

    private var lastClockText: String? = null
    private var lastClockSecond: Int? = null

    /** CURR contains local HH:MM:SS, not an epoch. Preserve it through midnight and between polls. */
    private fun extrapolatedLampTime(text: String?, receivedAtMs: Long?): Int? {
        if (text == null || receivedAtMs == null) return null
        if (text != lastClockText) {
            lastClockText = text
            val parts = text.split(':')
            val h = parts.getOrNull(0)?.toIntOrNull() ?: -1
            val m = parts.getOrNull(1)?.toIntOrNull() ?: -1
            val s = if (parts.size == 2) 0 else parts.getOrNull(2)?.toIntOrNull() ?: -1
            lastClockSecond = if (parts.size in 2..3 && h in 0..23 && m in 0..59 && s in 0..59) {
                h * 3600 + m * 60 + s
            } else null
        }
        val second = lastClockSecond ?: return null
        val ageMs = System.nanoTime() / 1_000_000L - receivedAtMs
        return if (ageMs < 0) null else ((second + ageMs / 1000L) % 86400L).toInt()
    }

    private fun pixels(): IntArray {
        // Bundled FastLED power_mgt.cpp, stock 256 WS2812 + MCU, 5V/2000mA.
        var r = 0; var g = 0; var b = 0
        for (c in sim.leds) { r += c.r; g += c.g; b += c.b }
        val fullMw = 125 + 5 * sim.leds.size + ((75 * r) shr 8) + ((75 * g) shr 8) + ((75 * b) shr 8)
        val requested = sim.brightness.coerceIn(0, 255)
        val requestedMw = (fullMw * requested) shr 8
        val level = if (requestedMw > 10_000) requested * 10_000 / requestedMw else requested
        return IntArray(WIDTH * HEIGHT) { i ->
            val c = sim.leds[sim.XY(i % WIDTH, i / WIDTH)]
            (scale8(c.r, level) shl 16) or (scale8(c.g, level) shl 8) or scale8(c.b, level)
        }
    }
}
