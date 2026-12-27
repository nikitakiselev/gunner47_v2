package lamp.core.sim.effects

import lamp.core.sim.*
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * EffectsParticles.kt — particle / point-based effects of gunner47 v2 firmware:
 *
 *   ID 54  Sim054_Fountain  <- starfield2Routine (effects.ino 7901-7943) + starfield2Emit (7880-7899), particlesUpdate2 (7861-7874)
 *   ID 55  Sim055_Fairy     <- fairyRoutine     (effects.ino 7969-8091) + fairyEmit     (7949-7967), particlesUpdate2
 *   ID 60  Sim060_Attract   <- attractRoutine   (effects.ino 7464-7529)
 *   ID 64  Sim064_Sparkles  <- sparklesRoutine  (effects.ino 300-328)  (fader(70) is commented out in firmware; dimAll(256-70) is used)
 *   ID 65  Sim065_Twinkles  <- twinklesRoutine  (effects.ino 4914-4967)
 *
 * Shared helper functions used here (DrawLine, drawPixelXYF, setCurrentPalette, ...) live in
 * EffectHelpers.kt (package lamp.core.sim).
 *
 * DEAD CODE from the firmware, ported at the bottom of this file as private code because the
 * firmware has it inside block comments and no effect id dispatches to it:
 *   starwarsEmit (8096-8126), fountainsDrift (8197-8221), fountainsEmit (8223-8241),
 *   sparkGen (6721-6744) + fireworksRoutine (6746-6777) with the Dot/DOTS_STORE subsystem (6519-6718).
 */

private const val AVAILABLE_BOID_COUNT = 20

// =====================================================================================
// PVector / Boid (effects.ino 3760-3966) — used by Sim055_Fairy and Sim060_Attract
// =====================================================================================

private class PVector(var x: Float = 0f, var y: Float = 0f) {
    fun copy(): PVector = PVector(x, y)

    operator fun plus(v: PVector): PVector = PVector(x + v.x, y + v.y)
    operator fun minus(v: PVector): PVector = PVector(x - v.x, y - v.y)
    operator fun times(s: Float): PVector = PVector(x * s, y * s)
    operator fun div(s: Float): PVector = PVector(x / s, y / s)

    fun length(): Float = sqrt(x * x + y * y)

    fun mag(): Float = length()

    fun magSq(): Float = x * x + y * y

    fun normalize(): PVector {
        if (length() == 0f) return this
        val k = 1.0f / length()
        x *= k
        y *= k
        return this
    }

    fun limit(max: Float) {
        if (magSq() > max * max) {
            normalize()
            x *= max
            y *= max
        }
    }
}

private class Boid {
    var location: PVector = PVector()
    var velocity: PVector = PVector()
    var acceleration: PVector = PVector()
    var maxforce: Float = 0f
    var maxspeed: Float = 0f
    var colorIndex: Int = 0
    var mass: Float = 0f

    constructor()

    // Boid(float x, float y): velocity = PVector(randomf(), randomf()) — randomf is Boid::randomf()
    constructor(x: Float, y: Float, randomf: () -> Float) {
        acceleration = PVector(0f, 0f)
        velocity = PVector(randomf(), randomf())
        location = PVector(x, y)
        maxspeed = 1.5f
        maxforce = 0.05f
    }

    fun copy(): Boid {
        val b = Boid()
        b.location = location.copy()
        b.velocity = velocity.copy()
        b.acceleration = acceleration.copy()
        b.maxforce = maxforce
        b.maxspeed = maxspeed
        b.colorIndex = colorIndex
        b.mass = mass
        return b
    }

    // Method to update location
    fun update() {
        // Update velocity
        velocity += acceleration
        // Limit speed
        velocity.limit(maxspeed)
        location += velocity
        // Reset acceleration to 0 each cycle
        acceleration *= 0f
    }

    fun applyForce(force: PVector) {
        acceleration += force
    }
}

// Boid::randomf() = mapfloat(random(0, 255), 0, 255, -.5, .5)
private fun EffectBase.boidRandomf(): Float {
    val x = random(0, 255).toFloat()
    return (x - 0f) * (0.5f - (-0.5f)) / (255f - 0f) + (-0.5f)
}

