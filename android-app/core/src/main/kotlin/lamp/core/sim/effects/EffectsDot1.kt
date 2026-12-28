package lamp.core.sim.effects

import lamp.core.sim.*

// Firmware reference: gunner47_v2, 1778b98f26026003725ee71d3d84d242b0dfdc9d.
// SIMPLIFIED: the optional selectedSettings random-preset branch is not exposed
// by EffectBase. The routines below use the supplied speed and scale.
// FastLed.kt defines LINEARBLEND=1 and defaults to LINEARBLEND.

// Fire 2021: SottNick, based on Stepko's Fire. effects.ino:8869.
class Sim019_Fire2021 : EffectBase(19) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100
            deltaValue = (scale * 0.0899).toInt()
            curPalette = if (deltaValue == 3 || deltaValue == 4)
                palette_arr[deltaValue] else firePalettes[deltaValue]
            deltaValue = ((((scale.toLong() - 1L) and 0xffffffffL) % 11L) + 1L).toInt()
            if ((speed and 1) != 0) {
                ff_x = speed
                deltaHue2 = 4
            } else {
                speedfactor = if (deltaValue > 4)
                    (0.4 * (deltaValue - 4) + 4).toFloat() else deltaValue.toFloat()
                val f = speedfactor.toDouble()
                ff_x = kotlin.math.floor(speed * 64.0 /
                    (0.1686 * f * f * f - 1.162 * f * f + 3.6694 * f + 56.394) + 0.5).toInt()
                deltaHue2 = deltaValue
            }
            ff_x = ff_x.coerceIn(1, 255)
            step = map(ff_x * ff_x, 1, 65025, (deltaHue2 - 1) / 2 + 1,
                deltaHue2 * 18 + 44).toInt() and 255
            pcnt = map(step, 1, 255, 20, 128).toInt() and 255
            deltaValue = (0.7 * deltaValue * deltaValue + 31.3).toInt() and 255
            deltaHue2 = (0.7 * deltaHue2 * deltaHue2 + 31.3).toInt() and 255
        }
        ff_y = (ff_y + step) and 65535
        for (x in 0 until 16) for (y in 0 until 16) {
            var bri = inoise8(x * deltaValue, (y * deltaHue2 - ff_y) and 65535, ff_z) -
                y * (255 / 16)
            val col = bri and 255
            if (bri < 0) bri = 0
            if (bri != 0) bri = (256.0 - bri * 0.2).toInt()
            nblend(leds[XY(x, y)], ColorFromPalette(curPalette, col, bri and 255), pcnt)
        }
        if (random8() == 0) ff_z = (ff_z + 1) and 65535
    }
}

// Pacifica: Mark Kriegsman & Mary Corey March; firmware adaptation kostyamat.
class Sim020_Pacific : EffectBase(20) {
    private var ci1 = 0
    private var ci2 = 0
    private var ci3 = 0
    private var ci4 = 0
    private var lastMs = 0L

    private fun ocean(vararg colors: Int) = CRGBPalette16(Array(colors.size) { i ->
        val c = colors[i]
        CRGB(c ushr 16, (c ushr 8) and 255, c and 255)
    })
    private val p1 = ocean(
        0x000507,0x000409,0x00030B,0x00030D,0x000210,0x000212,0x000114,0x000117,
        0x000019,0x00001C,0x000026,0x000031,0x00003B,0x000046,0x14554B,0x28AA50)
    private val p2 = ocean(
        0x000507,0x000409,0x00030B,0x00030D,0x000210,0x000212,0x000114,0x000117,
        0x000019,0x00001C,0x000026,0x000031,0x00003B,0x000046,0x0C5F52,0x19BE5F)
    private val p3 = ocean(
        0x000208,0x00030E,0x000514,0x00061A,0x000820,0x000927,0x000B2D,0x000C33,
        0x000E39,0x001040,0x001450,0x001860,0x001C70,0x002080,0x1040BF,0x2060FF)

