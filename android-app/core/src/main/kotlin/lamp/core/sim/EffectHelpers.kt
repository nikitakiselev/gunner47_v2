package lamp.core.sim

import kotlin.math.abs

/*
 * EffectHelpers.kt — shared helper functions of the gunner47 v2 firmware (effects.ino),
 * ported as extension functions on EffectBase so they can use the effect's own state
 * (leds, ledsbuff, hue, hue2, noise3d, noise32_*, scale32_*, trackingObject*, curPalette, ...).
 *
 * PUBLIC HELPERS (package lamp.core.sim):
 *
 *   // ---- drawing ----
 *   fun EffectBase.DrawLine(x1: Int, y1: Int, x2: Int, y2: Int, color: CRGB)                      // effects.ino 75-96
 *   fun EffectBase.DrawLineF(x1: Float, y1: Float, x2: Float, y2: Float, color: CRGB)              // 98-120
 *   fun EffectBase.makeDarker(color: CRGB, howMuchDarker: Int): CRGB                               // 124-130
 *   fun EffectBase.drawPixelXYF(x: Float, y: Float, color: CRGB)                                   // 134-154 (active variant)
 *   fun EffectBase.drawPixelXYF(x: Float, y: Float, color: CHSV)                                   // convenience (CRGB(color))
 *   fun EffectBase.drawCircleF(x0: Float, y0: Float, radius: Float, color: CRGB)                   // 216-245
 *   fun EffectBase.drawCircle(x0: Int, y0: Int, radius: Int, color: CRGB)                          // 677-704
 *   fun EffectBase.drawPixelXYFseamless(x: Float, y: Float, color: CRGB)                           // 7166-7183
 *   fun EffectBase.ballsfill_circle(cx: Float, cy: Float, radius: Float, col: CRGB)                // 8542-8550
 *   fun EffectBase.fadePixel(i: Int, j: Int, step: Int)                                            // 343-358
 *   fun EffectBase.fader(step: Int)                                                                // 332-341 (commented out in firmware)
 *   fun EffectBase.wu_pixel_maxV(item: Int)                                                        // 8744-8761
 *   fun EffectBase.calcNeighbours(x: Int, y: Int, n: Int): Int                                     // 7198-7207
 *   fun EffectBase.generateLine()                                                                  // 486-490
 *
 *   // ---- math ----
 *   fun EffectBase.mapsin8(theta: Int, lowest: Int = 0, highest: Int = 255): Int                   // 3081-3087
 *   fun EffectBase.mapcos8(theta: Int, lowest: Int = 0, highest: Int = 255): Int                   // 3089-3095
 *   fun EffectBase.wrapX(x: Int): Int                                                              // 4677-4679
 *   fun EffectBase.wrapY(y: Int): Int                                                              // 4680-4682
 *   fun EffectBase.fmap(x: Float, in_min: Float, in_max: Float, out_min: Float, out_max: Float): Float   // 6787-6789
 *   fun EffectBase.mapcurve(x: Float, in_min: Float, in_max: Float, out_min: Float, out_max: Float,
 *                           curve: (Float, Float, Float, Float) -> Float): Float                   // 6790-6794
 *   fun InOutQuad(t: Float, b: Float, c: Float, d: Float): Float                                   // 6797-6802 (top-level)
 *   fun InQuad(t: Float, b: Float, c: Float, d: Float): Float                                      // 6795 (top-level)
 *   fun OutQuart(t: Float, b: Float, c: Float, d: Float): Float                                    // 6796 (top-level)
 *       usage: mapcurve(v, 0f, 15f, 5f, -5f, ::InOutQuad)
 *
 *   // ---- palettes ----
 *   fun EffectBase.setCurrentPalette()                                                             // 263-266
 *   fun EffectBase.fillMyPal16(pal: CRGBPalette16, hue: Int, isInvert: Boolean = false)            // 6917-6951
 *   fun EffectBase.fillMyPal16_2(pal: CRGBPalette16, hue: Int, isInvert: Boolean = false)          // 8429-8465
 *       (pass the effect's own `myPal` palette; firmware mutates the global CRGBPalette16 myPal in place)
 *
 *   // ---- eNs (noise streams) ----
 *   fun EffectBase.eNs_setup()                                                                     // 2570-2580
 *   fun EffectBase.FillNoise(layer: Int)                                                           // 2582-2594
 *   fun EffectBase.MoveX(delta: Int)                                                               // 2596-2615 (commented out in firmware)
 *   fun EffectBase.MoveY(delta: Int)                                                               // 2617-2636 (commented out in firmware)
 *   fun EffectBase.MoveFractionalNoiseX(amplitude: Int = 1, shift: Float = 0f)                     // 2639-2658
 *   fun EffectBase.MoveFractionalNoiseY(amplitude: Int = 1, shift: Float = 0f)                     // 2660-2679
 *
 *   // ---- constants ----
 *   const val NUM_LAYERS = 1    // effects.ino 2559 (eNs_setup initializes only layer 0)
 *
 * NOT in this file (see EffectsParticles.kt, private members there):
 *   particlesUpdate2, starfield2Emit, fairyEmit, starwarsEmit, fountainsDrift, fountainsEmit,
 *   sparkGen, fireworksRoutine — particle helpers that need per-effect particle state.
 *   Note: starwarsEmit / fountainsDrift / fountainsEmit / sparkGen / fireworksRoutine are inside
 *   block comments in the firmware (dead code, no EFF_* id dispatches to them); they are ported
 *   as private code in EffectsParticles.kt and are not callable from other effects.
 */

