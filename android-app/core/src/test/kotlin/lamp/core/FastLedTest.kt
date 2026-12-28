package lamp.core

import lamp.core.sim.CHSV
import lamp.core.sim.CRGB
import lamp.core.sim.CRGBPalette16
import lamp.core.sim.ColorFromPalette
import lamp.core.sim.HeatColor
import lamp.core.sim.LINEARBLEND
import lamp.core.sim.NOBLEND
import lamp.core.sim.add8
import lamp.core.sim.avg8
import lamp.core.sim.beat16
import lamp.core.sim.beat8
import lamp.core.sim.beat88
import lamp.core.sim.beatsin16
import lamp.core.sim.beatsin8
import lamp.core.sim.beatsin88
import lamp.core.sim.blend8
import lamp.core.sim.blur1d
import lamp.core.sim.blur2d
import lamp.core.sim.constrain
import lamp.core.sim.cos16
import lamp.core.sim.cos8
import lamp.core.sim.cubicwave8
import lamp.core.sim.quadwave8
import lamp.core.sim.squarewave8
import lamp.core.sim.dim8_raw
import lamp.core.sim.dim8_video
import lamp.core.sim.ease8InOutApprox
import lamp.core.sim.ease8InOutCubic
import lamp.core.sim.ease8InOutQuad
import lamp.core.sim.fill_gradient_RGB
import lamp.core.sim.hsv2rgb_rainbow
import lamp.core.sim.hsv2rgb_spectrum
import lamp.core.sim.inoise16
import lamp.core.sim.inoise8
import lamp.core.sim.lerp8by8
import lamp.core.sim.map
import lamp.core.sim.map8
import lamp.core.sim.nblend
import lamp.core.sim.qadd8
import lamp.core.sim.qmul8
import lamp.core.sim.qsub8
import lamp.core.sim.scale16
import lamp.core.sim.scale16by8
import lamp.core.sim.scale8
import lamp.core.sim.scale8_video
import lamp.core.sim.simMillis
import lamp.core.sim.sin16
import lamp.core.sim.sin8
import lamp.core.sim.sqrt16
import lamp.core.sim.sub8
import lamp.core.sim.triwave8
import lamp.core.sim.palette_arr
import lamp.core.sim.firePalettes
import lamp.core.sim.CloudColors_p
import lamp.core.sim.LavaColors_p
import lamp.core.sim.OceanColors_p
import lamp.core.sim.ForestColors_p
import lamp.core.sim.RainbowColors_p
import lamp.core.sim.RainbowStripeColors_p
import lamp.core.sim.PartyColors_p
import lamp.core.sim.HeatColors_p
import lamp.core.sim.WaterfallColors_p
import lamp.core.sim.WaterfallColors4in1_p
import lamp.core.sim.WoodFireColors_p
import lamp.core.sim.NormalFire_p
import lamp.core.sim.NormalFire2_p
import lamp.core.sim.LithiumFireColors_p
import lamp.core.sim.SodiumFireColors_p
import lamp.core.sim.CopperFireColors_p
import lamp.core.sim.AlcoholFireColors_p
import lamp.core.sim.RubidiumFireColors_p
import lamp.core.sim.PotassiumFireColors_p
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Golden-value tests for the FastLED primitives ported in FastLed.kt / Palettes.kt.
 *
 * Golden values were produced by a small C++ program compiled against the actual bundled
 * FastLED sources in firmware/libraries/FastLED (lib8tion.cpp, colorutils.cpp, hsv2rgb.cpp,
 * noise.cpp) with the library's own fastled_config.h (FASTLED_SCALE8_FIXED=1,
 * FASTLED_BLEND_FIXED=1, FASTLED_NOISE_FIXED=1, FASTLED_NOISE_ALLOW_AVERAGE_TO_OVERFLOW=0),
 * the firmware's XY() zigzag mapping and a controllable millis(). The generated constants
 * are at the bottom of this file (G_*).
 */
class FastLedTest {
    @After
    fun resetClock() {
        simMillis = 0L
    }

    private fun checkTriples(name: String, data: IntArray, f: (Int, Int) -> Int) {
        assertEquals("$name length", 0, data.size % 3)
        for (i in 0 until data.size step 3) {
            assertEquals("$name(${data[i]}, ${data[i + 1]})", data[i + 2], f(data[i], data[i + 1]))
        }
    }

    private fun checkPairs(name: String, data: IntArray, f: (Int) -> Int) {
        assertEquals("$name length", 0, data.size % 2)
        for (i in 0 until data.size step 2) {
            assertEquals("$name(${data[i]})", data[i + 1], f(data[i]))
        }
    }

    private fun checkQuads(name: String, data: IntArray, f: (Int, Int, Int) -> Int) {
        assertEquals("$name length", 0, data.size % 4)
        for (i in 0 until data.size step 4) {
            assertEquals("$name(${data[i]}, ${data[i + 1]}, ${data[i + 2]})", data[i + 3], f(data[i], data[i + 1], data[i + 2]))
        }
    }

    @Test
    fun scale8AndScale8Video() {
        checkTriples("scale8", G_SCALE8) { i, s -> scale8(i, s) }
        checkTriples("scale8_video", G_SCALE8_VIDEO) { i, s -> scale8_video(i, s) }
        // spot checks of the FASTLED_SCALE8_FIXED semantics: scale8(255,255)==255, video never maps nonzero->0
        assertEquals(255, scale8(255, 255))
        assertEquals(1, scale8_video(1, 1))
        assertEquals(0, scale8_video(0, 255))
    }

