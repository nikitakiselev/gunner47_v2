package lamp.core.sim.effects

import lamp.core.sim.*
import kotlin.math.abs

/*
 * EffectsWeather.kt — port of gunner47 v2 firmware effects.ino:
 *   ID 66/67  MultipleStreamSmoke(false/true)   (effects.ino 5650-5724)  Sim066_Smoke / Sim067_SmokeColor
 *   ID 68     picassoSelector + Picasso*         (effects.ino 5746-5917)  Sim068_Picasso
 *   ID 69     WaveRoutine                        (effects.ino 4389-4471)  Sim069_Waves
 *   ID 70     sandRoutine                        (effects.ino 8298-8364)  Sim070_Sand
 *   ID 73/74/75 rain helper + simple/stormy/coloredRain (effects.ino 4684-4904) Sim073..Sim075
 *   ID 76     RainRoutine                        (effects.ino 3666-3700)  Sim076_Rain
 *   ID 77/78  snowRoutine / stormRoutine2        (effects.ino 1795-1878)  Sim077_Snow / Sim078_Storm
 *   ID 79     Leapers*                           (effects.ino 5935-6028)  Sim079_Leapers
 *   ID 80     lightersRoutine                    (effects.ino 2149-2203)  Sim080_Lighters
 *   ID 81     ballsRoutine                       (effects.ino 2214-2279)  Sim081_LightersTraces
 *   ID 82     lumenjerRoutine                    (effects.ino 8976-9018)  Sim082_Lumenjer
 *   ID 83     lightBallsRoutine                  (effects.ino 2286-2314)  Sim083_Paintball
 *             (ballRoutine 2324-2394 is inside a block comment in the firmware — dead code, not ported)
 */

// =====================================================================================
// private helpers
// =====================================================================================

private fun CRGB.copyFromCRGB(o: CRGB) {
    setRGB(o.r, o.g, o.b)
}

private fun CRGB.copyFromCRGB(hsv: CHSV) {
    val c = CRGB(hsv)
    setRGB(c.r, c.g, c.b)
}

/** CRGBPalette16(c1, c2) — FastLED fill_gradient_RGB(entries, 16, c1, c2). */
private fun makeGradientPalette2(c1: CRGB, c2: CRGB): CRGBPalette16 {
    val e = Array(16) { CRGB() }
    fill_gradient_RGB(e, 0, c1, 15, c2)
    return CRGBPalette16(e)
}

/** CRGBPalette16(c1, c2, c3, c4) — FastLED fill_gradient_RGB 4-stop gradient (stops at 5 and 10). */
private fun makeGradientPalette4(c1: CRGB, c2: CRGB, c3: CRGB, c4: CRGB): CRGBPalette16 {
    val e = Array(16) { CRGB() }
    val onethird = 16 / 3        // 5
    val twothirds = (16 * 2) / 3 // 10
    fill_gradient_RGB(e, 0, c1, onethird, c2)
    fill_gradient_RGB(e, onethird, c2, twothirds, c3)
    fill_gradient_RGB(e, twothirds, c3, 15, c4)
    return CRGBPalette16(e)
}

private fun constrainFloat(v: Float, lo: Float, hi: Float): Float =
    if (v < lo) lo else if (v > hi) hi else v

private fun highByteOf(x: Int): Int = (x shr 8) and 0xFF

/** effects.ino 4675: `CRGB solidRainColor = CRGB(60,80,90);` */
private val rainSolidColor = CRGB(60, 80, 90)

/** effects.ino 4810-4819 — scale slider 0..255 mapped through a piecewise-sinusoid-like curve. */
private fun rainMyScale8(x: Int): Int {
    val x8 = x % 8
    val x4 = x8 % 4
    return if (x4 == 0) {
        if (x8 == 0) 0 else 255
    } else if (x8 < 4) {
        1 + x4 * 72
    } else {
        253 - x4 * 72
    }
}

// =====================================================================================
// ID 66 / 67 — MultipleStreamSmoke (effects.ino 5650-5724)
// =====================================================================================

class Sim066_Smoke : EffectBase(66) {
    override fun draw() {
        multipleStreamSmoke(false)
    }
}

class Sim067_SmokeColor : EffectBase(67) {
    override fun draw() {
        multipleStreamSmoke(true)
    }
}

