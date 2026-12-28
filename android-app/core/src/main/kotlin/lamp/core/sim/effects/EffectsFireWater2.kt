package lamp.core.sim.effects

import lamp.core.sim.*
import kotlin.math.*

/*
 * EffectsFireWater2.kt — port of gunner47 v2 firmware effects.ino:
 *   39  fire2012again            (4596-4658)  -> Sim039_Fire2012
 *   40  Fire2018_2               (4490-4589)  -> Sim040_Fire2018
 *   41  fire2020Routine2         (7358-7416)  -> Sim041_Fire2020
 *   42  fireRoutine(true) + shiftUp + drawFrame (460-587) -> Sim042_Fire
 *   43  whirlRoutine(true)       (4311-4371)  -> Sim043_FlameWhirls
 *   44  whirlRoutine(false)      (4311-4371)  -> Sim044_ColorWhirls
 *   45  magmaRoutine             (8648-8716)  -> Sim045_Magma
 *   46  LLandRoutine             (7425-7455)  -> Sim046_Boiling
 *   47  fire2012WithPalette      (379-421)    -> Sim047_Waterfall
 *   48  fire2012WithPalette4in1  (3604-3662)  -> Sim048_Waterfall4in1
 *   49  poolRoutine              (1658-1706)  -> Sim049_Pool
 *   50  pulseRoutine(2U)         (716-786)    -> Sim050_Pulse
 *   51  pulseRoutine(4U)         (716-786)    -> Sim051_RainbowPulse
 *   52  pulseRoutine(8U)         (716-786)    -> Sim052_WhitePulse
 *   53  oscillatingRoutine       (7209-7343)  -> Sim053_Oscillator
 */

// =====================================================================================
// private helpers / constants
// =====================================================================================

// CRGBPalette16(c1, c2, c3, c4) — FastLED colorutils.h 790-793 + colorutils.cpp fill_gradient_RGB(16 leds)
private fun f_makeGradientPalette4(c1: CRGB, c2: CRGB, c3: CRGB, c4: CRGB): CRGBPalette16 {
    val e = Array(16) { CRGB() }
    val onethird = 16 / 3        // 5
    val twothirds = (16 * 2) / 3 // 10
    val last = 16 - 1            // 15
    fill_gradient_RGB(e, 0, c1, onethird, c2)
    fill_gradient_RGB(e, onethird, c2, twothirds, c3)
    fill_gradient_RGB(e, twothirds, c3, last, c4)
    return CRGBPalette16(e)
}

// effects.ino 434-444 — valueMask[8][16]
private val f_valueMask: Array<IntArray> = arrayOf(
    intArrayOf(0, 0, 0, 32, 32, 0, 0, 0, 0, 0, 0, 32, 32, 0, 0, 0),
    intArrayOf(0, 0, 0, 64, 64, 0, 0, 0, 0, 0, 0, 64, 64, 0, 0, 0),
    intArrayOf(0, 0, 32, 96, 96, 32, 0, 0, 0, 0, 32, 96, 96, 32, 0, 0),
    intArrayOf(0, 32, 64, 128, 128, 64, 32, 0, 0, 32, 64, 128, 128, 64, 32, 0),
    intArrayOf(32, 64, 96, 160, 160, 96, 64, 32, 32, 64, 96, 160, 160, 96, 64, 32),
    intArrayOf(64, 96, 128, 192, 192, 128, 96, 64, 64, 96, 128, 192, 192, 128, 96, 64),
    intArrayOf(96, 128, 160, 255, 255, 160, 128, 96, 96, 128, 160, 255, 255, 160, 128, 96),
    intArrayOf(128, 160, 192, 255, 255, 192, 160, 128, 128, 160, 192, 255, 255, 192, 160, 128)
)

// effects.ino 448-458 — hueMask[8][16]
private val f_hueMask: Array<IntArray> = arrayOf(
    intArrayOf(25, 22, 11, 1, 1, 11, 19, 25, 25, 22, 11, 1, 1, 11, 19, 25),
    intArrayOf(25, 19, 8, 1, 1, 8, 13, 19, 25, 19, 8, 1, 1, 8, 13, 19),
    intArrayOf(19, 16, 8, 1, 1, 8, 13, 16, 19, 16, 8, 1, 1, 8, 13, 16),
    intArrayOf(13, 13, 5, 1, 1, 5, 11, 13, 13, 13, 5, 1, 1, 5, 11, 13),
    intArrayOf(11, 11, 5, 1, 1, 5, 11, 11, 11, 11, 5, 1, 1, 5, 11, 11),
    intArrayOf(8, 5, 1, 0, 0, 1, 5, 8, 8, 5, 1, 0, 0, 1, 5, 8),
    intArrayOf(5, 1, 0, 0, 0, 0, 1, 5, 5, 1, 0, 0, 0, 0, 1, 5),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 0, 1)
)

// effects.ino 365-375
private const val COOLINGNEW = 32
private const val SPARKINGNEW = 80
private const val CAUSTICS_BR = 100

// effects.ino 4618-4622: HEIGHT/6 = 2, not > 6 -> FIRE_BASE = HEIGHT/6 + 1 = 3
private const val FIRE_BASE = 3
private const val FIRE2012_COOLING = 70
private const val FIRE2012_SPARKING = 130
private const val FIRE2012_SMOOTHING = 80

// effects.ino 4308-4309
private const val ff_speed = 1
private const val ff_scale = 26
private const val AVAILABLE_BOID_COUNT = 20

// effects.ino 5953-5956 (double literals in firmware)
private const val GRAVITY = 0.06
private const val SETTLED_THRESHOLD = 0.1
private const val WALL_FRICTION = 0.95
private const val WIND = 0.95

// =====================================================================================
// ID 39 — "Огонь 2012" / Fire 2012 (fire2012again)
// =====================================================================================

class Sim039_Fire2012 : EffectBase(39) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            if (scale > 100) scale = 100
            if (scale > 50)
                curPalette = firePalettes[(((scale - 50) / 50.0f * (firePalettes.size - 0.01f)).toInt()) and 0xFF]
            else
                curPalette = palette_arr[((scale / 50.0f * (palette_arr.size - 0.01f)).toInt()) and 0xFF]
        }

        // random16_add_entropy(random(256));  (FastLED lib8tion/random8.h: rand16seed += entropy)
        rand16seed = (rand16seed + random(256)) and 0xFFFF

        // Loop for each column individually
        for (x in 0 until WIDTH) {
            // Step 1.  Cool down every cell a little
            for (i in 0 until HEIGHT) {
                noise3d[0][x][i] = qsub8(noise3d[0][x][i], random(0, ((FIRE2012_COOLING * 10) / HEIGHT) + 2))
            }

            // Step 2.  Heat from each cell drifts 'up' and diffuses a little
            for (k in HEIGHT - 1 downTo 1) { // fixed by SottNick
                noise3d[0][x][k] = (noise3d[0][x][k - 1] + noise3d[0][x][k - 1] + noise3d[0][x][wrapY(k - 2)]) / 3 // fixed by SottNick
            }

            // Step 3.  Randomly ignite new 'sparks' of heat near the bottom
            if (random8() < FIRE2012_SPARKING) {
                val j = random8(FIRE_BASE)
                noise3d[0][x][j] = qadd8(noise3d[0][x][j], random(160, 255))
            }

            // Step 4.  Map from heat cells to LED colors
            // Blend new data with previous frame. Average data between neighbouring pixels
            for (y in 0 until HEIGHT)
                nblend(
                    leds[XY(x, y)],
                    ColorFromPalette(
                        curPalette,
                        ((noise3d[0][x][y] * 0.7 + noise3d[0][wrapX(x + 1)][y] * 0.3).toInt()) and 0xFF
                    ),
                    FIRE2012_SMOOTHING
                )
        }
    }
}

// =====================================================================================
// ID 40 — "Огонь 2018" / Fire 2018 (Fire2018_2)
// =====================================================================================

class Sim040_Fire2018 : EffectBase(40) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation

        // some changing values
        val ctrl1 = inoise16((11L * millis()) and 0xFFFFFFFFL, 0L, 0L)
        val ctrl2 = inoise16((13L * millis()) and 0xFFFFFFFFL, 100000L, 100000L)
        val ctrl = (ctrl1 + ctrl2) / 2

        // parameters for the heatmap
        var spd = 25 // uint16_t speed = 25;
        noise32_x[0] = (3L * ctrl * spd) and 0xFFFFFFFFL
        noise32_y[0] = (20L * millis() * spd) and 0xFFFFFFFFL
        noise32_z[0] = (5L * millis() * spd) and 0xFFFFFFFFL
        scale32_x[0] = (ctrl1 / 2).toLong()
        scale32_y[0] = (ctrl2 / 2).toLong()

        // calculate the noise data
        var layer = 0
        for (i in 0 until WIDTH) {
            val ioffset = (scale32_x[layer] * (i - CENTER_X_MAJOR)) and 0xFFFFFFFFL
            for (j in 0 until HEIGHT) {
                val joffset = (scale32_y[layer] * (j - CENTER_Y_MAJOR)) and 0xFFFFFFFFL
                val data = (inoise16(
                    (noise32_x[layer] + ioffset) and 0xFFFFFFFFL,
                    (noise32_y[layer] + joffset) and 0xFFFFFFFFL,
                    noise32_z[layer] and 0xFFFFFFFFL
                ) + 1) and 0xFFFF
                noise3d[layer][i][j] = data shr 8
            }
        }

        // parameters for te brightness mask
        spd = 20
        noise32_x[1] = (3L * ctrl * spd) and 0xFFFFFFFFL
        noise32_y[1] = (20L * millis() * spd) and 0xFFFFFFFFL
        noise32_z[1] = (5L * millis() * spd) and 0xFFFFFFFFL
        scale32_x[1] = (ctrl1 / 2).toLong()
        scale32_y[1] = (ctrl2 / 2).toLong()

        // calculate the noise data
        layer = 1
        for (i in 0 until WIDTH) {
            val ioffset = (scale32_x[layer] * (i - CENTER_X_MAJOR)) and 0xFFFFFFFFL
            for (j in 0 until HEIGHT) {
                val joffset = (scale32_y[layer] * (j - CENTER_Y_MAJOR)) and 0xFFFFFFFFL
                val data = (inoise16(
                    (noise32_x[layer] + ioffset) and 0xFFFFFFFFL,
                    (noise32_y[layer] + joffset) and 0xFFFFFFFFL,
                    noise32_z[layer] and 0xFFFFFFFFL
                ) + 1) and 0xFFFF
                noise3d[layer][i][j] = data shr 8
            }
        }

        // draw lowest line - seed the fire
        for (x in 0 until WIDTH) {
            ledsbuff[XY(x, HEIGHT - 1)].r = noise3d[0][WIDTH - 1 - x][CENTER_Y_MAJOR - 1]
        }

        // copy everything one line up
        for (y in 0 until HEIGHT - 1) {
            for (x in 0 until WIDTH) {
                ledsbuff[XY(x, y)].r = ledsbuff[XY(x, y + 1)].r
            }
        }

        // dim
        for (y in 0 until HEIGHT - 1) {
            for (x in 0 until WIDTH) {
                var dim = noise3d[0][x][y]
                // high value = high flames
                dim = (dim / 1.7).toInt()
                dim = 255 - dim
                ledsbuff[XY(x, y)].r = scale8(ledsbuff[XY(x, y)].r, dim and 0xFF)
            }
        }

        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH) {
                // map the colors based on heatmap
                leds[XY(x, HEIGHT - 1 - y)] = CRGB(
                    ledsbuff[XY(x, y)].r,
                    ((ledsbuff[XY(x, y)].r.toFloat() * scale * 0.01).toInt()) and 0xFF,
                    0
                )
                // dim the result based on 2nd noise layer
                leds[XY(x, HEIGHT - 1 - y)].nscale8(noise3d[1][x][y])
            }
        }
    }
}

// =====================================================================================
// ID 41 — "Огонь 2020" / Fire 2020 (fire2020Routine2)
// =====================================================================================

// effects.ino 7351: #define SPARKLES_NUM (WIDTH / 8U)
private const val SPARKLES_NUM = WIDTH / 8