private fun constrainFloat(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v

// =====================================================================================
// Shared particle helpers (effects.ino 7861-7874, 7880-7899, 7949-7967)
// =====================================================================================

// effects.ino 7861-7874
private fun EffectBase.particlesUpdate2(i: Int) {
    // age (uint8_t ttl)
    trackingObjectState[i] = (trackingObjectState[i] - 1) and 0xFF

    // apply velocity
    trackingObjectPosX[i] += trackingObjectSpeedX[i]
    trackingObjectPosY[i] += trackingObjectSpeedY[i]
    if (trackingObjectState[i] == 0 || trackingObjectPosX[i] <= -1f || trackingObjectPosX[i] >= WIDTH.toFloat() ||
        trackingObjectPosY[i] <= -1f || trackingObjectPosY[i] >= HEIGHT.toFloat()
    )
        trackingObjectIsShift[i] = false
}

// effects.ino 7880-7899
private fun EffectBase.starfield2Emit(i: Int) {
    val h = hue
    hue = (hue + 1) and 0xFF
    if ((h and 0x01) != 0)
        hue2 = (hue2 + 1) and 0xFF

    trackingObjectPosX[i] = WIDTH * 0.5f
    trackingObjectPosY[i] = HEIGHT * 0.5f

    trackingObjectSpeedX[i] = (random8().toFloat() - 127f) / 512f
    trackingObjectSpeedY[i] = sqrt3(0.0626f - trackingObjectSpeedX[i] * trackingObjectSpeedX[i])
    if (random8(2) != 0) {
        trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
    }
    trackingObjectState[i] = random8(50, 250)
    if ((speed and 0x01) != 0)
        trackingObjectHue[i] = hue2
    else
        trackingObjectHue[i] = random8()
    trackingObjectIsShift[i] = true
}

// effects.ino 7949-7967
private fun EffectBase.fairyEmit(i: Int, boids: Array<Boid>) {
    val dh = deltaHue
    deltaHue = (deltaHue + 1) and 0xFF
    if ((dh and 0x01) != 0) {
        val h = hue
        hue = (hue + 1) and 0xFF
        if ((h and 0x01) != 0)
            hue2 = (hue2 + 1) and 0xFF
    }
    trackingObjectPosX[i] = boids[0].location.x
    trackingObjectPosY[i] = boids[0].location.y

    trackingObjectSpeedX[i] = (random8().toFloat() - 127f) / 512f
    trackingObjectSpeedY[i] = sqrt3(0.0626f - trackingObjectSpeedX[i] * trackingObjectSpeedX[i])
    if (random8(2) != 0) {
        trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
    }

    trackingObjectState[i] = random8(20, 80)
    trackingObjectHue[i] = hue2
    trackingObjectIsShift[i] = true
}

// =====================================================================================
// ID 54 — "Источник" / Fountain (starfield2Routine)
// =====================================================================================

class Sim054_Fountain : EffectBase(54) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            enlargedObjectNUM = ((scale - 1) / 99.0 * (TRACKING_OBJECT_MAX_COUNT - 1) + 1).toInt()
            if (enlargedObjectNUM > TRACKING_OBJECT_MAX_COUNT) enlargedObjectNUM = TRACKING_OBJECT_MAX_COUNT
            deltaValue = (enlargedObjectNUM / (sqrt3((CENTER_X_MAJOR * CENTER_X_MAJOR + CENTER_Y_MAJOR * CENTER_Y_MAJOR).toFloat()) * 4f) + 1f).toInt()
            for (i in 0 until enlargedObjectNUM)
                trackingObjectIsShift[i] = false
        }
        step = deltaValue
        // renderer.fade(leds) = fadeToBlackBy(128) = dimAll(255-128)
        dimAll(127)

        for (i in 0 until enlargedObjectNUM) {
            if (!trackingObjectIsShift[i] && step != 0) {
                starfield2Emit(i)
                step--
            }
            if (trackingObjectIsShift[i]) {
                particlesUpdate2(i)

                // generate RGB values for particle
                val baseRGB = CRGB(CHSV(trackingObjectHue[i], 255, 255))
                baseRGB.nscale8(trackingObjectState[i])
                drawPixelXYF(trackingObjectPosX[i], trackingObjectPosY[i], baseRGB)
            }
        }
    }
}