private fun EffectBase.multipleStreamSmoke(isColored: Boolean) {
    if (loadingFlag) {
        // (USE_RANDOM_SETS_IN_APP block is not compiled in this firmware build)
        loadingFlag = false
        hue2 = 0
    }
    dimAll(254)

    deltaHue = (deltaHue + 1) and 0xFF
    val color = CRGB()
    if (isColored) {
        if (hue2 == scale) {
            hue2 = 0
            hue = random8()
        }
        if ((deltaHue and 0x01) != 0) { // ((deltaHue >> 2U) == 0U)
            hue2 = (hue2 + 1) and 0xFF
        }
        hsv2rgb_spectrum(CHSV(hue, 255, 127), color)
    } else {
        hsv2rgb_spectrum(
            CHSV(
                ((scale - 1) * 2.6).toInt() and 0xFF,
                if (scale > 98) 0 else 255,
                127
            ),
            color
        )
    }

    if (random8(WIDTH) != 0) { // встречная спираль движется не всегда синхронно основной
        deltaHue2 = (deltaHue2 - 1) and 0xFF
    }

    for (y in 0 until HEIGHT) {
        leds[XY((deltaHue + y + 1) % WIDTH, HEIGHT - 1 - y)] += color
        leds[XY((deltaHue + y) % WIDTH, HEIGHT - 1 - y)] += color
        leds[XY((deltaHue2 + y) % WIDTH, y)] += color
        leds[XY((deltaHue2 + y + 1) % WIDTH, y)] += color
    }

    // Noise
    noise32_x[0] = (noise32_x[0] + 1500) and 0xFFFFFFFFL
    noise32_y[0] = (noise32_y[0] + 1500) and 0xFFFFFFFFL
    noise32_z[0] = (noise32_z[0] + 1500) and 0xFFFFFFFFL

    scale32_x[0] = 4000L
    scale32_y[0] = 4000L
    FillNoise(0)

    MoveFractionalNoiseX(3)
    MoveFractionalNoiseY(3)

    blurScreen(20)
}

// =====================================================================================
// ID 68 — Picasso (effects.ino 5746-5917)
// =====================================================================================

class Sim068_Picasso : EffectBase(68) {
    // static timer of EVERY_N_MILLIS(20000) inside each PicassoRoutine*
    private var everyLastMs = 0L

    private fun picassoGenerate(reset: Boolean) {
        if (loadingFlag) {
            loadingFlag = false
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT
            if (enlargedObjectNUM < 2) enlargedObjectNUM = 2

            val minSpeed = 0.2
            val maxSpeed = 0.8

            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()

                trackingObjectHue[i] = random8()

                trackingObjectSpeedY[i] = ((-maxSpeed / 3) + (maxSpeed * random8(1, 100).toDouble() / 100)).toFloat()
                trackingObjectSpeedY[i] += if (trackingObjectSpeedY[i] > 0) minSpeed.toFloat() else -minSpeed.toFloat()

                trackingObjectShift[i] = ((-maxSpeed / 2) + (maxSpeed * random8(1, 100).toDouble() / 100)).toFloat()
                trackingObjectShift[i] += if (trackingObjectShift[i] > 0) minSpeed.toFloat() else -minSpeed.toFloat()

                trackingObjectState[i] = trackingObjectHue[i]
            }
        }
        for (i in 0 until enlargedObjectNUM) {
            if (reset) {
                trackingObjectState[i] = random8()
                trackingObjectSpeedX[i] = ((trackingObjectState[i] - trackingObjectHue[i]) / 25).toFloat()
            }
            if (trackingObjectState[i] != trackingObjectHue[i] && trackingObjectSpeedX[i] != 0f) {
                // uint8_t += float: truncate toward zero, keep low 8 bits
                trackingObjectHue[i] = (trackingObjectHue[i] + trackingObjectSpeedX[i]).toInt() and 0xFF
            }
        }
    }

    private fun picassoPosition() {
        for (i in 0 until enlargedObjectNUM) {
            if (trackingObjectPosX[i] + trackingObjectSpeedY[i] > WIDTH ||
                trackingObjectPosX[i] + trackingObjectSpeedY[i] < 0
            ) {
                trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
            }

            if (trackingObjectPosY[i] + trackingObjectShift[i] > HEIGHT ||
                trackingObjectPosY[i] + trackingObjectShift[i] < 0
            ) {
                trackingObjectShift[i] = -trackingObjectShift[i]
            }

            trackingObjectPosX[i] += trackingObjectSpeedY[i]
            trackingObjectPosY[i] += trackingObjectShift[i]
        }
    }

    // EVERY_N_MILLIS(20000) { PicassoGenerate(true); }
    private fun every20s() {
        if (millis() - everyLastMs >= 20000L) {
            everyLastMs = millis()
            picassoGenerate(true)
        }
    }

    private fun picassoRoutine() {
        picassoGenerate(false)
        picassoPosition()

        var i = 0
        while (i < enlargedObjectNUM - 2) {
            DrawLine(
                trackingObjectPosX[i].toInt(), trackingObjectPosY[i].toInt(),
                trackingObjectPosX[i + 1].toInt(), trackingObjectPosY[i + 1].toInt(),
                CRGB(CHSV(trackingObjectHue[i], 255, 255))
            )
            i += 2
        }

        every20s()

        blurScreen(80)
    }

    private fun picassoRoutine2() {
        picassoGenerate(false)
        picassoPosition()
        dimAll(180)

        for (i in 0 until enlargedObjectNUM - 1) {
            DrawLineF(
                trackingObjectPosX[i], trackingObjectPosY[i],
                trackingObjectPosX[i + 1], trackingObjectPosY[i + 1],
                CRGB(CHSV(trackingObjectHue[i], 255, 255))
            )
        }

        every20s()

        blurScreen(80)
    }

    private fun picassoRoutine3() {
        picassoGenerate(false)
        picassoPosition()
        dimAll(180)

        var i = 0
        while (i < enlargedObjectNUM - 2) {
            drawCircleF(
                abs(trackingObjectPosX[i] - trackingObjectPosX[i + 1]),
                abs(trackingObjectPosY[i] - trackingObjectPosX[i + 1]),
                abs(trackingObjectPosX[i] - trackingObjectPosY[i]),
                CRGB(CHSV(trackingObjectHue[i], 255, 255))
            )
            i += 2
        }

        every20s()

        blurScreen(80)
    }

    override fun draw() {
        // picassoSelector()
        if (loadingFlag) {
            if (scale < 34) // если масштаб до 34
                enlargedObjectNUM = ((scale - 1) / 32.0 * (ENLARGED_OBJECT_MAX_COUNT - 3) + 3).toInt()
            else if (scale >= 68) // если масштаб больше 67
                enlargedObjectNUM = ((scale - 68) / 32.0 * (ENLARGED_OBJECT_MAX_COUNT - 3) + 3).toInt()
            else // для масштабов посередине
                enlargedObjectNUM = ((scale - 34) / 33.0 * (ENLARGED_OBJECT_MAX_COUNT - 1) + 1).toInt()
        }

        if (scale < 34)
            picassoRoutine()
        else if (scale > 67)
            picassoRoutine3()
        else
            picassoRoutine2()
    }
}