class Sim041_Fire2020 : EffectBase(41) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            if (scale > 100) scale = 100
            deltaValue = (scale * 0.0899).toInt()
            if (deltaValue == 3 || deltaValue == 4)
                curPalette = palette_arr[deltaValue]
            else
                curPalette = firePalettes[deltaValue]
            // deltaValue = (((modes[currentMode].Scale - 1U) % 11U + 1U) << 4U) - 8U;
            val sm1 = (scale - 1).toLong() and 0xFFFFFFFFL
            deltaValue = ((((sm1 % 11L) + 1L) shl 4) - 8L).toInt() and 0xFF
            deltaHue = map(deltaValue, 8, 168, 8, 84)
            step = map(255 - deltaValue, 87, 247, 4, 32)
            for (j in 0 until HEIGHT) {
                shiftHue[j] = (HEIGHT - 1 - j) * 255 / (HEIGHT - 1) // init colorfade table
            }
            for (i in 0 until SPARKLES_NUM) {
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
            }
        }
        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                nblend(
                    leds[XY(i, HEIGHT - 1 - j)],
                    ColorFromPalette(
                        curPalette,
                        qsub8(
                            inoise8(
                                i * deltaValue,
                                ((j + ff_y + random8(2)) * deltaHue) and 0xFFFF,
                                ff_z and 0xFFFF
                            ),
                            shiftHue[j]
                        ),
                        255
                    ),
                    160
                )
            }
        }

        // вставляем искорки из отдельного массива
        for (i in 0 until SPARKLES_NUM) {
            if (trackingObjectPosY[i] > 3f) {
                val px = trackingObjectPosX[i].toInt()
                val py = trackingObjectPosY[i].toInt()
                // leds[XY(x, y)] = leds[XY(x, 3)]  (copy channels: leds is an array of mutable CRGB references)
                leds[XY(px, py)].setRGB(leds[XY(px, 3)].r, leds[XY(px, 3)].g, leds[XY(px, 3)].b)
                leds[XY(px, py)].fadeToBlackBy((trackingObjectPosY[i] * 2f).toInt() and 0xFF)
            }
            trackingObjectPosY[i] += 1f
            if (trackingObjectPosY[i] >= HEIGHT) {
                trackingObjectPosY[i] = random8(4).toFloat()
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
            }
            if (random8(step) == 0)
                trackingObjectPosX[i] =
                    ((WIDTH + (trackingObjectPosX[i].toInt() and 0xFF) + 1 - random8(3)) % WIDTH).toFloat()
        }
        ff_y = (ff_y + 1) and 0xFFFF
        if ((ff_y and 0x01) != 0)
            ff_z = (ff_z + 1) and 0xFFFF
    }
}

// =====================================================================================
// ID 42 — "Огонь" / Fire (fireRoutine(true) + shiftUp + drawFrame, UNIVERSE_FIRE defined)
// =====================================================================================

class Sim042_Fire : EffectBase(42) {
    // gunner47_v2.87in1.ino 425: unsigned char matrixValue[8][16];
    private val matrixValue: Array<IntArray> = Array(8) { IntArray(WIDTH) }

    override fun draw() {
        fireRoutine(true)
    }

    // effects.ino 460-483
    private fun fireRoutine(isColored: Boolean) {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            generateLine()
            pcnt = 0
        }
        if (pcnt >= 30) { // внутренний делитель кадров для поднимающегося пламени
            shiftUp()     // смещение кадра вверх
            generateLine() // перерисовать новую нижнюю линию случайным образом
            pcnt = 0
        }
        drawFrame(pcnt, isColored)
        pcnt = (pcnt + 25) and 0xFF // делитель кадров: задает скорость подъема пламени 25/100 = 1/4
    }

    // effects.ino 492-505
    private fun shiftUp() {
        for (y in HEIGHT - 1 downTo 1) {
            for (x in 0 until WIDTH) {
                val newX = x % 16
                if (y > 7) continue
                matrixValue[y][newX] = matrixValue[y - 1][newX]
            }
        }
        for (x in 0 until WIDTH) {
            val newX = x % 16
            matrixValue[0][newX] = line[newX]
        }
    }

    // effects.ino 510-587
    private fun drawFrame(pcnt: Int, isColored: Boolean) {
        // #ifdef UNIVERSE_FIRE (defined at effects.ino 425)
        val baseHue = ((scale - 1) * 2.6).toInt() and 0xFF
        val baseSat = if (scale < 100) 255 else 0

        // first row interpolates with the "next" line
        deltaHue = if (random(0, 2) != 0) constrain(shiftHue[0] + random(0, 2) - random(0, 2), 15, 17) else shiftHue[0]
        shiftHue[0] = deltaHue

        deltaValue = if (random(0, 3) != 0) constrain(shiftValue[0] + random(0, 2) - random(0, 2), 15, 17) else shiftValue[0]
        shiftValue[0] = deltaValue

        for (x in 0 until WIDTH) {
            val newX = x % 16
            val nextv =
                ((((100.0 - pcnt) * matrixValue[0][newX] + pcnt * line[newX]) / 100.0)
                    - f_valueMask[0][(x + deltaValue) % 16]).toInt()
            val color = CRGB(
                CHSV(
                    (baseHue + f_hueMask[0][(x + deltaHue) % 16]) and 0xFF,
                    baseSat,
                    max(0, nextv) and 0xFF
                )
            )
            leds[XY(x, 0)] = color
        }

        // each row interpolates with the one before it
        for (y in HEIGHT - 1 downTo 1) {
            deltaHue = shiftHue[y]
            shiftHue[y] = shiftHue[y - 1]
            deltaValue = shiftValue[y]
            shiftValue[y] = shiftValue[y - 1]

            if (y > 8) {
                for (_x in 0 until WIDTH) {
                    drawPixelXY(_x, y, 0)
                }
            }
            for (x in 0 until WIDTH) {
                var newX = x % 16
                if (y < 8) {
                    val nextv =
                        ((((100.0 - pcnt) * matrixValue[y][newX] + pcnt * matrixValue[y - 1][newX]) / 100.0)
                            - f_valueMask[y][(x + deltaValue) % 16]).toInt()
                    val color = CRGB(
                        CHSV(
                            (baseHue + f_hueMask[y][(x + deltaHue) % 16]) and 0xFF,
                            baseSat,
                            max(0, nextv) and 0xFF
                        )
                    )
                    leds[XY(x, y)] = color
                } else if (y == 8) { // если это самая нижняя строка искр
                    if (random(0, 20) == 0 && getPixColorXY(x, y - 1) != 0)
                        drawPixelXY(x, y, getPixColorXY(x, y - 2))
                    else
                        drawPixelXY(x, y, 0)
                } else { // если это не самая нижняя строка искр - перемещаем искорку выше
                    newX = if (random(0, 4) != 0) x else (x + WIDTH + random(0, 2) - random(0, 2)) % WIDTH
                    if (getPixColorXY(x, y - 1) > 0)
                        drawPixelXY(newX, y, getPixColorXY(x, y - 1))
                }
            }
        }
    }
}

// =====================================================================================
// ID 43 / 44 — "Вихри пламени" / "Разноцветные вихри" (whirlRoutine)
// =====================================================================================

// Vector2<float> (effects.ino 3760-3900) — only the members used by Boid::update()
private class WhirlPVector(var x: Float = 0f, var y: Float = 0f) {
    operator fun plusAssign(v: WhirlPVector) {
        x += v.x
        y += v.y
    }

    fun length(): Float = sqrt(x * x + y * y)

    fun magSq(): Float = x * x + y * y

    fun normalize() {
        if (length() == 0f) return
        val k = 1.0 / length()
        x = (x * k).toFloat()
        y = (y * k).toFloat()
    }

    fun limit(max: Float) {
        if (magSq() > max * max) {
            normalize()
            x *= max
            y *= max
        }
    }
}

// Boid (effects.ino 3911-3966) — only constructor + update() as used by whirlRoutine
private class WhirlBoid {
    var location: WhirlPVector = WhirlPVector()
    var velocity: WhirlPVector = WhirlPVector()
    var acceleration: WhirlPVector = WhirlPVector()
    var maxforce: Float = 0f
    var maxspeed: Float = 0f

    constructor()

    // Boid(float x, float y): acceleration = PVector(0,0); velocity = PVector(randomf(), randomf()); location = PVector(x,y);
    constructor(x: Float, y: Float, randomf: () -> Float) {
        acceleration = WhirlPVector(0f, 0f)
        velocity = WhirlPVector(randomf(), randomf())
        location = WhirlPVector(x, y)
        maxspeed = 1.5f
        maxforce = 0.05f
    }

    // Method to update location
    fun update() {
        // Update velocity
        velocity += acceleration
        // Limit speed
        velocity.limit(maxspeed)
        location += velocity
        // Reset acceleration to 0 each cycle
        acceleration.x *= 0f
        acceleration.y *= 0f
    }
}

// Boid::randomf() = mapfloat(random(0, 255), 0, 255, -.5, .5)
private fun EffectBase.whirlRandomf(): Float {
    val x = random(0, 255).toFloat()
    return (x - 0f) * (0.5f - (-0.5f)) / (255f - 0f) + (-0.5f)
}

class Sim043_FlameWhirls : EffectBase(43) {
    private val boids: Array<WhirlBoid> = Array(AVAILABLE_BOID_COUNT) { WhirlBoid() }

    override fun draw() {
        whirlRoutine(true)
    }

    private fun whirlRoutine(oneColor: Boolean) {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            setCurrentPalette()

            ff_x = random16()
            ff_y = random16()
            ff_z = random16()

            for (i in 0 until AVAILABLE_BOID_COUNT) {
                boids[i] = WhirlBoid(random8(WIDTH).toFloat(), 0f) { whirlRandomf() }
            }
        }
        dimAll(240)

        for (i in 0 until AVAILABLE_BOID_COUNT) {
            val boid = boids[i]

            val ioffset = (ff_scale * boid.location.x).toInt()
            val joffset = (ff_scale * boid.location.y).toInt()

            val angle = inoise8((ff_x + ioffset) and 0xFFFF, (ff_y + joffset) and 0xFFFF, ff_z and 0xFFFF)

            boid.velocity.x = (sin8(angle) * 0.0078125 - 1.0).toFloat()
            boid.velocity.y = (-(cos8(angle) * 0.0078125 - 1.0)).toFloat()
            boid.update()

            if (oneColor)
                drawPixelXYF(
                    boid.location.x, boid.location.y,
                    CHSV(((scale * 2.55).toInt()) and 0xFF, if (scale == 100) 0 else 255, 255)
                )
            else
                drawPixelXYF(
                    boid.location.x, boid.location.y,
                    ColorFromPalette(curPalette, (angle + hue) and 0xFF)
                )

            if (boid.location.x < 0f || boid.location.x >= WIDTH || boid.location.y < 0f || boid.location.y >= HEIGHT) {
                boid.location.x = random(WIDTH).toFloat()
                boid.location.y = 0f
            }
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

        ff_x = (ff_x + ff_speed) and 0xFFFF
        ff_y = (ff_y + ff_speed) and 0xFFFF
        ff_z = (ff_z + ff_speed) and 0xFFFF
    }

    // state of FastLED's EVERY_N_MILLIS(200) timer (CEveryNMillis)
    private var everyInit = false
    private var everyPrev = 0L
}

class Sim044_ColorWhirls : EffectBase(44) {
    private val boids: Array<WhirlBoid> = Array(AVAILABLE_BOID_COUNT) { WhirlBoid() }

    // state of FastLED's EVERY_N_MILLIS(200) timer (CEveryNMillis)
    private var everyInit = false
    private var everyPrev = 0L

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            setCurrentPalette()

            ff_x = random16()
            ff_y = random16()
            ff_z = random16()

            for (i in 0 until AVAILABLE_BOID_COUNT) {
                boids[i] = WhirlBoid(random8(WIDTH).toFloat(), 0f) { whirlRandomf() }
            }
        }
        dimAll(240)

        for (i in 0 until AVAILABLE_BOID_COUNT) {
            val boid = boids[i]

            val ioffset = (ff_scale * boid.location.x).toInt()
            val joffset = (ff_scale * boid.location.y).toInt()

            val angle = inoise8((ff_x + ioffset) and 0xFFFF, (ff_y + joffset) and 0xFFFF, ff_z and 0xFFFF)

            boid.velocity.x = (sin8(angle) * 0.0078125 - 1.0).toFloat()
            boid.velocity.y = (-(cos8(angle) * 0.0078125 - 1.0)).toFloat()
            boid.update()

            // oneColor == false -> ColorFromPalette branch of whirlRoutine (effects.ino 4356)
            drawPixelXYF(
                boid.location.x, boid.location.y,
                ColorFromPalette(curPalette, (angle + hue) and 0xFF)
            )

            if (boid.location.x < 0f || boid.location.x >= WIDTH || boid.location.y < 0f || boid.location.y >= HEIGHT) {
                boid.location.x = random(WIDTH).toFloat()
                boid.location.y = 0f
            }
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

        ff_x = (ff_x + ff_speed) and 0xFFFF
        ff_y = (ff_y + ff_speed) and 0xFFFF
        ff_z = (ff_z + ff_speed) and 0xFFFF
    }
}