// =====================================================================================
// ID 55 — "Фея" / Fairy (fairyRoutine)
// =====================================================================================

class Sim055_Fairy : EffectBase(55) {
    private val boids = Array(AVAILABLE_BOID_COUNT) { Boid() }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            deltaValue = 10
            enlargedObjectNUM = ((scale - 1) / 99.0 * (TRACKING_OBJECT_MAX_COUNT - 1) + 1).toInt()
            if (enlargedObjectNUM > TRACKING_OBJECT_MAX_COUNT) enlargedObjectNUM = TRACKING_OBJECT_MAX_COUNT
            for (i in 0 until enlargedObjectNUM)
                trackingObjectIsShift[i] = false

            // лень было придумывать алгоритм для траектории феи, поэтому это будет нулевой "бойд" из эффекта Притяжение
            boids[0] = Boid(random8(WIDTH).toFloat(), random8(HEIGHT).toFloat()) { boidRandomf() }
            boids[0].mass = 0.5f
            boids[0].velocity.x = random8(46, 100).toFloat() / 500f
            if (random8(2) != 0) boids[0].velocity.x = -boids[0].velocity.x
            boids[0].velocity.y = 0f
            hue = random8()
            // #ifdef FAIRY_BEHAVIOR
            deltaHue2 = 1
        }
        step = deltaValue

        // #ifdef FAIRY_BEHAVIOR
        if (deltaHue == 0 && deltaHue2 != 0 && abs(boids[0].velocity.x) + abs(boids[0].velocity.y) < 0.15f) {
            deltaHue2 = 0

            boids[1].velocity.x = (random8().toFloat() + 255f) / 4080f
            boids[1].velocity.y = (random8().toFloat() + 255f) / 2040f
            if (boids[0].location.x > WIDTH * 0.5f) boids[1].velocity.x = -boids[1].velocity.x
            if (boids[0].location.y > HEIGHT * 0.5f) boids[1].velocity.y = -boids[1].velocity.y
        }
        if (deltaHue2 == 0) {
            step = 1

            boids[0].location.x += boids[1].velocity.x
            boids[0].location.y += boids[1].velocity.y
            deltaHue2 = if (boids[0].location.x <= 0f || boids[0].location.x >= WIDTH - 1f ||
                boids[0].location.y <= 0f || boids[0].location.y >= HEIGHT - 1f
            ) 1 else 0
        } else {
            val attractLocation = PVector(WIDTH * 0.5f, HEIGHT * 0.5f)
            val boid = boids[0].copy()
            var force = attractLocation - boid.location
            var d = force.mag()
            d = constrainFloat(d, 5.0f, HEIGHT.toFloat())
            force.normalize()
            val strength = (5f * boid.mass) / (d * d)
            force *= strength
            boid.applyForce(force)
            boid.update()

            if (boid.location.x <= -1f) boid.location.x = -boid.location.x
            else if (boid.location.x >= WIDTH.toFloat()) boid.location.x = -boid.location.x + WIDTH + WIDTH
            if (boid.location.y <= -1f) boid.location.y = -boid.location.y
            else if (boid.location.y >= HEIGHT.toFloat()) boid.location.y = -boid.location.y + HEIGHT + HEIGHT
            boids[0] = boid

            if (deltaHue == 0) {
                if (random8(3) != 0) {
                    d = (if (random8(2) != 0) boids[0].velocity.x else boids[0].velocity.y) *
                        (if (random8(2) != 0) 0.2f else -0.2f)
                    boids[0].velocity.x += d
                    boids[0].velocity.y -= d
                } else {
                    if (abs(boids[0].velocity.x) < 0.02f)
                        boids[0].velocity.x = -boids[0].velocity.x
                    else if (abs(boids[0].velocity.y) < 0.02f)
                        boids[0].velocity.y = -boids[0].velocity.y
                }
            }
        }

        // renderer.fade(leds) = fadeToBlackBy(128) = dimAll(255-128)
        dimAll(127)

        for (i in 0 until enlargedObjectNUM) {
            if (!trackingObjectIsShift[i] && step != 0) {
                fairyEmit(i, boids)
                step--
            }
            if (trackingObjectIsShift[i]) {
                if ((scale and 0x01) != 0 && trackingObjectSpeedY[i] > -1f) trackingObjectSpeedY[i] -= 0.05f // apply acceleration
                particlesUpdate2(i)

                // generate RGB values for particle
                val baseRGB = CRGB(CHSV(trackingObjectHue[i], 255, 255))
                baseRGB.nscale8(trackingObjectState[i])
                drawPixelXYF(trackingObjectPosX[i], trackingObjectPosY[i], baseRGB)
            }
        }
        drawPixelXYF(boids[0].location.x, boids[0].location.y, CHSV(hue, 160, 255))
    }
}