    // effects.ino:7766, pacifica_one_layer.
    private fun layer(p: CRGBPalette16, start: Int, waveScale: Int, bri: Int, offset: Int) {
        var ci = start
        var wave = offset and 65535
        val half = waveScale / 2 + 20
        for (px in leds) {
            wave = (wave + 250) and 65535
            val cs = scale16(sin16(wave) + 32768, half) + half
            ci = (ci + cs) and 65535
            val index = scale16(sin16(ci) + 32768, 240)
            px.addInPlace(ColorFromPalette(p, index, bri, LINEARBLEND))
        }
    }
    // effects.ino:7784, pacifica_add_whitecaps; getAverageLight: pixeltypes.h:463.
    private fun caps() {
        val base = beatsin8(9, 55, 65)
        var wave = beat8(7)
        for (px in leds) {
            val threshold = scale8(sin8(wave), 20) + base
            wave = (wave + 7) and 255
            val light = scale8(px.r, 85) + scale8(px.g, 85) + scale8(px.b, 85)
            if (light > threshold) {
                val over = light - threshold
                val twice = qadd8(over, over)
                px.addRGB(over, twice, qadd8(twice, twice))
            }
        }
    }
    // effects.ino:7802, pacifica_deepen_colors; FastLED operator|= is channel max.
    private fun deepen() {
        for (px in leds) {
            px.b = maxOf(scale8(px.b, 145), 7)
            px.g = maxOf(scale8(px.g, 200), 5)
            px.r = maxOf(px.r, 2)
        }
    }
    override fun draw() {
        // The firmware pacificRoutine has no loadingFlag reset.
        val ms = millis().toLong() and 0xffffffffL
        val delta = (ms - lastMs) and 0xffffffffL
        lastMs = ms
        val sf1 = beatsin16(3, 179, 269)
        val sf2 = beatsin16(4, 179, 269)
        val divisor = map(speed, 1, 255, 620, 60).toLong()
        val d1 = ((delta * sf1) and 0xffffffffL) / divisor
        val d2 = ((delta * sf2) and 0xffffffffL) / divisor
        val d21 = ((d1 + d2) and 0xffffffffL) / 2L
        ci1 = (ci1 + d1 * beatsin88(1011, 10, 13)).toInt() and 65535
        ci2 = (ci2 - d21 * beatsin88(777, 8, 11)).toInt() and 65535
        ci3 = (ci3 - d1 * beatsin88(501, 5, 7)).toInt() and 65535
        ci4 = (ci4 - d2 * beatsin88(257, 4, 6)).toInt() and 65535
        fill_solid(leds, leds.size, CRGB(2, 6, 10))
        layer(p1, ci1, beatsin16(3, 11*256, 14*256), beatsin8(10, 70, 130), -beat16(301))
        layer(p2, ci2, beatsin16(4, 6*256, 9*256), beatsin8(17, 40, 80), beat16(401))
        layer(p3, ci3, 6*256, beatsin8(9, 10, 38), -beat16(503))
        layer(p3, ci4, 5*256, beatsin8(8, 10, 28), beat16(601))
        caps()
        deepen()
        blurScreen(20)
    }
}

// Shadows, vvip-68. effects.ino:6148.
class Sim021_Shadows : EffectBase(21) {
    private var pseudoTime = 0
    private var lastMillis16 = 0
    private var startHue16 = 0
    override fun draw() {
        // The loadingFlag block is commented out in the firmware.
        val sat = beatsin88(87, 220, 250)
        val depth = beatsin88(341, 96, 224)
        val thetaInc = beatsin88(203, 25 * 256, 40 * 256)
        val mult = beatsin88(map(speed, 1, 255, 100, 255).toInt(), 32,
            map(speed, 1, 255, 60, 255).toInt())
        var h = startHue16
        val hueInc = beatsin88(113, 1, 3000)
        val ms = millis().toInt() and 65535
        val dt = (ms - lastMillis16) and 65535
        val eb = (scale * 2.55).toInt() and 255
        lastMillis16 = ms
        pseudoTime = (pseudoTime + dt * mult) and 65535
        startHue16 = (startHue16 + dt * beatsin88(400, 5, 9)) and 65535
        var theta = pseudoTime
        val low = map(eb, 32, 255, 32, 125).toInt() and 255
        val high = map(eb, 32, 255, 125, 250).toInt() and 255
        for (i in leds.indices) {
            h = (h + hueInc) and 65535
            theta = (theta + thetaInc) and 65535
            val b16 = sin16(theta) + 32768
            val bri16 = (b16 * b16) ushr 16
            val bri8 = ((bri16 * depth) ushr 16) + 255 - depth
            val color = CRGB(CHSV(h ushr 8, sat, map8(bri8, low, high)))
            nblend(leds[leds.lastIndex - i], color, 64)
        }
    }
}

