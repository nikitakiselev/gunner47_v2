package lamp.core.sim.effects

import lamp.core.sim.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * EffectsOrbs.kt — port of gunner47 v2 firmware effects.ino:
 *   ID 29     spheresRoutine      (effects.ino 8552-8640)   Sim029_Spheres
 *   ID 30     Sinusoid3Routine    (effects.ino 3261-3576)   Sim030_Sinusoid
 *   ID 31     MetaBallsRoutine    (effects.ino 3181-3248)   Sim031_Metaballs
 *   ID 32     polarRoutine        (effects.ino 8471-8530)   Sim032_Aurora
 *   ID 33     spiderRoutine       (effects.ino 8370-8398)   Sim033_PlasmaLamp
 *   ID 34     LavaLampRoutine     (effects.ino 6059-6143)   Sim034_LavaLamp
 *   ID 35/36  LiquidLampRoutine   (effects.ino 6953-7042)   Sim035_LiquidLamp / Sim036_LiquidLampAuto
 *   ID 37     newMatrixRoutine    (effects.ino 7533-7597)   Sim037_Drops
 *   ID 38     matrixRoutine       (effects.ino 1882-1935)   Sim038_Matrix
 */

// =====================================================================================
// private helpers
// =====================================================================================

/** effects.ino 6804-6805 */
private const val MASS_MIN = 10
private const val MASS_MAX = 50

/**
 * effects.ino 8537-8540: firmware's own randomf() uses FastLED random16(4095) + fmap
 * (the Arduino-PRNG based EffectBase.randomf() is NOT what the firmware routines call).
 */
private fun EffectBase.f_randomf(min: Float, max: Float): Float =
    fmap(random16(4095).toFloat(), 0.0f, 4095.0f, min, max)

/**
 * C++ `(uint8_t)x - 1U` promotes to unsigned int: emulate `(x - 1) mod 2^32 % n`
 * (used for `(modes[currentMode].Scale - 1U) % N` and `(Speed - 1U) % N`).
 */
private fun f_u32mod(x: Int, n: Int): Int = ((x.toLong() and 0xFFFFFFFFL) % n).toInt()

/** FastLED lib8tion sqrt16 (lib8tion/math8.h 429-457). */
private fun f_sqrt16(xIn: Int): Int {
    val x = xIn and 0xFFFF
    if (x <= 1) return x

    var low = 1 // lower bound
    var hi: Int
    var mid: Int

    hi = if (x > 7904) 255 else (x shr 5) + 8 // initial estimate for upper bound

    do {
        mid = (low + hi) shr 1
        if (((mid * mid) and 0xFFFF) > x) {
            hi = mid - 1
        } else {
            if (mid == 255) return 255
            low = mid + 1
        }
    } while (hi >= low)

    return low - 1
}

/** FastLED rgb2hsv_approximate (hsv2rgb.cpp 523-704), used by newMatrixRoutine. */
private fun f_rgb2hsv_approximate(rgb: CRGB): CHSV {
    var r = rgb.r and 0xFF
    var g = rgb.g and 0xFF
    var b = rgb.b and 0xFF
    var h: Int
    var s: Int
    var v: Int

    // find desaturation
    var desat = 255
    if (r < desat) desat = r
    if (g < desat) desat = g
    if (b < desat) desat = b

    // remove saturation from all channels
    r -= desat
    g -= desat
    b -= desat

    // saturation is opposite of desaturation
    s = 255 - desat
    if (s != 255) {
        // undo 'dimming' of saturation
        s = 255 - f_sqrt16((255 - s) * 256)
    }

    // at least one channel is now zero; if all three are zero we had a shade of gray
    if (r + g + b == 0) {
        return CHSV(0, 0, 255 - s)
    }

    // scale all channels up to compensate for desaturation
    if (s < 255) {
        if (s == 0) s = 1
        val scaleup = 65535 / s
        r = ((r * scaleup) / 256) and 0xFF
        g = ((g * scaleup) / 256) and 0xFF
        b = ((b * scaleup) / 256) and 0xFF
    }

    var total = r + g + b

    // scale all channels up to compensate for low values
    if (total < 255) {
        if (total == 0) total = 1
        val scaleup = 65535 / total
        r = ((r * scaleup) / 256) and 0xFF
        g = ((g * scaleup) / 256) and 0xFF
        b = ((b * scaleup) / 256) and 0xFF
    }

    if (total > 255) {
        v = 255
    } else {
        v = qadd8(desat, total)
        // undo 'dimming' of brightness
        if (v != 255) v = f_sqrt16(v * 256)
    }

    // start with which channel is highest (ties don't matter)
    var highest = r
    if (g > highest) highest = g
    if (b > highest) highest = b

    val hueRed = 0
    val hueOrange = 32
    val hueYellow = 64
    val hueGreen = 96
    val hueAqua = 128
    val hueBlue = 160
    val huePurple = 192
    val huePink = 224

    if (highest == r) {
        // Red is highest. Hue could be Purple/Pink-Red, Red-Orange, Orange-Yellow
        if (g == 0) {
            // if green is zero, we're in Purple/Pink-Red
            h = (huePurple + huePink) / 2
            h += scale8(qsub8(r, 128), (48 * 256) / 128) // FIXFRAC8(48,128) = 96
        } else if ((r - g) > g) {
            // if R-G > G then we're in Red-Orange
            h = hueRed
            h += scale8(g, (32 * 256) / 85) // FIXFRAC8(32,85) = 96
        } else {
            // R-G < G, we're in Orange-Yellow
            h = hueOrange
            h += scale8(qsub8(((g - 85) + (171 - r)) and 0xFF, 4), (32 * 256) / 85)
        }
    } else if (highest == g) {
        // Green is highest. Hue could be Yellow-Green, Green-Aqua
        if (b == 0) {
            // if Blue is zero, we're in Yellow-Green
            h = hueYellow
            val radj = scale8(qsub8(171, r), 47)
            val gadj = scale8(qsub8(g, 171), 96)
            val rgadj = (radj + gadj) and 0xFF
            val hueadv = rgadj / 2
            h += hueadv
        } else {
            // if Blue is nonzero we're in Green-Aqua
            if ((g - b) > b) {
                h = hueGreen
                h += scale8(b, (32 * 256) / 85)
            } else {
                h = hueAqua
                h += scale8(qsub8(b, 85), (8 * 256) / 42) // FIXFRAC8(8,42) = 48
            }
        }
    } else /* highest == b */ {
        // Blue is highest. Hue could be Aqua/Blue-Blue, Blue-Purple, Purple-Pink
        if (r == 0) {
            // if red is zero, we're in Aqua/Blue-Blue
            h = hueAqua + ((hueBlue - hueAqua) / 4)
            h += scale8(qsub8(b, 128), (24 * 256) / 128) // FIXFRAC8(24,128) = 48
        } else if ((b - r) > r) {
            // B-R > R, we're in Blue-Purple
            h = hueBlue
            h += scale8(r, (32 * 256) / 85)
        } else {
            // B-R < R, we're in Purple-Pink
            h = huePurple
            h += scale8(qsub8(r, 85), (32 * 256) / 85)
        }
    }

    h = (h + 1) and 0xFF
    return CHSV(h, s, v)
}