    @Test
    fun scale16AndScale16by8() {
        checkTriples("scale16by8", G_SCALE16BY8) { i, s -> scale16by8(i, s) }
        checkTriples("scale16", G_SCALE16) { i, s -> scale16(i, s) }
        assertEquals(65535, scale16by8(65535, 255))
        assertEquals(65535, scale16(65535, 65535))
    }

    @Test
    fun saturatingArithmetic() {
        checkTriples("qadd8", G_QADD8) { a, b -> qadd8(a, b) }
        checkTriples("qsub8", G_QSUB8) { a, b -> qsub8(a, b) }
        checkTriples("add8", G_ADD8) { a, b -> add8(a, b) }
        checkTriples("sub8", G_SUB8) { a, b -> sub8(a, b) }
        checkTriples("avg8", G_AVG8) { a, b -> avg8(a, b) }
    }

    @Test
    fun qmul8Blend8Dim8() {
        checkTriples("qmul8", G_QMUL8) { a, b -> qmul8(a, b) }
        checkQuads("blend8", G_BLEND8) { a, b, amt -> blend8(a, b, amt) }
        checkPairs("dim8_raw", G_DIM8_RAW) { dim8_raw(it) }
        checkPairs("dim8_video", G_DIM8_VIDEO) { dim8_video(it) }
        // blend8(a,b,0)==a, blend8(a,b,255)==b (FASTLED_BLEND_FIXED=1)
        assertEquals(100, blend8(100, 200, 0))
        assertEquals(200, blend8(100, 200, 255))
    }

    @Test
    fun lerp8by8() {
        checkQuads("lerp8by8", G_LERP8BY8) { a, b, frac -> lerp8by8(a, b, frac) }
    }

    @Test
    fun waves8() {
        checkPairs("sin8", G_SIN8) { sin8(it) }
        checkPairs("cos8", G_COS8) { cos8(it) }
        checkPairs("triwave8", G_TRIWAVE8) { triwave8(it) }
        checkPairs("quadwave8", G_QUADWAVE8) { quadwave8(it) }
        checkPairs("cubicwave8", G_CUBICWAVE8) { cubicwave8(it) }
        // G_SQUAREWAVE8: two (x, pulsewidth, expected) triples per input
        for (i in 0 until G_SQUAREWAVE8.size step 6) {
            assertEquals("squarewave8(${G_SQUAREWAVE8[i]},128)", G_SQUAREWAVE8[i + 2], squarewave8(G_SQUAREWAVE8[i], 128))
            assertEquals("squarewave8(${G_SQUAREWAVE8[i]},200)", G_SQUAREWAVE8[i + 5], squarewave8(G_SQUAREWAVE8[i], 200))
        }
    }

    @Test
    fun waves16() {
        checkPairs("sin16", G_SIN16) { sin16(it) }
        checkPairs("cos16", G_COS16) { cos16(it) }
        // sign cases: full-scale uint16 angles in the second half must be negative
        assertTrue(sin16(49152) < 0)
        assertTrue(sin16(45000) < 0)
        assertTrue(sin16(16384) > 0)
        assertEquals(0, sin16(0))
        assertEquals(0, sin16(32768))
    }

    @Test
    fun easing() {
        checkPairs("ease8InOutQuad", G_EASE_QUAD) { ease8InOutQuad(it) }
        checkPairs("ease8InOutCubic", G_EASE_CUBIC) { ease8InOutCubic(it) }
        checkPairs("ease8InOutApprox", G_EASE_APPROX) { ease8InOutApprox(it) }
        assertEquals(0, ease8InOutQuad(0))
        assertEquals(255, ease8InOutQuad(255))
        assertEquals(0, ease8InOutCubic(0))
        assertEquals(255, ease8InOutCubic(255))
        assertEquals(0, ease8InOutApprox(0))
        assertEquals(255, ease8InOutApprox(255))
    }

    @Test
    fun beatGenerators() {
        // G_BEAT8: triples (millis, bpm, expected)
        for (i in 0 until G_BEAT8.size step 3) {
            simMillis = G_BEAT8[i].toLong()
            val bpm = G_BEAT8[i + 1]
            assertEquals("beat8(ms=${G_BEAT8[i]}, bpm=$bpm)", G_BEAT8[i + 2], beat8(bpm))
        }
        for (i in 0 until G_BEAT16.size step 3) {
            simMillis = G_BEAT16[i].toLong()
            val bpm = G_BEAT16[i + 1]
            assertEquals("beat16(ms=${G_BEAT16[i]}, bpm=$bpm)", G_BEAT16[i + 2], beat16(bpm))
        }
        for (i in 0 until G_BEAT88.size step 3) {
            simMillis = G_BEAT88[i].toLong()
            val bpm = G_BEAT88[i + 1]
            assertEquals("beat88(ms=${G_BEAT88[i]}, bpm88=$bpm)", G_BEAT88[i + 2], beat88(bpm))
        }
    }