// DNA spiral: Yaroslaw Turbin (ldirko), adapted by kostyamat. effects.ino:6237.
class Sim022_DNA : EffectBase(22) {
    // effects.ino:6219, wu_pixel by u/sutaburosu. The coordinates are 8.8 fixed point.
    private fun wu(x: Int, y: Int, color: CRGB) {
        val xx = x and 255
        val yy = y and 255
        for (i in 0..3) {
            val dx = i and 1
            val dy = i ushr 1
            val a = if (dx == 0) 255 - xx else xx
            val b = if (dy == 0) 255 - yy else yy
            val w = (a * b + a + b) ushr 8
            val xy = XY((x ushr 8) + dx, (y ushr 8) + dy) and 65535
            if (xy < leds.size) leds[xy].addRGB((color.r * w) ushr 8,
                (color.g * w) ushr 8, (color.b * w) ushr 8)
        }
    }
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            step = map8(speed, 10, 60)
            hue = scale
            deltaHue = if (hue > 50) 1 else 0
            if (deltaHue != 0) hue = (101 - hue) and 255
            hue = (255 - map(51 - hue, 1, 50, 0, 255).toInt()) and 255
        }
        val mn = (255.0 / 13.8).toFloat()
        fadeToBlackBy(leds, leds.size, step)
        val ms = millis().toInt() and 65535
        // Both firmware branches have identical ranges on a 16x16 matrix.
        for (i in 0 until 16) {
            val x = beatsin16(step, 0, 15 * 256, 0, (i * 3000) and 65535)
            val y = i * 256
            val x1 = beatsin16(step, 0, 15 * 256, 0, (i * 3000 + 32768) and 65535)
            val h = (ms / 29 + i * 255 / 15) and 255
            val b0 = beatsin8(step, 60, 255, 0, (i * mn).toInt() and 255)
            val b1 = beatsin8(step, 60, 255, 0, (i * mn + 128f).toInt() and 255)
            val c0 = CRGB(CHSV(h, 255, qadd8(hue, b0)))
            val c1 = CRGB(CHSV((h + 128) and 255, 255, qadd8(hue, b1)))
            if (deltaHue != 0) {
                wu(y, x, c0)
                wu(y, x1, c1)
            } else {
                wu(x, y, c0)
                wu(x1, y, c1)
            }
        }
        blurScreen(16)
    }
}

// effects.ino:3760-3902: Vector2<float>; operations used by flock.
// Vector/vector arithmetic uses float; firmware scalar operators take double.
private class Dot1Vec(var x: Float = 0f, var y: Float = 0f) {
    fun plus(v: Dot1Vec) = Dot1Vec(x + v.x, y + v.y)
    fun minus(v: Dot1Vec) = Dot1Vec(x - v.x, y - v.y)
    fun add(v: Dot1Vec) { x += v.x; y += v.y }
    fun sub(v: Dot1Vec) { x -= v.x; y -= v.y }
    fun mul(s: Double) { x = (x * s).toFloat(); y = (y * s).toFloat() }
    fun div(s: Double) { x = (x / s).toFloat(); y = (y / s).toFloat() }
    fun magSq(): Float = x * x + y * y
    fun mag(): Float = kotlin.math.sqrt(magSq())
    fun dist(v: Dot1Vec): Float = v.minus(this).mag()
    fun normalize() {
        if (mag() != 0f) mul(1.0 / mag())
    }
    fun limit(m: Float) {
        if (magSq() > m * m) {
            normalize()
            mul(m.toDouble())
        }
    }
}

// effects.ino:3911-4105, 4129-4134: Boid (Daniel Shiffman; Aurora/SottNick/kDn).
private class Dot1Boid(val vel: Dot1Vec = Dot1Vec()) {
    val pos = Dot1Vec()
    private val acc = Dot1Vec()
    var maxSpeed = 1.5f
    var maxForce = .05f
    var separation = 4f
    var neighbour = 8f
    var enabled = true

    fun applyForce(v: Dot1Vec) = acc.add(v)