/** effects.ino 2559: `#define NUM_LAYERS 1` (used by eNs_setup). */
const val NUM_LAYERS = 1

// MBVioletColors_arr[5][4] (effects.ino 6905-6913), used by fillMyPal16 (liquid lamp).
private val MBVioletColors_arr: Array<IntArray> = arrayOf(
    intArrayOf(0, 0, 255, 255),
    intArrayOf(1, 155, 209, 255),
    intArrayOf(80, 170, 255, 140),
    intArrayOf(150, 213, 255, 128),
    intArrayOf(255, 0, 255, 255)
)

// MBAuroraColors_arr[5][4] (effects.ino 8410-8417), used by fillMyPal16_2 (aurora).
private val MBAuroraColors_arr: Array<IntArray> = arrayOf(
    intArrayOf(0, 0, 255, 0),
    intArrayOf(80, 0, 255, 255),
    intArrayOf(130, 25, 220, 255),
    intArrayOf(180, 25, 185, 255),
    intArrayOf(255, 25, 155, 255)
)

// =====================================================================================
// Drawing helpers
// =====================================================================================

// effects.ino 75-96
fun EffectBase.DrawLine(x1: Int, y1: Int, x2: Int, y2: Int, color: CRGB) {
    val deltaX = abs(x2 - x1)
    val deltaY = abs(y2 - y1)
    val signX = if (x1 < x2) 1 else -1
    val signY = if (y1 < y2) 1 else -1
    var error = deltaX - deltaY

    var cx = x1
    var cy = y1
    drawPixelXY(x2, y2, color)
    while (cx != x2 || cy != y2) {
        drawPixelXY(cx, cy, color)
        val error2 = error * 2
        if (error2 > -deltaY) {
            error -= deltaY
            cx += signX
        }
        if (error2 < deltaX) {
            error += deltaX
            cy += signY
        }
    }
}

// effects.ino 98-120
fun EffectBase.DrawLineF(x1: Float, y1: Float, x2: Float, y2: Float, color: CRGB) {
    val deltaX = abs(x2 - x1)
    val deltaY = abs(y2 - y1)
    var error = deltaX - deltaY

    val signX = if (x1 < x2) 0.5f else -0.5f
    val signY = if (y1 < y2) 0.5f else -0.5f

    var cx = x1
    var cy = y1
    while (cx != x2 || cy != y2) {
        if ((signX > 0f && cx > x2 + signX) || (signX < 0f && cx < x2 + signX)) break
        if ((signY > 0f && cy > y2 + signY) || (signY < 0f && cy < y2 + signY)) break
        drawPixelXYF(cx, cy, color)
        val error2 = error
        if (error2 > -deltaY) {
            error -= deltaY
            cx += signX
        }
        if (error2 < deltaX) {
            error += deltaX
            cy += signY
        }
    }
}