// =====================================================================================
// ID 69 — WaveRoutine (effects.ino 4389-4471)
// =====================================================================================

class Sim069_Waves : EffectBase(69) {
    private var waveThetaUpdate = 0
    private var waveThetaUpdateFrequency = 0
    private var waveTheta = 0

    private var hueUpdate = 0
    private var hueUpdateFrequency = 0

    private var waveRotation = 0
    private val waveScale = 256 / WIDTH
    private var waveCount = 1

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()

            waveRotation = (scale % 11) % 4
            waveCount = speed and 0x01
        }

        dimAll(254)

        var n: Int

        when (waveRotation) {
            0 -> {
                for (x in 0 until WIDTH) {
                    n = quadwave8((x * 2 + waveTheta) and 0xFF) / waveScale
                    drawPixelXY(x, n, ColorFromPalette(curPalette, (hue + x) and 0xFF))
                    if (waveCount != 1)
                        drawPixelXY(x, HEIGHT - 1 - n, ColorFromPalette(curPalette, (hue + x) and 0xFF))
                }
            }

            1 -> {
                for (y in 0 until HEIGHT) {
                    n = quadwave8((y * 2 + waveTheta) and 0xFF) / waveScale
                    drawPixelXY(n, y, ColorFromPalette(curPalette, (hue + y) and 0xFF))
                    if (waveCount != 1)
                        drawPixelXY(WIDTH - 1 - n, y, ColorFromPalette(curPalette, (hue + y) and 0xFF))
                }
            }

            2 -> {
                for (x in 0 until WIDTH) {
                    n = quadwave8((x * 2 - waveTheta) and 0xFF) / waveScale
                    drawPixelXY(x, n, ColorFromPalette(curPalette, (hue + x) and 0xFF))
                    if (waveCount != 1)
                        drawPixelXY(x, HEIGHT - 1 - n, ColorFromPalette(curPalette, (hue + x) and 0xFF))
                }
            }

            3 -> {
                for (y in 0 until HEIGHT) {
                    n = quadwave8((y * 2 - waveTheta) and 0xFF) / waveScale
                    drawPixelXY(n, y, ColorFromPalette(curPalette, (hue + y) and 0xFF))
                    if (waveCount != 1)
                        drawPixelXY(WIDTH - 1 - n, y, ColorFromPalette(curPalette, (hue + y) and 0xFF))
                }
            }
        }

        if (waveThetaUpdate >= waveThetaUpdateFrequency) {
            waveThetaUpdate = 0
            waveTheta = (waveTheta + 1) and 0xFF
        } else {
            waveThetaUpdate = (waveThetaUpdate + 1) and 0xFF
        }

        if (hueUpdate >= hueUpdateFrequency) {
            hueUpdate = 0
            hue = (hue + 1) and 0xFF
        } else {
            hueUpdate = (hueUpdate + 1) and 0xFF
        }

        blurScreen(20)
    }
}

// =====================================================================================
// ID 70 — sandRoutine (effects.ino 8298-8364)
// =====================================================================================