    fun repel(obstacle: Dot1Vec, radius: Float) {
        val future = pos.plus(vel)
        val d = obstacle.minus(future).mag()
        if (d <= radius) {
            val r = pos.minus(obstacle)
            r.normalize()
            if (d != 0f) {
                r.normalize()
                r.mul((maxForce * 7f).toDouble())
                if (r.mag() < 0f) r.y = 0f
            }
            applyForce(r)
        }
    }
    private fun separate(all: Array<Dot1Boid>): Dot1Vec {
        val steer = Dot1Vec()
        var count = 0
        for (other in all) {
            if (!other.enabled) continue
            val d = pos.dist(other.pos)
            if (d > 0f && d < separation) {
                val diff = pos.minus(other.pos)
                diff.normalize()
                diff.div(d.toDouble())
                steer.add(diff)
                count++
            }
        }
        if (count > 0) steer.div(count.toDouble())
        if (steer.mag() > 0f) {
            steer.normalize()
            steer.mul(maxSpeed.toDouble())
            steer.sub(vel)
            steer.limit(maxForce)
        }
        return steer
    }
    private fun align(all: Array<Dot1Boid>): Dot1Vec {
        val sum = Dot1Vec()
        var count = 0
        for (other in all) {
            if (!other.enabled) continue
            val d = pos.dist(other.pos)
            if (d > 0f && d < neighbour) {
                sum.add(other.vel)
                count++
            }
        }
        if (count == 0) return Dot1Vec()
        sum.div(count.toDouble())
        sum.normalize()
        sum.mul(maxSpeed.toDouble())
        val steer = sum.minus(vel)
        steer.limit(maxForce)
        return steer
    }
    private fun seek(target: Dot1Vec): Dot1Vec {
        val desired = target.minus(pos)
        desired.normalize()
        desired.mul(maxSpeed.toDouble())
        val steer = desired.minus(vel)
        steer.limit(maxForce)
        return steer
    }
    private fun cohesion(all: Array<Dot1Boid>): Dot1Vec {
        val sum = Dot1Vec()
        var count = 0
        for (other in all) {
            if (!other.enabled) continue
            val d = pos.dist(other.pos)
            if (d > 0f && d < neighbour) {
                sum.add(other.pos)
                count++
            }
        }
        if (count == 0) return Dot1Vec()
        sum.div(count.toDouble())
        return seek(sum)
    }
    fun run(all: Array<Dot1Boid>) {
        val s = separate(all)
        val a = align(all)
        val c = cohesion(all)
        s.mul(1.5)
        a.mul(1.0)
        c.mul(1.0)
        applyForce(s)
        applyForce(a)
        applyForce(c)
        vel.add(acc)
        vel.limit(maxSpeed)
        pos.add(vel)
        acc.mul(0.0)
    }
    fun wrapBorders() {
        if (pos.x < 0f) pos.x = 15f
        if (pos.y < 0f) pos.y = 15f
        if (pos.x >= 16f) pos.x = 0f
        if (pos.y >= 16f) pos.y = 0f
    }
}

// effects.ino:4202-4295: flockRoutine and its persistent state.
private class Dot1Flock(private val withPredator: Boolean) {
    private val boids = Array(10) { Dot1Boid() }
    private var predator = Dot1Boid()
    private val wind = Dot1Vec()
    private var present = true
    private var lastHueMs = -1L
    private var lastPredatorSec = -1

    // effects.ino:3937-3943, Boid::randomf / mapfloat.
    private fun randomVelocity(next255: () -> Int) = next255().toFloat() / 255f - .5f

    private fun newBoid(next255: () -> Int): Dot1Boid {
        // SIMPLIFIED: C++ does not specify evaluation order of the two
        // randomf() arguments. Use source order (x,y).
        return Dot1Boid(Dot1Vec(randomVelocity(next255), randomVelocity(next255)))
    }

    fun reset(speed: Int, next255: () -> Int, predatorCoin: () -> Boolean) {
        for (i in boids.indices) {
            val b = newBoid(next255)
            b.maxSpeed = (.380 * speed / 127.0 + .380 / 2).toFloat()
            b.maxForce = (.015 * speed / 127.0 + .015 / 2).toFloat()
            boids[i] = b
        }
        present = withPredator && predatorCoin()
        predator = newBoid(next255)
        predator.maxSpeed = (.385 * speed / 127.0 + .385 / 2).toFloat()
        predator.maxForce = (.020 * speed / 127.0 + .020 / 2).toFloat()
        predator.neighbour = 8f
        predator.separation = 0f
    }