// effects.ino 124-130
fun EffectBase.makeDarker(color: CRGB, howMuchDarker: Int): CRGB {
    val newcolor = CRGB(color)
    newcolor.fadeToBlackBy(howMuchDarker)
    return newcolor
}

// WU_WEIGHT macro (effects.ino 140): ((uint8_t)(((a)*(b)+(a)+(b))>>8))
private fun wuWeight(a: Int, b: Int): Int = ((a * b + a + b) shr 8) and 0xFF

// effects.ino 134-154 — the ACTIVE drawPixelXYF (the "SottNick" variant at 156-178 is commented out).
fun EffectBase.drawPixelXYF(x: Float, y: Float, color: CRGB) {
    // uint8_t xx = (x - (int)x) * 255, yy = (y - (int)y) * 255, ix = 255 - xx, iy = 255 - yy;
    // float -> int truncates toward zero, then wraps modulo 256 (as uint8_t does on the MCU).
    val xx = ((x - x.toInt()) * 255f).toInt() and 0xFF
    val yy = ((y - y.toInt()) * 255f).toInt() and 0xFF
    val ix = 255 - xx
    val iy = 255 - yy
    val wu = intArrayOf(
        wuWeight(ix, iy), wuWeight(xx, iy),
        wuWeight(ix, yy), wuWeight(xx, yy)
    )
    for (i in 0 until 4) {
        // int16_t xn = x + (i & 1), yn = y + ((i >> 1) & 1);
        val xn = (x + (i and 1)).toInt()
        val yn = (y + ((i shr 1) and 1)).toInt()
        // CRGB clr = getPixColorXY(xn, yn);  (packed 0xRRGGBB)
        val packed = getPixColorXY(xn, yn)
        val clr = CRGB((packed shr 16) and 0xFF, (packed shr 8) and 0xFF, packed and 0xFF)
        clr.r = qadd8(clr.r, (color.r * wu[i]) shr 8)
        clr.g = qadd8(clr.g, (color.g * wu[i]) shr 8)
        clr.b = qadd8(clr.b, (color.b * wu[i]) shr 8)
        drawPixelXY(xn, yn, clr)
    }
}

// convenience overload: firmware passes CHSV where drawPixelXYF expects CRGB (implicit CRGB(CHSV) = hsv2rgb_rainbow)
fun EffectBase.drawPixelXYF(x: Float, y: Float, color: CHSV) {
    drawPixelXYF(x, y, CRGB(color))
}

// effects.ino 216-245
fun EffectBase.drawCircleF(x0: Float, y0: Float, radius: Float, color: CRGB) {
    var x = 0f
    var y = radius
    var error: Float
    var delta = 1f - 2f * radius

    while (y >= 0f) {
        drawPixelXYF((x0 + x + WIDTH) % WIDTH, y0 + y, color)
        drawPixelXYF((x0 + x + WIDTH) % WIDTH, y0 - y, color)
        drawPixelXYF((x0 - x + WIDTH) % WIDTH, y0 + y, color)
        drawPixelXYF((x0 - x + WIDTH) % WIDTH, y0 - y, color)
        error = 2f * (delta + y) - 1f
        if (delta < 0f && error <= 0f) {
            x += 1f
            delta += 2f * x + 1f
            continue
        }
        error = 2f * (delta - x) - 1f
        if (delta > 0f && error > 0f) {
            y -= 1f
            delta += 1f - 2f * y
            continue
        }
        x += 1f
        delta += 2f * (x - y)
        y -= 1f
    }
}

