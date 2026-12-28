package lamp.core

import lamp.core.catalog.Catalog
import lamp.core.catalog.Choice
import lamp.core.catalog.ControlSpec
import lamp.core.catalog.EffectSpec
import lamp.core.catalog.Hue
import lamp.core.catalog.Palette
import lamp.core.catalog.Section
import lamp.core.catalog.Slider
import lamp.core.catalog.SliderMode
import lamp.core.catalog.Visibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class CatalogTest {
    private val all = Catalog.effects

    @Test fun structure87Effects66Cards9Sections() {
        assertEquals(87, all.size)
        assertEquals((0 until 87).toSet(), all.map { it.id }.toSet())
        assertEquals(66, Catalog.cards.size)
        assertEquals(9, Catalog.cardsBySection.size)
        assertEquals(Section.values().toList(), Catalog.cardsBySection.keys.toList())
        // every effect appears in exactly one card, cards are in section order
        val cardIds = Catalog.cards.flatMap { it.effectIds }
        assertEquals(87, cardIds.size)
        assertEquals((0 until 87).toList().sorted(), cardIds.sorted())
        // no empty variants, every multi-variant card has distinct variants
        for (card in Catalog.cards) {
            val variants = card.effectIds.map { Catalog.byId[it]!!.variant }
            if (card.effectIds.size > 1) assertEquals(card.effectIds.size, variants.toSet().size)
        }
    }

    @Test fun cardsCountsPerSection() {
        val expected = mapOf(
            Section.LIGHT to 4, Section.FIRE to 6, Section.WATER to 6, Section.SKY to 8, Section.LIFE to 8,
            Section.SPACE to 6, Section.ABSTRACT to 17, Section.BALLS to 9, Section.CLOCK to 2,
        )
        for ((sec, n) in expected) assertEquals("cards in $sec", n, Catalog.cardsBySection[sec]?.size)
    }

    private fun controlDomain(c: ControlSpec): List<Int> = when (c) {
        is Slider -> c.values()
        is Choice -> c.options.map { it.value }
        is Hue -> c.values()
        is Palette -> c.options.indices.toList()
    }

    private fun assertStateInDefaults(e: EffectSpec, state: Map<String, Int>) {
        for (c in e.controls) {
            val v = state[c.id] ?: error("effect ${e.id}: missing control ${c.id}")
            when (c) {
                is Slider -> {
                    assertTrue("effect ${e.id} ${c.id}=$v out of ${c.min}..${c.max}", v in c.min..c.max)
                    assertEquals("effect ${e.id} ${c.id} step", 0, (v - c.min) % c.step)
                }
                is Choice -> assertTrue("effect ${e.id} ${c.id}=$v not an option", c.options.any { it.value == v })
                is Hue -> assertTrue("effect ${e.id} ${c.id}=$v out of ${c.min}..${c.max}", v in c.min..c.max)
                is Palette -> {
                    assertTrue("effect ${e.id} ${c.id}=$v not an option", v in c.options.indices)
                    if (c.kLabel != null) {
                        val k = state[c.kKey] ?: error("effect ${e.id}: missing ${c.kKey}")
                        assertTrue("effect ${e.id} ${c.kKey}=$k out of ${c.kMin}..${c.kMax}", k in c.kMin..c.kMax)
                    }
                }
            }
        }
        // no extra keys
        val expectedKeys = HashSet<String>()
        for (c in e.controls) {
            expectedKeys.add(c.id)
            if (c is Palette && c.kLabel != null) expectedKeys.add(c.kKey)
        }
        assertEquals("effect ${e.id} keys", expectedKeys, state.keys)
    }

    @Test fun defaultsDecodeEncodeConsistentAndInBounds() {
        for (e in all) {
            assertStateInDefaults(e, e.defaults)
            val decoded = e.decode(e.speedDefault, e.scaleDefault)
            assertEquals("effect ${e.id} (${e.name}): decode(defaults) != defaults", e.defaults, decoded)
            val raw = e.encode(e.defaults)
            assertTrue("effect ${e.id}: speed ${raw[0]} out of ${e.speedMin}..${e.speedMax}", raw[0] in e.speedMin..e.speedMax)
            assertTrue("effect ${e.id}: scale ${raw[1]} out of ${e.scaleMin}..${e.scaleMax}", raw[1] in e.scaleMin..e.scaleMax)
            assertEquals("effect ${e.id} (${e.name}): decode(encode(defaults)) != defaults", e.defaults, e.decode(raw[0], raw[1]))
        }
    }

    @Test fun roundTripOverDomainAndBounds() {
        val rnd = Random(12345)
        for (e in all) {
            fun check(state: Map<String, Int>) {
                if (!e.stateValid(state)) return
                val raw = e.encode(state)
                assertTrue("effect ${e.id}: speed ${raw[0]} out of ${e.speedMin}..${e.speedMax}", raw[0] in e.speedMin..e.speedMax)
                assertTrue("effect ${e.id}: scale ${raw[1]} out of ${e.scaleMin}..${e.scaleMax}", raw[1] in e.scaleMin..e.scaleMax)
                val back = e.decode(raw[0], raw[1])
                assertEquals("effect ${e.id} (${e.name}): decode(encode(x)) != x for $state (raw=${raw[0]},${raw[1]})", state, back)
            }

            // 1) one-control sweeps (hidden controls pinned to defaults)
            for (c in e.controls) {
                for (v in controlDomain(c)) {
                    val st = HashMap(e.defaults)
                    st[c.id] = v
                    if (c is Palette && c.kLabel != null) st[c.kKey] = c.kDefault
                    check(st)
                }
            }

            // 2) full cartesian when small enough, otherwise deterministic random sample
            val visibleKeys = e.controls.map { c ->
                val dom = controlDomain(c)
                val list = if (dom.size > 400) dom.filterIndexed { i, _ -> i % (dom.size / 100 + 1) == 0 } else dom
                c to list
            }
            var product = 1L
            for ((c, dom) in visibleKeys) {
                val active = c.visibleWhen == Visibility.Always
                if (active) product = (product * dom.size).coerceAtMost(1_000_000_000L)
            }
            if (product <= 4000) {
                fun rec(idx: Int, st: MutableMap<String, Int>) {
                    if (idx == e.controls.size) {
                        check(HashMap(st))
                        return
                    }
                    val c = e.controls[idx]
                    val active = c.visibleWhen.isActive(st)
                    if (!active) {
                        st[c.id] = e.defaults[c.id]!!
                        if (c is Palette && c.kLabel != null) st[c.kKey] = e.defaults[c.kKey]!!
                        rec(idx + 1, st)
                    } else {
                        for (v in controlDomain(c)) {
                            st[c.id] = v
                            if (c is Palette && c.kLabel != null) {
                                for (k in c.valuesK()) {
                                    st[c.kKey] = k
                                    rec(idx + 1, st)
                                }
                            } else {
                                rec(idx + 1, st)
                            }
                        }
                    }
                }
                rec(0, HashMap(e.defaults))
            } else {
                repeat(3000) {
                    val st = HashMap<String, Int>()
                    for (c in e.controls) {
                        val active = c.visibleWhen.isActive(st)
                        if (active) {
                            val dom = controlDomain(c)
                            st[c.id] = dom[rnd.nextInt(dom.size)]
                            if (c is Palette && c.kLabel != null) {
                                val ks = c.valuesK()
                                st[c.kKey] = ks[rnd.nextInt(ks.size)]
                            }
                        } else {
                            st[c.id] = e.defaults[c.id]!!
                            if (c is Palette && c.kLabel != null) st[c.kKey] = e.defaults[c.kKey]!!
                        }
                    }
                    check(st)
                }
            }
        }
    }

    @Test fun decodeOfArbitraryRegistryValuesProducesStableStates() {
        for (e in all) {
            val speedStep = ((e.speedMax - e.speedMin) / 12).coerceAtLeast(1)
            val scaleStep = ((e.scaleMax - e.scaleMin) / 12).coerceAtLeast(1)
            var s = e.speedMin
            while (s <= e.speedMax) {
                var m = e.scaleMin
                while (m <= e.scaleMax) {
                    val st = e.decode(s, m)
                    assertStateInDefaults(e, st)
                    if (e.stateValid(st)) {
                        val raw = e.encode(st)
                        assertTrue(raw[0] in e.speedMin..e.speedMax && raw[1] in e.scaleMin..e.scaleMax)
                        assertEquals("effect ${e.id}: unstable state for raw ($s,$m)", st, e.decode(raw[0], raw[1]))
                    }
                    m += scaleStep
                }
                s += speedStep
            }
        }
    }

    @Test fun parityModesAreButtonsAndSlidersNeverFlipParity() {
        val speedParity = listOf(14, 17, 19, 25, 54, 69, 72, 78)
        val scaleParity = listOf(32, 35, 55)
        for (id in speedParity) {
            val e = Catalog.byId[id]!!
            val slider = e.controls.first { it is Slider && it.id == "speed" } as Slider
            val parity = e.controls.first { it is Choice && it.id == "parity" } as Choice
            assertEquals("effect $id slider step", 2, slider.step)
            for (p in parity.options.map { it.value }) {
                for (v in slider.values()) {
                    val st = HashMap(e.defaults)
                    st["speed"] = v
                    st["parity"] = p
                    if (!e.stateValid(st)) continue
                    val raw = e.encode(st)
                    assertEquals("effect $id: speed parity must follow the parity button", p, raw[0] and 1)
                }
            }
        }
        for (id in scaleParity) {
            val e = Catalog.byId[id]!!
            val slider = e.controls.first { it is Slider && it.id == "scale" } as Slider
            val parity = e.controls.first { it is Choice && it.id == "parity" } as Choice
            assertEquals("effect $id slider step", 2, slider.step)
            for (p in parity.options.map { it.value }) {
                for (v in slider.values()) {
                    val st = HashMap(e.defaults)
                    st["scale"] = v
                    st["parity"] = p
                    if (!e.stateValid(st)) continue
                    val raw = e.encode(st)
                    assertEquals("effect $id: scale parity must follow the parity button", p, raw[1] and 1)
                }
            }
        }
    }

    @Test fun sliderDirectionsMatchRegistrySemantics() {
        // ID 61: raw scale 15 means short trail; the UI flips it so "right = longer trail"
        val e61 = Catalog.byId[61]!!
        assertEquals(15, e61.encode(e61.defaults)[1])
        assertEquals(86, e61.defaults["scale"])
        // ID 20: scale is fixed at 100 and hidden
        val e20 = Catalog.byId[20]!!
        assertEquals(1, e20.controls.size)
        assertEquals(100, e20.encode(e20.defaults)[1])
        // ID 0: horizontal/vertical encoding S = 1 + rotation + 16 * warmth
        val e0 = Catalog.byId[0]!!
        val vertical = mapOf("mode" to 1, "thickness" to 40, "warmth" to 207, "warmthV" to 12, "rotation" to 14)
        val raw0 = e0.encode(vertical)
        assertEquals(207, raw0[0])
        assertEquals(61, raw0[1]) // 101 - 40
        assertEquals(vertical, e0.decode(raw0[0], raw0[1]))
        // ID 39: canonical palette values map to the same palette index after round trip
        val e39 = Catalog.byId[39]!!
        val st39 = e39.decode(225, 59)
        assertEquals(1, st39["set"])
        assertEquals(1, st39["fire"])
    }

    @Test fun searchFindsFireRainAndCalm() {
        val fire = Catalog.search("камин").map { it.id }.toSet()
        assertTrue(fire.containsAll(setOf(42, 39, 40, 41, 19, 18)))
        val rain = Catalog.search("дождь").map { it.id }.toSet()
        assertTrue(rain.containsAll(setOf(76, 75, 73, 74)))
        val calm = Catalog.search("спокойное").map { it.id }.toSet()
        assertTrue(calm.containsAll(setOf(4, 32, 10, 34, 20)))
        assertTrue(Catalog.search("").isEmpty())
    }

    @Test fun everyEffectHasPreviewSimulationClass() {
        val sims = lamp.core.sim.EffectSims
        val missing = (0 until 87).filter { id -> runCatching { sims.create(id) }.isFailure }
        assertTrue("no simulation for effects: $missing", missing.isEmpty())
    }
}