    fun frame(
        speed: Int, h: Int, palette: CRGBPalette16,
        next255: () -> Int, clockMs: () -> Long,
        pixel: (Float, Float, CRGB) -> Unit
    ): Int {
        var applyWind = next255() > 240
        if (applyWind) {
            wind.x = (randomVelocity(next255) * .015 * speed / 127.0 + .015 / 2).toFloat()
            wind.y = (randomVelocity(next255) * .015 * speed / 127.0 + .015 / 2).toFloat()
        }
        val color = ColorFromPalette(palette, h and 255)
        for (b in boids) {
            if (present) b.repel(predator.pos, 10f)
            b.run(boids)
            b.wrapBorders()
            pixel(b.pos.x, b.pos.y, color)
            if (applyWind) {
                b.applyForce(wind)
                applyWind = false
            }
        }
        if (present) {
            predator.run(boids)
            predator.wrapBorders()
            pixel(predator.pos.x, predator.pos.y, ColorFromPalette(palette, (h + 128) and 255))
        }

        // FastLED/lib8tion.h:975-981, 1050-1076, 1123-1126.
        val now = clockMs() and 0xffffffffL
        if (lastHueMs < 0L) lastHueMs = now
        var nextHue = h
        if (((now - lastHueMs) and 0xffffffffL) >= 333L) {
            lastHueMs = now
            nextHue = (h + 1) and 255
        }
        val sec = (((clockMs() and 0xffffffffL) / 1000L).toInt() and 65535)
        if (lastPredatorSec < 0) lastPredatorSec = sec
        if (((sec - lastPredatorSec) and 65535) >= 30) {
            lastPredatorSec = sec
            present = withPredator && !present
        }
        return nextHue
    }
}

class Sim023_Flock : EffectBase(23) {
    private val flock = Dot1Flock(false)
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100
            setCurrentPalette()
            flock.reset(speed, { random(0, 255).toInt() }, { random8(2) != 0 })
        }
        blurScreen(15)
        dimAll(255 - (((scale.toLong() - 1L) and 0xffffffffL) % 11L).toInt() * 3)
        hue = flock.frame(speed, hue, curPalette, { random(0, 255).toInt() },
            { millis().toLong() }) { x, y, c -> drawPixelXYF(x, y, c) }
    }
}

class Sim024_FlockPredator : EffectBase(24) {
    private val flock = Dot1Flock(true)
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100
            setCurrentPalette()
            flock.reset(speed, { random(0, 255).toInt() }, { random8(2) != 0 })
        }
        blurScreen(15)
        dimAll(255 - (((scale.toLong() - 1L) and 0xffffffffL) % 11L).toInt() * 3)
        hue = flock.frame(speed, hue, curPalette, { random(0, 255).toInt() },
            { millis().toLong() }) { x, y, c -> drawPixelXYF(x, y, c) }
    }
}