// effects.ino 677-704
fun EffectBase.drawCircle(x0: Int, y0: Int, radius: Int, color: CRGB) {
    var a = radius
    var b = 0
    var radiusError = 1 - a

    if (radius == 0) {
        drawPixelXY(x0, y0, color)
        return
    }

    while (a >= b) {
        drawPixelXY(a + x0, b + y0, color)
        drawPixelXY(b + x0, a + y0, color)
        drawPixelXY(-a + x0, b + y0, color)
        drawPixelXY(-b + x0, a + y0, color)
        drawPixelXY(-a + x0, -b + y0, color)
        drawPixelXY(-b + x0, -a + y0, color)
        drawPixelXY(a + x0, -b + y0, color)
        drawPixelXY(b + x0, -a + y0, color)
        b++
        if (radiusError < 0) {
            radiusError += 2 * b + 1
        } else {
            a--
            radiusError += 2 * (b - a + 1)
        }
    }
}

// effects.ino 7166-7183
fun EffectBase.drawPixelXYFseamless(x: Float, y: Float, color: CRGB) {
    val xx = ((x - x.toInt()) * 255f).toInt() and 0xFF
    val yy = ((y - y.toInt()) * 255f).toInt() and 0xFF
    val ix = 255 - xx
    val iy = 255 - yy
    val wu = intArrayOf(
        wuWeight(ix, iy), wuWeight(xx, iy),
        wuWeight(ix, yy), wuWeight(xx, yy)
    )
    for (i in 0 until 4) {
        // uint8_t xn = (int8_t)(x + (i & 1)) % WIDTH;
        val xn = (((x + (i and 1)).toInt().toByte().toInt()) % WIDTH) and 0xFF
        val yn = (((y + ((i shr 1) and 1)).toInt().toByte().toInt()) % HEIGHT) and 0xFF
        val packed = getPixColorXY(xn, yn)
        val clr = CRGB((packed shr 16) and 0xFF, (packed shr 8) and 0xFF, packed and 0xFF)
        clr.r = qadd8(clr.r, (color.r * wu[i]) shr 8)
        clr.g = qadd8(clr.g, (color.g * wu[i]) shr 8)
        clr.b = qadd8(clr.b, (color.b * wu[i]) shr 8)
        drawPixelXY(xn, yn, clr)
    }
}

// effects.ino 7198-7207
fun EffectBase.calcNeighbours(x: Int, y: Int, n: Int): Int {
    var c = 0
    if (noise3d[0][(x + 1) % WIDTH][y] == n) c++
    if (noise3d[0][x][(y + 1) % HEIGHT] == n) c++
    if (noise3d[0][(x + WIDTH - 1) % WIDTH][y] == n) c++
    if (noise3d[0][x][(y + HEIGHT - 1) % HEIGHT] == n) c++
    if (noise3d[0][(x + 1) % WIDTH][(y + 1) % HEIGHT] == n) c++
    if (noise3d[0][(x + WIDTH - 1) % WIDTH][(y + 1) % HEIGHT] == n) c++
    if (noise3d[0][(x + WIDTH - 1) % WIDTH][(y + HEIGHT - 1) % HEIGHT] == n) c++
    if (noise3d[0][(x + 1) % WIDTH][(y + HEIGHT - 1) % HEIGHT] == n) c++
    return c
}

// effects.ino 8542-8550
fun EffectBase.ballsfill_circle(cx: Float, cy: Float, radius: Float, col: CRGB) {
    val r = radius - 0.5f
    var y = (-r).toInt()
    while (y.toFloat() <= r) {
        var x = (-r).toInt()
        while (x.toFloat() <= r) {
            if ((x * x + y * y).toFloat() <= r * r)
                drawPixelXYF(cx + x, cy + y, col)
            x++
        }
        y++
    }
}