class Sim070_Sand : EffectBase(70) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            pcnt = 0
        }

        // если насыпалось уже достаточно, бахаем рандомные песчинки
        var temp = map8(random8(), (scale * 2.55).toInt(), 255)
        if (pcnt >= map8(temp, 2, HEIGHT - 3)) {
            temp = (HEIGHT + 1 - pcnt) and 0xFF
            if (random8(4) == 0) // иногда песка осыпается до половины разом
                temp = if (random8(2) != 0) 2 else 3
            for (y in 0 until pcnt)
                for (x in 0 until WIDTH)
                    if (random8(temp) == 0)
                        leds[XY(x, y)].setRGB(0, 0, 0)
        }

        pcnt = 0
        // осыпаем всё, что есть на экране
        for (y in 1 until HEIGHT)
            for (x in 0 until WIDTH)
                if (!leds[XY(x, y)].isEmpty) // проверяем для каждой песчинки
                    if (leds[XY(x, y - 1)].isEmpty) { // если под нами пусто, просто падаем
                        leds[XY(x, y - 1)].copyFromCRGB(leds[XY(x, y)])
                        leds[XY(x, y)].setRGB(0, 0, 0)
                    } else if (x > 0 && leds[XY(x - 1, y - 1)].isEmpty && x < WIDTH - 1 && leds[XY(x + 1, y - 1)].isEmpty) { // если под нами пик
                        if (random8(2) != 0)
                            leds[XY(x - 1, y - 1)].copyFromCRGB(leds[XY(x, y)])
                        else
                            leds[XY(x - 1, y - 1)].copyFromCRGB(leds[XY(x, y)])
                        leds[XY(x, y)].setRGB(0, 0, 0)
                        pcnt = y - 1
                    } else if (x > 0 && leds[XY(x - 1, y - 1)].isEmpty) { // если под нами склон налево
                        leds[XY(x - 1, y - 1)].copyFromCRGB(leds[XY(x, y)])
                        leds[XY(x, y)].setRGB(0, 0, 0)
                        pcnt = y - 1
                    } else if (x < WIDTH - 1 && leds[XY(x + 1, y - 1)].isEmpty) { // если под нами склон направо
                        leds[XY(x + 1, y - 1)].copyFromCRGB(leds[XY(x, y)])
                        leds[XY(x, y)].setRGB(0, 0, 0)
                        pcnt = y - 1
                    } else { // если под нами плато
                        pcnt = y
                    }

        // эмиттер новых песчинок
        if (leds[XY(CENTER_X_MINOR, HEIGHT - 2)].isEmpty &&
            leds[XY(CENTER_X_MAJOR, HEIGHT - 2)].isEmpty &&
            random8(3) == 0
        ) {
            temp = if (random8(2) != 0) CENTER_X_MINOR else CENTER_X_MAJOR
            leds[XY(temp, HEIGHT - 1)].copyFromCRGB(CHSV(random8(), 255, 255))
        }
    }
}

// =====================================================================================
// ID 73 / 74 / 75 — rain helper + simpleRain / stormyRain / coloredRain
// (effects.ino 4684-4904; USE_BLYNK is NOT defined in Constants.h, so the
//  non-BLYNK variants at 4861-4904 are the active ones)
// =====================================================================================