// butterflysRoutine, effects.ino:1950-2131 (SottNick).
private fun EffectBase.dot1Butterflies(colored: Boolean) {
    val wings = (speed and 1) != 0
    val x = trackingObjectPosX
    val y = trackingObjectPosY
    val vx = trackingObjectSpeedX
    val vy = trackingObjectSpeedY
    val shift = trackingObjectShift
    val h = trackingObjectHue
    val state = trackingObjectState

    if (loadingFlag) {
        loadingFlag = false
        speedfactor = speed.toFloat() / 2048f + 0.001f
        deltaValue = if (colored) minOf(scale, 100) else 20
        for (i in 0 until 100) {
            x[i] = random8(16).toFloat()
            y[i] = random8(16).toFloat()
            vx[i] = 0f
            vy[i] = 0f
            shift[i] = 0f
            h[i] = if (colored) random8() else 255
            state[i] = 255
        }
        hue = if (scale != 1) (((scale - 1).toFloat() * 2.6).toInt() and 255) else random8()
        if (scale == 100) {
            hue2 = 170
            hue = 31
        } else {
            hue2 = 255
        }
    }
    if (wings && colored) dimAll(35) else clear()
    step = (step + 1) and 255
    if (step >= deltaValue) step = 0

    for (i in 0 until deltaValue) {
        x[i] += vx[i] * speedfactor
        y[i] += vy[i] * speedfactor
        if (x[i] < 0f) x[i] = 15f + x[i]
        if (x[i] > 15f) x[i] = x[i] + 1f - 16f
        if (y[i] < 0f) {
            y[i] = -y[i]
            vy[i] = -vy[i]
        }
        if (y[i] > 15f) {
            y[i] = 30f - y[i]
            vy[i] = -vy[i]
        }

        val maxspeed = kotlin.math.abs(vx[i]) + kotlin.math.abs(vy[i])
        if (maxspeed == kotlin.math.abs(vx[i] + vy[i])) {
            if (vx[i] > 0f) {
                vx[i] += shift[i]
                if (vx[i] > maxspeed) {
                    vx[i] = maxspeed + maxspeed - vx[i]
                    vy[i] = vx[i] - maxspeed
                } else {
                    vy[i] = maxspeed - kotlin.math.abs(vx[i])
                }
            } else {
                vx[i] -= shift[i]
                if (vx[i] + maxspeed < 0f) {
                    vx[i] = 0f - vx[i] - maxspeed - maxspeed
                    vy[i] = maxspeed - kotlin.math.abs(vx[i])
                } else {
                    vy[i] = kotlin.math.abs(vx[i]) - maxspeed
                }
            }
        } else {
            if (vx[i] > 0f) {
                vx[i] -= shift[i]
                if (vx[i] > maxspeed) {
                    vx[i] = maxspeed + maxspeed - vx[i]
                    vy[i] = maxspeed - vx[i]
                } else {
                    vy[i] = kotlin.math.abs(vx[i]) - maxspeed
                }
            } else {
                vx[i] += shift[i]
                if (vx[i] + maxspeed < 0f) {
                    vx[i] = 0f - vx[i] - maxspeed - maxspeed
                    vy[i] = 0f - vx[i] - maxspeed
                } else {
                    vy[i] = maxspeed - kotlin.math.abs(vx[i])
                }
            }
        }

        if (state[i] == 255) {
            if (step == i && random8(2) == 0) {
                state[i] = random8(220, 244)
                vx[i] = random8(101).toFloat() / 20f + 1f
                if (random8(2) == 0) vx[i] = -vx[i]
                vy[i] = random8(101).toFloat() / 20f + 1f
                if (random8(2) == 0) vy[i] = -vy[i]
                val limit = ((kotlin.math.abs(vx[i]) + kotlin.math.abs(vy[i])) * 20f + 2f).toInt() and 255
                shift[i] = random8(limit).toFloat() / 200f
                if (random8(2) == 0) shift[i] = -shift[i]
            }
        } else {
            if (step == i) state[i] = (state[i] + 1) and 255
            val tmp = 255 - state[i]
            if (tmp == 0 || (((x[i] * tmp).toInt() and 65535) % tmp == 0 &&
                            ((y[i] * tmp).toInt() and 65535) % tmp == 0)) {
                // C round() rounds halves away from zero.
                x[i] = (x[i].toDouble() + if (x[i] >= 0f) 0.5 else -0.5).toInt().toFloat()
                y[i] = (y[i].toDouble() + if (y[i] >= 0f) 0.5 else -0.5).toInt().toFloat()
                vx[i] = 0f
                vy[i] = 0f
                shift[i] = 0f
                state[i] = 255
            }
        }
        val value = if (!wings) state[i] else if (state[i] == 255) 255 else 128 + random8(2) * 111
        drawPixelXYF(x[i], y[i], CHSV(h[i], 255, value))
    }

    if (colored) {
        for (i in 0 until deltaValue) {
            if (state[i] == 255) drawPixelXY(x[i].toInt(), y[i].toInt(), CHSV(h[i], 255, state[i]))
        }
    } else {
        if (scale == 1) {
            deltaHue = (deltaHue + 1) and 255
            if (deltaHue == 0) hue = (hue + 1) and 255
        }
        for (p in leds) p.setHSV(hue, hue2, 255 - p.r)
    }
}

class Sim025_Butterflies : EffectBase(25) {
    override fun draw() = dot1Butterflies(true)
}

class Sim026_ButterfliesLamp : EffectBase(26) {
    override fun draw() = dot1Butterflies(false)
}