// effects.ino 343-358
fun EffectBase.fadePixel(i: Int, j: Int, step: Int) {
    val pixelNum = XY(i, j)
    if (getPixColor(pixelNum) == 0) return

    if (leds[pixelNum].r >= 30 ||
        leds[pixelNum].g >= 30 ||
        leds[pixelNum].b >= 30
    ) {
        leds[pixelNum].fadeToBlackBy(step)
    } else {
        leds[pixelNum].setRGB(0, 0, 0)
    }
}

// effects.ino 332-341 (inside a block comment in the firmware; kept for completeness)
fun EffectBase.fader(step: Int) {
    for (i in 0 until WIDTH) {
        for (j in 0 until HEIGHT) {
            fadePixel(i, j, step)
        }
    }
}

// effects.ino 8744-8761 (sub-pixel drawing in HSV space, used by the "flames" effect)
fun EffectBase.wu_pixel_maxV(item: Int) {
    val px = trackingObjectPosX[item]
    val py = trackingObjectPosY[item]
    val xx = ((px - px.toInt()) * 255f).toInt() and 0xFF
    val yy = ((py - py.toInt()) * 255f).toInt() and 0xFF
    val ix = 255 - xx
    val iy = 255 - yy
    val wu = intArrayOf(
        wuWeight(ix, iy), wuWeight(xx, iy),
        wuWeight(ix, yy), wuWeight(xx, yy)
    )
    for (i in 0 until 4) {
        val x1 = ((((px + (i and 1)).toInt().toByte().toInt()) % WIDTH) and 0xFF)
        val y1 = ((py + ((i shr 1) and 1)).toInt().toByte().toInt()) and 0xFF
        // SIMPLIFIED: guard x1 < WIDTH against the firmware's negative-x uint8 wraparound (would index out of bounds)
        if (x1 < WIDTH && y1 < HEIGHT && ((trackingObjectHue[item] * wu[i]) shr 8) >= noise3d[1][x1][y1]) {
            noise3d[0][x1][y1] = trackingObjectShift[item].toInt() and 0xFF
            shiftValue[y1] = 255
            noise3d[1][x1][y1] = (trackingObjectHue[item] * wu[i]) shr 8
        }
    }
}

// effects.ino 486-490
fun EffectBase.generateLine() {
    for (x in 0 until WIDTH) {
        line[x] = random(127, 255)
    }
}

// =====================================================================================
// Math helpers
// =====================================================================================

// effects.ino 3081-3087
fun EffectBase.mapsin8(theta: Int, lowest: Int = 0, highest: Int = 255): Int {
    val beatsin = sin8(theta)
    val rangewidth = (highest - lowest) and 0xFF
    val scaledbeat = scale8(beatsin, rangewidth)
    return (lowest + scaledbeat) and 0xFF
}

// effects.ino 3089-3095
fun EffectBase.mapcos8(theta: Int, lowest: Int = 0, highest: Int = 255): Int {
    val beatcos = cos8(theta)
    val rangewidth = (highest - lowest) and 0xFF
    val scaledbeat = scale8(beatcos, rangewidth)
    return (lowest + scaledbeat) and 0xFF
}

// effects.ino 4677-4679 — parameter is int8_t in firmware
fun EffectBase.wrapX(x: Int): Int {
    val xi = x.toByte().toInt()
    return ((xi + WIDTH) % WIDTH) and 0xFF
}

// effects.ino 4680-4682 — parameter is int8_t in firmware
fun EffectBase.wrapY(y: Int): Int {
    val yi = y.toByte().toInt()
    return ((yi + HEIGHT) % HEIGHT) and 0xFF
}

// effects.ino 6787-6789
fun EffectBase.fmap(x: Float, in_min: Float, in_max: Float, out_min: Float, out_max: Float): Float {
    return (out_max - out_min) * (x - in_min) / (in_max - in_min) + out_min
}

// effects.ino 6790-6794
fun EffectBase.mapcurve(
    x: Float, in_min: Float, in_max: Float, out_min: Float, out_max: Float,
    curve: (Float, Float, Float, Float) -> Float
): Float {
    if (x <= in_min) return out_min
    if (x >= in_max) return out_max
    return curve(x - in_min, out_min, out_max - out_min, in_max - in_min)
}