/** effects.ino 4684-4808. `cloudNoise` replaces the function-local `static uint8_t *noise`. */
private fun EffectBase.rain(
    backgroundDepth: Int,
    maxBrightness: Int,
    spawnFreq: Int,
    tailLength: Int,
    rainColor: CRGB,
    splashes: Boolean,
    clouds: Boolean,
    storm: Boolean,
    cloudNoise: IntArray
) {
    ff_x = random16()
    ff_y = random16()
    ff_z = random16()

    val lightningColor = CRGB(72, 72, 80)
    val rain_p = makeGradientPalette2(CRGB.BLACK, rainColor)
    // SMARTMATRIX is not defined -> use the small cloud palette
    val rainClouds_p = makeGradientPalette4(CRGB.BLACK, CRGB(15, 24, 24), CRGB(9, 15, 15), CRGB.BLACK)

    // fadeToBlackBy( leds, NUM_LEDS, 255-tailLength);
    dimAll(tailLength)

    // Loop for each column individually
    for (x in 0 until WIDTH) {
        // Step 1.  Move each dot down one cell
        for (i in 0 until HEIGHT) {
            if (noise3d[0][x][i] >= backgroundDepth) { // Don't move empty cells
                if (i > 0) noise3d[0][x][wrapY(i - 1)] = noise3d[0][x][i]
                noise3d[0][x][i] = 0
            }
        }

        // Step 2.  Randomly spawn new dots at top
        if (random8() < spawnFreq) {
            noise3d[0][x][HEIGHT - 1] = random(backgroundDepth, maxBrightness)
        }

        // Step 3. Map from tempMatrix cells to LED colors
        for (y in 0 until HEIGHT) {
            if (noise3d[0][x][y] >= backgroundDepth) { // Don't write out empty cells
                leds[XY(x, y)].copyFromCRGB(ColorFromPalette(rain_p, noise3d[0][x][y]))
            }
        }

        // Step 4. Add splash if called for
        if (splashes) {
            // FIXME, this is broken
            val j = line[x]
            val v = noise3d[0][x][0]

            if (j >= backgroundDepth) {
                leds[XY(wrapX(x - 2), 0)].copyFromCRGB(ColorFromPalette(rain_p, j / 3))
                leds[XY(wrapX(x + 2), 0)].copyFromCRGB(ColorFromPalette(rain_p, j / 3))
                line[x] = 0 // Reset splash
            }

            if (v >= backgroundDepth) {
                leds[XY(wrapX(x - 1), 1)].copyFromCRGB(ColorFromPalette(rain_p, v / 2))
                leds[XY(wrapX(x + 1), 1)].copyFromCRGB(ColorFromPalette(rain_p, v / 2))
                line[x] = v // Prep splash for next frame
            }
        }

        // Step 5. Add lightning if called for
        if (storm) {
            // SIMPLIFIED: firmware malloc()s the lightning[] buffer per column without zeroing it
            // (contents are whatever the heap holds); here it is zero-filled each column.
            val lightning = IntArray(WIDTH * HEIGHT)

            if (random16() < 72) { // Odds of a lightning bolt
                lightning[scale8(random8(), WIDTH - 1) + (HEIGHT - 1) * WIDTH] = 255 // Random starting location
                for (ly in HEIGHT - 1 downTo 2) { // ly > 1
                    for (lx in 1 until WIDTH - 1) {
                        if (lightning[lx + ly * WIDTH] == 255) {
                            lightning[lx + ly * WIDTH] = 0
                            val dir = random8(4)
                            when (dir) {
                                0 -> {
                                    leds[XY(lx + 1, ly - 1)].copyFromCRGB(lightningColor)
                                    lightning[(lx + 1) + (ly - 1) * WIDTH] = 255 // move down and right
                                }
                                1 -> {
                                    leds[XY(lx, ly - 1)].copyFromCRGB(CRGB(128, 128, 128)) // move down
                                    lightning[lx + (ly - 1) * WIDTH] = 255
                                }
                                2 -> {
                                    leds[XY(lx - 1, ly - 1)].copyFromCRGB(CRGB(128, 128, 128))
                                    lightning[(lx - 1) + (ly - 1) * WIDTH] = 255 // move down and left
                                }
                                3 -> {
                                    leds[XY(lx - 1, ly - 1)].copyFromCRGB(CRGB(128, 128, 128))
                                    lightning[(lx - 1) + (ly - 1) * WIDTH] = 255 // fork down and left
                                    leds[XY(lx - 1, ly - 1)].copyFromCRGB(CRGB(128, 128, 128))
                                    lightning[(lx + 1) + (ly - 1) * WIDTH] = 255 // fork down and right
                                }
                            }
                        }
                    }
                }
            }
        }

        // Step 6. Add clouds if called for
        if (clouds) {
            val noiseScale = 250
            val cloudHeight = (HEIGHT * 0.4 + 1).toInt() // 7

            val xoffset = noiseScale * x + hue

            for (z in 0 until cloudHeight) {
                val yoffset = noiseScale * z - hue
                val dataSmoothing = 192
                var noiseData = qsub8(inoise8(ff_x + xoffset, ff_y + yoffset, ff_z), 16)
                noiseData = qadd8(noiseData, scale8(noiseData, 39))
                cloudNoise[x * cloudHeight + z] =
                    scale8(cloudNoise[x * cloudHeight + z], dataSmoothing) + scale8(noiseData, 256 - dataSmoothing)
                nblend(
                    leds[XY(x, HEIGHT - z - 1)],
                    ColorFromPalette(rainClouds_p, cloudNoise[x * cloudHeight + z]),
                    (cloudHeight - z) * (250 / cloudHeight)
                )
            }
            ff_z = (ff_z + 1) and 0xFFFF
        }
    }
}

/** effects.ino 4880-4891. */
class Sim073_SimpleRain : EffectBase(73) {
    private val cloudNoise = IntArray(WIDTH * ((HEIGHT * 0.4 + 1).toInt()))

    override fun draw() {
        rain(
            60, 180,
            ((scale - 1) * 2.58).toInt() and 0xFF,
            30, rainSolidColor, true, true, false, cloudNoise
        )
    }
}

/** effects.ino 4893-4904. */
class Sim074_StormyRain : EffectBase(74) {
    private val cloudNoise = IntArray(WIDTH * ((HEIGHT * 0.4 + 1).toInt()))

    override fun draw() {
        rain(
            60, 160,
            ((scale - 1) * 2.58).toInt() and 0xFF,
            30, rainSolidColor, true, true, true, cloudNoise
        )
    }
}

/** effects.ino 4861-4878. */
class Sim075_ColoredRain : EffectBase(75) {
    private val cloudNoise = IntArray(WIDTH * ((HEIGHT * 0.4 + 1).toInt()))

    override fun draw() {
        if (scale > 247)
            rain(60, 200, map8(42, 5, 100), rainMyScale8(scale), rainSolidColor, false, false, false, cloudNoise)
        else
            rain(60, 200, map8(42, 5, 100), rainMyScale8(scale), CRGB(CHSV(scale, 255, 255)), false, false, false, cloudNoise)
    }
}

// =====================================================================================
// ID 76 — RainRoutine (effects.ino 3666-3700)
// =====================================================================================