private const val Dot1SnakeSide = 16
private const val Dot1SnakeLength = 8

// effects.ino:6319,7703. Scale-1U is unsigned on the ESP before promotion.
private fun dot1SnakeObjectCount(scale: Int): Int {
    val capacity = Dot1SnakeSide * 2
    val n = ((((scale - 1).toLong() and 0xffffffffL) / 99.0 *
        (capacity - 1) + 1.0).toInt() and 255)
    return minOf(n, capacity)
}

// effects.ino:6347,6380,6413: ESP long is signed 32-bit even on a 64-bit JVM.
private fun LongArray.dot1PushTurn(i: Int, bits: Int) {
    this[i] = ((this[i].toInt() shl 2) or bits).toLong()
}

// snakesRoutine, effects.ino:6306, SottNick.
class Sim027_Snakes : EffectBase(27) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            speedfactor = speed.toFloat() / 555.0f + 0.001f
            enlargedObjectNUM = dot1SnakeObjectCount(scale)
            for (i in 0 until enlargedObjectNUM) {
                enlargedObjectTime[i] = 0L
                trackingObjectPosX[i] = random8(Dot1SnakeSide).toFloat()
                trackingObjectPosY[i] = random8(Dot1SnakeSide).toFloat()
                trackingObjectSpeedX[i] = ((255.0 + random8()) / 255.0).toFloat()
                trackingObjectSpeedY[i] = 0f
                trackingObjectHue[i] = random8()
                trackingObjectState[i] = random8(4)
            }
        }
        clear()
        for (i in 0 until enlargedObjectNUM) {
            trackingObjectSpeedY[i] += trackingObjectSpeedX[i] * speedfactor
            if (trackingObjectSpeedY[i] >= 1f) {
                trackingObjectSpeedY[i] -= trackingObjectSpeedY[i].toInt().toFloat()
                if (random8(9) == 0) {
                    if (random8(2) != 0) {
                        enlargedObjectTime.dot1PushTurn(i, 1)
                        when (trackingObjectState[i]) {
                            2 -> { trackingObjectState[i] = 1; down(i) }
                            3 -> { trackingObjectState[i] = 0; up(i) }
                            0 -> { trackingObjectState[i] = 2; left(i) }
                            1 -> { trackingObjectState[i] = 3; right(i) }
                        }
                    } else {
                        enlargedObjectTime.dot1PushTurn(i, 3)
                        when (trackingObjectState[i]) {
                            3 -> { trackingObjectState[i] = 1; down(i) }
                            2 -> { trackingObjectState[i] = 0; up(i) }
                            1 -> { trackingObjectState[i] = 2; left(i) }
                            0 -> { trackingObjectState[i] = 3; right(i) }
                        }
                    }
                } else {
                    enlargedObjectTime.dot1PushTurn(i, 0)
                    when (trackingObjectState[i]) {
                        1 -> down(i)
                        0 -> up(i)
                        2 -> left(i)
                        3 -> right(i)
                    }
                }
            }
            var dx = when (trackingObjectState[i]) { 2 -> 1; 3 -> -1; else -> 0 }
            var dy = when (trackingObjectState[i]) { 1 -> 1; 0 -> -1; else -> 0 }
            var temp = enlargedObjectTime[i].toInt()
            var x = trackingObjectPosX[i].toInt() and 255
            var y = trackingObjectPosY[i].toInt() and 255
            val part = trackingObjectSpeedY[i]
            val h = trackingObjectHue[i]
            leds[XY(x, y)].plusAssign(CHSV(h, 255, (part * 255f).toInt() and 255))
            for (m in 0 until Dot1SnakeLength) {
                x = (Dot1SnakeSide + x + dx) % Dot1SnakeSide
                y = (Dot1SnakeSide + y + dy) % Dot1SnakeSide
                leds[XY(x, y)].plusAssign(CHSV((h + (m + part) * 4f).toInt() and 255, 255, 255))
                if ((temp and 1) != 0) {
                    temp = temp shr 1
                    if ((temp and 1) != 0) {
                        if (dx == 0) { dx = -dy; dy = 0 } else { dy = dx; dx = 0 }
                    } else {
                        if (dx == 0) { dx = dy; dy = 0 } else { dy = -dx; dx = 0 }
                    }
                    temp = temp shr 1
                } else {
                    temp = temp shr 2
                }
            }
            x = (Dot1SnakeSide + x + dx) % Dot1SnakeSide
            y = (Dot1SnakeSide + y + dy) % Dot1SnakeSide
            leds[XY(x, y)].plusAssign(
                CHSV((h + (Dot1SnakeLength + part) * 4f).toInt() and 255,
                    255, ((1f - part) * 255f).toInt() and 255)
            )
        }
    }

    // Repeated wrapped head moves, snakesRoutine, effects.ino:6351-6437.
    private fun down(i: Int) {
        trackingObjectPosY[i] = if (trackingObjectPosY[i] == 0f)
            (Dot1SnakeSide - 1).toFloat() else trackingObjectPosY[i] - 1f
    }
    private fun up(i: Int) {
        trackingObjectPosY[i] = if (trackingObjectPosY[i] >= Dot1SnakeSide - 1)
            0f else trackingObjectPosY[i] + 1f
    }
    private fun left(i: Int) {
        trackingObjectPosX[i] = if (trackingObjectPosX[i] == 0f)
            (Dot1SnakeSide - 1).toFloat() else trackingObjectPosX[i] - 1f
    }
    private fun right(i: Int) {
        trackingObjectPosX[i] = if (trackingObjectPosX[i] >= Dot1SnakeSide - 1)
            0f else trackingObjectPosX[i] + 1f
    }
}