    @Test
    fun beatsinGenerators() {
        // G_BEATSIN8: (millis, bpm, low, high, phase, expected)
        for (i in 0 until G_BEATSIN8.size step 6) {
            simMillis = G_BEATSIN8[i].toLong()
            val bpm = G_BEATSIN8[i + 1]
            val low = G_BEATSIN8[i + 2]
            val high = G_BEATSIN8[i + 3]
            val phase = G_BEATSIN8[i + 4]
            assertEquals(
                "beatsin8(ms=${G_BEATSIN8[i]}, bpm=$bpm, $low..$high, phase=$phase)",
                G_BEATSIN8[i + 5], beatsin8(bpm, low, high, 0L, phase)
            )
        }
        for (i in 0 until G_BEATSIN16.size step 6) {
            simMillis = G_BEATSIN16[i].toLong()
            val bpm = G_BEATSIN16[i + 1]
            val low = G_BEATSIN16[i + 2]
            val high = G_BEATSIN16[i + 3]
            val phase = G_BEATSIN16[i + 4]
            assertEquals(
                "beatsin16(ms=${G_BEATSIN16[i]}, bpm=$bpm, $low..$high, phase=$phase)",
                G_BEATSIN16[i + 5], beatsin16(bpm, low, high, 0L, phase)
            )
        }
        for (i in 0 until G_BEATSIN88.size step 6) {
            simMillis = G_BEATSIN88[i].toLong()
            val bpm = G_BEATSIN88[i + 1]
            val low = G_BEATSIN88[i + 2]
            val high = G_BEATSIN88[i + 3]
            val phase = G_BEATSIN88[i + 4]
            assertEquals(
                "beatsin88(ms=${G_BEATSIN88[i]}, bpm88=$bpm, $low..$high, phase=$phase)",
                G_BEATSIN88[i + 5], beatsin88(bpm, low, high, 0L, phase)
            )
        }
    }

    @Test
    fun mapAndConstrain() {
        for (i in 0 until G_MAP8.size step 4) {
            assertEquals(
                "map8(${G_MAP8[i]}, ${G_MAP8[i + 1]}, ${G_MAP8[i + 2]})",
                G_MAP8[i + 3], map8(G_MAP8[i], G_MAP8[i + 1], G_MAP8[i + 2])
            )
        }
        // Arduino map(): (x - in_min) * (out_max - out_min) / (in_max - in_min) + out_min, C truncation toward zero
        assertEquals(127, map(50, 0, 100, 0, 255))
        assertEquals(-255, map(200, 100, 0, 0, 255))
        assertEquals(-5, map(0, 0, 10, -5, 5))
        assertEquals(-100, map(-10, 0, 10, 0, 100))
        assertEquals(14, map(37, 0, 255, 0, 100))
        assertEquals(100, map(255, 0, 255, 0, 100))
        assertEquals(245, map(10, 0, 255, 255, 0))
        assertEquals(0, map(5, 0, 10, 0, 0))

        assertEquals(5, constrain(5, 0, 10))
        assertEquals(0, constrain(-1, 0, 10))
        assertEquals(10, constrain(11, 0, 10))
        assertEquals(7, constrain(7, 7, 7))
    }

    @Test
    fun sqrt16() {
        checkPairs("sqrt16", G_SQRT16) { sqrt16(it) }
    }

    @Test
    fun heatColor() {
        for (i in 0 until G_HEATCOLOR.size step 2) {
            val c = HeatColor(G_HEATCOLOR[i])
            assertEquals("HeatColor(${G_HEATCOLOR[i]})", G_HEATCOLOR[i + 1], c.toPackedInt())
        }
        assertEquals(CRGB(0, 0, 0).toPackedInt(), HeatColor(0).toPackedInt())
    }

    @Test
    fun colorFromPalette() {
        val entries = Array(16) { CRGB(G_PALETTE[it]) }
        val pal = CRGBPalette16(entries)
        for (i in 0 until G_CFP.size step 4) {
            val index = G_CFP[i]
            val bri = G_CFP[i + 1]
            val linear = ColorFromPalette(pal, index, bri, LINEARBLEND).toPackedInt()
            val none = ColorFromPalette(pal, index, bri, NOBLEND).toPackedInt()
            assertEquals("ColorFromPalette LINEAR index=$index bri=$bri", G_CFP[i + 2], linear)
            assertEquals("ColorFromPalette NOBLEND index=$index bri=$bri", G_CFP[i + 3], none)
        }
        // palette index wraps at 16 entries
        assertEquals(
            ColorFromPalette(pal, 3, 255, LINEARBLEND).toPackedInt(),
            ColorFromPalette(pal, 3 + 256, 255, LINEARBLEND).toPackedInt()
        )
    }

    @Test
    fun fillGradientRgb() {
        val leds = Array(16) { CRGB() }
        fill_gradient_RGB(leds, 0, CRGB(255, 0, 0), 15, CRGB(0, 0, 255))
        for (i in 0 until 16) {
            assertEquals("fill_gradient_RGB case1 [$i]", G_GRAD1[i], leds[i].toPackedInt())
        }
        for (i in 0 until 16) leds[i] = CRGB()
        // reversed endpoints: startIdx > endIdx must be swapped
        fill_gradient_RGB(leds, 10, CRGB(10, 200, 30), 2, CRGB(240, 40, 250))
        for (i in 0 until 16) {
            assertEquals("fill_gradient_RGB case2 [$i]", G_GRAD2[i], leds[i].toPackedInt())
        }
    }