// effects.ino 6795
fun InQuad(t: Float, b: Float, c: Float, d: Float): Float {
    val tt = t / d
    return c * tt * tt + b
}

// effects.ino 6796
fun OutQuart(t: Float, b: Float, c: Float, d: Float): Float {
    val tt = t / d - 1f
    return -c * (tt * tt * tt * tt - 1f) + b
}

// effects.ino 6797-6802
fun InOutQuad(t: Float, b: Float, c: Float, d: Float): Float {
    var tt = t / (d / 2f)
    if (tt < 1f) return c / 2f * tt * tt + b
    tt -= 1f
    return -c / 2f * (tt * (tt - 2f) - 1f) + b
}

// =====================================================================================
// Palette helpers
// =====================================================================================

// effects.ino 263-266: picks curPalette from palette_arr by the Scale slider (0..100).
// The firmware clamps modes[currentMode].Scale to 100; here we only clamp the index (never touch `scale`).
fun EffectBase.setCurrentPalette() {
    val s = if (scale > 100) 100 else scale
    val idx = (s / 100.0f * (palette_arr.size - 0.01f)).toInt().coerceIn(0, palette_arr.size - 1)
    curPalette = palette_arr[idx]
}

// effects.ino 6917-6951 — generates the "liquid lamp" palette into `pal` (firmware global CRGBPalette16 myPal)
fun EffectBase.fillMyPal16(pal: CRGBPalette16, hue: Int, isInvert: Boolean = false) {
    var lastSlotUsed = -1
    var istart8: Int
    var iend8: Int
    var rgbstart = CRGB()
    var rgbend = CRGB()

    // начинаем с нуля
    if (isInvert) {
        hsv2rgb_spectrum(
            CHSV((256 + hue - MBVioletColors_arr[0][1]) and 0xFF, MBVioletColors_arr[0][2], MBVioletColors_arr[0][3]),
            rgbstart
        )
    } else {
        hsv2rgb_spectrum(
            CHSV((hue + MBVioletColors_arr[0][1]) and 0xFF, MBVioletColors_arr[0][2], MBVioletColors_arr[0][3]),
            rgbstart
        )
    }
    var indexstart = 0 // начальный индекс палитры
    for (i in 1 until 5) { // в палитре @obliterator всего 5 строчек
        val indexend = MBVioletColors_arr[i][0]
        if (isInvert) {
            hsv2rgb_spectrum(
                CHSV((256 + hue - MBVioletColors_arr[i][1]) and 0xFF, MBVioletColors_arr[i][2], MBVioletColors_arr[i][3]),
                rgbend
            )
        } else {
            hsv2rgb_spectrum(
                CHSV((hue + MBVioletColors_arr[i][1]) and 0xFF, MBVioletColors_arr[i][2], MBVioletColors_arr[i][3]),
                rgbend
            )
        }
        istart8 = indexstart / 16
        iend8 = indexend / 16
        if (istart8 <= lastSlotUsed && lastSlotUsed < 15) {
            istart8 = lastSlotUsed + 1
            if (iend8 < istart8)
                iend8 = istart8
        }
        lastSlotUsed = iend8
        fill_gradient_RGB(pal.entries, istart8, rgbstart, iend8, rgbend)
        indexstart = indexend
        rgbstart = CRGB(rgbend)
    }
}