class Sim028_Nexus : EffectBase(28) {
    // effects.ino:7667, nexusReset.
    private fun dot1NexusReset(i: Int) {
        trackingObjectHue[i] = random8()
        trackingObjectState[i] = random8(4)
        trackingObjectSpeedX[i] = random8(5, 11).toFloat() / 70f + speedfactor
        when (trackingObjectState[i]) {
            1 -> {
                trackingObjectPosY[i] = Dot1SnakeSide.toFloat()
                trackingObjectPosX[i] = random8(Dot1SnakeSide).toFloat()
            }
            0 -> {
                trackingObjectPosY[i] = -1f
                trackingObjectPosX[i] = random8(Dot1SnakeSide).toFloat()
            }
            2 -> {
                trackingObjectPosX[i] = Dot1SnakeSide.toFloat()
                trackingObjectPosY[i] = random8(Dot1SnakeSide).toFloat()
            }
            3 -> {
                trackingObjectPosX[i] = -1f
                trackingObjectPosY[i] = random8(Dot1SnakeSide).toFloat()
            }
        }
    }

    // effects.ino:7692, nexusRoutine.
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            speedfactor = fmap(speed.toFloat(), 1f, 255f, 0.1f, 0.33f)
            enlargedObjectNUM = dot1SnakeObjectCount(scale)
            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosX[i] = random8(Dot1SnakeSide).toFloat()
                trackingObjectPosY[i] = random8(Dot1SnakeSide).toFloat()
                trackingObjectSpeedX[i] = random8(5, 11).toFloat() / 70f + speedfactor
                trackingObjectHue[i] = random8()
                trackingObjectState[i] = random8(4)
            }
            deltaValue = (255 - map(speed, 1, 255, 11, 33).toInt()) and 255
        }
        dimAll(deltaValue)
        for (i in 0 until enlargedObjectNUM) {
            when (trackingObjectState[i]) {
                1 -> {
                    trackingObjectPosY[i] -= trackingObjectSpeedX[i]
                    if (trackingObjectPosY[i] <= -1f) dot1NexusReset(i)
                }
                0 -> {
                    trackingObjectPosY[i] += trackingObjectSpeedX[i]
                    if (trackingObjectPosY[i] >= Dot1SnakeSide) dot1NexusReset(i)
                }
                2 -> {
                    trackingObjectPosX[i] -= trackingObjectSpeedX[i]
                    if (trackingObjectPosX[i] <= -1f) dot1NexusReset(i)
                }
                3 -> {
                    trackingObjectPosX[i] += trackingObjectSpeedX[i]
                    if (trackingObjectPosX[i] >= Dot1SnakeSide) dot1NexusReset(i)
                }
            }
            drawPixelXYF(trackingObjectPosX[i], trackingObjectPosY[i], CHSV(trackingObjectHue[i], 255, 255))
        }
    }
}