class Sim076_Rain : EffectBase(76) {
    override fun draw() {
        for (x in 0 until WIDTH) {
            // заполняем случайно верхнюю строку
            val thisColor = getPixColorXY(x, HEIGHT - 1)
            if (thisColor == 0) {
                if (random8(0, 50) == 0) {
                    if (scale == 1) {
                        // Радужный дождь
                        drawPixelXY(x, HEIGHT - 1, CHSV(random(0, 9) * 28, 255, 255))
                    } else if (scale == 100) {
                        // Снег
                        drawPixelXY(x, HEIGHT - 1, 0xE0FFFF - 0x101010 * random(0, 4))
                    } else {
                        // Цветной дождь
                        drawPixelXY(
                            x, HEIGHT - 1,
                            CHSV((scale * 2.4 + random(0, 16)).toInt() and 0xFF, 255, 255)
                        )
                    }
                }
            } else {
                // leds[XY(x,HEIGHT - 1U)] -= CHSV(0,0,random(96, 128));
                val c = CRGB(CHSV(0, 0, random(96, 128)))
                val p = leds[XY(x, HEIGHT - 1)]
                p.setRGB(qsub8(p.r, c.r), qsub8(p.g, c.g), qsub8(p.b, c.b))
            }
        }
        // сдвигаем всё вниз
        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT - 1) {
                drawPixelXY(x, y, getPixColorXY(x, y + 1))
            }
        }
    }
}

// =====================================================================================
// ID 77 — snowRoutine (effects.ino 1795-1821)
// =====================================================================================

class Sim077_Snow : EffectBase(77) {
    override fun draw() {
        // сдвигаем всё вниз
        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT - 1) {
                drawPixelXY(x, y, getPixColorXY(x, y + 1))
            }
        }

        for (x in 0 until WIDTH) {
            // заполняем случайно верхнюю строку
            // а также не даём двум блокам по вертикали вместе быть
            if (getPixColorXY(x, HEIGHT - 2) == 0 && random(0, 100 - scale) == 0)
                drawPixelXY(x, HEIGHT - 1, 0xE0FFFF - 0x101010 * random(0, 4))
            else
                drawPixelXY(x, HEIGHT - 1, 0x000000)
        }
    }
}

// =====================================================================================
// ID 78 — stormRoutine2 (effects.ino 1831-1878)
// =====================================================================================

private const val E_SNS_DENSE = 32

class Sim078_Storm : EffectBase(78) {
    override fun draw() {
        val isColored = (speed and 0x01) != 0
        // заполняем головами комет
        var saturation = 0 // цвет хвостов
        var eTailStep = 127 // длина хвоста
        if (isColored)
            saturation = (scale * 2.55).toInt() and 0xFF
        else
            eTailStep = (255 - scale * 2.5).toInt() and 0xFF

        for (x in 0 until WIDTH - 1) { // fix error i != 0U
            if (random8(E_SNS_DENSE) == 0 &&
                getPixColorXY(wrapX(x), HEIGHT - 1) == 0 &&
                getPixColorXY(wrapX(x + 1), HEIGHT - 1) == 0 &&
                getPixColorXY(wrapX(x - 1), HEIGHT - 1) == 0
            ) {
                drawPixelXY(x, HEIGHT - 1, CHSV(random8(), saturation, random8(64, 255)))
            }
        }

        // сдвигаем по диагонали
        for (y in 0 until HEIGHT - 1) {
            for (x in 0 until WIDTH) {
                drawPixelXY(wrapX(x + 1), y, getPixColorXY(x, y + 1))
            }
        }

        // уменьшаем яркость верхней линии, формируем "хвосты"
        for (i in 0 until WIDTH) {
            fadePixel(i, HEIGHT - 1, eTailStep)
        }
    }
}

// =====================================================================================
// ID 79 — Leapers (effects.ino 5935-6028)
// =====================================================================================

private const val LEAPER_GRAVITY = 0.06
private const val LEAPER_SETTLED_THRESHOLD = 0.1
private const val LEAPER_WALL_FRICTION = 0.95
private const val LEAPER_WIND = 0.95 // wind resistance

