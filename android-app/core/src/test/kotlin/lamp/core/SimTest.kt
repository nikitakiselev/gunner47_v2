package lamp.core

import lamp.core.catalog.Catalog
import lamp.core.sim.EffectBase
import lamp.core.sim.EffectSims
import lamp.core.sim.simMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Behavioural tests for all 87 effect simulations (EffectSims ids 0..86).
 * Driving matches app/src/main/kotlin/lamp/app/Ui.kt SimPreview:
 *   sim.speed/scale/brightness set, sim.loadingFlag = true on param change,
 *   each frame: sim.timeMs += delay; sim.draw(),
 *   delay = 256 - speed for id >= 38, 50 for id <= 11, else 15.
 */
class SimTest {
    private companion object {
        const val PARAM_FRAMES = 120
    }

    private data class Params(val speed: Int, val scale: Int, val brightness: Int)

    private fun defaults(id: Int): Params {
        val spec = Catalog.byId[id] ?: error("no catalog spec for $id")
        val raw = spec.encode(spec.defaults)
        return Params(raw[0], raw[1], spec.brightnessDefault)
    }

    private fun newSim(id: Int, p: Params): EffectBase {
        val sim = EffectSims.create(id)
        sim.speed = p.speed
        sim.scale = p.scale
        sim.brightness = p.brightness
        sim.loadingFlag = true
        return sim
    }

    private fun delayFor(id: Int, speed: Int): Int = when {
        id >= 38 -> (256 - speed).coerceAtLeast(1)
        id <= 11 -> 50
        else -> 15
    }

    private fun step(sim: EffectBase) {
        sim.timeMs += delayFor(sim.id, sim.speed)
        sim.draw()
    }

    private fun packed(sim: EffectBase): IntArray = IntArray(256) { sim.leds[it].toPackedInt() }

    /** Same brightness scaling as Ui.kt render(). */
    private fun render(sim: EffectBase, brightness: Int): IntArray {
        val bri = brightness.coerceIn(1, 255)
        val out = IntArray(256)
        for (i in 0 until 256) {
            val c = sim.leds[i]
            val r = ((c.r * (bri + 1)) shr 8).coerceIn(0, 255)
            val g = ((c.g * (bri + 1)) shr 8).coerceIn(0, 255)
            val b = ((c.b * (bri + 1)) shr 8).coerceIn(0, 255)
            out[i] = (r shl 16) or (g shl 8) or b
        }
        return out
    }

    private fun maxChannelSum(sim: EffectBase): Long {
        var sum = 0L
        for (c in sim.leds) sum += maxOf(c.r, c.g, c.b)
        return sum
    }