    @Test
    fun nblendAndBlur() {
        for (i in 0 until G_NBLEND.size step 4) {
            val existing = CRGB(G_NBLEND[i])
            val overlay = CRGB(G_NBLEND[i + 1])
            nblend(existing, overlay, G_NBLEND[i + 2])
            assertEquals(
                "nblend(${Integer.toHexString(G_NBLEND[i])}, ${Integer.toHexString(G_NBLEND[i + 1])}, ${G_NBLEND[i + 2]})",
                G_NBLEND[i + 3], existing.toPackedInt()
            )
        }
        // amount 0 leaves existing untouched, amount 255 replaces with overlay
        val e = CRGB(0x112233)
        nblend(e, CRGB(0xAABBCC), 0)
        assertEquals(0x112233, e.toPackedInt())
        nblend(e, CRGB(0xAABBCC), 255)
        assertEquals(0xAABBCC, e.toPackedInt())

        val init = intArrayOf(0xFFFFFF, 0x000000, 0x000000, 0x000000, 0x0000FF, 0x000000, 0x00FF00, 0x000000)
        for ((amount, golden) in listOf(128 to G_BLUR1D_128, 64 to G_BLUR1D_64, 0 to G_BLUR1D_0)) {
            val leds = Array(8) { CRGB(init[it]) }
            blur1d(leds, 8, amount)
            for (i in 0 until 8) {
                assertEquals("blur1d amount=$amount [$i]", golden[i], leds[i].toPackedInt())
            }
        }

        val leds2d = Array(256) { CRGB(0, 0, 0) }
        fun xy(x: Int, y: Int) = if ((y and 1) == 0) y * 16 + x else y * 16 + 15 - x
        leds2d[xy(3, 4)] = CRGB(255, 255, 255)
        leds2d[xy(10, 2)] = CRGB(255, 0, 0)
        leds2d[xy(7, 9)] = CRGB(0, 0, 255)
        leds2d[xy(0, 0)] = CRGB(0, 255, 0)
        leds2d[xy(15, 15)] = CRGB(100, 150, 200)
        blur2d(leds2d, 16, 16, 128)
        for (i in 0 until 256) {
            assertEquals("blur2d(128) [$i]", G_BLUR2D_128[i], leds2d[i].toPackedInt())
        }
    }

    @Test
    fun hsv2rgb() {
        for (i in 0 until G_HSV.size step 5) {
            val h = G_HSV[i]
            val s = G_HSV[i + 1]
            val v = G_HSV[i + 2]
            val rainbow = CRGB()
            hsv2rgb_rainbow(CHSV(h, s, v), rainbow)
            val spectrum = CRGB()
            hsv2rgb_spectrum(CHSV(h, s, v), spectrum)
            assertEquals("hsv2rgb_rainbow($h,$s,$v)", G_HSV[i + 3], rainbow.toPackedInt())
            assertEquals("hsv2rgb_spectrum($h,$s,$v)", G_HSV[i + 4], spectrum.toPackedInt())
        }
        // CRGB(CHSV) constructor uses hsv2rgb_rainbow
        val viaCtor = CRGB(CHSV(100, 200, 150))
        assertEquals(G_HSV[6 * 5 + 3], viaCtor.toPackedInt())
    }

    @Test
    fun noise() {
        for (i in 0 until G_INOISE8.size step 4) {
            val x = G_INOISE8[i]
            val y = G_INOISE8[i + 1]
            val z = G_INOISE8[i + 2]
            assertEquals("inoise8($x,$y,$z)", G_INOISE8[i + 3], inoise8(x, y, z))
        }
        for (i in 0 until G_INOISE16.size step 4) {
            val x = G_INOISE16[i]
            val y = G_INOISE16[i + 1]
            val z = G_INOISE16[i + 2]
            assertEquals("inoise16($x,$y,$z)", G_INOISE16[i + 3].toInt(), inoise16(x, y, z))
        }
        // noise is continuous: neighbouring coordinates must not differ wildly (FASTLED_NOISE_FIXED=1)
        var prev = inoise8(1000, 2000, 3000)
        for (dx in 1..64) {
            val cur = inoise8(1000 + dx, 2000, 3000)
            assertTrue("inoise8 discontinuity at dx=$dx: $prev -> $cur", kotlin.math.abs(cur - prev) <= 40)
            prev = cur
        }
    }

    // -------------------------------------------------------------------------------------
    // Palette tables: expected values copied from firmware/libraries/FastLED/colorpalettes.cpp
    // and firmware/firmware/gunner47_v2.87in1/effects.ino (Waterfall, fire palettes, 4in1).
    // -------------------------------------------------------------------------------------
    private fun assertPalette(name: String, pal: CRGBPalette16, expected: IntArray) {
        assertEquals("$name size", 16, expected.size)
        for (i in 0 until 16) {
            assertEquals("$name[$i]", expected[i], pal.entries[i].toPackedInt())
        }
    }