class Sim079_Leapers : EffectBase(79) {
    private fun leapersRestartLeaper(l: Int) {
        // leap up and to the side with some random component
        trackingObjectSpeedX[l] = 1 * random8(1, 100).toFloat() / 100
        trackingObjectSpeedY[l] = 2 * random8(1, 100).toFloat() / 100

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

    private fun leapersMoveLeaper(l: Int) {
        trackingObjectPosX[l] += trackingObjectSpeedX[l]
        trackingObjectPosY[l] += trackingObjectSpeedY[l]

        // bounce off the floor and ceiling?
        if (trackingObjectPosY[l] < 0 || trackingObjectPosY[l] > HEIGHT - 1) {
            trackingObjectSpeedY[l] = (-trackingObjectSpeedY[l] * LEAPER_WALL_FRICTION).toFloat()
            trackingObjectSpeedX[l] = (trackingObjectSpeedX[l] * LEAPER_WALL_FRICTION).toFloat()
            trackingObjectPosY[l] += trackingObjectSpeedY[l]
            if (trackingObjectPosY[l] < 0)
                trackingObjectPosY[l] = 0f // settled on the floor?
            if (trackingObjectPosY[l] <= LEAPER_SETTLED_THRESHOLD &&
                abs(trackingObjectSpeedY[l]) <= LEAPER_SETTLED_THRESHOLD
            ) {
                leapersRestartLeaper(l)
            }
        }

        // bounce off the sides of the screen?
        if (trackingObjectPosX[l] <= 0 || trackingObjectPosX[l] >= WIDTH - 1) {
            trackingObjectSpeedX[l] = (-trackingObjectSpeedX[l] * LEAPER_WALL_FRICTION).toFloat()
            if (trackingObjectPosX[l] <= 0) {
                //trackingObjectPosX[l] = trackingObjectSpeedX[l]; // the bug?
                trackingObjectPosX[l] = -trackingObjectPosX[l]
            } else {
                //trackingObjectPosX[l] = WIDTH - 1 - trackingObjectSpeedX[l]; // the bug?
                trackingObjectPosX[l] = (WIDTH + WIDTH - 2 - trackingObjectPosX[l]).toFloat()
            }
        }

        trackingObjectSpeedY[l] -= LEAPER_GRAVITY.toFloat()
        trackingObjectSpeedX[l] = (trackingObjectSpeedX[l] * LEAPER_WIND).toFloat()
        trackingObjectSpeedY[l] = (trackingObjectSpeedY[l] * LEAPER_WIND).toFloat()
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()
            enlargedObjectNUM =
                (((((scale - 1) and 0xFF) % 11) / 10.0) * (ENLARGED_OBJECT_MAX_COUNT - 1) + 1).toInt()
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT

            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()

                trackingObjectHue[i] = random8()
            }
        }

        clear()

        for (i in 0 until enlargedObjectNUM) {
            leapersMoveLeaper(i)
            drawPixelXYF(trackingObjectPosX[i], trackingObjectPosY[i], ColorFromPalette(curPalette, trackingObjectHue[i]))
        }

        blurScreen(20)
    }
}

// =====================================================================================
// ID 80 — lightersRoutine (effects.ino 2149-2203)
// =====================================================================================

class Sim080_Lighters : EffectBase(80) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > TRACKING_OBJECT_MAX_COUNT) scale = TRACKING_OBJECT_MAX_COUNT
            for (i in 0 until TRACKING_OBJECT_MAX_COUNT) {
                trackingObjectPosX[i] = random(0, WIDTH * 10).toFloat()
                trackingObjectPosY[i] = random(0, HEIGHT * 10).toFloat()
                trackingObjectSpeedX[i] = random(-10, 10).toFloat()
                trackingObjectSpeedY[i] = random(-10, 10).toFloat()
                trackingObjectHue[i] = random8()
            }
        }
        clear()
        step = (step + 1) and 0xFF
        if (step > 20) step = 0
        for (i in 0 until scale) {
            if (step == 0) { // меняем скорость каждые 255 отрисовок
                trackingObjectSpeedX[i] += random(-3, 4)
                trackingObjectSpeedY[i] += random(-3, 4)
                trackingObjectSpeedX[i] = constrainFloat(trackingObjectSpeedX[i], -20f, 20f)
                trackingObjectSpeedY[i] = constrainFloat(trackingObjectSpeedY[i], -20f, 20f)
            }

            trackingObjectPosX[i] += trackingObjectSpeedX[i]
            trackingObjectPosY[i] += trackingObjectSpeedY[i]

            if (trackingObjectPosX[i] < 0) trackingObjectPosX[i] = ((WIDTH - 1) * 10).toFloat()
            if (trackingObjectPosX[i] >= WIDTH * 10) trackingObjectPosX[i] = 0f

            if (trackingObjectPosY[i] < 0) {
                trackingObjectPosY[i] = 0f
                trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
            }
            if (trackingObjectPosY[i] >= (HEIGHT - 1) * 10) {
                trackingObjectPosY[i] = ((HEIGHT - 1) * 10).toFloat()
                trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
            }
            drawPixelXY(
                (trackingObjectPosX[i] / 10f).toInt(),
                (trackingObjectPosY[i] / 10f).toInt(),
                CHSV(trackingObjectHue[i], 255, 255)
            )
        }
    }
}

// =====================================================================================
// ID 81 — ballsRoutine (effects.ino 2214-2279)
// =====================================================================================

private const val BALLS_AMOUNT = 3
private const val BALL_TRACK = 1
private const val TRACK_STEP = 70

class Sim081_LightersTraces : EffectBase(81) {
    private val coord = Array(BALLS_AMOUNT) { IntArray(2) }
    private val vector = Array(BALLS_AMOUNT) { IntArray(2) }
    private val ballColors = Array(BALLS_AMOUNT) { CRGB() }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false