// =====================================================================================
// ID 60 — "Притяжение" / Attract (attractRoutine)
// =====================================================================================

class Sim060_Attract : EffectBase(60) {
    private val boids = Array(AVAILABLE_BOID_COUNT) { Boid() }
    // state of FastLED's EVERY_N_MILLIS(200) timer (CEveryNMillis)
    private var everyInit = false
    private var everyPrev = 0L

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()

            enlargedObjectNUM = ((scale - 1) and 0xFF) % 11 + 1

            for (i in 0 until enlargedObjectNUM) {
                boids[i] = Boid(random8(WIDTH).toFloat(), random8(HEIGHT).toFloat()) { boidRandomf() }
                boids[i].mass = random8(33, 134).toFloat() / 100f
                boids[i].velocity.x = random8(46, 100).toFloat() / 500f
                if (random8(2) != 0) boids[i].velocity.x = -boids[i].velocity.x
                boids[i].velocity.y = 0f
                boids[i].colorIndex = random8()
            }
        }
        dimAll(220)

        val attractLocation = PVector(WIDTH * 0.5f, HEIGHT * 0.5f)

        for (i in 0 until enlargedObjectNUM) {
            val boid = boids[i].copy()
            var force = attractLocation - boid.location   // Calculate direction of force
            var d = force.mag()                            // Distance between objects
            d = constrainFloat(d, 5.0f, HEIGHT * 2f)       // Limiting the distance to eliminate "extreme" results
            force.normalize()                              // Normalize vector
            val strength = (5f * boid.mass) / (d * d)      // Calculate gravitional force magnitude
            force *= strength                              // Get force vector --> magnitude * direction

            boid.applyForce(force)
            boid.update()
            drawPixelXYF(boid.location.x, boid.location.y, ColorFromPalette(curPalette, (boid.colorIndex + hue) and 0xFF))

            boids[i] = boid
        }
        // EVERY_N_MILLIS(200) { hue++; }  (FastLED CEveryNMillis: trigger when 200 ms elapsed, then reset)
        if (!everyInit) {
            everyPrev = millis()
            everyInit = true
        }
        if (millis() - everyPrev >= 200L) {
            everyPrev = millis()
            hue = (hue + 1) and 0xFF
        }
    }
}

// =====================================================================================
// ID 64 — "Конфетти" / Sparkles (sparklesRoutine)
// =====================================================================================

class Sim064_Sparkles : EffectBase(64) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            for (i in 0 until NUM_LEDS) {
                if (random8(3) != 0)
                    leds[i].nscale8(random8())
                else
                    leds[i].setRGB(0, 0, 0)
            }
        }

        for (i in 0 until scale) {
            val x = random8(WIDTH)
            val y = random8(HEIGHT)
            if (getPixColorXY(x, y) == 0) {
                val c = CRGB(CHSV(random8(), 255, 255))
                leds[XY(x, y)].setRGB(c.r, c.g, c.b)
            }
        }
        //fader(FADE_OUT_SPEED);
        dimAll(256 - FADE_OUT_SPEED)
    }

    companion object {
        private const val FADE_OUT_SPEED = 70
    }
}

// =====================================================================================
// ID 65 — "Мерцание" / Twinkles (twinklesRoutine)
// =====================================================================================

