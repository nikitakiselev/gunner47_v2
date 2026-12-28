package lamp.core

import lamp.core.catalog.Catalog
import lamp.core.catalog.Choice
import lamp.core.catalog.EffectSpec
import lamp.core.catalog.Palette
import lamp.core.catalog.Slider
import org.junit.Assert.*
import org.junit.Test

class CatalogInteractionTest {
    private fun spec(id: Int) = Catalog.byId.getValue(id)
    private fun EffectSpec.edit(st: Map<String, Int>, key: String, value: Int): Map<String, Int> {
        val out = applyEdit(st, st + (key to value))
        assertTrue("invalid edit $id/$key", stateValid(out))
        val raw = encode(out)
        assertEquals("display must match bytes $id/$key", out, decode(raw[0], raw[1]))
        return out
    }
    private fun EffectSpec.grid(key: String) = controls.filterIsInstance<Slider>().single { it.id == key }

    @Test fun actualLogGestureAndEncoderKeepModeAtAllPositions() {
        for (id in listOf(54, 69, 72, 78)) with(spec(id)) {
            for (p in 0..1) {
                val st = edit(defaults, "parity", p)
                val slider = allowedSlider(st, grid("speed"))!!
                val seen = mutableSetOf<Int>()
                for (position in 0..1000) {
                    val selected = edit(st, "speed", slider.valueAtPosition(position.toFloat()))
                    val raw = encode(selected)[0]
                    assertEquals("motion changed mode $id/$position", p, raw and 1)
                    seen += raw
                }
                assertEquals((speedMin..speedMax).filter { it and 1 == p }.toSet(), seen)
            }
        }
    }

    @Test fun coupledControlsHonorTheExplicitChoiceAndExposeOnlyUsableRange() {
        with(spec(30)) {
            val fast = edit(defaults, "speed", 29)
            assertEquals(7, fast.getValue("figure")); assertEquals(28, fast.getValue("speed"))
            val tall = edit(fast, "amplitude", 12)
            assertEquals(1, tall.getValue("density")); assertEquals(11, tall.getValue("amplitude"))
            val tallest = edit(edit(tall, "density", 0), "amplitude", 12)
            assertEquals(12, tallest.getValue("amplitude"))
            val changedMode = edit(tallest, "density", 8)
            assertEquals(8, changedMode.getValue("density")); assertEquals(11, changedMode.getValue("amplitude"))
        }
        with(spec(48)) {
            assertEquals(4, edit(defaults, "palette", 6).getValue("palette_k"))
            assertEquals(1, edit(edit(defaults, "palette_k", 0), "palette", 0).getValue("palette_k"))
        }
        with(spec(35)) { assertEquals(2, edit(defaults, "parity", 0).getValue("scale")) }
        with(spec(72)) {
            val white = edit(edit(defaults, "palette_k", 8), "palette", 9)
            assertEquals(1, white.getValue("palette_k"))
            assertNull(allowedSlider(white, Slider("palette_k", "", 1, 11, 1)))
        }
        with(spec(0)) {
            val vertical = edit(defaults, "mode", 1)
            val edge = edit(edit(vertical, "warmthV", 15), "rotation", 15)
            assertEquals(15, edge.getValue("warmthV")); assertEquals(14, edge.getValue("rotation"))
        }
    }

    @Test fun wingsIndependentOfSpeedAndScaleInBothVariants() {
        for (id in listOf(25, 26)) with(spec(id)) {
            assertEquals(listOf(0, 1), controls.filterIsInstance<Choice>().single { it.id == "parity" }.options.map { it.value })
            val key = if (id == 25) "scale" else "hue"
            for (p in 0..1) {
                val st = edit(edit(defaults, key, 65), "parity", p)
                val speeds = allowedSlider(st, grid("speed"))!!.values().map {
                    val raw = encode(edit(st, "speed", it))
                    assertEquals(65, raw[1]); raw[0]
                }
                assertEquals((1..255).filter { it and 1 == p }, speeds)
            }
        }
    }

    @Test fun everyParityBoundarySurvivesReadingAndApplying() {
        for (id in listOf(14, 17, 19, 25, 26, 54, 69, 72, 78)) with(spec(id)) {
            for (s in speedMin..speedMax) assertEquals("speed $id/$s", s, encode(decode(s, scaleDefault))[0])
        }
        for (id in listOf(32, 35, 55)) with(spec(id)) {
            for (m in scaleMin..scaleMax) assertEquals("scale $id/$m", m, encode(decode(speedDefault, m))[1])
        }
    }

    @Test fun wavesPreserveFirmwareDirectionAndPaletteForAllIncomingScales() {
        val e = spec(69)
        fun firmwarePalette(m: Int) = (m / 100f * (9f - 0.01f)).toInt()
        for (m in 1..100) {
            val st = e.decode(236, m)
            val encoded = e.encode(st)[1]
            assertEquals((m % 11) % 4, st.getValue("direction"))
            assertEquals((m % 11) % 4, encoded % 11 % 4)
            assertEquals(firmwarePalette(m), st.getValue("palette"))
            assertEquals(firmwarePalette(m), firmwarePalette(encoded))
        }
    }

    @Test fun tailLengthSurvivesWhiteAndColoredRainRoundTrips() {
        val e = spec(75)
        for (m in 0..255) {
            val st = e.decode(198, m)
            assertEquals(if (m > 247) 1 else 0, st.getValue("color"))
            assertTrue(e.grid("tail").visibleWhen.isActive(st))
            assertEquals(m, e.encode(st)[1])
        }
        assertNotEquals(e.decode(198, 248).getValue("tail"), e.decode(198, 252).getValue("tail"))
    }

    @Test fun endpointControlsAgreeWithFirmwareQuantities() {
        with(spec(12)) {
            val white = edit(defaults, "colorMode", 0)
            assertEquals(127, encode(edit(white, "trailW", 1))[0]); assertEquals(1, encode(edit(white, "trailW", 127))[0])
            assertEquals(255, encode(edit(defaults, "trailC", 0))[0]); assertEquals(128, encode(edit(defaults, "trailC", 127))[0])
        }
        with(spec(65)) {
            val palette = controls.filterIsInstance<Palette>().single()
            assertEquals("Частота мерцания", palette.kLabel)
            assertTrue(encode(edit(defaults, palette.kKey, 11))[1] < encode(edit(defaults, palette.kKey, 1))[1])
        }
        assertEquals("Количество частиц", spec(45).controls.filterIsInstance<Palette>().single().kLabel)
        with(spec(22)) {
            val axes = controls.filterIsInstance<Choice>().single()
            assertEquals("Вертикальная", axes.options.single { it.value == decode(77, 50)["direction"] }.label)
            assertEquals("Горизонтальная", axes.options.single { it.value == decode(77, 51)["direction"] }.label)
        }
        with(spec(0)) { for (s in 1..255) assertEquals(s, encode(decode(s, 51))[0]) }
        with(spec(78)) { for (s in 99..252) assertEquals(s, encode(decode(s, 54))[0]) }
    }
}