// =====================================================================================
// ID 45 — "Магма" / Magma (magmaRoutine + LeapersMove_leaper + LeapersRestart_leaper)
// =====================================================================================

class Sim045_Magma : EffectBase(45) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            deltaValue = (scale * 0.0899).toInt()
            if (deltaValue == 3 || deltaValue == 4)
                curPalette = palette_arr[deltaValue]
            else
                curPalette = firePalettes[deltaValue]
            deltaValue = 12
            deltaHue = 10
            for (j in 0 until HEIGHT) {
                shiftHue[j] = (HEIGHT - 1 - j) * 255 / (HEIGHT - 1) // init colorfade table
            }

            enlargedObjectNUM = (((((scale - 1) and 0xFF) % 11) / 10.0) * (ENLARGED_OBJECT_MAX_COUNT - 1) + 1).toInt()
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT

            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()

                trackingObjectHue[i] = 50
                random8()
            }
        }

        dimAll(181)

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                drawPixelXYF(
                    i.toFloat(), (HEIGHT - 1 - j).toFloat(),
                    ColorFromPalette(
                        curPalette,
                        qsub8(
                            inoise8(
                                i * deltaValue,
                                ((j + ff_y + random8(2)) * deltaHue) and 0xFFFF,
                                ff_z and 0xFFFF
                            ),
                            shiftHue[j]
                        ),
                        255
                    )
                )
            }
        }

        for (i in 0 until enlargedObjectNUM) {
            leapersMoveLeaper(i)
            if (trackingObjectPosY[i] >= HEIGHT / 4)
                drawPixelXYF(
                    trackingObjectPosX[i], trackingObjectPosY[i],
                    ColorFromPalette(curPalette, trackingObjectHue[i] and 0xFF)
                )
        }

        ff_y = (ff_y + 1) and 0xFFFF
        if ((ff_y and 0x01) != 0)
            ff_z = (ff_z + 1) and 0xFFFF
    }

    // effects.ino 5935-5950
    private fun leapersRestartLeaper(l: Int) {
        // leap up and to the side with some random component
        trackingObjectSpeedX[l] = 1 * random8(1, 100).toFloat() / 100f
        trackingObjectSpeedY[l] = 2 * random8(1, 100).toFloat() / 100f

        // for variety, sometimes go 50% faster
        if (random8() < 12) {
            trackingObjectSpeedX[l] = (trackingObjectSpeedX[l] + trackingObjectSpeedX[l] * 0.5).toFloat()
            trackingObjectSpeedY[l] = (trackingObjectSpeedY[l] + trackingObjectSpeedY[l] * 0.5).toFloat()
        }

        // leap towards the centre of the screen
        if (trackingObjectPosX[l] > (WIDTH / 2)) {
            trackingObjectSpeedX[l] = -trackingObjectSpeedX[l]
        }
    }

    // effects.ino 5952-5988
    private fun leapersMoveLeaper(l: Int) {
        trackingObjectPosX[l] += trackingObjectSpeedX[l]
        trackingObjectPosY[l] += trackingObjectSpeedY[l]

        // bounce off the floor and ceiling?
        if (trackingObjectPosY[l] < 0f || trackingObjectPosY[l] > HEIGHT - 1) {
            trackingObjectSpeedY[l] = (-trackingObjectSpeedY[l] * WALL_FRICTION).toFloat()
            trackingObjectSpeedX[l] = (trackingObjectSpeedX[l] * WALL_FRICTION).toFloat()
            trackingObjectPosY[l] += trackingObjectSpeedY[l]
            if (trackingObjectPosY[l] < 0f)
                trackingObjectPosY[l] = 0f // settled on the floor?
            if (trackingObjectPosY[l] <= SETTLED_THRESHOLD && abs(trackingObjectSpeedY[l]) <= SETTLED_THRESHOLD) {
                leapersRestartLeaper(l)
            }
        }

        // bounce off the sides of the screen?
        if (trackingObjectPosX[l] <= 0f || trackingObjectPosX[l] >= WIDTH - 1) {
            trackingObjectSpeedX[l] = (-trackingObjectSpeedX[l] * WALL_FRICTION).toFloat()
            if (trackingObjectPosX[l] <= 0f) {
                trackingObjectPosX[l] = -trackingObjectPosX[l]
            } else {
                trackingObjectPosX[l] = WIDTH + WIDTH - 2 - trackingObjectPosX[l]
            }
        }

        trackingObjectSpeedY[l] = (trackingObjectSpeedY[l] - GRAVITY).toFloat()
        trackingObjectSpeedX[l] = (trackingObjectSpeedX[l] * WIND).toFloat()
        trackingObjectSpeedY[l] = (trackingObjectSpeedY[l] * WIND).toFloat()
    }
}

// =====================================================================================
// ID 46 — "Кипение" / Boiling (LLandRoutine)
// =====================================================================================

class Sim046_Boiling : EffectBase(46) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            setCurrentPalette()
            deltaValue = (10 * (((scale - 1) and 0xFF) % 11 + 1)) and 0xFF // значения от 10 до 110
        }
        hue2 = (hue2 + 32) and 0xFF
        if (hue2 < 32) hue = (hue + 1) and 0xFF
        ff_y = (ff_y + 16) and 0xFFFF

        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH) {
                drawPixelXY(
                    x, y,
                    ColorFromPalette(
                        curPalette,
                        (map(
                            inoise8(
                                (x * deltaValue) and 0xFFFF,
                                (y * deltaValue - ff_y) and 0xFFFF,
                                ff_z and 0xFFFF
                            ) - y * 255 / (HEIGHT - 1),
                            0, 255, 205, 255
                        ) + hue) and 0xFF,
                        255
                    )
                )
            }
        }
        ff_z = (ff_z + 1) and 0xFFFF
    }
}

// =====================================================================================
// ID 47 — "Водопад" / Waterfall (fire2012WithPalette)
// =====================================================================================

class Sim047_Waterfall : EffectBase(47) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        // CRGBPalette16(CRGB::Black, CHSV(Scale*2.57,255,255), CHSV(Scale*2.57,128,255), CRGB::White)
        // is constant within a frame -> built once per frame instead of once per pixel (identical result).
        val pal = if (scale != 100) {
            val h = ((scale * 2.57).toInt()) and 0xFF
            f_makeGradientPalette4(
                CRGB.BLACK,
                CRGB(CHSV(h, 255, 255)),
                CRGB(CHSV(h, 128, 255)),
                CRGB.WHITE
            )
        } else null

        for (x in 0 until WIDTH) {
            // Step 1.  Cool down every cell a little
            for (i in 0 until HEIGHT) {
                noise3d[0][x][i] = qsub8(noise3d[0][x][i], random8(0, ((COOLINGNEW * 10) / HEIGHT) + 2))
            }

            // Step 2.  Heat from each cell drifts 'up' and diffuses a little
            for (k in HEIGHT - 1 downTo 2) {
                noise3d[0][x][k] = (noise3d[0][x][k - 1] + noise3d[0][x][k - 2] + noise3d[0][x][k - 2]) / 3
            }

            // Step 3.  Randomly ignite new 'sparks' of heat near the bottom
            if (random8() < SPARKINGNEW) {
                val y = random8(2)
                noise3d[0][x][y] = qadd8(noise3d[0][x][y], random8(160, 255))
            }

            // Step 4.  Map from heat cells to LED colors
            for (j in 0 until HEIGHT) {
                // Scale the heat value from 0-255 down to 0-240
                // for best results with color palettes.
                val colorindex = scale8(noise3d[0][x][j], 240)
                if (scale == 100)
                    leds[XY(x, (HEIGHT - 1) - j)] = ColorFromPalette(WaterfallColors_p, colorindex)
                else
                    leds[XY(x, (HEIGHT - 1) - j)] = ColorFromPalette(pal!!, colorindex)
            }
        }
    }
}

// =====================================================================================
// ID 48 — "Водопад 4 в 1" / Waterfall 4in1 (fire2012WithPalette4in1)
// =====================================================================================

class Sim048_Waterfall4in1 : EffectBase(48) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        val rCOOLINGNEW = constrain((((scale % 16) * 32) / HEIGHT) + 16, 1, 255)

        for (x in 0 until WIDTH) {
            // Step 1.  Cool down every cell a little
            for (i in 0 until HEIGHT) {
                noise3d[0][x][i] = qsub8(noise3d[0][x][i], random8(0, rCOOLINGNEW))
            }

            // Step 2.  Heat from each cell drifts 'up' and diffuses a little
            for (k in HEIGHT - 1 downTo 2) {
                noise3d[0][x][k] = (noise3d[0][x][k - 1] + noise3d[0][x][k - 2] + noise3d[0][x][k - 2]) / 3
            }

            // Step 3.  Randomly ignite new 'sparks' of heat near the bottom
            if (random8() < SPARKINGNEW) {
                val y = random8(2)
                noise3d[0][x][y] = qadd8(noise3d[0][x][y], random8(160, 255))
            }

            // Step 4.  Map from heat cells to LED colors
            for (j in 0 until HEIGHT) {
                val colorindex = scale8(noise3d[0][x][j], 240)
                leds[XY(x, (HEIGHT - 1) - j)] = when {
                    scale < 16 -> ColorFromPalette(LavaColors_p, colorindex)          // Lavafall
                    scale < 32 -> ColorFromPalette(HeatColors_p, colorindex)          // Firefall
                    scale < 48 -> ColorFromPalette(WaterfallColors4in1_p, colorindex) // Waterfall
                    scale < 64 -> ColorFromPalette(CloudColors_p, colorindex)         // Skyfall
                    scale < 80 -> ColorFromPalette(ForestColors_p, colorindex)        // Forestfall
                    scale < 96 -> ColorFromPalette(RainbowColors_p, colorindex)       // Rainbowfall
                    else -> ColorFromPalette(RainbowStripeColors_p, colorindex)       // Aurora
                }
            }
        }
    }
}

// =====================================================================================
// ID 49 — "Бассейн" / Pool (poolRoutine)
// =====================================================================================

class Sim049_Pool : EffectBase(49) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            hue = ((scale * 2.55).toInt()) and 0xFF
            fillAll(CHSV(hue, 255, 255))
            deltaHue = 0
            deltaHue2 = 0
        }
        if (speed != 255) { // если регулятор скорости на максимуме, то будет работать старый эффект "цвет" (без анимации бликов воды)
            if (step > 24) step = 0
            if (step > 0 && step < 3) { // пару раз за цикл анимации двигаем текстуру по радиусу лампы
                if (random(2) == 0) {
                    deltaHue = (deltaHue + 1) and 0xFF
                    if (deltaHue > 31) deltaHue = 0
                }
            }
            if (step > 11 && step < 14) { // пару раз за цикл анимации двигаем текстуру по вертикали
                if (random(2) == 0) {
                    deltaHue2 = (deltaHue2 + 1) and 0xFF
                    if (deltaHue2 > 31) deltaHue2 = 0
                }
            }

            for (x in 0 until WIDTH) {
                for (y in 0 until HEIGHT) {
                    leds[XY(x, y)] = CRGB(
                        CHSV(
                            hue,
                            255 - aquariumGIF[step][(y + deltaHue2) % 32][(x + deltaHue) % 32] * CAUSTICS_BR / 100,
                            255
                        )
                    )
                }
            }
            step = (step + 1) and 0xFF
        }
    }
}

// =====================================================================================
// ID 50 / 51 / 52 — "Пульс" / "Радужный пульс" / "Белый пульс" (pulseRoutine)
// =====================================================================================

class Sim050_Pulse : EffectBase(50) {
    override fun draw() {
        pulseRoutine(2)
    }
}