class Sim065_Twinkles : EffectBase(65) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()
            hue = 0
            deltaValue = (((scale - 1) and 0xFF) % 11) + 1 // вероятность пикселя загореться от 1/1 до 1/11
            for (idx in 0 until NUM_LEDS) {
                if (random8(deltaValue) == 0) {
                    ledsbuff[idx].r = random8()                          // оттенок пикселя
                    ledsbuff[idx].g = random8(1, TWINKLES_SPEEDS * 2 + 1) // скорость и направление (нарастает 1-4 или угасает 5-8)
                    ledsbuff[idx].b = random8()                          // яркость
                } else {
                    ledsbuff[idx].setRGB(0, 0, 0)                         // всё выкл
                }
            }
        }
        for (idx in 0 until NUM_LEDS) {
            if (ledsbuff[idx].b == 0) {
                if (random8(deltaValue) == 0 && hue > 0) { // если пиксель ещё не горит, зажигаем каждый ХЗй
                    ledsbuff[idx].r = random8()                          // оттенок пикселя
                    ledsbuff[idx].g = random8(1, TWINKLES_SPEEDS + 1)     // скорость и направление (нарастает 1-4, но не угасает 5-8)
                    ledsbuff[idx].b = ledsbuff[idx].g                    // яркость
                    hue = (hue - 1) and 0xFF // уменьшаем количество погасших пикселей
                }
            } else if (ledsbuff[idx].g <= TWINKLES_SPEEDS) {             // если нарастание яркости
                if (ledsbuff[idx].b > 255 - ledsbuff[idx].g - TWINKLES_MULTIPLIER) { // если досигнут максимум
                    ledsbuff[idx].b = 255
                    ledsbuff[idx].g = (ledsbuff[idx].g + TWINKLES_SPEEDS) and 0xFF
                } else {
                    ledsbuff[idx].b = (ledsbuff[idx].b + ledsbuff[idx].g + TWINKLES_MULTIPLIER) and 0xFF
                }
            } else {                                                    // если угасание яркости
                if (ledsbuff[idx].b <= ledsbuff[idx].g - TWINKLES_SPEEDS + TWINKLES_MULTIPLIER) { // если досигнут минимум
                    ledsbuff[idx].b = 0                                  // всё выкл
                    hue = (hue + 1) and 0xFF // считаем количество погасших пикселей
                } else {
                    ledsbuff[idx].b = (ledsbuff[idx].b - ledsbuff[idx].g + TWINKLES_SPEEDS - TWINKLES_MULTIPLIER) and 0xFF
                }
            }
            if (ledsbuff[idx].b == 0) {
                leds[idx].setRGB(0, 0, 0)
            } else {
                val c = ColorFromPalette(curPalette, ledsbuff[idx].r, ledsbuff[idx].b)
                leds[idx].setRGB(c.r, c.g, c.b)
            }
        }
    }

    companion object {
        private const val TWINKLES_SPEEDS = 4     // всего 4 варианта скоростей мерцания
        private const val TWINKLES_MULTIPLIER = 6 // слишком медленно, если на самой медленной просто по единичке к яркости добавлять
    }
}

// =====================================================================================
// DEAD CODE — commented out in the firmware, no EFF_* id dispatches to these routines.
// Ported for completeness as private members of this file; not part of the public API.
// =====================================================================================

// effects.ino 8096-8126 (inside a block comment)
private fun starwarsEmit(e: EffectBase, boids: Array<Boid>, i: Int) {
    val dh = e.deltaHue
    e.deltaHue = (e.deltaHue + 1) and 0xFF
    if ((dh and 0x01) != 0) {
        val h = e.hue
        e.hue = (e.hue + 1) and 0xFF
        if ((h and 0x01) != 0)
            e.hue2 = (e.hue2 + 1) and 0xFF
    }
    e.trackingObjectPosX[i] = boids[1].location.x
    e.trackingObjectPosY[i] = boids[1].location.y

    val dx = boids[0].location.x - boids[1].location.x
    val dy = boids[0].location.y - boids[1].location.y
    var dxy = dx * dx + dy * dy
    if (dxy != 0f) {
        dxy = sqrt3(dxy) / 0.25f // 0.25 пикселя - расстояние, пролетаемое снарядом за 1 цикл
        e.trackingObjectSpeedX[i] = dx / dxy
        e.trackingObjectSpeedY[i] = dy / dxy
        e.trackingObjectState[i] = 60
        e.trackingObjectHue[i] = e.hue2
        e.trackingObjectIsShift[i] = true

        if (!e.trackingObjectIsShift[0] && e.pcnt != 0) {
            e.trackingObjectPosX[0] = boids[0].location.x
            e.trackingObjectPosY[0] = boids[0].location.y
            e.trackingObjectSpeedX[0] = (-4) * e.trackingObjectSpeedX[i]
            e.trackingObjectSpeedY[0] = (-4) * e.trackingObjectSpeedY[i]
            e.trackingObjectState[0] = 255
            e.trackingObjectHue[0] = e.hue
            e.trackingObjectIsShift[0] = true
            e.pcnt--
        }
    }
}