    @Test
    fun builtInPalettesMatchFastLedSource() {
        assertPalette(
            "CloudColors_p", CloudColors_p,
            intArrayOf(
                0x0000FF, 0x00008B, 0x00008B, 0x00008B,
                0x00008B, 0x00008B, 0x00008B, 0x00008B,
                0x0000FF, 0x00008B, 0x87CEEB, 0x87CEEB,
                0xADD8E6, 0xFFFFFF, 0xADD8E6, 0x87CEEB,
            )
        )
        // LavaColors_p: 15 initializers in colorpalettes.cpp, 16th entry zero-initialized (Black)
        assertPalette(
            "LavaColors_p", LavaColors_p,
            intArrayOf(
                0x000000, 0x800000, 0x000000, 0x800000,
                0x8B0000, 0x800000, 0x8B0000,
                0x8B0000, 0x8B0000, 0xFF0000, 0xFFA500,
                0xFFFFFF, 0xFFA500, 0xFF0000, 0x8B0000,
                0x000000,
            )
        )
        assertPalette(
            "OceanColors_p", OceanColors_p,
            intArrayOf(
                0x191970, 0x00008B, 0x191970, 0x000080,
                0x00008B, 0x0000CD, 0x2E8B57, 0x008080,
                0x5F9EA0, 0x0000FF, 0x008B8B, 0x6495ED,
                0x7FFFD4, 0x2E8B57, 0x00FFFF, 0x87CEFA,
            )
        )
        assertPalette(
            "ForestColors_p", ForestColors_p,
            intArrayOf(
                0x006400, 0x006400, 0x556B2F, 0x006400,
                0x008000, 0x228B22, 0x6B8E23, 0x008000,
                0x2E8B57, 0x66CDAA, 0x32CD32, 0x9ACD32,
                0x90EE90, 0x7CFC00, 0x66CDAA, 0x228B22,
            )
        )
        assertPalette(
            "RainbowColors_p", RainbowColors_p,
            intArrayOf(
                0xFF0000, 0xD52A00, 0xAB5500, 0xAB7F00,
                0xABAB00, 0x56D500, 0x00FF00, 0x00D52A,
                0x00AB55, 0x0056AA, 0x0000FF, 0x2A00D5,
                0x5500AB, 0x7F0081, 0xAB0055, 0xD5002B,
            )
        )
        assertPalette(
            "RainbowStripeColors_p", RainbowStripeColors_p,
            intArrayOf(
                0xFF0000, 0x000000, 0xAB5500, 0x000000,
                0xABAB00, 0x000000, 0x00FF00, 0x000000,
                0x00AB55, 0x000000, 0x0000FF, 0x000000,
                0x5500AB, 0x000000, 0xAB0055, 0x000000,
            )
        )
        assertPalette(
            "PartyColors_p", PartyColors_p,
            intArrayOf(
                0x5500AB, 0x84007C, 0xB5004B, 0xE5001B,
                0xE81700, 0xB84700, 0xAB7700, 0xABAB00,
                0xAB5500, 0xDD2200, 0xF2000E, 0xC2003E,
                0x8F0071, 0x5F00A1, 0x2F00D0, 0x0007F9,
            )
        )
        assertPalette(
            "HeatColors_p", HeatColors_p,
            intArrayOf(
                0x000000,
                0x330000, 0x660000, 0x990000, 0xCC0000, 0xFF0000,
                0xFF3300, 0xFF6600, 0xFF9900, 0xFFCC00, 0xFFFF00,
                0xFFFF33, 0xFFFF66, 0xFFFF99, 0xFFFFCC, 0xFFFFFF,
            )
        )
    }

    @Test
    fun firmwarePalettesMatchInoSource() {
        assertPalette(
            "WaterfallColors_p", WaterfallColors_p,
            intArrayOf(
                0x000000, 0x060707, 0x101110, 0x151717, 0x1C1D22, 0x242A28, 0x363B3A, 0x313634,
                0x505552, 0x6B6C70, 0x98A4A1, 0xC1C2C1, 0xCACECF, 0xCDDEDD, 0xDEDFE0, 0xB2BAB9,
            )
        )
        assertPalette(
            "WoodFireColors_p", WoodFireColors_p,
            intArrayOf(
                0x000000, 0x330E00, 0x661C00, 0x992900, 0xCC3700, 0xFF4500, 0xFF5800, 0xFF6B00,
                0xFF7F00, 0xFF9200, 0xFFA500, 0xFFAF00, 0xFFB900, 0xFFC300, 0xFFCD00, 0xFFD700,
            )
        )
        assertPalette(
            "NormalFire_p", NormalFire_p,
            intArrayOf(
                0x000000, 0x330000, 0x660000, 0x990000, 0xCC0000, 0xFF0000, 0xFF0C00, 0xFF1800,
                0xFF2400, 0xFF3000, 0xFF3C00, 0xFF4800, 0xFF5400, 0xFF6000, 0xFF6C00, 0xFF7800,
            )
        )
        assertPalette(
            "NormalFire2_p", NormalFire2_p,
            intArrayOf(
                0x000000, 0x560000, 0x6B0000, 0x820000, 0x9A0011, 0xB22222, 0xC22520, 0xD12A1C,
                0xE12F17, 0xF0350F, 0xFF3C00, 0xFF6400, 0xFF8300, 0xFFA000, 0xFFBA00, 0xFFD400,
            )
        )
        assertPalette(
            "LithiumFireColors_p", LithiumFireColors_p,
            intArrayOf(
                0x000000, 0x240707, 0x470E0E, 0x6B1414, 0x8E1B1B, 0xB22222, 0xC14244, 0xD16166,
                0xE08187, 0xF0A0A9, 0xFFC0CB, 0xFF9EC0, 0xFF7BB5, 0xFF59A9, 0xFF369E, 0xFF1493,
            )
        )
        assertPalette(
            "SodiumFireColors_p", SodiumFireColors_p,
            intArrayOf(
                0x000000, 0x332100, 0x664200, 0x996300, 0xCC8400, 0xFFA500, 0xFFAF00, 0xFFB900,
                0xFFC300, 0xFFCD00, 0xFFD700, 0xF8CD06, 0xF0C30D, 0xE9B913, 0xE1AF1A, 0xDAA520,
            )
        )
        assertPalette(
            "CopperFireColors_p", CopperFireColors_p,
            intArrayOf(
                0x000000, 0x001A00, 0x003300, 0x004D00, 0x006600, 0x008000, 0x239909, 0x45B313,
                0x68CC1C, 0x8AE626, 0xADFF2F, 0x94F530, 0x7CEB30, 0x63E131, 0x4BD731, 0x32CD32,
            )
        )
        assertPalette(
            "AlcoholFireColors_p", AlcoholFireColors_p,
            intArrayOf(
                0x000000, 0x000033, 0x000066, 0x000099, 0x0000CC, 0x0000FF, 0x0026FF, 0x004CFF,
                0x0073FF, 0x0099FF, 0x00BFFF, 0x1BC2FE, 0x36C5FD, 0x51C8FC, 0x6CCBFB, 0x87CEFA,
            )
        )
        assertPalette(
            "RubidiumFireColors_p", RubidiumFireColors_p,
            intArrayOf(
                0x000000, 0x0F001A, 0x1E0034, 0x2D004E, 0x3C0068, 0x4B0082, 0x4B0082, 0x4B0082,
                0x4B0082, 0x4B0082, 0x4B0082, 0x3C0084, 0x2D0086, 0x1E0087, 0x0F0089, 0x00008B,
            )
        )
        assertPalette(
            "PotassiumFireColors_p", PotassiumFireColors_p,
            intArrayOf(
                0x000000, 0x0F001A, 0x1E0034, 0x2D004E, 0x3C0068, 0x4B0082, 0x591694, 0x682DA6,
                0x7643B7, 0x855AC9, 0x9370DB, 0xA95ECD, 0xBE4BBE, 0xD439B0, 0xE926A1, 0xFF1493,
            )
        )
        assertPalette(
            "WaterfallColors4in1_p", WaterfallColors4in1_p,
            intArrayOf(
                0x000000, 0x2F4F4F, 0x696969, 0x778899,
                0x696969, 0x2F4F4F, 0xC0C0C0, 0x008B8B,
                0xE6E6FA, 0xC0C0C0, 0xF0FFFF, 0xD3D3D3,
                0xF8F8FF, 0xC0C0C0, 0xFFFFFF, 0x4169E1,
            )
        )
    }