class Sim051_RainbowPulse : EffectBase(51) {
    override fun draw() {
        pulseRoutine(4)
    }
}

class Sim052_WhitePulse : EffectBase(52) {
    override fun draw() {
        pulseRoutine(8)
    }
}

// effects.ino 716-786
private fun EffectBase.pulseRoutine(pMode: Int) {
    // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
    var pulseColor = CRGB()

    dimAll(248)
    var sat = 0
    if (step <= pcnt) {
        for (i in 0 until step) {
            val dark = qmul8(2, cos8(((128 / (step + 1)) * (i + 1)) and 0xFF))
            when (pMode) {
                1 -> { // 1 - случайные диски
                    deltaHue = hue
                    pulseColor = CRGB(CHSV(deltaHue, 255, dark))
                }
                2 -> { // 2...17 - перелив цвета дисков
                    deltaHue2 = scale and 0xFF
                    pulseColor = CRGB(CHSV(hue2, 255, dark))
                }
                3 -> { // 18...33 - выбор цвета дисков
                    deltaHue = ((scale * 2.55).toInt()) and 0xFF
                    pulseColor = CRGB(CHSV(deltaHue, 255, dark))
                }
                4 -> { // 34...50 - дискоцветы
                    deltaHue = (deltaHue + scale) and 0xFF
                    pulseColor = CRGB(CHSV(deltaHue, 255, dark))
                }
                5 -> { // 51...67 - пузыри цветы
                    sat = qsub8(255, cos8(((128 / (step + 1)) * (i + 1)) and 0xFF))
                    deltaHue = (deltaHue + scale) and 0xFF
                    pulseColor = CRGB(CHSV(deltaHue, sat, dark))
                }
                6 -> { // 68...83 - выбор цвета пузырей
                    sat = qsub8(255, cos8(((128 / (step + 1)) * (i + 1)) and 0xFF))
                    deltaHue = ((scale * 2.55).toInt()) and 0xFF
                    pulseColor = CRGB(CHSV(deltaHue, sat, dark))
                }
                7 -> { // 84...99 - перелив цвета пузырей
                    sat = qsub8(255, cos8(((128 / (step + 1)) * (i + 1)) and 0xFF))
                    deltaHue2 = scale and 0xFF
                    pulseColor = CRGB(CHSV(hue2, sat, dark))
                }
                8 -> { // 100 - случайные пузыри
                    sat = qsub8(255, cos8(((128 / (step + 1)) * (i + 1)) and 0xFF))
                    deltaHue2 = scale and 0xFF
                    pulseColor = CRGB(CHSV(hue2, sat, dark))
                }
            }
            drawCircle(emitterX.toInt(), emitterY.toInt(), i, pulseColor)
        }
    } else {
        emitterX = (random8(WIDTH - 5) + 3).toFloat()
        emitterY = (random8(HEIGHT - 5) + 3).toFloat()
        hue2 = (hue2 + deltaHue2) and 0xFF
        hue = random8(0, 255)
        pcnt = random8(WIDTH shr 2, (WIDTH shr 1) + 1)
        step = 0
    }
    step = (step + 1) and 0xFF
}

// =====================================================================================
// ID 53 — "Осциллятор" / Oscillator (oscillatingRoutine)
// =====================================================================================

class Sim053_Oscillator : EffectBase(53) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
            step = 0
            if (scale > 100) scale = 100
            if (scale <= 50)
                curPalette = palette_arr[((scale / 50.0f * (palette_arr.size - 0.01f)).toInt()) and 0xFF]

            // случайное заполнение
            for (i in 0 until WIDTH) {
                for (j in 0 until HEIGHT) {
                    noise3d[1][i][j] = random8(3)
                    noise3d[0][i][j] = noise3d[1][i][j]
                }
            }
        }

        hue = (hue + 1) and 0xFF
        val currColors = Array(3) { CRGB() }
        if (scale == 100) {
            currColors[0] = CRGB(CHSV(hue, 255, 255))
            currColors[1] = CRGB(CHSV(hue, 128, 255))
            currColors[2] = CRGB(CHSV(hue, 255, 128))
        } else if (scale > 50) {
            val h = ((scale - 50) * 5.1).toInt() and 0xFF
            currColors[0] = CRGB(CHSV(h, 255, 255))
            currColors[1] = CRGB(CHSV(h, 128, 255))
            currColors[2] = CRGB(CHSV(h, 255, 128))
        } else {
            for (c in 0 until 3)
                currColors[c] = ColorFromPalette(curPalette, (c * 85 + hue) and 0xFF)
        }
        clear()

        // расчёт химической реакции и отрисовка мира
        val colorCount = IntArray(3) // uint16_t colorCount[3] = {0,0,0};
        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT) {
                if (noise3d[0][x][y] == 0) {
                    colorCount[0]++
                    if (calcNeighbours(x, y, 1) > 2)
                        noise3d[1][x][y] = 1
                } else if (noise3d[0][x][y] == 1) {
                    colorCount[1]++
                    if (calcNeighbours(x, y, 2) > 2)
                        noise3d[1][x][y] = 2
                } else {
                    colorCount[2]++
                    if (calcNeighbours(x, y, 0) > 2)
                        noise3d[1][x][y] = 0
                }
                drawPixelXYFseamless(x + 0.5f, y + 0.5f, currColors[noise3d[1][x][y]])
            }
        }

        // проверка зацикливания
        if (colorCount[0] == deltaHue && colorCount[1] == deltaHue2 && colorCount[2] == deltaValue) {
            step = (step + 1) and 0xFF
            if (step > 10) {
                step = if (colorCount[0] < colorCount[1]) 0 else 1
                if (colorCount[2] < colorCount[step]) step = 2
                colorCount[step] = 0
                step = 0
            }
        } else {
            step = 0
        }

        // вброс хаоса
        if (hue == hue2) { // чтобы не каждый ход
            hue2 = (hue2 + random8(220) + 36) and 0xFF
            val tx = random8(WIDTH)
            deltaHue = noise3d[1][tx][0] + 1
            if (deltaHue > 2) deltaHue = 0
            noise3d[1][tx][0] = deltaHue
            noise3d[1][(tx + 1) % WIDTH][0] = deltaHue
            noise3d[1][(tx + 2) % WIDTH][0] = deltaHue
        }

        deltaHue = colorCount[0] and 0xFF
        deltaHue2 = colorCount[1] and 0xFF
        deltaValue = colorCount[2] and 0xFF

        // вброс исчезнувшего цвета
        for (c in 0 until 3) {
            if (colorCount[c] < 6) {
                val tx = random8(WIDTH)
                val ty = random8(HEIGHT)
                if (random8(2) != 0) {
                    noise3d[1][tx][ty] = c
                    noise3d[1][(tx + 1) % WIDTH][ty] = c
                    noise3d[1][(tx + 2) % WIDTH][ty] = c
                } else {
                    noise3d[1][tx][ty] = c
                    noise3d[1][tx][(ty + 1) % HEIGHT] = c
                    noise3d[1][tx][(ty + 2) % HEIGHT] = c
                }
            }
        }

        // перенос на следующий цикл
        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT) {
                noise3d[0][x][y] = noise3d[1][x][y]
            }
        }
    }
}

// =====================================================================================
// ID 49 helper — aquariumGIF[25][32][32] (effects.ino 799-1651, PROGMEM)
// =====================================================================================

