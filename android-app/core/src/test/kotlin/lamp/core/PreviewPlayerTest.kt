package lamp.core

import lamp.core.sim.PreviewPlayer
import org.junit.Assert.*
import org.junit.Test

/** Playback oracles use the same public frame interface as Compose, rather than an imitation renderer. */
class PreviewPlayerTest {
    private fun play(player: PreviewPlayer, ms: Long, speed: Int, scale: Int = 48,
                     on: Boolean = true, thumbnail: Boolean = false, text: String? = null) =
        player.frame(ms * 1_000_000L, speed, scale, 255, on, thumbnail, text)

    @Test fun tickerUsesSentCyrillicAndRestartsWhenChanged() {
        fun word(text: String): IntArray {
            val p = PreviewPlayer(86)
            var result = play(p, 0, 128, text = text)!!
            for (i in 1L..2176L) play(p, i, 128, text = text)?.let { result = it }
            return result
        }
        val a = word("А")
        val b = word("Б")
        assertTrue(a.any { it != 0 } && b.any { it != 0 })
        assertFalse("distinct confirmed words must have different glyphs", a.contentEquals(b))
        val changed = PreviewPlayer(86)
        for (i in 0L..2176L) play(changed, i, 128, text = "А")
        var result = play(changed, 2176, 128, text = "Б")!!
        for (i in 1L..2176L) play(changed, 2176+i, 128, text = "Б")?.let { result = it }
        assertArrayEquals(b, result)
    }

    @Test fun tickerScrollPeriodIsTheRawSpeedNotItsInverse() {
        // First step draws the leading column outside the matrix; by three steps a glyph is visible.
        for (speed in listOf(1, 32, 128, 252)) {
            val p = PreviewPlayer(86)
            var pixels = play(p, 0, speed, text = "Ш")!!
            for (ms in 1L until speed) play(p, ms, speed, text = "Ш")?.let { pixels = it }
            assertTrue("early movement at speed=$speed", pixels.all { it == 0 })
            for (ms in speed.toLong()..(speed * 3L)) play(p, ms, speed, text = "Ш")?.let { pixels = it }
            assertTrue("didn't scroll by three periods at speed=$speed", pixels.any { it != 0 })
        }
    }

    @Test fun fullWhiteUsesStockTwoAmpLimit() {
        val p = PreviewPlayer(0)
        play(p, 0, 1)
        val full = play(p, 50, 1)!!
        assertTrue("FastLED 5V 2A: 256 white pixels at full brightness => scale 43", full.all { it == 0x2b2b2b })
        val sparse = PreviewPlayer(0).frame(0L, 1, 0, 255, true)!!
        assertEquals(32, sparse.count { it == 0xffffff })
        assertEquals(224, sparse.count { it == 0 })
        val dim = p.frame(50_000_000, 1, 48, 8, true)!!
        assertTrue("low requested brightness should be unchanged", dim.all { it == 0x080808 })
    }

    @Test fun clockDisplaysInjectedLocalTimeAcrossMidnight() {
        var sec = 23 * 3600 + 59 * 60 + 59
        val p = PreviewPlayer(85) { sec }
        play(p, 0, 1, 100)
        for (ms in 50L..250L step 50) play(p, ms, 1, 100)
        val before = play(p, 255, 1, 100)!!
        sec = 0
        for (ms in 305L..505L step 50) play(p, ms, 1, 100)
        val after = play(p, 510, 1, 100)!!
        // Clock initial SAVE_MODE increments the bottom row to 1; next minute increments it to 2.
        fun column(frame: IntArray, x: Int, y: Int) =
            (0 until 5).fold(0) { bits, bit -> bits or (if (frame[(y+bit)*16+x] != 0) (1 shl bit) else 0) }
        assertEquals("23:xx tens-of-hour left column = glyph 2", 0b10011, column(before, 0, 9))
        assertEquals("xx:59 tens-of-minute left column = glyph 5", 0b11101, column(before, 0, 1))
        assertEquals("00:00 hour tens = 0", 0b11111, column(after, 0, 10))
        assertEquals("00:00 minute tens = 0", 0b11111, column(after, 0, 2))
    }

    @Test fun clockPrefersConfirmedLampTimeAndRejectsInvalidReports() {
        val now = System.nanoTime() / 1_000_000L
        fun display(source: String?, stamp: Long?, fallback: Int) =
            PreviewPlayer(85) { fallback }.frame(0L, 1, 100, 255, true,
                lampTime = source, lampTimeReceivedAtMs = stamp)!!
        val quarterPast = 10 * 3600 + 15 * 60
        val lateReport = display("23:59:59", now - 1500L, quarterPast)
        assertFalse("confirmed CURR must override a different device time", display(null, null, quarterPast).contentEquals(lateReport))
        assertArrayEquals(display(null, null, 0), lateReport)
        assertArrayEquals(display(null, null, quarterPast), display("24:70:99", now, quarterPast))
        assertArrayEquals(display(null, null, quarterPast), display("00:00:00", null, quarterPast))
    }

    @Test fun thumbnailsDecimatePresentationNotEffectSteps() {
        val full = PreviewPlayer(64)
        val thumb = PreviewPlayer(64)
        var seen = 0
        for (ms in 0L..1000L step 10) {
            val a = play(full, ms, 236)
            val b = play(thumb, ms, 236, thumbnail = true)
            if (b != null && ms % 20L == 0L) {
                assertArrayEquals("same elapsed time=$ms", a, b)
                seen++
            }
        }
        assertTrue("must compare more than a single sampled frame", seen >= 4)
    }

    @Test fun powerOffFreezesEvolutionAndDiscardsOffTime() {
        val p = PreviewPlayer(64)
        val control = PreviewPlayer(64)
        for (i in 0L..20L) {
            play(p, i*20, 236)
            play(control, i*20, 236)
        }
        assertTrue(play(p, 400L, 236, on = false)!!.all { it == 0 })
        assertNull(play(p, 50_000L, 236, on = false))
        play(p, 70_000L, 236)
        val next = play(p, 70_020L, 236)
        assertArrayEquals(play(control, 420L, 236), next)
    }
}