    @Test
    fun paletteArraysOrderMatchesFirmware() {
        assertEquals(9, palette_arr.size)
        val expectedArr = listOf(
            PartyColors_p, OceanColors_p, LavaColors_p, HeatColors_p, WaterfallColors_p,
            CloudColors_p, ForestColors_p, RainbowColors_p, RainbowStripeColors_p
        )
        for (i in expectedArr.indices) {
            assertTrue("palette_arr[$i] identity", palette_arr[i] === expectedArr[i])
        }
        assertEquals(9, firePalettes.size)
        val expectedFire = listOf(
            WoodFireColors_p, NormalFire_p, NormalFire2_p, LithiumFireColors_p, SodiumFireColors_p,
            CopperFireColors_p, AlcoholFireColors_p, RubidiumFireColors_p, PotassiumFireColors_p
        )
        for (i in expectedFire.indices) {
            assertTrue("firePalettes[$i] identity", firePalettes[i] === expectedFire[i])
        }
    }
}

// ==== GOLDEN CONSTANTS (generated from FastLED C sources; do not edit by hand) ====

val G_SCALE8 = intArrayOf(
    0,0,0,0,255,0,1,0,0,1,255,1,
    128,128,64,255,255,255,255,0,0,255,128,128,
    100,200,78,200,100,78,37,91,13,254,127,127,
    17,1,0
)

val G_SCALE8_VIDEO = intArrayOf(
    0,0,0,0,255,0,1,0,0,1,255,1,
    128,128,65,255,255,255,255,0,0,255,128,128,
    100,200,79,200,100,79,37,91,14,254,127,127,
    17,1,1
)

val G_SCALE16BY8 = intArrayOf(
    0,0,0,65535,255,65535,65535,0,255,1000,128,503,
    32768,127,16384,12345,200,9692,65535,254,65279,1,1,0,
    65535,128,33023
)

val G_SCALE16 = intArrayOf(
    0,0,0,65535,255,255,65535,0,0,1000,128,1,
    32768,127,64,12345,200,37,65535,254,254,1,1,0,
    65535,128,128
)

val G_QADD8 = intArrayOf(
    0,0,0,0,255,255,1,0,1,1,255,255,
    128,128,255,255,255,255,255,0,255,255,128,255,
    100,200,255,200,100,255,37,91,128,254,127,255,
    17,1,18
)

val G_QSUB8 = intArrayOf(
    0,0,0,0,255,0,1,0,1,1,255,0,
    128,128,0,255,255,0,255,0,255,255,128,127,
    100,200,0,200,100,100,37,91,0,254,127,127,
    17,1,16
)

val G_ADD8 = intArrayOf(
    0,0,0,0,255,255,1,0,1,1,255,0,
    128,128,0,255,255,254,255,0,255,255,128,127,
    100,200,44,200,100,44,37,91,128,254,127,125,
    17,1,18
)

val G_SUB8 = intArrayOf(
    0,0,0,0,255,1,1,0,1,1,255,2,
    128,128,0,255,255,0,255,0,255,255,128,127,
    100,200,156,200,100,100,37,91,202,254,127,127,
    17,1,16
)

val G_AVG8 = intArrayOf(
    0,0,0,0,255,127,1,0,0,1,255,128,
    128,128,128,255,255,255,255,0,127,255,128,191,
    100,200,150,200,100,150,37,91,64,254,127,190,
    17,1,9
)

val G_QMUL8 = intArrayOf(
    0,0,0,0,255,0,1,0,0,1,255,255,
    128,128,255,255,255,255,255,0,0,255,128,255,
    100,200,255,200,100,255,37,91,255,254,127,255,
    17,1,17
)

val G_BLEND8 = intArrayOf(
    0,255,128,128,255,0,128,127,100,200,64,125,
    100,200,0,100,100,200,255,200,17,231,91,93,
    255,255,128,255,0,0,50,0,254,1,127,128,
    128,128,129,128
)

val G_DIM8_RAW = intArrayOf(
    0,0,1,0,16,1,64,16,127,63,128,64,
    192,144,200,157,254,253,255,255
)

val G_DIM8_VIDEO = intArrayOf(
    0,0,1,1,16,2,64,17,127,64,128,65,
    192,145,200,157,254,253,255,255
)