// hex dump of the 25 frames (each frame: 32 rows x 32 bytes = 1024 bytes = 2048 hex chars)
private val f_aquariumGifHex: Array<String> = arrayOf(
    "00000000348f390000000000000000000000000889e17719000000000000000000000000379b31000000000000000000000000067fdd770a0000000000000000000000003794230000000000000000000000004088787a3e0000000000000000000000004a71030000000000000000000317388762002167240000000000000000000000775000000000000000000011201b19462e00003e731c00000000000000000255c7610000000000000000161f070000021400001aa68f4c22040000000d2062b3c897470c00000000001020000000000019000047746a70776c4d29117b959b60314261675d28000002230400000000002f594a3e0e010a274d6a797cc5b12e000000002a6982440f2e1c00000000000064b64500000000000003256c8262000000000000003982837926000000000038c2830300000000000000000e5e45000000000000000028abec8f3121283959a2c454000000000000000000005d480000000000000000006dedb97d6e6d655543665e010000000000000000005c4d0000000000000000006d993d1d1810020000135a25000000000000000000565200000000000000000d835900000000000000002c500200000000000000004d5800000000000000005598270000000000000000004f2f0000000000000000415d000000000000003ab4971b0000000000000000001a540b0000000000000031610700000000125b9077603b000000000000000000003a410000000000000038782d00000b437e7935060d352200000000000000000007542f00000000000070c396484d79814c0b000000022f1c000000000000000000347b542f27221f30bfc9a6adae7222000000000000053317000000000000000035a3ac817a78788e925a225b832e00000000000000000a35100000000000002174713a27272d3761461800004d2e00000000000000000010340700000000266251080000000000102f090000323e000000000000000000001b3303000430503a03000000000000012f0d00001e480300000000000000000000343b223d391e050000000000000003461f00000f4f12000000000000000000000f656c2f0200000000000000000001745f100016693200000000000000000000005f590000000000000000000000194b423a395b916f130000000000000000000d5b38000000000000000000001a4e0000092e7981757253433d372f29241e204e7b390000000000000000062f3f1f00000000376560817267696b6d6f6f6c7198b25517040000000000203e30060000000000116c75320a080a0d12181f242d4a8e934a1600000016363916000000000000000e7d6700000000000000000000001e889c451118323a200000000000000000001f844a00000000000000000000000035b1a560462604000000000000",
    "0000000038590a00020300000000000000000010938d0e000000000000000000000000004673180000000000000000000000002aa5a11a000000000000000000000000005f750600000000000000000009223058c6d33e00000000000000000000000000704900000000000000000023322818196dd78b1100000000000000000000001b7f2c000000000000000d342808000000098dc37f2a080000000000000000006dc64a00000000000019502300000000000067caa27a6e542c080000000b2470bac5954407000000005345000000000000007ba6362c4e707f76572f138ea89b512844686743120026711100000000000007915c00000005244c6c8088d6ac1d000000002b5864669e7200000000000000489c190000000000000023748b57000000000000001b6ceba400000000000025b77a000000000000000000156b3e00000000000000000292ef771e151d3053abd551000000000000000000036b420000000000000000004aead17f737672685f7f5c000000000000000000046a480000000000000000005caf5d2d261e0c0000236219000000000000000002654e0000000000000000007e7604000000000000003d4b0000000000000000005d5500000000000000002b943800000000000000000859220000000000000000505a0000000000000000788a0e0000000000000000002a5403000000000000004365000000000000005ac36700000000000000000000004938000000000000004c903400000000206a9b8b5a0c0000000000000000000010571b0000000000008fe2ac63433e658b73311130320100000000000000000000345b120000000020b5937f84a4c5a552060000002127000000000000000000000c69804c3a415a993d030007399d6e06000000000024240000000000000000001275aa827388baab0000000000395801000000000000291d0000000000000004556e341514347a4a0000000000135511000000000000032f130000000000044f5d12000000003c210000000000035227000000000000000c3208000000034e5a0b00000000003120000000000000433700000000000000001c300200064a5c0b0000000000004e492c00000000003e4e0000000000000000002f321c4b5f110000000000001c717c4a3a1e0400016b942d0000000000000000195d6d5d210000000000002546363402213941456aa9ac84634d3f36302c292d4181813a03000000001835300e00000000001c5da57b334e7a72605f6365646573a694420700001330351a000000000000000024672300001d1305070d12171c295ca77e281c2f3722010000000000000000001e4b0300000000000000000000000469b78050280600000000000000000000002a4d0100020200000000000000000025b0a528000000000000000000",
    "0000000a54210000000000030f040000000002509c57000000000000000000000000000f5c24000000000000000900000c254285d7810a00000000000000000000000013673a00000000000000092f4140342b40b6be31000000000000000000000000177b4100000000000000187a470f00000037cd8b0e0000000000000000000000338b25000000000000004d5800000000000095ed7b2d0b00000000000000000b8ac93b000000000000105f0900000000000069e59d756f59310c000000113384bebc8e410700000000464000000000000000739d3225476c7e775b35199cb18f4021436868441100186b16000000000000048d5c000000021e45677f8dd8990e000000002d5a6562967800000000000000429c1b000000000000001e768a46000000000000001c69e8ab00000000000018ac7b0000000000000000001c70330000000000000000008aea72140a112347aad64a0000000000000000000b713700000000000000000038e3e0806f757573758e510000000000000000000c713d00000000000000000044b67c3e342b17040134620d00000000000000000a6d440000000000000000006d8a1200000000000000493f000000000000000005654b00000000000000001590500000000000000000125b15000000000000000058510000000000000000558f17000000000000000000384b00000000000000005265000000000000001190610000000000000000000003512a000000000000006caf4805000000000c83a62a00000000000000000000001c570f000000000000bae8b88562452f4481a782250000000000000000000000003c4a000000000047935e5a6b839fbdb77f372f3b08000000000000000000000009574006031b68aa07000000042d979e2c0000172a040000000000000000000000337e726a9ba8520000000000001d6820000000162601000000000000000000003c888ea5b23e00000000000000005230000000001c210000000000000000002a613b1d555c00000000000000000042440000000000251900000000000000265a2900002e4700000000000000000033560000000000052c0e0000000000245928000000447a1c00000000000000003a892c0000000000102d040000002059300000022851675e1d380f000000000c7db88443170000000232370d03245a3b04011a2f2c130b314f364538231433797b5050646f5e43383d4e726a546e501c22352f14000000000c000d325c8aa15c0c00000738746f58575f74a0bf8b4a42381d000000000000000000001982710000000000001f1f0a0b121d4aa9b16c33050000000000000000000000005132000000000000020000000000045da95700000000000000000000000000034d23000000000004110000000000003c854500000000000000000000",
    "00000036490000000000000000013f7a280000000b703b0000000000000000000000003a47000000000000000000239c942a0f07338c470000000000000000000000003d490000000000000000003397693a2c3f95cb5d000000000000000000000000405304000000000000000365370000001062e5a01a000000000000000000000054781b000000000000003b4d00000000000098f484310f00000000000000001fa9cf3c000000000000095c0f00000000000062e19d74705c3610000000184597bfb68b4207000000003e46000000000000006e9d302141667b785e3b1fa8b5802f1b426869441100116a1d000000000000028a5f00000000193f617e92d78302000000002e5b66608e7e000000000000003c9b1d000000000000001a788836000000000000001d66e4b10000000000000da27c00000000000000000024732800000000000000000081e56d0b0107163aa4d54500000000000000000014752d0000000000000000002ad9ea806a70747a8a994600000000000000000015763200000000000000000033bc9e554239230d09445d040000000000000000127339000000000000000000629c3100000000000001523100000000000000000d6c40000000000000000018854900000000000000001e580a0000000000000006604700000000000000005e6c00000000000000000000443f0000000000000000636700000000000000227f23000000000000000000000c551c0000000000000096d0651e03000000056d5d000000000000000000000000295106000000000012d1d9b69d8866402d65912300000000000000000000000000473f00000000187d642e334b6e8c9eb9e2940f000000000000000000000000000f552e01063b94a70000000000082e8dd7953b03000000000000000000000000002d654768a67d1f000000000000000c787444320b0000000000000000000000000a66babc6100000000000000000000475e152027020000000000000000000000157ada7e00000000000000000000002f5f0e001a1e000000000000000000000a508dac5100000000000000000000002b7d3300002917000000000000000010557f767d6b13000000000000000000005ab8843b171f39140000000000001769946a3a2346581c00060000000000004b8e75636866545254270a01020a2d81a2611b0000012e57394e2e0b0000206877340502133a6a879c9c7c666576a6ab5108000000000014471f43555a74925d0d00000000000e5fa7b68a6d85cdcb5503000000000000000000002079b95c0000000000000000176b530a000d719328000000000000000000000000376d0c00000000000000000b4f170000001f74270000000000000000000000002d4e00000000000000000023560c0000000c6930000000000000000000",
    "000007512000000000000000000668400000000000267b23000000000000000000000c531c0000000000000000117c7b0100000000297e24000000000000000000000e511800000000000000000066c26123160a05569025000000000000000000000d5117000000000000000004746d33292d335cc1bf3a0000000000000000000015642f0000000000000000365a000000000630bffe913811000000000000000045b2963800000000000004561300000000000066db996e695b38140000001f57a3b8ad8f49090000000033470000000000000062942c1b375b72725c3d23aaad6a251e406868400f000a6323000000000000007f5c000000001335567690c76700000000002d5861587f7c0100000000000034921e0000000000000016757e25000000000000001c61d6b20100000000000490770000000000000000002a6d1c0000000000000000007ce7801100000b2b93c63e0000000000000000001d70200000000000000000003adce1917c7371799698370000000000000000001e72250000000000000000005ea0585070683a1a1350510000000000000000001b702b0000000000000000148341000000080000000a52210000000000000000156a320000000000000000596a0000000000000000002a4d02000000000000000c633b000000000000001b802400000000000000000000492e00000000000000047269000000000000006361000000000000000000000015500f00000000000005badc7e3f1c0300003c841f000000000000000000000000334400000000000031c1aea09d998465629d6b00000000000000000000000000044a2e0000000142a32f0d12274b7093d7e2500000000000000000000000000000195325051b6aa67e0000000000001168d27b0000000000000000000000000000003863558c9e480000000000000000006fae2800000000000000000000000000001478c59d270000000000000000000017a27d00000000000000000000000000001792c5360000000000000000000000006ac661140c01000000000000000000024ecb9a090000000000000000000000005ae1d87d31060000000000000000094f9ea7842d00000000000000000000002d8c959bb08b400e0000000000011c679c7033445f230000000000000000003a7e561c184899ad7c57483f3839558ca1580f00012a593a032500000000125e7b36000000002898ddb7918c99a2a0a85a0500000000164e524e4b36274d8464160000000000004e9f5b2323386e896e21000000000000002b022c66a5ae4b00000000000000003d590000000003676c10000000000000000000001789650000000000000000003f3d0000000000457a130000000000000000000001562b00000000000000000049370000000000327d1d0000000000000000",
    "0000304a00000000000000000025610700000000000d202b3100000000000000000036460000000000000000003b810d00000000000824322f00000000000000000038430000000000000000003baa5f00000000000d2e352a000000000000000000363e0000000000000000001dadac3e2720161643464633000000000000000000414f0000000000000000003c7b2a19202b3a75a076847125010000000000001078a1451403000000000000572000000000002da5cea283725e40261202004778b7b4948960100000000029470000000000000076b5431f365b7c7a635b54bebc62262e4c6d6e400e00035a26000000000000007a5f0000000120241e3372987200000000022d565e53727d050000000000002d8a1f00000000000000000d5a37000000000000001c61d0c219000000000000817200000000000000000000672a00000000000000000486fdad4222140d2488b83900000000000000000008812000000000000000000068cda5837e838f94aa9829000000000000000000317d1d000000000000000012895e0e0e1d32545a3b5f43000000000000000000377021000000000000000053750300000000000e0c21501100000000000000002067240000000000000016812b000000000000000000383f0000000000000000136631000000000000005e6900000000000000000000084b1e000000000000000b87760c0000000000258123000000000000000000000021480500000000000014d5dd94633e1a07187d65000000000000000000000000003c360000000000045e9c7d82909c978dacaf33000000000000000000000000000c4b200000001b75b20b00000a274e86eecf2a0000000000000000000000000000244e1e0d3e939949000000000000005dcc6700000000000000000100000000000045656fa57b1900000000000000000081ab1800000000000001020000000000002596ca6c030000000000000000000025b06f00000000000005020000000000002bad99080000000000000000000000007cc4430000000003030000000000000b6dc758000000000000000000000000005df2db6b261018130000000003143169b0b75b000000000000000000000000258ea8adbcb78e5b3b292734465663779f8455673600000000000000000000317f64241a439cdccea69b99846e553d44603d0f24593f03000000000000085681420100000024a0ce7b627269330700113d1b00001450552147200303387b6f2000000000000971590000001e2800000a340c000000023459395e7390994d010000000000000e64230000000014140012340800000000000c001279b5460000000000000000196113000000000119041a330500000000000000003762030000000000000000215e0a00000000001317223202000000000000",
    "00054e2000000000000000000059400000000000020c0000001130040000000000094b1b0000000000000000005a450000000000000c020000132d0100000000000c4c190000000000000000016f670000000000000c01000019300000000000000b491400000000000000000571b23c03000000092400000045570a00000000001b571d0000000000000000005ab66e2f2829375b4417204d86915d270d0000304c94650f00000000000000016143040a16265fa0826d5e4d404f7c876d5b4593b8caa0705c4f2500000000204800000000000075c167160000002b383040615ecc863b3d577674430e00004b25000000000000508508000000000000000000137a34000000082d51574b61780e0000000000005e49000000000000000000001262150000000000001b5ebfd1480000000000218228000000000000000000001f630c000000000000000e97eea96a50413546aba21400000000000000000000316101000000000000001289814a4e5e676a87d6b934000000010300000000004f57000000000000000049781200000000051357a5680b000002070100000000803f00000000000000117932000000000000000263751900000000010100021c8826000000000000005467000000000000000000296d3900000000000000054c722e000000000000197a260000000000000000001248520e000000000000002a99811f0000000000625f000000000000000000000a243f37000000000000002acbc097795c3925558b27000000000000000000000813103f21000000000022835f46556d8592a9d6890a00000000000000000000080a001742110000054290950000000008286edda41300000000000000000000090600002c43181e649867170000000000000059bd4d000000000000000000000a030000064a64849541000000000000000000008b9b0c0000000000000000020b000000003baaab31000000000000000000000033b05b0000000000000000110c0000001362ba600000000000000000000000000186b32d0000000000001732222431405cadb830000000000000000000000000005eecc4511704010c3b7170686761535284aa410000000000000000000000001c86b1b8b9a67e748a9c8c694b2d1606062f8f7b050000000000000000000024766a2d255baef4ebb2773d1600000000000d61874e040000000000000000487b49060000014bb88e392f2b07000000000006454e564f1b0010000000256b7128000000000037751700000e1b0500000000073b270c34583f554b4165855107000000000000435b000000000a1400000000093511000015431a5fa89e310000000000000000504b00000000000f090000000c3108000000000012754900000000000000000057420000000000070d0000000f300600000000",
    "00364a0000000000000000002670100000000000050400000000000c2f06000000303b0000000000000000002372130000000000050500000000000c2d0200000033390000000000000000001a761c0000000000040600000000001e3e02000000403a000000000000000000168c4500000000000c03000000022471873100003261520000000000000000001da1ac2d0a0000142d0400143f5f73869894683d94bc9c2d0000000000000000198c9a482b305771453552685e4027214365646f4dd7f3955538241003000000235e10000211479394845a260000000008000009006cc079555f6e7457170000452a000000000066b6430000000000000000000000397b1b00041c3a545b4c5c802200000000005f6400000000000000000000000038640000000000002062c1e47c2e100200308d38000000000000000000000000455d000000000000002aadba8272686067bfc52b00000000000000000000000057520000000000000048822b0c142433468acb5f000000000000000000000000683a0000000000000f743b0000000000000271a41a000000000000000000001a72190000000000004f69000000000000000009907d00000000000000000000556800000000000016782800000000000000000030a855000000000b000000009e5d000000000000595f000000000000000000000064a9420a060d2a27131343dca24917010000337c2200000000000000000000001693862408090b18263c8abca89689765e5b93690000000000000000000000000051782a000000001c62ab2a1e2d486685c8dc56000000000000000000000000002d4f3f070000236e916500000000000c59cc870400000000000000000000000022203635173b83802f000000000000000062b739000000000000000000000006220b1d567697711300000000000000000007998f03000000000000000000002737203383cf840f000000000000000000000044b44a0000000000000000003b8277646baac8490000000000000000000000000793a61c0000000000012d73a7966745375c9f550000000000000000000000000064ecb13f130b183f779c955f2509000010767a0400000000000000000000001683c0c6bea490979b89591c0000000000003e9233000000000000000000001a707237377ddff4a95f2602000000000000000d82780000000000000000003c78520c0000198cb9572b1d0200000000000000004aa64d000000000000186175320000000004736703000c1506000000000000001a899940063314164d7b5a0f00000000000e7334000000040f030000000000000d56625a4f597d978433000000000000001a711c0000000005090000000000000940250726096e91230000000000000000236f120000000000070100000000000a340d0000",
    "2b602300000000000000000064550000000000010100000000000000000739241b420c000000000000000000625a00000000000002000000000000000006311329480c00000000000000000059620000000000010300000000000000002a4f205865170000000000000000004871000000000001050000000000143255889f69bcb43d00000000000000000036922700000000110000000a38627575717893a67ce9a71c000000000000000030b4972a131229240513467272543219142423300071efa54118060000000000419370393c6a593551756d3c0a000000000000000007adce7a605b4e3a240d125751000001337a8e7e3f0500000000000000000000006c80241d344b606c5d679e5a000000038e9b1e000000000000000000000000005d5800000000073174c7cb8b60403971b152000000000000000000000000000064430000000000005d9e583b444d5ea2d96000000000000000000000000000097233000000000010714400000000032193a61500000000000000000000000021791a00000000004c64000000000000001aa471000000000000000000000000426e0200000000187426000000000000000045b13a00000000000000000000006b4d0000000000575a000000000000000000007ba0130000000000000000004ea13e0000000026721c00000000000000000000159f78000000000000000000ede4844419091a72570000000000000000000000003fa549000000000e2c3477c39b8e88807fa29d2c0000000000000000000000000069952b0000144593d1dd1b0d11213c6cd0bd2c000000000000000000000000001986863b335191c2a05000000000000048ba6c00000000000000000000000000015a9b7057869f5a0d00000000000000006eac260000000000000000000000001e739ba8ad9c440000000000000000000013a37e00000000000000000000003288a88faad36f04000000000000000000000055b03700000000000000002a75a492553043946e0000000000000000000000000f9b940f00000000063679a69c5e1c0000055e86150000000000000000000000006ae49a331a295184a499601f0000000000288f4b00000000000000000000000f7dcad2c2aea59c83511900000000000000037087070000000000000000001066774453b6e798481500000000000000000000309b4a00000000000000002e715913000553ad77290b000000000000000000000170910d00000000000d54753b000000003d9a4d0b0a0d04000000000000000000259b65000200053971611800000000004c7d0500000409020000000000000000005dac4f605370763a000000000000005861000000000004000000000000000000208c99699c7416000000000000000060560000000000010100000000000000000e5358",
    "00396e0e00000000000000247a1a00000000000000000000000000000909000000365d0400000000000000217c1e0000000000000000000000000000060600000047590000000000000000187c280000000000000000000000000000182300001d746500000000000000000a773b0000000000010000000000000a2f708c4815a1d88c090000000000000000695d000000000501000000012c5a74808892979277dbd84500000000000000004f8c2200020c0700000539707c644125182745540034caba380400000000000040a473241410050a346f7b4f1800000000000000000053d9a55537251306021a709f6e492d1d30627b5311000000000000000000000016998b4643505759608ac1a46e6b7c808b7322000000000000000000000000000e754800000a26549dbd86656470afee991e0000000000000000000000000000146f27000000002a7f571104081745b1a3190000000000000000000000000000277315000000004a590300000000002fa8620000000000000000000000000000436d030000001d681e0000000000000057aa28000000000000000000000000006358000000015c4f0000000000000000028c9004000000000000000000000017834000000743731c00000000000000000025ac62000000000000000000000680a7491c0e1a5554030000000000000000000057ad320000000000000000009ffacb672904012f390000000000000000000000028290100000000000122341cca2826e3e06002833000000000000000000000000219363000000000a51b1d62f0d0b21414325393e000000000000000000000000004993440a0b287ac3c27b00000000002859765d080000000000000000000000001b88b9857fb2c98729000000000000001c899b240000000000000000000000034eabe4e0fad862090000000000000000002da968000000000000000000002875a3956b6db09821000000000000000000000062a024000000000000002c73a296591e080b49862d000000000000000000000017987a080000000f3f7da59b621f00000000137a5d0000000000000000000000006acd7c333b6089a090591d0000000000000053891800000000000000000000096fcad7c1a9937240120000000000000000001b8a5c0000000000000000000755725484cb8933070000000000000000000000005a951c000000000000001f605918033086681a000000000000000000000000001f9584040d00000005416a4104000011838422060301000000000000000000000662a06166321132625e1f00000000118963020103020000000000000000000005383b563d899581430300000000001a802d0000000000000000000000000000091d00000062ac4200000000000000207a1c00000000000000000000000000000b0d0000",
    "0000116c3200000000000061560000000000000000000000000000130a0000000000186e290000000000005f590000000000000000000000000000100700000000001f6d1e000000000000576000000000000000000000000000001c0c0000000000376e140000000000004870010000000000000000000000000e63610b00002828717e1200000000000032872c000000000000000000001d4f80a9b3885e40909ddaab1f0000000000001b82610f020100000000002a688172573d4168919d2c55bbdd60010000000000186d56160000000000236683602800000000021c2100001da7bc4f16050000053e8e672107030418527f652000000000000000000000000049b88b554e5356699ec8ae84644a517c783200000000000000000000000000002f8e6444587081a7a9787086a1c6cc831e0000000000000000000000000000003f9b571e141730634d10050f3088d57200000000000000000000000000000000789d27000000073a1c000000000472a32300000000000000000000000000002cad5b0000000006330e00000000000e947b00000000000000000000000000008b970f000000000b330a00000000000037ac4700000000000000000000000055b43d00000000000d3106000000000000006ea41a0000000000000000000037b26c0000000000000e3004000000000000000e988001000000000000000000af8d150000000000000e3004000000000000000036a550000000000000001a4cc646000000000000000d30050000000000000000005f942500000000001872e28559230000000000000b300700000000000000000010807e1d0304103e93cabd1b304333080000000008300a0000000000000000000056c3b177708fc1b5682500000930401b00000006310e0000000000000000003a91d5dec9e1faab3a00000000000019422d000005351200000000000000286e9d966a4e5681b6690400000000000000083b3909093a1c000000000635769f955c2006000011667007000000000000000000314328463d05011a4d83a0925b1e000000000000307e31000000000000000000003a617682656e89957f4a1600000000000000000b7070000000000000000000001480c4ddb9875b2e0a000000000000000000000044a05100000000000000000246778bb9862800000000000000000000000000002c859040520c00000000114f56242873610a0000000000000000000000000000313c31634c652c0108335b4309000460722301000000000000000000000000052a08000800387a716f6325000000005d903103000000000000000000000000111c00000000003fae87140000000000607f060000000000000000000000000016130000000000127c49000000000000615e0000000000000000000000000000150d000000",
    "000000005b5d000000002f7c1800000000000000000000000000210b00000000000000016656000000002b7416000000000000000000000000001f0a00000000000000086e4a000000002478200000000000000000000000000022070000000000000013763d000000001a7e44000000000000000000000000004f34000000000000003a862f0000000010715c0c000000000000000000001259b8bc5d2607006047477d8d370000000010624b0d00000000000000001c5c858d848692968f7c878fb5bc8564280f0a0b316f4a05000000000000165b89723b0e00000a35748d02195aabbaaa846d696c8bb87923010000000b4581763300000000000000000000000069d190565056607cb6cb92542e21386f804401000000000000000000000000006da02e020000041242a2c3a5a0a6a77f240000000000000000000000000000119b6f000000000000074e645071cdd1470000000000000000000000000000005ab02d00000000000000313100003bac7200000000000000000000000000000dad7c00000000000000002c1e00000051a6330000000000000000000000000077b42000000000000000002e1a00000000829008000000000000000000000047c2570000000000000000002e160000000021a6640000000000000000000000be84030000000000000000002d12000000000053aa3400000000000000000b49a119000000000000000000002d11000000000002808f10000000000000003bbf3600000000000000000000002c12000000000000219363000000000000108bb10500000000000000000000002c14000000000000004e9c500f0200061c7cbe600c00000000000000000000002a18000000000000002faee3a27c7077a6e1ad4b3f1800000000000000000000271a0000000000003487c1dad1cad1f4f1975c4e243e3106000000000000000025250000000333749a926541404d6399ac4f100a00082d3b17000000000000002c430e1446809e8d551c030000000124745b0000000000173c280000000000004485808a96814a160000000000000004508a2e000000000008383304000000188bd09f67320b0000000000000000000242918328400000000000383f12081d79c4822a0300000000000000000000000b48424e7268590f0000000652706a96c77c1900000000000000000000000000243600002309536a2e00001c618887bea32f00000000000000000000000000013312000000000038755e4a624f22236e791e00000000000000000000000000122f000000000000002d919f49020000477327000000000000000000000000002022000000000000000065800d00000036803c000000000000000000000000002315000000000000000053630000000031892f00000000000000000000000000220d00000000",
    "0000000011452f394016002f250000000000000000000000002e0f000000000000000000303a0e3b500b00152b0000000000000000000000002e0f00000000000000000d44130035540900012a0c00000000000000000000002d0e0000000000000000362f000026520d000024200000000000000000000000402000000000000000233e04000015521600001b220000000000000000000019929823000000000d30521500000013613b00001d2200000000000000000c498cb8c5a27b583215a2994603000007439d9d3b16383200000000000009477e7951271e3d63899d9e7ca2662318376786939f9b90935e150000000333757c4305000000000005375e00348e8a85836a44282b5088c7c2632112215a7d530c0000000000000000000000007edf8a330900000000124dafd19a7180782b000000000000000000000000000097a61b00000000000000002fa0dfe3a32d000000000000000000000000000039b64800000000000000000000427faba32b00000000000000000000000000009892040000000000000000000021463f8e6c0000000000000000000000000063bb30000000000000000000000019350d40973c000000000000000000000000c5670000000000000000000000001a2d00006b8f13000000000000000000055998090000000000000000000000001b25000014906c0000000000000000003dce2c000000000000000000000000001b220000003d983f000000000000000996b900000000000000000000000000001a220000000063851b0000000000005db95700000000000000000000000000001923000000001d897f2a0d03010942ac7c0e00000000000000000000000000001627000000001f89e5c5977f717fbaa23200000000000000000000000000000015380500053a7ea4b5babcc2c7eaff8c25000000000000000000000000000000205a434b758b794e2d283243597fc4ca64142e000000000000000000000000004bb1ab8c6c3a100000000000021f61cdd07da8550d000000000000000000002eafcd772c070000000000000000134e6c9fccbdc37a24000000000000000028a4c1560c000000000000000000002f3d121f693b9eca9a3e030000000000289dbd52050000000000000000000013410e000000001a79c2b359140000032b96ba5306000000000000000000000032300000000000000553b1c27c41314899ba57080000000000000000000000063f1100000000000000003ba9c18172a4c769110000000000000000000000001c380000000000000000000051976c518c9837000000000000000000000000002b2800000000000000000000346e4b26486438000000000000000000000000002e1a000000000000000000003b4f372928293e0e0000000000000000000000002d110000000000",
    "000000213b020a65780b000000173c010000000000000000371600000000000000000138170000536600000000003717000000000000000039170000000000000000212f00000045610200000000292b00000000000000003819000000000000000c35080000003a6508000000001d3500000000000000003b200000000000000535140000000028681200000000163903000000000000005d650000000000003f1e0000000000186f2c0000000010380700000000000144acd488431a010012370000000000002899860c000000123a06000000002e6a816f687b898c847b722400000000073b86ccdc9b501a07344b100000205f774e150000000a2e60ad9c5d11000e427f978c70789fb0a5929c79321e44715a1a00000000000000001b725c69618c9f8043150608173d73a7e1de8c79753400000000000000000000000c20b8d88c3d08000000000000001d60ccffaf360000000000000000000000000039cb870d000000000000000000000048dfbf2100000000000000000000000000959a0d000000000000000000000000067ed24f0000000000000000000000000abe38000000000000000000000000000039c69c0700000000000000000000037e7b000000000000000000000000000000148cc7480000000000000000000040d01b0000000000000000000000000000000452a38d150000000000000000089fae0000000000000000000000000000000000385e875c00000000000000005fbe4f00000000000000000000000000000000002b37477c3a0000000000002faa7d0a00000000000000000000000000000000002f332269924e1f0e0608268f972800000000000000000000000000000000000b545a457acac9a48f7d7aa7b5540500000000000000000000000000000000004473667f8e828999a7b1c6fec3460a000000000000000000000000000000003c6745556837181319263b5d9de3ac40061b000000000000000000000000003661323b57220000000000001651a4d9c972b23e00000000000000000000002f622f32562500000000000000184d4156b6edece36c0f000000000000000025663c37582900000000000000013b3502011f8146cafca2350b0000000000226d5c4b5a2700000000000000001b480a00000000001c9bffd07a503c34334b858e715c1e0000000000000000003b35000000000000000984e2a57364636a88c3af6417000000000000000000084814000000000000000017857625141a2b5bb79e2a0000000000000000000020400000000000000000000057791800001a515f692d00000000000000000000302f0000000000000000000044693e0e154224002a4504000000000000000000352100000000000000000009452f374e5c340000003a240000000000000000003619000000000000",
    "00002818000035606c2700000000001f49020000000000391d00000000000000001024000000077b7e02000000000003481b00000000003b1e0000000000000002230900000000606e000000000000003c3200000000003b21000000000000001e1100000000004c6c01000000000000313f00000000003726000000000000001800000000000038730d000000000000294500000000003b440000000000001f000000000000002278220000000000002547020000000360a44e0a0000092c1e000000000000001d8b5f00000000000023470700001756879d967c6a5c532c000000000000000c5bd0de681900000000324d150f3d61532a0e1c3d6ca46e0600000000000d4585a8b2c0c6af844c21226365475852240000000000002864260000000d4b8fa3824c2726497faab6aab1c8a57a3e03000000000000000021520f2a4b8da8843c0800000000011a4575afffe05800000000000000000000004359b7af863c04000000000000000000012591d45900000000000000000000001b8dd75305000000000000000000000000002eac8e080000000000000000000018b55a0000000000000000000000000000000674b3370000000000000000000052bf080000000000000000000000000000000036ac7a0000000000000000000f9d8c0000000000000000000000000000000000107fa92e000000000000000062aa3800000000000000000000000000000000000551c0902202000000000031a26a0300000000000000000000000000000000000e59bcc179523c2b1c19339190210000000000000000000000000000000000094566738063585e65646a9fb55306000000000000000000000000000000000d4f4f1f284f2d0b0f202e42839b3f000000000000000000000000000000000d56480800063c250000000000297d5c07000000000000000000000000000009544000000000414508000000001c7da4410310000000000000000000000005503e00000000055e6634212020335c94dec65d982d0000000000000000000049460000000000385e2e1b21385b76635474c6e3edd1631e0400000000000041570300000000265a20000000195b4f0d01082f945ae2f5a26e52443b34375d761c00000000255c23000000001e4b0c0000000005003ec9bd7d6e6a6d6c749e7d0c0000002e5c2500000000003a350000000000000000568a37100c1116234a775a1e1c4c5d1e0000000000084918000000000000000015794100000000001065a197986e1f0000000000001e430100000000000000000069700800000000325742558d54010000000000002e34000000000000000000074f603903000027440e000026580d0000000000003527000000000000000000183b152d3511284b0b000000004230000000000000372000000000000000",
    "081a00000024421f4245000000000000003c460000003821000000000000000015070000000036777817000000000000002156050000382100000000000000000d000000000004888100000000000000000f5e230000442a000000000000000f00000000000000647600000000000000000769560d166a49000000000000101200000000000000497b080000000000000009816b0f10537c0f00000000161600000000000000002e811b00000000000000237b1e000000646505000e21170000000000000000001d8948000000000000004551000000001aa4834334140000000000000000000035bbc0310000000000005b2f000000001c8aa1711f00000000000000000011519dd9f0c98b4f1e01002f721c0000000c39221b473900000000000000145795a3895f5c89b2c2b38f769d9624000018260d00000239290000000011569baa7c35090000031b4a7ea0baf6db5f2e2a20050000000006401d00004b92aa7e31000000000000000000163f88e0be591b00000000000000194e241aa5813400000000000000000000000000177abf510000000000000000004a839546040000000000000000000000000000002a957906000000000000000047c6ac00000000000000000000000000000000000d6ba94d050000000000000379a23300000000000000000000000000000000000750b49c553724120600054a9d510000000000000000000000000000000000001470a26f5557605f554e67a9841a00000000000000000000000000000000000f4f7e7c3b0f0c1f33414e80b7660b0000000000000000000000000000000019585135513600000000000227836f0d0000000000000000000000000000001d63400600383b0000000000000056802200000000000000000000000000001c643400000020420700000000000027844e0000000000000000000000000016632d0000000012440f000000000000077080160f000000000000000000000e613200000000000b41130000000000000a61bf738f3a12000000000000000b5e42000000000000083e1300000000001b4f83d9f0f3b881614d41352c27367165000000000000000c4b1a000000184c645a5060b894bb806f6d7377767693b03e000000000000002677451616456e57260400001e1e8255160b111a20263c745900000000000008656f4544718237000000000000004e670400000000000019684c07000000145e5b16082e733b00000000000000002180320000000000000049a68e5f515c7b5d0a000021490200000000000000000e73680b0000000000145e6e646586bf88170000002a350000000000000000001744433f070000000748330000000c5f710e000000332c0000000000000000002018002738090003402d0000000000045c2700000037250000000000000000",
    "0300000017401600174c0f0000000000000012766a693100000000000000000c0000000000194c36583300000000000000000b92a7946a0000000000000007070000000000002b897c0900000000000000002e954931774e00000000000709000000000000000084820000000000000000006159000013753a0000000b0b0000000000000000005a7f030000000000000014721400000021803312140b000000000000000000003a861600000000000000465d00000000005f9a420b0000000000000000000000218938000000000000006538000000000032952d000000000000000000000000229f910b0000000000186c16000000000023751e00000000000000000000001b71dafba6521d0000004d6a01000000000029721b0000000000000000001d5e95a6979ab7c2b48f635b9a7100000000000050811b000000000000001d649e9f6d31110d1e487ea4b5cefd9c0c000000001f6e70300000000000185d9ca26c2400000000000000143872c1d7690b00102e462b253d1600000000909f6d220000000000000000000000063394c58c64594215000018391c0b1a4f742a0000000000000000000000000000003197dfaf6f41220b00083d5f63869804000000000000000000000000000000001568996a5657564f46445ea6be883d00000000000000000000000000000000002078681e0b152939444f70ba9b2e0000000000000000000000000000000000115d925207000000000108267c7b19000000000000000000000000000000001c5a63674f07000000000000004a802a000000000000000000000000000000266541112d501300000000000000248352000000000000000000000000000029683000000849230000000000000007717b0f000000000000000000000000256825000000003d33000000000000000045903804000000000000000000001d69250000000000323c0000000000000000168671530d0000000000000000176b2f0000000000002a3f00000000000000000062a8b770534334271c15152f784e00000000000000263e00000000000000000356cb9567636b7478777379ad980d00000000000000283d00000000000000154790cb72230b0d19262f3541738619000000000000002e3b000000000016495d555b8d6f2700000000000000014d54000000000000003434000000033c654f2102002c5457000000000000000007604c0100000000004832000017585e2600000000002e812c0000000000000000339b92563620173f7843122f6847060000000000001e6257160000000000000046868b7f818292b8a3625d763c00000000000000001e1c22421500000000002f4e19000312295db48d4c6e540000000000000000001300001740130000002146060000000000004774384d29000000000000000006",
    "000000073e240000003c2b000000000000000298f8d9a225000000000003010000000000093f28033145000000000000000015956c3472740b0000000202000000000000000a4c53652000000000000000004e74000002686d0b030703000000000000000000199080020000000000000007792d00000007867d2e060000000000000000000000748900000000000000003d7200000000003faa37000000000000000000000000488a12000000000000006a48000000000010843a000000000000000000000000288a2e00000000000015771a00000000000575450000000000000000000000001a906d0000000000003e6a00000000000004724a00000000000000000000000041c1e8711f0000000068580000000000000a7444000000000000000000002466a0bccdcbb38f5e394d9a500000000000001675330000000000000000296e9a9266372b4a7aa3b4b5d8eb6400000000000032711d000000000000276d9d945a190000000000123564a6edb932000000001678701900000000006397935815000000000000000000001a66c7b7705b6176aeda97441304020623905c16000000000000000000000000001669d5d1aba8a8abaaa899785345658d22000000000000000000000000000000044d97754432292327406890b3bea46d000000000000000000000000000000001777812800000000000007267dc16e13000000000000000000000000000000185b86701e0000000000000000257f5e03000000000000000000000000000027634f39593100000000000000000366751000000000000000000000000000306a3500003f41000000000000000000458b330000000000000000000000002f6b25000000214c0a00000000000000001c88631a00000000000000000000286c20000000000e4d18000000000000000001678c64050000000000000000216f25000000000003492300000000000000000038a1be683826180e0602052c7b3c00000000000000422a0000000000000000001b98af7d686d706e696577af7400000000000000003f2b0000000000000000001a7e651e1321313e464d67a6620000000000000000402900000000000000000025733900000000000000002f6d1600000000000000452300000000000000001750802d0000000000000000003f5700000000000006491a0000000000001544567e9259000000000000000000025d520000000000184f0e0000000004395c46293a7b712d000000000000000000248b8d4b261110505b060000001652511f000000492f462700000000000000002785aa95898494b9700f0000255a37000000000020000c3c290000000000001153391011243e71c8af4116375f240000000000070b0000063d270000000007452100000000000044c1c39583330000000000000600",
    "0000002d38010000001f3f0000000000000023d2f3a4b2d17717060300000000000000002f3602000d450e000000000000003caa521d348ba6551c01000000000000000000313b1545340000000000000000735b000000008f951300000000000000000000003f6a6a150000000000000025820b0000000033942400000000000000000000000886870400000000000000635f00000000000481470000000000000000000000005b900e0000000000000c7f280000000000006d63000000000000000000000000308b270000000000003a750100000000000062700000000000000000000000001888560000000000005f5a000000000000005e73010000000000000000000000229cbc3c00000000097a4000000000000000626b00000000000000000000012d79c1e5c28b5a2e1a509530000000000000006a59000000000000000004316e908a695a7a9dafaaa3d3c83500000000000013783f0000000000000532739683491400000112345e8ad2f48312000000001070923600000000002f6e9482450c00000000000000000c3da1d99b68647184adeaca6e2c090201098c7f440a0000000000000000000000023cb3e4b8b1b3b0aaa3a5a793704a486f510e0000000000000000000000000000338d864f3b31261d1c294b78a0bcb7910200000000000000000000000000001567924b0a000000000000000e3ba1b4470000000000000000000000000000215e686d490200000000000000000043853b000000000000000000000000002f684112325314000000000000000000187b5a130000000000000000000000346b2b0000064b2a00000000000000000002667f4000000000000000000000306c20000000003a3e000000000000000000003d91830d0000000000000000286e2000000000002a4a02000000000000000000198eae73260e04000000002c782d0000000000001c4d090000000000000000000f66a0b171615e58514f6da05600000000000000124b0f0000000000000000000835826731344450576091ae2e000000000000000e4911000000000000000000002c6e1f000000000002176a4d0000000000000011490e0000000000000000000039580000000000000000186418000000000000184b09000000000000000000005140000000000000000000395e0200000000002149020000000000000000000f6f340000000000000000000058570000000000354400000000000000000004639a5106000000000000000000187c813e1607176341000000000000091e2e608a81403d0400000000000000000c6fb9a58982a6af450000000000134d525662321c002e3a05000000000000003f522b2537549bdb871b0000002254431e2213000000002b3a0300000000002e3a0000000000067bd7a15f4c5a6c38000007000000",
    "0000153f1100000000073c1100000000000051f1dd9e9eb4cfb25e0a00000000000000173e0f00000032240000000000000063a94221316ddfa21b0000000000000000001a3d10001e3b000000000000000c853700000000559921000000000000000000001b42284b2500000000000000497200000000000485470000000000000000000000296d6b1200000000000001793e000000000000666d0000000000000000000000006b890e0000000000002a7c0a0000000000004d810700000000000000000000003c8a2100000000000058610000000000000040861400000000000000000000001a7f45000000000000733f000000000000003c85180000000000000000000000147c871800000000207f2500000000000000418015000000000000000000000643a2ce9452290f11638914000000000000004d720b0000000000000000073066878a8795a09a8376a3981c00000000000000695f0200000000000009356c836e3f180e19345b7b96c2d0640b000000000e5ea5590d000000000c356c846d36070000000000000e3c87d3c990706f7a8caae2e3954c170400006d7f6932040000000000000000000b43659bcbbdb3b3ada293919f9c845d3d477736040000000000000000000000182a20496c4f372c211714192e5683a5b3a027000000000000000000000000112a0c0a3c400900000000000000021753af911900000000000000000000000b321b0920554000000000000000000000095d76350000000000000000000006353018111c554d0600000000000000000000347b6500000000000000000003363d1c0a000025531300000000000000000000177b8f2a000000000000000132431c00000000034b25000000000000000000000a66887f2202000000000934401e0000000000003e350000000000000000000008365cb08351443e394554422601000000000000333e00000000000000000000000c4d91634249545d797a4d1a00000000000000294100000000000000000000000057671100000309174c7923000000000000002540000000000000000000000000674300000000000002584a00000000000000283f00000000000000000000000c6f200000000000000011611e0000000000002f3d00000000000000000000002665060000000000000000325f060000000000373600000000000000000000004852000000000000000000004e580200000000472a0000000000000000000009754c000000000000000000000e6b712e080029641f0000000000000000000564a65b1b000000000000000000004cafa97f7cab8e1d000000000000000023637c6b26431400000000000000002056463a4768bbc756070000000012204e6f511a0700163e140000000000001340140000000023a5c97e4d372d406b7b6427000000",
    "000436260000000000002a270000000000008bffc9a3a6b8b494885c160000000000043722000000001933000000000000008ba33b2a3d70dce565070000000000000006392000000338100000000000002c8d17000000003bb252000000000000000000083b2302303600000000000000695a0000000000007171000000000000000000000c4643562600000000000016831c00000000000044880f00000000000000000000247558160000000000004c70000000000000002b8f260000000000000000000007604b0a000000000000744a000000000000001e8c3600000000000000000000004944000000000000288c28000000000000001b883b00000000000000000000003f46000000000004588c170000000000000020863500000000000000000000034e68210000000000477a18000000000000002d7f24000000000000000000073b87a5774a2b14060d41803400000000000000547815000000000000000a32627b7364666e7470636382bf8e2200000000104eb3822100000000000d36667760320e0205163b6a95989abfcba0827f8798b0dcedb972310c00004567745c2a02000000000004374834324980afc3c2b9b0a08b7d8e9d94764b338d642800000000000000001423040000043472643b2a1e130f101b38668ea6a6711500000000000000000f2002000000001e4c1e000000000000000008256eb36106000000000000000a1f05000000000028490b000000000000000000001b6f7a1c000000000000081e0700000000000043520900000000000000000000025389540000000000081d090000000000000c5a5a0800000000000000000000033e5e89370100001224090000000000000004355a1000000000000000000000061d278b97503b453f0f0000000000000000000b511c00000000000000000000000012779256526f52070000000000000000000044270000000000000000000000001872520b061e493c020000000000000000003c2d0000000000000000000000002e722500000009393e100000000000000000392f0000000000000000000000004d690600000000002d503c070000000000003b2c0000000000000000000000006950000000000000002774320000000000004027000000000000000000000003762b000000000000000033690e0000000001461e00000000000000000000001d710c000000000000000000475d050000000f4c10000000000000000000000047630000000000000000000005606a220000415905000000000000000000000e856304000000000000000000002f9cab7a7ea968050000000000000000001370ac543100000000000000000006495b535a84d2a52f00000000000000013771704f0c3a270000000000000001342b0000000051c3ad64423231311c2d5e6f3f0b00",
    "00000f3500000000000a1f040000000000005feee7b7bec6904e639f5d00000000000032210000000621070000000000000881a7513a5288d6f0bd7b130000000000002d56070004230c000000000000003c8d1a0000000034dbac2f05000000000000104945182f1900000000000000037a4d00000000000058a1250000000000000000044c6d3f000000000000000030830f0000000000001f983a0000000000000000001d793700000000000000005c68000000000000000a8e54000000000000000000075c370000000000000001714b0000000000000001846200000000000000000001503f000000000000000b773b00000000000000007e64000000000000000000004446000000000000000e75370000000000000003815f000000000000000000003b4e040000000000001177460000000000000023a66100000000000000000001467133060000000003339f900c00000000000e7fb5731f0000000000000007367ba58967565253596a8cbbc4884a2b1d1f467e7e4c4b4d25000002020e305b726d616c8dafafa8a9b29f6b637e8d96a1bbb5722a090625473b144647626d582f100c25535e4c413f4755411c172d5287b8a06741220f0b2047578b905f2602000000251e01000000000c3129080e314c4742484d4e4b433a3b5b9c6b11000000001c1400000000000000083c413f3411000000091a2d3c47516c955c020000011a1400000000000000000029724f0600000000000000000a2152777e2200051d13000000000000000000001f65290000000000000000000000293a82682b2c140000000000000000000000265f170000000000000000000005170a59a984300000000000000000000000003d670f000000000000000000010200003ca398420000000000000000000000004d6b0c0000000000000000000000000044815651300000000000000000000000285e11000000000000000000000000005a701c184734000000000000000000000b4e160000000000000000000000000c725600000f463d040000000000000000064517000000000000000000000000288131000000063d4911000000000000000846140000000000000000000000004b7b0d00000000002e4f240000000000000f490e0000000000000000000000006c5f000000000000001b50481600000000184906000000000000000000000000873c00000000000000000c5c731b000000334b0000000000000000000000001dab260000000000000000000f73934a1f28734f0000000000000000000000007f9c4700000000000000000000488a807297c365000000000000000000000d6bb21b482800000000000000001834150e204a9aa13800000000000000001f7b742800023a160000000000000d2102000000002597ad684239381300002f86560000",
    "00000027300000001c13000000000000000020a5e8b8b79d552646893a000000000000063e10001a17000000000000000000399c74495c8bb8c2c0680000000000000000363e26200000000000000000000570510000000038ddf63a0000000000000000357645040000000000000000003a6e00000000000045d4630000000000000001559a38000000000000000000016a41000000000000009a9414000000010203114f7c2e0000000000000000001d711700000000000000719131080301040403051d5e2f0000000000000000003a6300000000000000005f861f05040500000000064e36000000000000000000475600000000000000006e981e000000000000000353510200000000000000004d560000000000000014949a4a07000000000000246c7935000000000000000568840b0000000000156f6a3c4941150008000c2a3d353f564216000000031951a2c87c2808000b3c6d4e0c000429462b483b422b090000154e66574c53677c8279788b887c8186763700000000001645516d3100000000001f81b8aeb2a36a35140a1633578a882f000000000000000b244d0d000000000f51746753535b420d000000000014472d0000000000000000123d0e000001295753230300000a2e270000000000002d60380f0000000000001f4e2a061c485836080000000000012923000000000d42615f524534200d00005b856d54553f150000000000000000022d22000015362c141425394b524f454275afb76b270000000000000000000000073d363338140000000000061c3854632771a84f030000000000000000000000002271590d000000000000000010181600348f5b00000000000000000000000000136a37000000000000000000000000001e91810d000000000000000000000000175d1e000000000000000000000000002289903b000000000000000000000000215d1200000000000000000000000000337c5a4e2c0000000000000000000000365d08000000000000000000000000004b7121174234000000000000000000003a520100000000000000000000000003655901000b3f3f0900000000000000002a430000000000000000000000000019753400000002344817000000000000002739000000000000000000000000003b73120000000000234c29000000000000333400000000000000000000000000716b020000000000001552481e0d0e0b12573400000000000000000000000000bf720400000000000000176e866c696d869b3e0000000000000000000000005d71683300000000000000124b483b3e4e7bb0740a000000000000000000176b890011471d000000000004281200000000074a975904000000000000002b7c5d1200000c400a000000011e0e0000000000000057a373423e20000000327f3f0000",
    "00000000533e252c03000000000000000000026af4f3c58c4c45648641000000000000003789580900000000000000000000097fae777ebadd9b5d42020000000000000025aa4b00000000000000000000003e83170000148fa94e2c00000000000000002c9d2c000000000000000000000776360000000000827f340000000000000000439015000000000000000000003a70000000000000389d5b060000000000000070830500000000000000000000694f0000000000000aa2a63b00000000000033b4780300000000000000000016863200000000000004acd8a85607002e2b4292d5982b00000000000000000024612300000000000045947184ab8d4c77677f7d6c75723c050000000000000604202e00000000003277330408327d9987895414000530625d1f0000000010260326773400000d4a6d260000000004475f73070000000009486e451612347b805e76b5b480747b6415000000000000003b4d0000000000000037818f919d9a7b5e534e6699b96b0a0000000000000000354b00000000000000006ae0b8652e0c000000000f5049000000000000000000304f03000000000000368da47227000000000000000a46140000000000000000274f0500000000074a7b5829383d07000000000000002c3e00000000000000001f53100000002e6b6f3000000024380600000000000009543e02000000000000336e39082058744e1000000000002434010000000000035b8f633e261104000280b9926b6f59220000000000000000292c000000000236504a53646f736e5f5e7fcaea963b02000000000000000000002f2a00000f352f0a00000f375f6863661869cb7507000000000000000000000003453e34441e000000000008090001060029a37c040000000000000000000000001c81751800000000000000000000000015a0a51500000000000000000000000008774f000000000000000000000000001a99b34b00000000000000000000000010682a000000000000000000000000002c8e735d3400000000000000000000001f68170000000000000000000000000048842e19493f0400000000000000000032640800000000000000000000000000656a040008434c1000000000000000004159000000000000000000000000001180460000000033552500000000000000574f0000000000000000000000000065a92e00000000002766552e1c140f0f32845100000000000000000000000000c4c04a0000000000003b9b947a7673749bcf700000000000000000000000085f4d466a270000000000384c312b31384160a9ab3300000000000000000029848700001b56120000001c27000000000000001f8d90250803000000000045975b06000000294d02001723000000000000000000299fa0643e0800000c589a3e0000",
    "0000000034af4e00000000000000000000000028b9ffbb7e5c300100000000000000000023a03800000000000000000000000034a3aebcb64900000000000000000000002591290000000000000000000000026a57000d6d730b00000000000000000000328d1b0000000000000000000000406b000000037147000000000000000000004d890c00000000000000000000228d3f00000000317d17000000000000000000928c070000000000000000010e2f69230000000003988b250d17030000001880f2b12f00000000000000020f0a0013180000000016a0a47a6e68531f888aa7ad938c82410400000000000c080000000f00000006615b27315175939fd5d9721d010e3d706722000000040d000000002e18001d5241020000000a327b7e7701000000000c5178450c09371a000000088ab36f5e2b000000000000000d4e4900000000000000307f7a77a27239324373aedc99210000000000000000004b4b00000000000000002dacdfb3887061564734596a0d0000000000000000004b510000000000000000098f9d38160e05000000054c2f000000000000000000455500000000000000003e9d4a00000000000000001a500a00000000000000003d58000000000000002d99a342000000000000000000403900000000000000002f59040000000009508869454f1e00000000000000000d4f150000000000000028621600000036767a360400163c13000000000000000030500700000000000047864b1029637f54100000000011390d000000000000000b6f79361c150f0b1193d4b17d7b5e220000000000000016370700000000000029718d8c8b7f7770726fbbfaaa40010000000000000000001d3401000000002747332f4d4d45494e54084ec3860b0000000000000000000000263200000a33330c0009050000000000001c93840b0000000000000000000000003c402e44250000000000000000000000138094240000000000000000000000001177781f000000000000000000000000147ea956000000000000000000000000047055000000000000000000000000001d8982623500000000000000000000000d632b0000000000000000000000000047904122473e0600000000000000000018611a000000000000000000000000187a812300073e4e19000000000000000032640f0000000000000000000000004e4f5b270000003c6a583b2e261f1a162371750d00000000000000000000002623154f4600000003659a80777777767384c3a22100000000000000000012424b050c376e23000019442a18181d262d33447bb26a0f060000000000032f5140150200003c651516300a000000000000000004559f6028020000002042411d0503000000005e744e1000000000000000000000006ab57f3112233d3d1d00000000"
)

private val aquariumGIF: Array<Array<IntArray>> by lazy {
    Array(25) { f ->
        val hex = f_aquariumGifHex[f]
        Array(32) { r ->
            IntArray(32) { c ->
                val p = (r * 32 + c) * 2
                hex.substring(p, p + 2).toInt(16)
            }
        }
    }
}