// effects.ino 8197-8221 (inside a block comment)
private fun fountainsDrift(boids: Array<Boid>, j: Int) {
    val b = boids[j]
    b.location.x += b.velocity.x
    b.location.y += b.velocity.y
    if (b.location.x + b.velocity.x < 0f) {
        b.location.x = -b.location.x
        b.velocity.x = -b.velocity.x
    }
    if (b.location.x > (WIDTH - 1).toFloat()) {
        b.location.x = WIDTH + WIDTH - 2 - b.location.x
        b.velocity.x = -b.velocity.x
    }
    if (b.location.y < 0f) {
        b.location.y = -b.location.y
        b.velocity.y = -b.velocity.y
    }
    if (b.location.y > (HEIGHT - 1).toFloat()) {
        b.location.y = HEIGHT + HEIGHT - 2 - b.location.y
        b.velocity.y = -b.velocity.y
    }
}

// effects.ino 8223-8241 (inside a block comment)
private fun fountainsEmit(e: EffectBase, boids: Array<Boid>, i: Int) {
    val h = e.hue
    e.hue = (e.hue + 1) and 0xFF
    if ((h and 0x01) != 0)
        e.hue2 = (e.hue2 + 1) and 0xFF

    val j = e.random8(e.enlargedObjectNUM)
    fountainsDrift(boids, j)
    e.trackingObjectPosX[i] = boids[j].location.x
    e.trackingObjectPosY[i] = boids[j].location.y

    e.trackingObjectSpeedX[i] = (e.random8().toFloat() - 127f) / 512f
    e.trackingObjectSpeedY[i] = sqrt3(0.0626f - e.trackingObjectSpeedX[i] * e.trackingObjectSpeedX[i])
    if (e.random8(2) != 0) {
        e.trackingObjectSpeedY[i] = -e.trackingObjectSpeedY[i]
    }
    e.trackingObjectState[i] = e.random8(50, 250)
    if ((e.speed and 0x01) != 0)
        e.trackingObjectHue[i] = e.hue2
    else
        e.trackingObjectHue[i] = boids[j].colorIndex
    e.trackingObjectIsShift[i] = true
}

// ---- fireworks (effects.ino 6519-6777, inside a block comment) ----

private const val FW_MODEL_BORDER = HEIGHT - 4
private const val FW_MODEL_WIDTH = FW_MODEL_BORDER + WIDTH + FW_MODEL_BORDER
private const val FW_MODEL_HEIGHT = FW_MODEL_BORDER + HEIGHT + FW_MODEL_BORDER
private const val FW_PIXEL_X_OFFSET = (FW_MODEL_WIDTH - WIDTH) / 2
private const val FW_PIXEL_Y_OFFSET = (FW_MODEL_HEIGHT - HEIGHT) / 2
private const val FW_SPARK = 8
private const val FW_NUM_SPARKS = WIDTH
private const val FW_GRAVITY = 10
private const val FW_BOUNCE = 127
private const val FW_DRAG = 255

private class DotsStore {
    var gBurstx: Int = 0
    var gBursty: Int = 0
    var gBurstxv: Int = 0
    var gBurstyv: Int = 0
    var gBurstcolor: CRGB = CRGB()
    var gSkyburst: Boolean = false
}

private class FireworksDot(private val e: EffectBase) {
    var show: Int = 0
    var theType: Int = 0
    var x: Int = 0   // accum88 (uint16)
    var y: Int = 0
    var xv: Int = 0  // saccum78 (int16)
    var yv: Int = 0
    var r: Int = 0
    var color: CRGB = CRGB()