// =====================================================================================
// ID 29 — spheresRoutine (effects.ino 8552-8640)
// =====================================================================================

class Sim029_Spheres : EffectBase(29) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()
            speedfactor = fmap(speed.toFloat(), 1f, 255f, 0.15f, 0.5f)

            enlargedObjectNUM = f_u32mod(scale - 1, 11) + 1
            emitterY = (0.5 + HEIGHT / 4.0 / (2.0 - 1.0 / enlargedObjectNUM)).toFloat() // radiusMax

            for (i in 0 until enlargedObjectNUM) {
                trackingObjectShift[i] = f_randomf(0.5f, emitterY) // radius[i] = randomf(0.5, radiusMax);
                trackingObjectSpeedX[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectSpeedY[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()
                trackingObjectHue[i] = random8()
            }
        }

        dimAll(255 - map(speed, 1, 255, 5, 20))

        for (i in 0 until enlargedObjectNUM) {
            val maxSpeed = if (abs(trackingObjectSpeedX[i]) > abs(trackingObjectSpeedY[i]))
                abs(trackingObjectSpeedX[i]) else abs(trackingObjectSpeedY[i])
            if (trackingObjectIsShift[i]) { // шарики надуваются\сдуваются по ходу движения
                trackingObjectShift[i] = (trackingObjectShift[i] + maxSpeed * 0.1 * speedfactor).toFloat()
                if (trackingObjectShift[i] >= emitterY) {
                    trackingObjectIsShift[i] = false
                }
            } else {
                trackingObjectShift[i] = (trackingObjectShift[i] - maxSpeed * 0.1 * speedfactor).toFloat()
                if (trackingObjectShift[i].toDouble() < 1.0) {
                    trackingObjectIsShift[i] = true
                    trackingObjectHue[i] = random(0, 255)
                }
            }

            if (trackingObjectShift[i] > 1f)
                ballsfill_circle(trackingObjectPosY[i], trackingObjectPosX[i], trackingObjectShift[i], ColorFromPalette(curPalette, trackingObjectHue[i]))
            else
                drawPixelXYF(trackingObjectPosY[i], trackingObjectPosX[i], ColorFromPalette(curPalette, trackingObjectHue[i]))

            if (trackingObjectPosX[i] + trackingObjectShift[i] >= (HEIGHT - 1).toFloat())
                trackingObjectPosX[i] = (trackingObjectPosX[i] + (trackingObjectSpeedX[i] * ((HEIGHT - 1 - trackingObjectPosX[i]) / trackingObjectShift[i] + 0.005))).toFloat()
            else if (trackingObjectPosX[i] - trackingObjectShift[i] <= 0f)
                trackingObjectPosX[i] = (trackingObjectPosX[i] + (trackingObjectSpeedX[i] * (trackingObjectPosX[i] / trackingObjectShift[i] + 0.005))).toFloat()
            else
                trackingObjectPosX[i] += trackingObjectSpeedX[i]
            //-----------------------
            if (trackingObjectPosY[i] + trackingObjectShift[i] >= (WIDTH - 1).toFloat())
                trackingObjectPosY[i] = (trackingObjectPosY[i] + (trackingObjectSpeedY[i] * ((WIDTH - 1 - trackingObjectPosY[i]) / trackingObjectShift[i] + 0.005))).toFloat()
            else if (trackingObjectPosY[i] - trackingObjectShift[i] <= 0f)
                trackingObjectPosY[i] = (trackingObjectPosY[i] + (trackingObjectSpeedY[i] * (trackingObjectPosY[i] / trackingObjectShift[i] + 0.005))).toFloat()
            else
                trackingObjectPosY[i] += trackingObjectSpeedY[i]
            //------------------------
            if (trackingObjectPosX[i].toDouble() < 0.01) {
                trackingObjectSpeedX[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectPosX[i] = 0.01f
            } else if (trackingObjectPosX[i].toDouble() > HEIGHT - 1.01) {
                trackingObjectSpeedX[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectSpeedX[i] = -trackingObjectSpeedX[i]
                trackingObjectPosX[i] = (HEIGHT - 1.01).toFloat()
            }
            //----------------------
            if (trackingObjectPosY[i].toDouble() < 0.01) {
                trackingObjectSpeedY[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectPosY[i] = 0.01f
            } else if (trackingObjectPosY[i].toDouble() > WIDTH - 1.01) {
                trackingObjectSpeedY[i] = f_randomf(0.5f, 1.1f) * speedfactor
                trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
                trackingObjectPosY[i] = (WIDTH - 1.01).toFloat()
            }
        }
        blurScreen(48)
    }
}

// =====================================================================================
// ID 30 — Sinusoid3Routine (effects.ino 3261-3576)
// =====================================================================================

class Sim030_Sinusoid : EffectBase(30) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            deltaValue = f_u32mod(speed - 1, 9) // количество режимов
            emitterX = WIDTH * 0.5f
            emitterY = HEIGHT * 0.5f
            speedfactor = (0.00145 * speed + 0.015).toFloat()
        }
        val e_s3_size = (3.0 * scale / 100.0 + 2.0).toFloat() // amplitude of the curves

        val time_shift = millis() and 0xFFFFFFL // overflow protection

        val _scale = (((f_u32mod(scale - 1, 9)) * 10 + 80) shl 7) and 0xFFFF
        val _scale2 = (f_u32mod(scale - 1, 9).toFloat() * 0.2 + 0.4).toFloat()
        val _scale3 = (f_u32mod(scale - 1, 9) * 1638 + 3276) and 0xFFFF

        // SIMPLIFIED: C++ `CRGB color;` is uninitialized; case 0 only writes r and b, so g keeps
        // whatever was on the stack. Here color starts at 0,0,0 each frame (deterministic g = 0).
        val color = CRGB()

        val center1x = e_s3_size * sin16((speedfactor * 72.0874 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterX
        val center1y = e_s3_size * cos16((speedfactor * 98.301 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterY
        val center2x = e_s3_size * sin16((speedfactor * 68.8107 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterX
        val center2y = e_s3_size * cos16((speedfactor * 65.534 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterY
        val center3x = e_s3_size * sin16((speedfactor * 134.3447 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterX
        val center3y = e_s3_size * cos16((speedfactor * 170.3884 * time_shift).toInt() and 0xFFFF) / 0x7FFF - emitterY

        when (deltaValue) {
            0 -> { // Sinusoid I
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v
                        cx = x + center3x
                        cy = y + center3y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.b = v
                        drawPixelXY(x, y, color)
                    }
                }
            }
            1 -> { // Sinusoid II ???
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v

                        cx = x + center2x
                        cy = y + center2y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = (v - (min(v, color.r) shr 1)) shr 1
                        color.b = color.g shr 2
                        color.r = max(v, color.r)
                        drawPixelXY(x, y, color)
                    }
                }
            }
            2 -> { // Sinusoid III
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v

                        cx = x + center2x
                        cy = y + center2y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.b = v

                        cx = x + center3x
                        cy = y + center3y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = v
                        drawPixelXY(x, y, color)
                    }
                }
            }
            3 -> { // Sinusoid IV
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy) + time_shift * speedfactor * 100).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v.inv() and 0xFF

                        cx = x + center2x
                        cy = y + center2y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy) + time_shift * speedfactor * 100).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = v.inv() and 0xFF

                        cx = x + center3x
                        cy = y + center3y
                        v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy) + time_shift * speedfactor * 100).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.b = v.inv() and 0xFF
                        drawPixelXY(x, y, color)
                    }
                }
            }
            4 -> { // colored sinusoid
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * (beatsin16(2, 1000, 1750) / 2550.0) * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v

                        v = ((127f * (1f + sin16((_scale * (beatsin16(1, 570, 1050) / 2250.0) * sqrt3(cx * cx + cy * cy) + 13L * time_shift * speedfactor).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.b = v

                        v = ((127f * (1f + cos16((_scale * (beatsin16(3, 1900, 2550) / 2550.0) * sqrt3(cx * cx + cy * cy) + 41L * time_shift * speedfactor).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = v
                        drawPixelXY(x, y, color)
                    }
                }
            }
            5 -> { // sinusoid in net
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy) + time_shift * speedfactor * 5).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = v.inv() and 0xFF

                        v = ((127f * (1f + sin16((_scale * (x + 0.005 * time_shift * speedfactor)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.b = v.inv() and 0xFF

                        v = ((127f * (1f + sin16((_scale * (y + 0.0055 * time_shift * speedfactor)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.r = v.inv() and 0xFF
                        drawPixelXY(x, y, color)
                    }
                }
            }
            6 -> { // spiral
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin(3f * atan2(cy, cx) + _scale2 * hypot(cy, cx)))).toInt()) and 0xFF
                        var d = (sqrt3(cx * cx + cy * cy) / 10.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.r = v

                        cx = x + center2x
                        cy = y + center2y
                        v = ((127f * (1f + sin(3f * atan2(cy, cx) + _scale2 * hypot(cy, cx)))).toInt()) and 0xFF
                        d = (sqrt3(cx * cx + cy * cy) / 10.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.b = v

                        cx = x + center3x
                        cy = y + center3y
                        v = ((127f * (1f + sin16((atan2(cy, cx) * 31255 + _scale3 * hypot(cy, cx)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        d = (sqrt3(cx * cx + cy * cy) / 10.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.g = v
                        drawPixelXY(x, y, color)
                    }
                }
            }
            7 -> { // variant by SottNick
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((atan2(cy, cx) * 31255 + _scale3 * hypot(cy, cx)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        var d = (sqrt3(cx * cx + cy * cy) / 10.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.g = v

                        cx = x + center3x
                        cy = y + center3y
                        v = ((127f * (1f + sin16((atan2(cy, cx) * 31255 + _scale3 * hypot(cy, cx)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        d = (sqrt3(cx * cx + cy * cy) / 10.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.r = v

                        drawPixelXY(x, y, color)
                    }
                }
            }
            8 -> { // variant by SottNick
                for (y in 0 until HEIGHT) {
                    for (x in 0 until WIDTH) {
                        var cx = x + center1x
                        var cy = y + center1y
                        var v = ((127f * (1f + sin16((_scale * sqrt3(cx * cx + cy * cy)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        color.g = v

                        cx = x + center2x
                        cy = y + center2y
                        v = ((127f * (1f + sin16((atan2(cy, cx) * 31255 + _scale3 * hypot(cy, cx)).toInt() and 0xFFFF).toFloat() / 0x7FFF)).toInt()) and 0xFF
                        var d = (sqrt3(cx * cx + cy * cy) / 16.0).toFloat()
                        if (d < 0.06f) d = 0.06f
                        if (d < 1f) v = constrain(v - (1f / d / d).toInt().toShort().toInt(), 0, 255)
                        color.g = max(v, color.g)
                        color.b = v

                        drawPixelXY(x, y, color)
                    }
                }
            }
        }
    }
}

// =====================================================================================
// ID 31 — MetaBallsRoutine (effects.ino 3181-3248)
// =====================================================================================

class Sim031_Metaballs : EffectBase(31) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()
            speedfactor = speed / 127.0f
        }

        // get some 2 random moving points
        val param1 = ((millis() * speedfactor).toInt()) and 0xFFFF
        val x2 = inoise8(param1, 25355, 685) / WIDTH
        val y2 = inoise8(param1, 355, 11685) / HEIGHT

        val x3 = inoise8(param1, 55355, 6685) / WIDTH
        val y3 = inoise8(param1, 25355, 22685) / HEIGHT

        // and one Lissajou function
        val x1 = beatsin8((23 * speedfactor).toInt() and 0xFFFF, 0, WIDTH - 1)
        val y1 = beatsin8((28 * speedfactor).toInt() and 0xFFFF, 0, HEIGHT - 1)

        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH) {
                // calculate distances of the 3 points from actual pixel
                // and add them together with weightening
                var dx = abs(x - x1)
                var dy = abs(y - y1)
                var dist = ((2f * sqrt3((dx * dx + dy * dy).toFloat())).toInt()) and 0xFF

                dx = abs(x - x2)
                dy = abs(y - y2)
                dist = (dist + sqrt3((dx * dx + dy * dy).toFloat())).toInt() and 0xFF

                dx = abs(x - x3)
                dy = abs(y - y3)
                dist = (dist + sqrt3((dx * dx + dy * dy).toFloat())).toInt() and 0xFF

                // inverse result
                val color = if (dist == 0) 255 else ((1000 / dist) and 0xFF)

                // map color between thresholds
                if (color > 0 && color < 60) {
                    if (scale == 100)
                        drawPixelXY(x, y, CHSV((color * 9) and 0xFF, 255, 255)) // это оригинальный цвет эффекта
                    else
                        drawPixelXY(x, y, ColorFromPalette(curPalette, (color * 9) and 0xFF))
                } else {
                    if (scale == 100)
                        drawPixelXY(x, y, CHSV(0, 255, 255)) // в оригинале центральный глаз почему-то красный
                    else
                        drawPixelXY(x, y, ColorFromPalette(curPalette, 0))
                }
                // show the 3 points, too
                drawPixelXY(x1, y1, CRGB(255, 255, 255))
                drawPixelXY(x2, y2, CRGB(255, 255, 255))
                drawPixelXY(x3, y3, CRGB(255, 255, 255))
            }
        }
    }
}

// =====================================================================================
// ID 32 — polarRoutine (effects.ino 8471-8530)
// =====================================================================================

class Sim032_Aurora : EffectBase(32) {
    // effects.ino 8467: unsigned long polarTimer;
    private var polarTimer: Long = 0L
    // effects.ino 6915: CRGBPalette16 myPal; (filled by fillMyPal16_2)
    private val myPal = CRGBPalette16(Array(16) { CRGB() })

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            emitterX = 400f / HEIGHT
            ff_y = map(WIDTH, 8, 64, 310, 63)
            ff_z = ff_y
            speedfactor = map(speed, 1, 255, 128, 16).toFloat()
        }

        if (scale == 100) {
            // if (hue2++ & 0x01 && deltaHue++ & 0x01 && deltaHue2++ & 0x01) hue++;
            if ((hue2 and 0x01) != 0) {
                hue2 = (hue2 + 1) and 0xFF
                if ((deltaHue and 0x01) != 0) {
                    deltaHue = (deltaHue + 1) and 0xFF
                    if ((deltaHue2 and 0x01) != 0) {
                        deltaHue2 = (deltaHue2 + 1) and 0xFF
                        hue = (hue + 1) and 0xFF
                    }
                }
            } else {
                hue2 = (hue2 + 1) and 0xFF
            }
            fillMyPal16_2(myPal, ((((scale - 1) * 2.55).toInt()) + hue) and 0xFF, (scale and 0x01) != 0)
        } else {
            fillMyPal16_2(
                myPal,
                ((((scale - 1) * 2.55).toInt()) + 10 - beatsin8(2, 0, 20)) and 0xFF,
                (scale and 0x01) != 0
            )
        }

        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT) {
                polarTimer = (polarTimer + 1) and 0xFFFFFFFFL
                val c = ColorFromPalette(
                    myPal,
                    qsub8(
                        inoise8(
                            (polarTimer % 2).toInt() + x * ff_z,
                            y * 16 + (polarTimer % 16).toInt(),
                            ((polarTimer.toFloat() / speedfactor).toInt()) and 0xFFFF
                        ),
                        (abs(HEIGHT / 2f - y.toFloat()) * emitterX).toInt() and 0xFF
                    )
                )
                leds[XY(x, y)].setRGB(c.r, c.g, c.b)
            }
        }
    }
}

// =====================================================================================
// ID 33 — spiderRoutine (effects.ino 8370-8398)
// =====================================================================================

class Sim033_PlasmaLamp : EffectBase(33) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()
            pcnt = f_u32mod(scale - 1, 11) + 1 // количество линий от 1 до 11
            speedfactor = fmap(speed.toFloat(), 1f, 255f, 20f, 2f)
        }
        // if (hue2++ & 0x01 && deltaHue++ & 0x01 && deltaHue2++ & 0x01) hue++;
        if ((hue2 and 0x01) != 0) {
            hue2 = (hue2 + 1) and 0xFF
            if ((deltaHue and 0x01) != 0) {
                deltaHue = (deltaHue + 1) and 0xFF
                if ((deltaHue2 and 0x01) != 0) {
                    deltaHue2 = (deltaHue2 + 1) and 0xFF
                    hue = (hue + 1) and 0xFF
                }
            }
        } else {
            hue2 = (hue2 + 1) and 0xFF
        }
        dimAll(205)
        var time_shift = (millis() and 0x7FFFFFL).toFloat() // overflow protection proper by SottNick
        time_shift /= speedfactor
        for (c in 0 until pcnt) {
            val xx = (2.0 + sin8((time_shift + 6000 * c).toInt() and 0xFF) / 12.0).toFloat()
            val yy = (2.0 + cos8((time_shift + 9000 * c).toInt() and 0xFF) / 12.0).toFloat()
            DrawLineF(
                xx, yy,
                WIDTH - xx - 1, HEIGHT - yy - 1,
                ColorFromPalette(curPalette, (hue + c * (255 / pcnt)) and 0xFF)
            )
        }
    }
}

// =====================================================================================
// ID 34 — LavaLampRoutine (effects.ino 6038-6143)
// =====================================================================================

class Sim034_LavaLamp : EffectBase(34) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            enlargedObjectNUM = (WIDTH / 2) - ((WIDTH - 1) and 0x01)

            val shift = random8(2)
            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosY[i] = 0f
                trackingObjectPosX[i] = (i * 2 + shift).toFloat()
                lavaLampGetspeed(i)
                trackingObjectShift[i] = random8(1, 3).toFloat() // случайный целочисленный радиус пузырям от 1 до 2
            }
            if (scale != 1) hue = ((scale * 2.57).toInt()) and 0xFF
        }
        if (scale == 1) {
            hue2 = (hue2 + 1) and 0xFF
            if ((hue2 and 0x0F) == 0) hue = (hue + 1) and 0xFF
        }
        val color = CRGB(CHSV(hue, if (scale < 100) 255 else 0, 255))

        clear()

        for (i in 0 until enlargedObjectNUM) { // двигаем по аналогии с https://jiwonk.im/lavalamp/
            if (trackingObjectPosY[i] + trackingObjectShift[i] >= (HEIGHT - 1).toFloat())
                trackingObjectPosY[i] = (trackingObjectPosY[i] + (trackingObjectSpeedY[i] * ((HEIGHT - 1 - trackingObjectPosY[i]) / trackingObjectShift[i] + 0.005))).toFloat()
            else if (trackingObjectPosY[i] - trackingObjectShift[i] <= 0f)
                trackingObjectPosY[i] = (trackingObjectPosY[i] + (trackingObjectSpeedY[i] * (trackingObjectPosY[i] / trackingObjectShift[i] + 0.005))).toFloat()
            else
                trackingObjectPosY[i] += trackingObjectSpeedY[i]

            // bounce off the floor and ceiling?
            if (trackingObjectPosY[i].toDouble() < 0.01) {
                lavaLampGetspeed(i)
                trackingObjectPosY[i] = 0.01f
            } else if (trackingObjectPosY[i].toDouble() > HEIGHT - 1.01) {
                lavaLampGetspeed(i)
                trackingObjectSpeedY[i] = -trackingObjectSpeedY[i]
                trackingObjectPosY[i] = (HEIGHT - 1.01).toFloat()
            }

            lavaDrawBlob(i, color)
        }

        blurScreen(20)
    }

    // effects.ino 6038-6041
    private fun lavaLampGetspeed(l: Int) {
        trackingObjectSpeedY[l] = ((random8(5, 11).toFloat() / (257 - speed)) / 4.0).toFloat()
    }

    // effects.ino 6042-6057
    private fun lavaDrawBlob(l: Int, color: CRGB) {
        if (trackingObjectShift[l] == 2f) {
            for (x in -2 until 3) {
                for (y in -2 until 3) {
                    if (abs(x) + abs(y) < 4)
                        drawPixelXYF((trackingObjectPosX[l] + x + WIDTH) % WIDTH, trackingObjectPosY[l] + y, color)
                }
            }
        } else {
            for (x in -1 until 3) {
                for (y in -1 until 3) {
                    if (!(x == -1 && (y == -1 || y == 2) || x == 2 && (y == -1 || y == 2)))
                        drawPixelXYF((trackingObjectPosX[l] + x + WIDTH) % WIDTH, trackingObjectPosY[l] + y, color)
                }
            }
        }
    }
}

// =====================================================================================
// ID 35 / 36 — LiquidLampRoutine(true/false) (effects.ino 6832-6892, 6953-7042)
// =====================================================================================

class Sim035_LiquidLamp : EffectBase(35) {
    // effects.ino 6915: CRGBPalette16 myPal; (filled by fillMyPal16)
    private val myPal = CRGBPalette16(Array(16) { CRGB() })

    override fun draw() {
        liquidLampRoutine(true, myPal)
    }
}

class Sim036_LiquidLampAuto : EffectBase(36) {
    private val myPal = CRGBPalette16(Array(16) { CRGB() })

    override fun draw() {
        liquidLampRoutine(false, myPal)
    }
}

private fun EffectBase.liquidLampRoutine(isColored: Boolean, myPal: CRGBPalette16) {
    if (loadingFlag) {
        loadingFlag = false
        speedfactor = (speed / 64.0 + 0.1).toFloat()

        if (isColored) {
            fillMyPal16(myPal, (((scale - 1) * 2.55).toInt()) and 0xFF, (scale and 0x01) == 0)
            enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT / 2 - 2 // 14U
        } else {
            enlargedObjectNUM = ((((scale - 1) / 99.0 * (ENLARGED_OBJECT_MAX_COUNT - 1) + 1).toInt())) and 0xFF
            hue = random8()
            deltaHue = random8(2)
            fillMyPal16(myPal, hue, deltaHue != 0)
        }
        if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT
        else if (enlargedObjectNUM < 2) enlargedObjectNUM = 2

        // (firmware also declares unused doubles minSpeed = 0.2, maxSpeed = 0.8 here)

        for (i in 0 until enlargedObjectNUM) {
            trackingObjectPosX[i] = random8(WIDTH).toFloat()
            trackingObjectPosY[i] = 0f
            trackingObjectState[i] = random(MASS_MIN, MASS_MAX)
            liquidLampSpf[i] = fmap(trackingObjectState[i].toFloat(), MASS_MIN.toFloat(), MASS_MAX.toFloat(), 0.0015f, 0.0005f)
            trackingObjectShift[i] = fmap(trackingObjectState[i].toFloat(), MASS_MIN.toFloat(), MASS_MAX.toFloat(), 2f, 3f)
            liquidLampMX[i] = map(trackingObjectState[i], MASS_MIN, MASS_MAX, 60, 80) // сила возмущения
            liquidLampSC[i] = map(trackingObjectState[i], MASS_MIN, MASS_MAX, 6, 10) // радиус возмущения
            liquidLampTR[i] = liquidLampSC[i] * 2 / 3 // отсечка расчетов (оптимизация скорости)
        }
    }

    liquidLampPosition()
    liquidLampPhysic()

    if (!isColored) {
        hue2 = (hue2 + 1) and 0xFF
        if ((hue2 and 0x0F) == 0) {
            hue = (hue + 1) and 0xFF
            fillMyPal16(myPal, hue, deltaHue != 0)
        }
    }

    for (x in 0 until WIDTH) {
        for (y in 0 until HEIGHT) {
            var sum = 0f
            for (i in 0 until enlargedObjectNUM) {
                if (abs(x - trackingObjectPosX[i]) > liquidLampTR[i].toFloat() ||
                    abs(y - trackingObjectPosY[i]) > liquidLampTR[i].toFloat()
                ) continue
                val dx = min(abs(trackingObjectPosX[i] - x.toFloat()), WIDTH.toFloat() + trackingObjectPosX[i] - x.toFloat()) //по идее бесшовный икс
                val dy = abs(trackingObjectPosY[i] - y.toFloat())
                val d = sqrt3((dx * dx) + (dy * dy))

                if (d < trackingObjectShift[i]) {
                    sum += mapcurve(d, 0f, trackingObjectShift[i], 255f, liquidLampMX[i].toFloat(), ::InQuad)
                } else if (d < liquidLampSC[i].toFloat()) {
                    sum += mapcurve(d, trackingObjectShift[i], liquidLampSC[i].toFloat(), liquidLampMX[i].toFloat(), 0f, ::OutQuart)
                }
                if (sum >= 255f) {
                    sum = 255f
                    break
                }
            }
            if (sum < 16f) sum = 16f // отрезаем смазанный кусок палитры из-за отсутствия параметра NOBLEND
            val color = ColorFromPalette(myPal, sum.toInt() and 0xFF)
            drawPixelXY(x, y, color)
        }
    }
}

// effects.ino 6832-6858
private fun EffectBase.liquidLampPosition() {
    for (i in 0 until enlargedObjectNUM) {
        liquidLampHot[i] += mapcurve(trackingObjectPosY[i], 0f, (HEIGHT - 1).toFloat(), 5f, -5f, ::InOutQuad) * speedfactor

        val heat = (liquidLampHot[i] / trackingObjectState[i]) - 1f
        if (heat > 0f && trackingObjectPosY[i] < (HEIGHT - 1).toFloat()) {
            trackingObjectSpeedY[i] += heat * liquidLampSpf[i]
        }
        if (trackingObjectPosY[i] > 0f) {
            trackingObjectSpeedY[i] -= 0.07f
        }

        if (trackingObjectSpeedY[i] != 0f) trackingObjectSpeedY[i] *= 0.85f
        trackingObjectPosY[i] += trackingObjectSpeedY[i] * speedfactor

        if (trackingObjectSpeedX[i] != 0f) trackingObjectSpeedX[i] *= 0.7f
        trackingObjectPosX[i] += trackingObjectSpeedX[i] * speedfactor

        if (trackingObjectPosX[i] > (WIDTH - 1).toFloat()) trackingObjectPosX[i] -= WIDTH - 1
        if (trackingObjectPosX[i] < 0f) trackingObjectPosX[i] += WIDTH - 1
        if (trackingObjectPosY[i] > (HEIGHT - 1).toFloat()) trackingObjectPosY[i] = (HEIGHT - 1).toFloat()
        if (trackingObjectPosY[i] < 0f) trackingObjectPosY[i] = 0f
    }
}

// effects.ino 6860-6892
private fun EffectBase.liquidLampPhysic() {
    for (i in 0 until enlargedObjectNUM) {
        // отключаем физику на границах, чтобы не слипались шары
        if (trackingObjectPosY[i] < 3f || trackingObjectPosY[i] > (HEIGHT - 1).toFloat()) continue
        for (j in 0 until enlargedObjectNUM) {
            if (trackingObjectPosY[j] < 3f || trackingObjectPosY[j] > (HEIGHT - 1).toFloat()) continue
            val radius = 3f
            if (trackingObjectPosX[i] + radius > trackingObjectPosX[j]
                && trackingObjectPosX[i] < radius + trackingObjectPosX[j]
                && trackingObjectPosY[i] + radius > trackingObjectPosY[j]
                && trackingObjectPosY[i] < radius + trackingObjectPosY[j]
            ) {
                val dx = min(abs(trackingObjectPosX[i] - trackingObjectPosX[j]), WIDTH.toFloat() + trackingObjectPosX[i] - trackingObjectPosX[j]) //по идее бесшовный икс
                val dy = abs(trackingObjectPosY[i] - trackingObjectPosY[j])
                val dist = sqrt3((dx * dx) + (dy * dy))

                if (dist <= radius) {
                    val nx = (trackingObjectPosX[j] - trackingObjectPosX[i]) / dist
                    val ny = (trackingObjectPosY[j] - trackingObjectPosY[i]) / dist
                    val p = 2 * (trackingObjectSpeedX[i] * nx + trackingObjectSpeedY[i] * ny - trackingObjectSpeedX[j] * nx - trackingObjectSpeedY[j] * ny) / (trackingObjectState[i] + trackingObjectState[j])
                    val pnx = p * nx
                    val pny = p * ny
                    trackingObjectSpeedX[i] = trackingObjectSpeedX[i] - pnx * trackingObjectState[i]
                    trackingObjectSpeedY[i] = trackingObjectSpeedY[i] - pny * trackingObjectState[i]
                    trackingObjectSpeedX[j] = trackingObjectSpeedX[j] + pnx * trackingObjectState[j]
                    trackingObjectSpeedY[j] = trackingObjectSpeedY[j] + pny * trackingObjectState[j]
                }
            }
        }
    }
}

// =====================================================================================
// ID 37 — newMatrixRoutine (effects.ino 7533-7597)
// =====================================================================================

class Sim037_Drops : EffectBase(37) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            setCurrentPalette()

            enlargedObjectNUM = map(speed, 1, 255, 1, TRACKING_OBJECT_MAX_COUNT)
            speedfactor = 0.136f // фиксируем хорошую скорость

            for (i in 0 until enlargedObjectNUM) {
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT).toFloat()
                trackingObjectSpeedY[i] = (random8(150, 250) / 100.0).toFloat()
                trackingObjectState[i] = random8(127, 255)
            }
            hue = ((scale * 2.55).toInt()) and 0xFF
        }
        dimAll(246) // для фиксированной скорости

        for (i in 0 until enlargedObjectNUM) {
            trackingObjectPosY[i] -= trackingObjectSpeedY[i] * speedfactor

            val color: CHSV
            if (scale == 100) {
                val gray = f_rgb2hsv_approximate(CRGB.GRAY)
                color = CHSV(gray.h, gray.s, trackingObjectState[i])
            } else if (scale == 1) {
                hue = (hue + 1) and 0xFF
                color = CHSV(hue, 255, trackingObjectState[i])
            } else {
                color = CHSV(hue, 255, trackingObjectState[i])
            }

            drawPixelXYF(trackingObjectPosX[i], trackingObjectPosY[i], color)

            // #define GLUK 20 // вероятность горизонтального сдвига капли
            if (random8() < 20) {
                trackingObjectPosX[i] = ((((trackingObjectPosX[i] + WIDTH - 1 + random8(3)).toInt()) and 0xFF) % WIDTH).toFloat()
                trackingObjectState[i] = random8(196, 255)
            }

            if (trackingObjectPosY[i] < -1f) {
                trackingObjectPosX[i] = random8(WIDTH).toFloat()
                trackingObjectPosY[i] = random8(HEIGHT - HEIGHT / 2, HEIGHT).toFloat()
                trackingObjectSpeedY[i] = (random8(150, 250) / 100.0).toFloat()
                trackingObjectState[i] = random8(127, 255)
            }
        }
    }
}

// =====================================================================================
// ID 38 — matrixRoutine (effects.ino 1882-1935)
// =====================================================================================

class Sim038_Matrix : EffectBase(38) {
    override fun draw() {
        for (x in 0 until WIDTH) {
            // обрабатываем нашу матрицу снизу вверх до второй сверху строчки
            for (y in 0 until HEIGHT - 1) {
                val thisColor = getPixColorXY(x, y) // берём цвет нашего пикселя
                val upperColor = getPixColorXY(x, y + 1) // берём цвет пикселя над нашим
                if (upperColor >= 0x900000 && random(7 * HEIGHT) != 0)
                    drawPixelXY(x, y, upperColor)
                else if (thisColor == 0 && random((100 - scale) * HEIGHT) == 0)
                    drawPixelXY(x, y, 0x9bf800)
                else if (thisColor <= 0x050800) { // если наш пиксель почти погас, стараемся сделать затухание медленней
                    if (thisColor >= 0x030000)
                        drawPixelXY(x, y, 0x020300)
                    else if (thisColor != 0)
                        drawPixelXY(x, y, 0)
                } else if (thisColor >= 0x900000) // если наш пиксель максимальной яркости, резко снижаем яркость
                    drawPixelXY(x, y, 0x558800)
                else
                    drawPixelXY(x, y, thisColor - 0x0a1000) // в остальных случаях снижаем яркость на 1 уровень
            }
            // аналогично обрабатываем верхний ряд пикселей матрицы
            val thisColor = getPixColorXY(x, HEIGHT - 1)
            if (thisColor == 0) { // если наш верхний пиксель не горит, заполняем его с вероятностью .Scale
                if (random(100 - scale) == 0)
                    drawPixelXY(x, HEIGHT - 1, 0x9bf800)
            } else if (thisColor <= 0x050800) { // если наш верхний пиксель почти погас, стараемся сделать затухание медленней
                if (thisColor >= 0x030000)
                    drawPixelXY(x, HEIGHT - 1, 0x020300)
                else
                    drawPixelXY(x, HEIGHT - 1, 0)
            } else if (thisColor >= 0x900000) // если наш верхний пиксель максимальной яркости, резко снижаем яркость
                drawPixelXY(x, HEIGHT - 1, 0x558800)
            else
                drawPixelXY(x, HEIGHT - 1, thisColor - 0x0a1000) // в остальных случаях снижаем яркость на 1 уровень
        }
    }
}