val G_LERP8BY8 = intArrayOf(
    0,255,128,128,255,0,128,127,100,200,64,125,
    100,200,0,100,100,200,255,200,17,231,91,93,
    255,255,128,255,0,0,50,0,254,1,127,128,
    128,128,129,128
)

val G_SIN8 = intArrayOf(
    0,128,16,177,32,218,64,255,96,218,128,128,
    160,38,192,1,224,38,255,125
)

val G_COS8 = intArrayOf(
    0,255,16,245,32,218,64,128,96,38,128,1,
    160,38,192,128,224,218,255,254
)

val G_SIN16 = intArrayOf(
    0,0,4096,12539,8192,23170,16384,32645,32768,0,49152,-32645,
    65535,0,10000,26673,45000,-30097,57344,-23030
)

val G_COS16 = intArrayOf(
    0,32645,4096,30166,8192,23030,16384,0,32768,-32645,49152,0,
    65535,32645,10000,18736,45000,-12671,57344,23170
)

val G_TRIWAVE8 = intArrayOf(
    0,0,1,2,63,126,64,128,127,254,128,254,
    129,252,191,128,192,126,254,2,255,0
)

val G_EASE_QUAD = intArrayOf(
    0,0,1,0,16,2,32,8,63,30,64,32,
    100,78,127,126,128,129,129,131,160,185,191,223,
    192,225,224,249,254,255,255,255
)

val G_EASE_CUBIC = intArrayOf(
    0,0,1,0,16,3,32,12,63,39,64,40,
    100,87,127,127,128,128,129,129,160,176,191,215,
    192,216,224,244,254,255,255,255
)

val G_EASE_APPROX = intArrayOf(
    0,0,1,0,16,8,32,16,63,31,64,32,
    100,86,127,126,128,128,129,129,160,176,191,222,
    192,224,224,240,254,255,255,255
)

val G_QUADWAVE8 = intArrayOf(
    0,0,17,8,32,32,64,129,100,231,128,255,
    160,223,192,124,224,30,255,0
)

val G_CUBICWAVE8 = intArrayOf(
    0,0,17,12,32,40,64,128,100,225,128,255,
    160,213,192,126,224,39,255,0
)

val G_SQUAREWAVE8 = intArrayOf(
    0,128,255,0,200,255,17,128,255,17,200,255,
    32,128,255,32,200,255,64,128,255,64,200,255,
    100,128,255,100,200,255,128,128,0,128,200,255,
    160,128,0,160,200,255,192,128,0,192,200,255,
    224,128,0,224,200,0,255,128,0,255,200,0

)

val G_BEAT8 = intArrayOf(
    0,10,0,0,60,0,0,120,0,0,240,0,
    1000,10,42,1000,60,0,1000,120,0,1000,240,1,
    5000,10,213,5000,60,1,5000,120,3,5000,240,6,
    123456,10,154,123456,60,159,123456,120,63,123456,240,126

)

val G_BEAT16 = intArrayOf(
    0,10,0,0,60,0,0,120,0,0,240,0,
    1000,10,10937,1000,60,89,1000,120,178,1000,240,356,
    5000,10,54687,5000,60,445,5000,120,890,5000,240,1780,
    123456,10,39580,123456,60,40872,123456,120,16208,123456,240,32416

)

val G_BEAT88 = intArrayOf(
    0,15360,0,0,30720,0,0,61440,0,0,1000,0,
    1000,15360,89,1000,30720,178,1000,61440,356,1000,1000,4272,
    5000,15360,445,5000,30720,890,5000,61440,1780,5000,1000,21362,
    123456,15360,40872,123456,30720,16208,123456,61440,32416,123456,1000,3172

)

val G_BEATSIN8 = intArrayOf(
    0,10,40,220,17,166,0,60,40,220,17,166,
    0,120,40,220,17,166,0,240,40,220,17,166,
    1000,10,40,220,17,217,1000,60,40,220,17,166,
    1000,120,40,220,17,166,1000,240,40,220,17,168,
    5000,10,40,220,17,78,5000,60,40,220,17,168,
    5000,120,40,220,17,172,5000,240,40,220,17,177,
    123456,10,40,220,17,54,123456,60,40,220,17,47,
    123456,120,40,220,17,213,123456,240,40,220,17,98

)

val G_BEATSIN16 = intArrayOf(
    0,10,1000,60000,100,30765,0,60,1000,60000,100,30765,
    0,120,1000,60000,100,30765,0,240,1000,60000,100,30765,
    1000,10,1000,60000,100,56043,1000,60,1000,60000,100,30985,
    1000,120,1000,60000,100,31250,1000,240,1000,60000,100,31735,
    5000,10,1000,60000,100,5330,5000,60,1000,60000,100,32000,
    5000,120,1000,60000,100,33191,5000,240,1000,60000,100,35661,
    123456,10,1000,60000,100,12469,123456,60,1000,60000,100,9640,
    123456,120,1000,60000,100,59875,123456,240,1000,60000,100,31162

)

val G_BEATSIN88 = intArrayOf(
    0,15360,0,65535,500,34287,0,30720,0,65535,500,34287,
    0,61440,0,65535,500,34287,0,1000,0,65535,500,34287,
    1000,15360,0,65535,500,34532,1000,30720,0,65535,500,34826,
    1000,61440,0,65535,500,35365,1000,1000,0,65535,500,47155,
    5000,15360,0,65535,500,35659,5000,30720,0,65535,500,36982,
    5000,61440,0,65535,500,39833,5000,1000,0,65535,500,60956,
    123456,15360,0,65535,500,8823,123456,30720,0,65535,500,65333,
    123456,61440,0,65535,500,32327,123456,1000,0,65535,500,44009

)