    fun Draw() {
        if (show == 0) return
        val sx = IntArray(2)
        val sy = IntArray(2)
        screenscale(x, FW_MODEL_WIDTH, sx)
        screenscale(y, FW_MODEL_HEIGHT, sy)
        val ix = sx[0]
        val xe = sx[1]
        val iy = sy[0]
        val ye = sy[1]
        val yc = 255 - ye
        val xc = 255 - xe

        val c00 = CRGB(
            dim8_video(scale8(scale8(color.r, yc), xc)),
            dim8_video(scale8(scale8(color.g, yc), xc)),
            dim8_video(scale8(scale8(color.b, yc), xc))
        )
        val c01 = CRGB(
            dim8_video(scale8(scale8(color.r, ye), xc)),
            dim8_video(scale8(scale8(color.g, ye), xc)),
            dim8_video(scale8(scale8(color.b, ye), xc))
        )
        val c10 = CRGB(
            dim8_video(scale8(scale8(color.r, yc), xe)),
            dim8_video(scale8(scale8(color.g, yc), xe)),
            dim8_video(scale8(scale8(color.b, yc), xe))
        )
        val c11 = CRGB(
            dim8_video(scale8(scale8(color.r, ye), xe)),
            dim8_video(scale8(scale8(color.g, ye), xe)),
            dim8_video(scale8(scale8(color.b, ye), xe))
        )

        piXY(ix, iy).addInPlace(c00)
        piXY(ix, iy + 1).addInPlace(c01)
        piXY(ix + 1, iy).addInPlace(c10)
        piXY(ix + 1, iy + 1).addInPlace(c11)
    }

    fun Move(num: Int, Flashing: Boolean) {
        if (show == 0) return
        yv = (yv - FW_GRAVITY).toShort().toInt()
        xv = scale15by8Local(xv, FW_DRAG)
        yv = scale15by8Local(yv, FW_DRAG)

        if (theType == 2) {
            xv = scale15by8Local(xv, FW_DRAG)
            yv = scale15by8Local(yv, FW_DRAG)
            color.nscale8(255)
            if (color.isEmpty) {
                show = 0
            }
        }
        // if we'd hit the ground, bounce
        if (yv < 0 && y < -yv) {
            if (theType == 2) {
                show = 0
            } else {
                yv = -yv
                yv = scale15by8Local(yv, FW_BOUNCE)
                if (yv < 500) {
                    show = 0
                }
            }
        }
        if (yv < -300) {
            // pinnacle
            if (theType == 1) {
                if (y > 0x8000 && e.random8() < 32 && Flashing) {
                    // SIMPLIFIED: LEDS.showColor(Gray) / LEDS.showColor(Black) hardware flash is omitted
                }

                show = 0

                val st = fwStore[num]
                st.gSkyburst = true
                st.gBurstx = x
                st.gBursty = y
                st.gBurstxv = xv
                st.gBurstyv = yv
                st.gBurstcolor = CRGB(e.random8(), e.random8(), e.random8())
            }
        }
        if (theType == 2) {
            if ((xv > 0 && x > xv) || (xv < 0 && x < (0xFFFF + xv))) {
                x = (x + xv) and 0xFFFF
            } else {
                show = 0
            }
        } else {
            x = (x + xv) and 0xFFFF
        }
        y = (y + yv) and 0xFFFF
    }

    fun GroundLaunch() {
        yv = 600 + e.random16(400 + (25 * HEIGHT))
        if (yv > 1200) yv = 1200
        xv = e.random16(600) - 300
        y = 0
        x = 0x8000
        val c = CRGB(CHSV(0, 0, 130)) // цвет запускаемого снаряда
        color.setRGB(c.r, c.g, c.b)
        show = 1
    }

    fun Skyburst(basex: Int, basey: Int, basedv: Int, basecolor: CRGB, dim: Int) {
        yv = (e.random16(1500).toShort().toInt() - 500).toShort().toInt()
        xv = (basedv + e.random16(2000).toShort().toInt() - 1000).toShort().toInt()
        y = basey and 0xFFFF
        x = basex and 0xFFFF
        color.setRGB(basecolor.r, basecolor.g, basecolor.b)
        // color *= dim;  (CRGB::operator*=(uint8_t d) = qmul8 per channel)
        color.setRGB(qmul8(color.r, dim), qmul8(color.g, dim), qmul8(color.b, dim))
        theType = 2
        show = 1
    }