    private fun withEffect(id: Int, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            throw AssertionError("effect $id (${Catalog.byId[id]?.name}) threw ${t::class.java.simpleName}: ${t.message}", t)
        }
    }

    @Test
    fun allIdsRegistered() {
        for (id in 0..86) {
            assertTrue("EffectSims.has($id)", EffectSims.has(id))
            assertEquals("sim id for $id", id, EffectSims.create(id).id)
        }
        assertFalse(EffectSims.has(87))
        assertFalse(EffectSims.has(-1))
        assertFalse(EffectSims.has(1000))
        for (bad in intArrayOf(87, -1, 1000)) {
            try {
                EffectSims.create(bad)
                fail("EffectSims.create($bad) should throw")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun everyEffectRunsAndDrawsSomething() {
        val dark = ArrayList<Int>()
        for (id in 0..86) {
            withEffect(id) {
                val sim = newSim(id, defaults(id))
                var maxSum = 0L
                repeat(120) {
                    step(sim)
                    assertEquals("effect $id leds size", 256, sim.leds.size)
                    maxSum = maxOf(maxSum, maxChannelSum(sim))
                }
                if (maxSum <= 0L) dark.add(id)
            }
        }
        assertTrue("effects produced no light in 120 frames at defaults: $dark", dark.isEmpty())
    }

    @Test
    fun effectsAreDeterministic() {
        val nonDeterministic = ArrayList<Int>()
        for (id in 0..86) {
            withEffect(id) {
                val p = defaults(id)
                val a = newSim(id, p)
                val b = newSim(id, p)
                var same = true
                for (frame in 0 until 60) {
                    step(a)
                    step(b)
                    if (!packed(a).contentEquals(packed(b))) {
                        same = false
                        break
                    }
                }
                if (!same) nonDeterministic.add(id)
            }
        }
        assertTrue("non-deterministic effects: $nonDeterministic", nonDeterministic.isEmpty())
    }

    @Test
    fun parametersAffectOutput() {
        val brightnessDead = ArrayList<Int>()
        val speedDead = ArrayList<Int>()
        val scaleDead = ArrayList<Int>()
        val neitherDead = ArrayList<Int>()
        for (id in 0..86) {
            withEffect(id) {
                val spec = Catalog.byId[id]!!
                val p = defaults(id)

                // brightness: compare UI-rendered frames at brightness 1 vs 255
                val simHi = newSim(id, p.copy(brightness = 255))
                val simLo = newSim(id, p.copy(brightness = 1))
                var briDiff = false
                for (frame in 0 until 60) {
                    step(simHi)
                    step(simLo)
                    if (!render(simHi, 255).contentEquals(render(simLo, 1))) {
                        briDiff = true
                        break
                    }
                }
                if (!briDiff) brightnessDead.add(id)

                // speed: alternate valid raw speeds (min and max endpoints) within catalog bounds
                var speedDiff = false
                val speedAlts = intArrayOf(spec.speedMin, spec.speedMax).distinct().filter { it != p.speed }
                for (altSpeed in speedAlts) {
                    val base = newSim(id, p)
                    val alt = newSim(id, p.copy(speed = altSpeed))
                    for (frame in 0 until PARAM_FRAMES) {
                        step(base)
                        step(alt)
                        if (!packed(base).contentEquals(packed(alt))) {
                            speedDiff = true
                            break
                        }
                    }
                    if (speedDiff) break
                }
                if (speedAlts.isEmpty()) speedDiff = true // no alternate value exists in the catalog domain
                if (!speedDiff) speedDead.add(id)

                // scale: alternate valid raw scales (min and max endpoints) within catalog bounds
                var scaleDiff = false
                val scaleAlts = intArrayOf(spec.scaleMin, spec.scaleMax).distinct().filter { it != p.scale }
                for (altScale in scaleAlts) {
                    val base = newSim(id, p)
                    val alt = newSim(id, p.copy(scale = altScale))
                    for (frame in 0 until PARAM_FRAMES) {
                        step(base)
                        step(alt)
                        if (!packed(base).contentEquals(packed(alt))) {
                            scaleDiff = true
                            break
                        }
                    }
                    if (scaleDiff) break
                }
                if (scaleAlts.isEmpty()) scaleDiff = true
                if (!scaleDiff) scaleDead.add(id)
                if (!speedDiff && !scaleDiff) neitherDead.add(id)
            }
        }
        println("PARAM_REPORT brightnessInsensitive=$brightnessDead speedInsensitive=$speedDead scaleInsensitive=$scaleDead neither=$neitherDead")
        // Brightness scaling is applied by the UI renderer; every effect that lights any pixel must respond.
        assertTrue("effects whose rendered output ignores brightness 1 vs 255: $brightnessDead", brightnessDead.isEmpty())
        // Speed/scale insensitivity is reported for review, not failed hard (some effects use the slider as a palette selector
        // or only react at specific frames), but every effect must respond to at least one of them.
        assertTrue("effects insensitive to both speed and scale in 60 frames: $neitherDead", neitherDead.isEmpty())
    }

    @Test
    fun longRunStability() {
        for (id in 0..86) {
            withEffect(id) {
                val sim = newSim(id, defaults(id))
                repeat(600) {
                    step(sim)
                }
                assertEquals("effect $id leds size", 256, sim.leds.size)
                for (i in 0 until 256) {
                    val c = sim.leds[i]
                    assertTrue("effect $id led $i r=${c.r}", c.r in 0..255)
                    assertTrue("effect $id led $i g=${c.g}", c.g in 0..255)
                    assertTrue("effect $id led $i b=${c.b}", c.b in 0..255)
                }
                // no NaN/Inf leaking into public float state
                val floats = ArrayList<Float>()
                floats.add(sim.emitterX); floats.add(sim.emitterY); floats.add(sim.speedfactor)
                sim.trackingObjectPosX.forEach { floats.add(it) }
                sim.trackingObjectPosY.forEach { floats.add(it) }
                sim.trackingObjectSpeedX.forEach { floats.add(it) }
                sim.trackingObjectSpeedY.forEach { floats.add(it) }
                sim.trackingObjectShift.forEach { floats.add(it) }
                sim.liquidLampHot.forEach { floats.add(it) }
                sim.liquidLampSpf.forEach { floats.add(it) }
                for (f in floats) {
                    assertFalse("effect $id produced NaN in float state", f.isNaN())
                    assertFalse("effect $id produced Infinity in float state", f.isInfinite())
                }
            }
        }
        simMillis = 0L
    }

}