// effects.ino 8429-8465 — aurora palette generator (used by the "polar lights" effect).
// NOTE: ported exactly as written in the firmware, including the swapped isInvert branches in the loop.
fun EffectBase.fillMyPal16_2(pal: CRGBPalette16, hue: Int, isInvert: Boolean = false) {
    var lastSlotUsed = -1
    var istart8: Int
    var iend8: Int
    var rgbstart = CRGB()
    var rgbend = CRGB()

    if (isInvert) {
        hsv2rgb_spectrum(
            CHSV((256 + hue - MBAuroraColors_arr[0][1]) and 0xFF, MBAuroraColors_arr[0][2], MBAuroraColors_arr[0][3]),
            rgbstart
        )
    } else {
        hsv2rgb_spectrum(
            CHSV((hue + MBAuroraColors_arr[0][1]) and 0xFF, MBAuroraColors_arr[0][2], MBAuroraColors_arr[0][3]),
            rgbstart
        )
    }
    var indexstart = 0
    for (i in 1 until 5) {
        val indexend = MBAuroraColors_arr[i][0]
        if (isInvert) {
            hsv2rgb_spectrum(
                CHSV((hue + MBAuroraColors_arr[i][1]) and 0xFF, MBAuroraColors_arr[i][2], MBAuroraColors_arr[i][3]),
                rgbend
            )
        } else {
            hsv2rgb_spectrum(
                CHSV((256 + hue - MBAuroraColors_arr[i][1]) and 0xFF, MBAuroraColors_arr[i][2], MBAuroraColors_arr[i][3]),
                rgbend
            )
        }
        istart8 = indexstart / 16
        iend8 = indexend / 16
        if (istart8 <= lastSlotUsed && lastSlotUsed < 15) {
            istart8 = lastSlotUsed + 1
            if (iend8 < istart8)
                iend8 = istart8
        }
        lastSlotUsed = iend8
        fill_gradient_RGB(pal.entries, istart8, rgbstart, iend8, rgbend)
        indexstart = indexend
        rgbstart = CRGB(rgbend)
    }
}

// =====================================================================================
// eNs (noise streams) helpers — effects.ino 2570-2679
// =====================================================================================

// effects.ino 2570-2580
fun EffectBase.eNs_setup() {
    noisesmooth = 200
    for (i in 0 until NUM_LAYERS) {
        noise32_x[i] = random16().toLong()
        noise32_y[i] = random16().toLong()
        noise32_z[i] = random16().toLong()
        scale32_x[i] = 6000L
        scale32_y[i] = 6000L
    }
    eNs_isSetupped = true
}

// effects.ino 2582-2594
fun EffectBase.FillNoise(layer: Int) {
    for (i in 0 until WIDTH) {
        val ioffset = scale32_x[layer] * (i - CENTER_X_MINOR)
        for (j in 0 until HEIGHT) {
            val joffset = scale32_y[layer] * (j - CENTER_Y_MINOR)
            val nx = (noise32_x[layer] + ioffset) and 0xFFFFFFFFL
            val ny = (noise32_y[layer] + joffset) and 0xFFFFFFFFL
            val nz = noise32_z[layer] and 0xFFFFFFFFL
            // int8_t data = inoise16(...) >> 8;  (same low 8 bits as uint8_t)
            val data = (inoise16(nx, ny, nz) shr 8) and 0xFF
            // int8_t olddata = noise3d[layer][i][j];  (same low 8 bits)
            val olddata = noise3d[layer][i][j] and 0xFF
            // int8_t newdata = scale8(olddata, noisesmooth) + scale8(data, 255 - noisesmooth);
            // stored back into uint8_t noise3d => keep the low 8 bits
            val newdata = (scale8(olddata, noisesmooth) + scale8(data, 255 - noisesmooth)) and 0xFF
            noise3d[layer][i][j] = newdata
        }
    }
}

private fun EffectBase.copyLedsBuffToLeds() {
    for (i in 0 until NUM_LEDS) {
        val src = ledsbuff[i]
        leds[i].setRGB(src.r, src.g, src.b)
    }
}

// effects.ino 2596-2615 (inside a block comment in the firmware; kept for completeness)
fun EffectBase.MoveX(delta: Int) {
    // SIMPLIFIED: guard against non-positive / too-large shifts (firmware would index out of bounds)
    if (delta <= 0 || delta >= WIDTH) return
    for (y in 0 until HEIGHT) {
        for (x in 0 until WIDTH - delta) {
            val src = leds[XY(x + delta, y)]
            ledsbuff[XY(x, y)].setRGB(src.r, src.g, src.b)
        }
        for (x in WIDTH - delta until WIDTH) {
            val src = leds[XY(x + delta - WIDTH, y)]
            ledsbuff[XY(x, y)].setRGB(src.r, src.g, src.b)
        }
    }
    copyLedsBuffToLeds()
}