    fun scale15by8Local(i: Int, scale: Int): Int {
        // int32_t((int32_t)i * _scale) / 256, stored into int16_t
        return ((i * scale) / 256).toShort().toInt()
    }

    fun screenscale(a: Int, n: Int, out: IntArray) {
        val ia = (a shr 8) and 0xFF
        val screen = scale8(ia, n)
        out[0] = screen
        val m = (screen * (256 / n)) and 0xFF
        out[1] = ((ia - m) * scale8(255, n)) and 0xFF
    }

    private fun piXY(x: Int, y: Int): CRGB {
        val px = (x - FW_PIXEL_X_OFFSET) and 0xFF
        val py = (y - FW_PIXEL_Y_OFFSET) and 0xFF
        if (px < WIDTH && py < HEIGHT) {
            return e.leds[e.XY(px, py)]
        }
        return fwOverrun
    }
}

// storage of the dead fireworks subsystem (firmware globals store[], launchcountdown[], gDot[], gSparks[], overrun)
private val fwStore: Array<DotsStore> = Array(FW_SPARK) { DotsStore() }
private val fwLaunchcountdown: IntArray = IntArray(FW_SPARK)
private val fwOverrun: CRGB = CRGB()
private var fwDots: Array<FireworksDot>? = null
private var fwSparks: Array<FireworksDot>? = null
private var fwOwner: EffectBase? = null

private fun fwEnsure(e: EffectBase) {
    if (fwOwner !== e) {
        fwOwner = e
        fwDots = Array(FW_SPARK) { FireworksDot(e) }
        fwSparks = Array(FW_NUM_SPARKS) { FireworksDot(e) }
        for (c in 0 until FW_SPARK) fwLaunchcountdown[c] = 0
    }
}

// effects.ino 6721-6744 (inside a block comment)
private fun sparkGen(e: EffectBase) {
    val gDot = fwDots!!
    val gSparks = fwSparks!!
    for (c in 0 until e.enlargedObjectNUM) {
        if (gDot[c].show == 0) {
            if (fwLaunchcountdown[c] == 0) {
                gDot[c].GroundLaunch()
                gDot[c].theType = 1
                fwLaunchcountdown[c] = e.random16(1200 - e.speed * 4) + 1
            } else {
                fwLaunchcountdown[c]--
            }
        }
        if (fwStore[c].gSkyburst) {
            fwStore[c].gBurstcolor = CRGB(CHSV(e.random8(), 200, 100))
            fwStore[c].gSkyburst = false
            val nsparks = e.random8(FW_NUM_SPARKS / 2, FW_NUM_SPARKS + 1)
            for (b in 0 until nsparks) {
                gSparks[b].Skyburst(fwStore[c].gBurstx, fwStore[c].gBursty, fwStore[c].gBurstyv, fwStore[c].gBurstcolor, e.pcnt)
            }
        }
    }
}

// effects.ino 6746-6777 (inside a block comment)
private fun fireworksRoutine(e: EffectBase) {
    fwEnsure(e)
    val gDot = fwDots!!
    val gSparks = fwSparks!!
    if (e.loadingFlag) {
        e.loadingFlag = false
        e.enlargedObjectNUM = ((e.scale - 1) / 99.0 * (FW_SPARK - 1) + 1).toInt()
        if (e.enlargedObjectNUM > FW_SPARK) e.enlargedObjectNUM = FW_SPARK

        for (c in 0 until FW_SPARK)
            fwLaunchcountdown[c] = 0
    }

    e.pcnt = beatsin8(100, 20, 100)
    val h = e.hue
    e.hue = (e.hue + 1) and 0xFF
    if (h % 10 == 0) {
        e.deltaValue = e.random8(25, 50)
    }
    fadeToBlackBy(e.leds, NUM_LEDS, e.deltaValue)
    sparkGen(e)

    for (a in 0 until e.enlargedObjectNUM) {
        gDot[a].Move(a, false)
        gDot[a].Draw()
    }
    for (b in 0 until FW_NUM_SPARKS) {
        gSparks[b].Move(0, false)
        gSparks[b].Draw()
    }
}