            for (j in 0 until BALLS_AMOUNT) {
                // забиваем случайными данными
                coord[j][0] = WIDTH / 2 * 10
                val signX = if (random(0, 2) != 0) 1 else -1
                vector[j][0] = random(4, 15) * signX
                coord[j][1] = HEIGHT / 2 * 10
                val signY = if (random(0, 2) != 0) 1 else -1
                vector[j][1] = random(4, 15) * signY
                // цвет зависит от масштаба
                ballColors[j] = CRGB(CHSV((scale * (j + 1)) % 256, 255, 255))
            }
        }

        if (BALL_TRACK == 0) { // режим без следов шариков
            clear()
        } else { // режим со следами
            //fader(TRACK_STEP);
            dimAll(256 - TRACK_STEP)
        }

        // движение шариков
        for (j in 0 until BALLS_AMOUNT) {
            for (i in 0 until 2) {
                coord[j][i] += vector[j][i]
                if (coord[j][i] < 0) {
                    coord[j][i] = 0
                    vector[j][i] = -vector[j][i]
                }
            }

            if (coord[j][0] > (WIDTH - 1) * 10) {
                coord[j][0] = (WIDTH - 1) * 10
                vector[j][0] = -vector[j][0]
            }
            if (coord[j][1] > (HEIGHT - 1) * 10) {
                coord[j][1] = (HEIGHT - 1) * 10
                vector[j][1] = -vector[j][1]
            }
            drawPixelXYF(coord[j][0] / 10f, coord[j][1] / 10f, ballColors[j])
        }
    }
}

// =====================================================================================
// ID 82 — lumenjerRoutine (effects.ino 8976-9018)
// =====================================================================================

private const val LUMENJER_DIMSPEED = 254 - 500 / WIDTH / HEIGHT // 253

class Sim082_Lumenjer : EffectBase(82) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100 // чтобы не было проблем при прошивке без очистки памяти
            if (scale > 50)
                curPalette = firePalettes[(((scale - 50) / 50.0f) * (firePalettes.size - 0.01f)).toInt() and 0xFF]
            else
                curPalette = palette_arr[((scale / 50.0f) * (palette_arr.size - 0.01f)).toInt() and 0xFF]

            deltaHue = (-1) and 0xFF
            deltaHue2 = (-1) and 0xFF
            dimAll(245)
        }
        //fadeToBlackBy(leds, N_LEDS, 2);
        dimAll(LUMENJER_DIMSPEED)

        deltaHue = if (random8(3) != 0) deltaHue else (-deltaHue) and 0xFF
        deltaHue2 = if (random8(3) != 0) deltaHue2 else (-deltaHue2) and 0xFF
        // #if (WIDTH % 2 == 0 && HEIGHT % 2 == 0)
        hue = (WIDTH + hue + deltaHue * (if (random8(64) != 0) 1 else 0)) % WIDTH
        hue2 = (HEIGHT + hue2 + deltaHue2) % HEIGHT

        if (scale == 100)
            leds[XY(hue, hue2)] += CHSV(random8(), 255, 255)
        else {
            leds[XY(hue, hue2)] += ColorFromPalette(curPalette, step)
            step = (step + 1) and 0xFF
        }
    }
}

// =====================================================================================
// ID 83 — lightBallsRoutine (effects.ino 2286-2314)
// (ballRoutine at 2324-2394 is inside a /* ... * / block comment in the firmware)
// =====================================================================================

private const val BORDER_THICKNESS = 1

class Sim083_Paintball : EffectBase(83) {
    private val paintWidth = WIDTH - BORDER_THICKNESS * 2
    private val paintHeight = HEIGHT - BORDER_THICKNESS * 2

    override fun draw() {
        // Apply some blurring to whatever's already on the matrix
        blurScreen(dim8_raw(beatsin8(3, 64, 100)))

        // Use two out-of-sync sine waves
        val i = beatsin16(79, 0, 255) //91
        val j = beatsin16(67, 0, 255) //109
        val k = beatsin16(53, 0, 255) //73
        val m = beatsin16(97, 0, 255) //123

        // The color of each point shifts over time, each at a different speed.
        val ms = millis() / (scale / 4 + 1)
        leds[XY(highByteOf(i * paintWidth) + BORDER_THICKNESS, highByteOf(j * paintHeight) + BORDER_THICKNESS)] +=
            CHSV(((ms / 29) and 0xFFL).toInt(), 200, 255)
        leds[XY(highByteOf(j * paintWidth) + BORDER_THICKNESS, highByteOf(k * paintHeight) + BORDER_THICKNESS)] +=
            CHSV(((ms / 41) and 0xFFL).toInt(), 200, 255)
        leds[XY(highByteOf(k * paintWidth) + BORDER_THICKNESS, highByteOf(m * paintHeight) + BORDER_THICKNESS)] +=
            CHSV(((ms / 37) and 0xFFL).toInt(), 200, 255)
        leds[XY(highByteOf(m * paintWidth) + BORDER_THICKNESS, highByteOf(i * paintHeight) + BORDER_THICKNESS)] +=
            CHSV(((ms / 53) and 0xFFL).toInt(), 200, 255)
    }
}