// effects.ino 2617-2636 (inside a block comment in the firmware; kept for completeness)
fun EffectBase.MoveY(delta: Int) {
    // SIMPLIFIED: guard against non-positive / too-large shifts (firmware would index out of bounds)
    if (delta <= 0 || delta >= HEIGHT) return
    for (x in 0 until WIDTH) {
        for (y in 0 until HEIGHT - delta) {
            val src = leds[XY(x, y + delta)]
            ledsbuff[XY(x, y)].setRGB(src.r, src.g, src.b)
        }
        for (y in HEIGHT - delta until HEIGHT) {
            val src = leds[XY(x, y + delta - HEIGHT)]
            ledsbuff[XY(x, y)].setRGB(src.r, src.g, src.b)
        }
    }
    copyLedsBuffToLeds()
}

// effects.ino 2639-2658
fun EffectBase.MoveFractionalNoiseX(amplitude: Int = 1, shift: Float = 0f) {
    for (y in 0 until HEIGHT) {
        // int16_t amount = ((int16_t)noise3d[0][0][y] - 128) * 2 * amplitude + shift * 256;
        val amount = (((noise3d[0][0][y] - 128) * 2 * amplitude) + shift * 256f).toInt().toShort().toInt()
        // int8_t delta = abs(amount) >> 8; int8_t fraction = abs(amount) & 255;
        val delta = (abs(amount) shr 8).toByte().toInt()
        val fraction = abs(amount) and 255
        for (x in 0 until WIDTH) {
            if (amount < 0) {
                zD = x - delta
                zF = zD - 1
            } else {
                zD = x + delta
                zF = zD + 1
            }
            val pixelA = if (zD >= 0 && zD < WIDTH) CRGB(leds[XY(zD, y)]) else CRGB(CRGB.BLACK)
            val pixelB = if (zF >= 0 && zF < WIDTH) CRGB(leds[XY(zF, y)]) else CRGB(CRGB.BLACK)
            // (PixelA.nscale8(ease8InOutApprox(255 - fraction))) + (PixelB.nscale8(ease8InOutApprox(fraction)))
            val res = pixelA.nscale8(ease8InOutApprox(255 - fraction)) + pixelB.nscale8(ease8InOutApprox(fraction))
            ledsbuff[XY(x, y)].setRGB(res.r, res.g, res.b)
        }
    }
    copyLedsBuffToLeds()
}

// effects.ino 2660-2679
fun EffectBase.MoveFractionalNoiseY(amplitude: Int = 1, shift: Float = 0f) {
    for (x in 0 until WIDTH) {
        // int16_t amount = ((int16_t)noise3d[0][x][0] - 128) * 2 * amplitude + shift * 256;
        val amount = (((noise3d[0][x][0] - 128) * 2 * amplitude) + shift * 256f).toInt().toShort().toInt()
        val delta = (abs(amount) shr 8).toByte().toInt()
        val fraction = abs(amount) and 255
        for (y in 0 until HEIGHT) {
            if (amount < 0) {
                zD = y - delta
                zF = zD - 1
            } else {
                zD = y + delta
                zF = zD + 1
            }
            val pixelA = if (zD >= 0 && zD < HEIGHT) CRGB(leds[XY(x, zD)]) else CRGB(CRGB.BLACK)
            val pixelB = if (zF >= 0 && zF < HEIGHT) CRGB(leds[XY(x, zF)]) else CRGB(CRGB.BLACK)
            val res = pixelA.nscale8(ease8InOutApprox(255 - fraction)) + pixelB.nscale8(ease8InOutApprox(fraction))
            ledsbuff[XY(x, y)].setRGB(res.r, res.g, res.b)
        }
    }
    copyLedsBuffToLeds()
}