val G_MAP8 = intArrayOf(
    0,0,255,0,128,0,255,128,255,0,255,255,
    50,100,200,119,200,100,200,178,255,255,0,0,
    10,20,40,20,77,0,100,30
)

val G_SQRT16 = intArrayOf(
    0,0,1,1,2,1,3,1,4,2,15,3,
    16,4,255,15,256,16,1000,31,4095,63,4096,64,
    7904,88,7905,88,10000,100,32768,181,65534,255,65535,255

)

val G_HEATCOLOR = intArrayOf(
    0,0,1,262144,10,2097152,32,6291456,64,12582912,85,16711680,
    100,16722944,128,16744448,150,16760832,170,16776192,192,16777024,200,16777048,
    255,16777212
)

val G_PALETTE = intArrayOf(
    392971,1503024,2613077,3723130,4833183,5943236,7053289,8163086,9273139,10383192,11493245,12603298,
    13713351,14823404,15933201,266038
)

val G_CFP = intArrayOf(
    0,255,392971,392971,0,128,164101,164101,0,1,512,512,
    0,0,0,0,1,255,392717,392971,1,128,163846,164101,
    1,1,512,512,1,0,0,0,8,255,915229,392971,
    8,128,425230,164101,8,1,512,512,8,0,0,0,
    15,255,1371949,392971,15,128,686358,164101,15,1,512,512,
    15,0,0,0,16,255,1503024,1503024,16,128,751896,751896,
    16,1,512,512,16,0,0,0,17,255,1502770,1503024,
    17,128,751641,751896,17,1,512,512,17,0,0,0,
    31,255,2482003,1503024,31,128,1208618,751896,31,1,512,512,
    31,0,0,0,32,255,2613077,2613077,32,128,1274155,1274155,
    32,1,512,512,32,0,0,0,64,255,4833183,4833183,
    64,128,2449488,2449488,64,1,513,513,64,0,0,0,
    100,255,7314353,7053289,100,128,3690073,3559542,100,1,65794,65794,
    100,0,0,0,128,255,9273139,9273139,128,128,4669465,4669465,
    128,1,65792,65792,128,0,0,0,200,255,14235353,13713351,
    200,128,7215982,6954853,200,1,131074,131074,200,0,0,0,
    240,255,266038,266038,240,128,132891,132891,240,1,0,0,
    240,0,0,0,255,255,323597,266038,255,128,162054,132891,
    255,1,512,0,255,0,0,0
)

val G_GRAD1 = intArrayOf(
    16711680,15597585,14483490,13369395,12255300,11141205,10027110,8913015,7798920,6684825,5570730,4456635,
    3342540,2228445,1114350,255
)

val G_GRAD2 = intArrayOf(
    0,0,15739130,13843678,11948227,10052775,8222860,6327408,4431957,2536505,706590,0,
    0,0,0,0
)

val G_NBLEND = intArrayOf(
    0,16777215,128,8421504,16711680,65280,128,8355840,660680,13109780,64,3805595,
    660680,13109780,0,660680,660680,13109780,255,13109780,6579300,6579300,128,6579300,
    1122867,15654348,91,6317418
)

val G_BLUR1D_128 = intArrayOf(
    8355711,4210752,0,64,127,16448,32512,16384
)

val G_BLUR1D_64 = intArrayOf(
    12566463,2105376,0,32,191,8224,48896,8192
)

val G_BLUR1D_0 = intArrayOf(
    16777215,0,0,0,255,0,65280,0
)

val G_BLUR2D_128 = intArrayOf(
    16128,8192,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,1048576,2097152,1048576,0,
    0,0,0,0,0,0,4096,8192,0,0,0,0,
    0,0,0,0,0,2097152,4128768,2097152,0,0,0,0,
    0,0,0,0,1048576,2097152,1048576,0,0,0,0,1052688,
    2105376,1052688,0,0,0,0,2105376,4144959,2105376,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,1052688,2105376,1052688,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,16,32,16,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,32,63,32,0,0,
    0,0,0,0,0,0,0,0,0,0,16,32,
    16,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0,0,0,0,0,0,0,395532,791321,
    1647922,791321,0,0,0,0,0,0,0,0,0,0,
    0,0,0,0
)

val G_HSV = intArrayOf(
    0,255,255,16711680,16449536,0,0,255,16777215,16711422,0,0,
    0,0,0,64,255,255,11250176,3915520,128,255,255,43861,
    31615,192,255,255,5570731,4128955,100,200,150,280070,2129716,37,
    128,200,5981478,10194275,255,255,255,16580610,16449536,255,0,100,
    2631720,6513507,85,240,255,3658752,981774,170,50,80,1118486,4210767,
    210,255,255,8716411,7536775,31,255,255,11293440,10443520,32,255,
    255,11228416,10182400,63,255,255,11249664,4176640,96,255,255,65280,
    56095,200,100,50,328710,2367018
)

val G_INOISE8 = intArrayOf(
    0,0,0,128,1,2,3,128,100,200,300,106,
    1000,2000,3000,174,65535,0,0,128,32768,16384,8192,128,
    12345,54321,11111,136,50000,60000,7000,148
)

val G_INOISE16 = longArrayOf(
    0L,0L,0L,32745L,
    100000L,200000L,300000L,27508L,
    6553600L,13107200L,19660800L,32745L,
    4294967295L,0L,0L,32745L,
    12345678L,87654321L,55555555L,29987L,
    1000L,2000L,3000L,34500L,
)

