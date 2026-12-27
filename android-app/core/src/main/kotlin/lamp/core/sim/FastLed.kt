package lamp.core.sim

import kotlin.math.min

/*
 * FastLed.kt — bit-exact port of the FastLED primitives used by gunner47 v2 effects.
 *
 * Source of truth: lamp/firmware/libraries/FastLED (bundled version).
 * Compile-time configuration of that library copy (fastled_config.h):
 *   FASTLED_SCALE8_FIXED = 1, FASTLED_BLEND_FIXED = 1, FASTLED_NOISE_FIXED = 1,
 *   FASTLED_NOISE_ALLOW_AVERAGE_TO_OVERFLOW = 0 (C implementations, no AVR asm).
 * All uint8_t values are represented as Int and masked where C++ would wrap.
 */

// ---------------------------------------------------------------------------
// Global virtual clock used by beat8/beat16/beatsin* (EffectBase.timeMs feeds it).
// ---------------------------------------------------------------------------
var simMillis: Long = 0L

// ---------------------------------------------------------------------------
// Small integer helpers mirroring C++ fixed-width wrap-around.
// ---------------------------------------------------------------------------
internal fun u8(v: Int): Int = v and 0xFF
internal fun u16(v: Int): Int = v and 0xFFFF
internal fun i8(v: Int): Int = (v shl 24) shr 24
internal fun i16(v: Int): Int = (v shl 16) shr 16

// ---------------------------------------------------------------------------
// lib8tion: scaling, saturating arithmetic
// ---------------------------------------------------------------------------
fun scale8(i: Int, scale: Int): Int = (((i and 0xFF) * (1 + (scale and 0xFF))) shr 8) and 0xFF

fun scale8_video(i: Int, scale: Int): Int {
    val a = i and 0xFF
    val s = scale and 0xFF
    return ((((a * s) shr 8) + (if (a != 0 && s != 0) 1 else 0)) and 0xFF)
}

fun scale16by8(i: Int, scale: Int): Int = (((i and 0xFFFF) * (1 + (scale and 0xFF))) shr 8) and 0xFFFF

fun scale16(i: Int, scale: Int): Int =
    ((((i and 0xFFFF).toLong() * (1 + (scale and 0xFFFF).toLong())) / 65536L).toInt()) and 0xFFFF

fun qadd8(i: Int, j: Int): Int {
    val t = (i and 0xFF) + (j and 0xFF)
    return if (t > 255) 255 else t
}

fun qsub8(i: Int, j: Int): Int {
    val t = (i and 0xFF) - (j and 0xFF)
    return if (t < 0) 0 else t
}

fun add8(i: Int, j: Int): Int = ((i and 0xFF) + (j and 0xFF)) and 0xFF

fun sub8(i: Int, j: Int): Int = ((i and 0xFF) - (j and 0xFF)) and 0xFF

fun avg8(i: Int, j: Int): Int = (((i and 0xFF) + (j and 0xFF)) shr 1) and 0xFF

fun avg7(i: Int, j: Int): Int = i8((i16(i + j) shr 1) + (i and 1))

fun avg15(i: Int, j: Int): Int = i16(((i + j) shr 1) + (i and 1))

fun qmul8(i: Int, j: Int): Int {
    val p = (i and 0xFF) * (j and 0xFF)
    return if (p > 255) 255 else p
}

fun blend8(a: Int, b: Int, amountOfB: Int): Int {
    val aa = a and 0xFF
    val bb = b and 0xFF
    val amtB = amountOfB and 0xFF
    val amountOfA = 255 - amtB
    var partial = aa * amountOfA
    partial += aa
    partial += bb * amtB
    partial += bb
    return (partial shr 8) and 0xFF
}

fun dim8_raw(x: Int): Int = scale8(x, x)

fun dim8_video(x: Int): Int = scale8_video(x, x)

fun lerp8by8(a: Int, b: Int, frac: Int): Int {
    return if ((b and 0xFF) > (a and 0xFF)) {
        val delta = ((b and 0xFF) - (a and 0xFF)) and 0xFF
        ((a and 0xFF) + scale8(delta, frac)) and 0xFF
    } else {
        val delta = ((a and 0xFF) - (b and 0xFF)) and 0xFF
        ((a and 0xFF) - scale8(delta, frac)) and 0xFF
    }
}

// ---------------------------------------------------------------------------
// lib8tion: waves
// ---------------------------------------------------------------------------
private val SIN8_B_M16 = intArrayOf(0, 49, 49, 41, 90, 27, 117, 10)

fun sin8(thetaIn: Int): Int {
    val theta = thetaIn and 0xFF
    var offset = theta
    if ((theta and 0x40) != 0) offset = 255 - offset
    offset = offset and 0x3F
    var secoffset = offset and 0x0F
    if ((theta and 0x40) != 0) secoffset++
    val section = offset shr 4
    val s2 = section * 2
    val b = SIN8_B_M16[s2]
    val m16 = SIN8_B_M16[s2 + 1]
    val mx = (m16 * secoffset) shr 4
    var y = mx + b
    if ((theta and 0x80) != 0) y = -y
    y += 128
    return y and 0xFF
}

fun cos8(thetaIn: Int): Int = sin8((thetaIn + 64) and 0xFF)

private val SIN16_BASE = intArrayOf(0, 6393, 12539, 18204, 23170, 27245, 30273, 32137)
private val SIN16_SLOPE = intArrayOf(49, 48, 44, 38, 31, 23, 14, 4)

/** SIGNED int16 result (-32767..32767), exactly like the bundled FastLED sin16_C. */
fun sin16(thetaIn: Int): Int {
    val theta = thetaIn and 0xFFFF
    var offset = (theta and 0x3FFF) shr 3
    if ((theta and 0x4000) != 0) offset = 2047 - offset
    val section = offset shr 8
    val b = SIN16_BASE[section]
    val m = SIN16_SLOPE[section]
    val secoffset8 = (offset and 0xFF) shr 1
    val mx = m * secoffset8
    var y = mx + b
    if ((theta and 0x8000) != 0) y = -y
    return y
}

fun cos16(thetaIn: Int): Int = sin16((thetaIn + 16384) and 0xFFFF)

fun triwave8(inIn: Int): Int {
    var v = inIn and 0xFF
    if ((v and 0x80) != 0) v = 255 - v
    return (v shl 1) and 0xFF
}

fun ease8InOutQuad(iIn: Int): Int {
    val i = iIn and 0xFF
    var j = i
    if ((j and 0x80) != 0) j = 255 - j
    val jj = scale8(j, j)
    var jj2 = (jj shl 1) and 0xFF
    if ((i and 0x80) != 0) jj2 = 255 - jj2
    return jj2
}

fun ease8InOutCubic(iIn: Int): Int {
    val i = iIn and 0xFF
    val ii = scale8(i, i)
    val iii = scale8(ii, i)
    val r1 = 3 * ii - 2 * iii
    var result = r1 and 0xFF
    if ((r1 and 0x100) != 0) result = 255
    return result
}

fun ease8InOutApprox(iIn: Int): Int {
    var i = iIn and 0xFF
    if (i < 64) {
        i /= 2
    } else if (i > (255 - 64)) {
        i = 255 - i
        i /= 2
        i = 255 - i
    } else {
        i -= 64
        i += (i / 2)
        i += 32
    }
    return i and 0xFF
}

fun ease16InOutQuad(iIn: Int): Int {
    val i = iIn and 0xFFFF
    var j = i
    if ((j and 0x8000) != 0) j = 65535 - j
    val jj = scale16(j, j)
    var jj2 = (jj shl 1) and 0xFFFF
    if ((i and 0x8000) != 0) jj2 = 65535 - jj2
    return jj2
}

fun quadwave8(inIn: Int): Int = ease8InOutQuad(triwave8(inIn))

fun cubicwave8(inIn: Int): Int = ease8InOutCubic(triwave8(inIn))

fun squarewave8(inIn: Int, pulsewidth: Int = 128): Int {
    val v = inIn and 0xFF
    val pw = pulsewidth and 0xFF
    return if (v < pw || pw == 255) 255 else 0
}

// ---------------------------------------------------------------------------
// lib8tion: beat generators (use the virtual clock simMillis)
// ---------------------------------------------------------------------------
fun beat88(beatsPerMinute88: Int, timebase: Long = 0L): Int {
    val ms = (simMillis - timebase) and 0xFFFFFFFFL
    val r = (ms * (beatsPerMinute88 and 0xFFFF).toLong() * 280L) and 0xFFFFFFFFL
    return ((r ushr 16) and 0xFFFF).toInt()
}

fun beat16(beatsPerMinute: Int, timebase: Long = 0L): Int {
    var bpm = beatsPerMinute and 0xFFFF
    if (bpm < 256) bpm = bpm shl 8
    return beat88(bpm, timebase)
}

fun beat8(beatsPerMinute: Int, timebase: Long = 0L): Int = (beat16(beatsPerMinute, timebase) shr 8) and 0xFF

fun beatsin88(
    beatsPerMinute88: Int,
    lowest: Int = 0,
    highest: Int = 65535,
    timebase: Long = 0L,
    phaseOffset: Int = 0,
): Int {
    val beat = beat88(beatsPerMinute88, timebase)
    val beatsin = (sin16((beat + (phaseOffset and 0xFFFF)) and 0xFFFF) + 32768) and 0xFFFF
    val rangewidth = ((highest and 0xFFFF) - (lowest and 0xFFFF)) and 0xFFFF
    val scaledbeat = scale16(beatsin, rangewidth)
    return ((lowest and 0xFFFF) + scaledbeat) and 0xFFFF
}

fun beatsin16(
    beatsPerMinute: Int,
    lowest: Int = 0,
    highest: Int = 65535,
    timebase: Long = 0L,
    phaseOffset: Int = 0,
): Int {
    val beat = beat16(beatsPerMinute, timebase)
    val beatsin = (sin16((beat + (phaseOffset and 0xFFFF)) and 0xFFFF) + 32768) and 0xFFFF
    val rangewidth = ((highest and 0xFFFF) - (lowest and 0xFFFF)) and 0xFFFF
    val scaledbeat = scale16(beatsin, rangewidth)
    return ((lowest and 0xFFFF) + scaledbeat) and 0xFFFF
}

fun beatsin8(
    beatsPerMinute: Int,
    lowest: Int = 0,
    highest: Int = 255,
    timebase: Long = 0L,
    phaseOffset: Int = 0,
): Int {
    val beat = beat8(beatsPerMinute, timebase)
    val beatsin = sin8((beat + (phaseOffset and 0xFF)) and 0xFF)
    val rangewidth = ((highest and 0xFF) - (lowest and 0xFF)) and 0xFF
    val scaledbeat = scale8(beatsin, rangewidth)
    return ((lowest and 0xFF) + scaledbeat) and 0xFF
}

// ---------------------------------------------------------------------------
// lib8tion: mapping helpers
// ---------------------------------------------------------------------------
fun map8(inIn: Int, rangeStart: Int, rangeEnd: Int): Int {
    val rangeWidth = ((rangeEnd and 0xFF) - (rangeStart and 0xFF)) and 0xFF
    var out = scale8(inIn, rangeWidth)
    out = (out + (rangeStart and 0xFF)) and 0xFF
    return out
}

/** Arduino map() with C integer division (truncates toward zero). */
fun map(value: Int, inMin: Int, inMax: Int, outMin: Int, outMax: Int): Int {
    val denom = inMax.toLong() - inMin.toLong()
    if (denom == 0L) return outMin
    return ((value.toLong() - inMin.toLong()) * (outMax.toLong() - outMin.toLong()) / denom + outMin).toInt()
}

fun constrain(v: Int, lo: Int, hi: Int): Int = if (v < lo) lo else if (v > hi) hi else v

fun sqrt16(xIn: Int): Int {
    val x = xIn and 0xFFFF
    if (x <= 1) return x
    var low = 1
    var hi: Int
    if (x > 7904) hi = 255 else hi = (x shr 5) + 8
    while (true) {
        val mid = (low + hi) shr 1
        if (mid * mid > x) {
            hi = mid - 1
        } else {
            if (mid == 255) return 255
            low = mid + 1
        }
        if (hi < low) break
    }
    return low - 1
}

// ---------------------------------------------------------------------------
// noise.cpp (FASTLED_NOISE_FIXED = 1, AVG15 without overflow)
// ---------------------------------------------------------------------------
private val PERM = intArrayOf(
    151, 160, 137, 91, 90, 15, 131, 13, 201, 95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142, 8, 99, 37, 240, 21, 10, 23,
    190, 6, 148, 247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117, 35, 11, 32, 57, 177, 33,
    88, 237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175, 74, 165, 71, 134, 139, 48, 27, 166,
    77, 146, 158, 231, 83, 111, 229, 122, 60, 211, 133, 230, 220, 105, 92, 41, 55, 46, 245, 40, 244,
    102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89, 18, 169, 200, 196,
    135, 130, 116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226, 250, 124, 123,
    5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207, 206, 59, 227, 47, 16, 58, 17, 182, 189, 28, 42,
    223, 183, 170, 213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43, 172, 9,
    129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104, 218, 246, 97, 228,
    251, 34, 242, 193, 238, 210, 144, 12, 191, 179, 162, 241, 81, 51, 145, 235, 249, 14, 239, 107,
    49, 192, 214, 31, 181, 199, 106, 157, 184, 84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254,
    138, 236, 205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180,
)

private fun P(i: Int): Int = PERM[i and 0xFF]

private fun grad16(hashIn: Int, xIn: Int, yIn: Int, zIn: Int): Int {
    val hash = hashIn and 15
    val x = i16(xIn)
    val y = i16(yIn)
    val z = i16(zIn)
    var u = if (hash < 8) x else y
    var v = if (hash < 4) y else if (hash == 12 || hash == 14) x else z
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg15(u, v)
}

private fun grad16(hashIn: Int, xIn: Int, yIn: Int): Int {
    val hash = hashIn and 7
    val x = i16(xIn)
    val y = i16(yIn)
    var u: Int
    var v: Int
    if (hash < 4) {
        u = x; v = y
    } else {
        u = y; v = x
    }
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg15(u, v)
}

private fun grad16(hashIn: Int, xIn: Int): Int {
    val hash = hashIn and 15
    val x = i16(xIn)
    var u: Int
    var v: Int
    if (hash > 8) {
        u = x; v = x
    } else if (hash < 4) {
        u = x; v = 1
    } else {
        u = 1; v = x
    }
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg15(u, v)
}

private fun grad8(hashIn: Int, xIn: Int, yIn: Int, zIn: Int): Int {
    val hash = hashIn and 0xF
    val x = i8(xIn)
    val y = i8(yIn)
    val z = i8(zIn)
    var u: Int
    var v: Int
    u = if ((hash and 8) != 0) y else x
    v = if (hash < 4) y else if (hash == 12 || hash == 14) x else z
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg7(u, v)
}

private fun grad8(hashIn: Int, xIn: Int, yIn: Int): Int {
    val hash = hashIn and 0xFF
    val x = i8(xIn)
    val y = i8(yIn)
    var u: Int
    var v: Int
    if ((hash and 4) != 0) {
        u = y; v = x
    } else {
        u = x; v = y
    }
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg7(u, v)
}

private fun grad8(hashIn: Int, xIn: Int): Int {
    val hash = hashIn and 0xFF
    val x = i8(xIn)
    var u: Int
    var v: Int
    if ((hash and 8) != 0) {
        u = x; v = x
    } else {
        if ((hash and 4) != 0) {
            u = 1; v = x
        } else {
            u = x; v = 1
        }
    }
    if ((hash and 1) != 0) u = -u
    if ((hash and 2) != 0) v = -v
    return avg7(u, v)
}

private fun lerp7by8(a: Int, b: Int, frac: Int): Int {
    return if (b > a) {
        val delta = (b - a) and 0xFF
        i8(a + scale8(delta, frac))
    } else {
        val delta = (a - b) and 0xFF
        i8(a - scale8(delta, frac))
    }
}

private fun lerp15by16(aIn: Int, bIn: Int, frac: Int): Int {
    val a = i16(aIn)
    val b = i16(bIn)
    return if (b > a) {
        val delta = (b - a) and 0xFFFF
        val scaled = scale16(delta, frac)
        i16(a + scaled)
    } else {
        val delta = (a - b) and 0xFFFF
        val scaled = scale16(delta, frac)
        i16(a - scaled)
    }
}

private fun inoise8Raw(xIn: Int, yIn: Int, zIn: Int): Int {
    val x = xIn and 0xFFFF
    val y = yIn and 0xFFFF
    val z = zIn and 0xFFFF
    val X = (x shr 8) and 0xFF
    val Y = (y shr 8) and 0xFF
    val Z = (z shr 8) and 0xFF
    val A = (P(X) + Y) and 0xFF
    val AA = (P(A) + Z) and 0xFF
    val AB = (P(A + 1) + Z) and 0xFF
    val B = (P(X + 1) + Y) and 0xFF
    val BA = (P(B) + Z) and 0xFF
    val BB = (P(B + 1) + Z) and 0xFF
    val u0 = x and 0xFF
    val v0 = y and 0xFF
    val w0 = z and 0xFF
    val xx = ((x and 0xFF) shr 1) and 0x7F
    val yy = ((y and 0xFF) shr 1) and 0x7F
    val zz = ((z and 0xFF) shr 1) and 0x7F
    val N = 0x80
    val u = ease8InOutQuad(u0)
    val v = ease8InOutQuad(v0)
    val w = ease8InOutQuad(w0)
    val X1 = lerp7by8(grad8(P(AA), xx, yy, zz), grad8(P(BA), xx - N, yy, zz), u)
    val X2 = lerp7by8(grad8(P(AB), xx, yy - N, zz), grad8(P(BB), xx - N, yy - N, zz), u)
    val X3 = lerp7by8(grad8(P(AA + 1), xx, yy, zz - N), grad8(P(BA + 1), xx - N, yy, zz - N), u)
    val X4 = lerp7by8(grad8(P(AB + 1), xx, yy - N, zz - N), grad8(P(BB + 1), xx - N, yy - N, zz - N), u)
    val Y1 = lerp7by8(X1, X2, v)
    val Y2 = lerp7by8(X3, X4, v)
    return lerp7by8(Y1, Y2, w)
}

/** 0..255, three-octave Perlin-like noise; uint16 coordinates. */
fun inoise8(x: Int, y: Int, z: Int = 0): Int {
    val n = inoise8Raw(x, y, z)
    val m = n + 64
    return qadd8(m, m)
}

private fun inoise16Raw(x: Long, y: Long, z: Long): Int {
    val X = ((x shr 16) and 0xFF).toInt()
    val Y = ((y shr 16) and 0xFF).toInt()
    val Z = ((z shr 16) and 0xFF).toInt()
    val A = (P(X) + Y) and 0xFF
    val AA = (P(A) + Z) and 0xFF
    val AB = (P(A + 1) + Z) and 0xFF
    val B = (P(X + 1) + Y) and 0xFF
    val BA = (P(B) + Z) and 0xFF
    val BB = (P(B + 1) + Z) and 0xFF
    val u0 = (x and 0xFFFF).toInt()
    val v0 = (y and 0xFFFF).toInt()
    val w0 = (z and 0xFFFF).toInt()
    val xx = (u0 shr 1) and 0x7FFF
    val yy = (v0 shr 1) and 0x7FFF
    val zz = (w0 shr 1) and 0x7FFF
    val N = 0x8000
    val u = ease16InOutQuad(u0)
    val v = ease16InOutQuad(v0)
    val w = ease16InOutQuad(w0)
    val X1 = lerp15by16(grad16(P(AA), xx, yy, zz), grad16(P(BA), xx - N, yy, zz), u)
    val X2 = lerp15by16(grad16(P(AB), xx, yy - N, zz), grad16(P(BB), xx - N, yy - N, zz), u)
    val X3 = lerp15by16(grad16(P(AA + 1), xx, yy, zz - N), grad16(P(BA + 1), xx - N, yy, zz - N), u)
    val X4 = lerp15by16(grad16(P(AB + 1), xx, yy - N, zz - N), grad16(P(BB + 1), xx - N, yy - N, zz - N), u)
    val Y1 = lerp15by16(X1, X2, v)
    val Y2 = lerp15by16(X3, X4, v)
    return lerp15by16(Y1, Y2, w)
}

/** 0..65535. */
fun inoise16(x: Long, y: Long, z: Long = 0L): Int {
    val ans = inoise16Raw(x and 0xFFFFFFFFL, y and 0xFFFFFFFFL, z and 0xFFFFFFFFL) + 19052
    val pan = (ans.toLong() and 0xFFFFFFFFL) * 440L
    return ((pan ushr 8) and 0xFFFF).toInt()
}

// ---------------------------------------------------------------------------
// CHSV / CRGB / palette
// ---------------------------------------------------------------------------
class CHSV(var h: Int, var s: Int, var v: Int) {
    constructor() : this(0, 0, 0)

    fun setHSV(ih: Int, isv: Int, iv: Int): CHSV {
        h = ih and 0xFF
        s = isv and 0xFF
        v = iv and 0xFF
        return this
    }
}

class CRGBPalette16(val entries: Array<CRGB>) {
    operator fun get(i: Int): CRGB = entries[i and 0x0F]
}

class CRGB {
    var r: Int = 0
    var g: Int = 0
    var b: Int = 0

    constructor()

    constructor(r: Int, g: Int, b: Int) {
        this.r = r and 0xFF
        this.g = g and 0xFF
        this.b = b and 0xFF
    }

    /** Packed 0xRRGGBB, like FastLED's CRGB(uint32_t colorcode). */
    constructor(colorcode: Int) {
        r = (colorcode shr 16) and 0xFF
        g = (colorcode shr 8) and 0xFF
        b = colorcode and 0xFF
    }

    constructor(other: CRGB) {
        r = other.r
        g = other.g
        b = other.b
    }

    constructor(hsv: CHSV) {
        hsv2rgb_rainbow(hsv, this)
    }

    fun setRGB(nr: Int, ng: Int, nb: Int): CRGB {
        r = nr and 0xFF
        g = ng and 0xFF
        b = nb and 0xFF
        return this
    }

    fun setHSV(hue: Int, sat: Int, `val`: Int): CRGB {
        hsv2rgb_rainbow(CHSV(hue, sat, `val`), this)
        return this
    }

    fun setHue(hue: Int): CRGB {
        hsv2rgb_rainbow(CHSV(hue, 255, 255), this)
        return this
    }

    fun setColorCode(colorcode: Int): CRGB {
        r = (colorcode shr 16) and 0xFF
        g = (colorcode shr 8) and 0xFF
        b = colorcode and 0xFF
        return this
    }

    fun nscale8(scale: Int): CRGB {
        val sf = (scale and 0xFF) + 1
        r = ((r * sf) shr 8) and 0xFF
        g = ((g * sf) shr 8) and 0xFF
        b = ((b * sf) shr 8) and 0xFF
        return this
    }

    fun nscale8_video(scale: Int): CRGB {
        val s = scale and 0xFF
        val nonzeroscale = if (s != 0) 1 else 0
        r = if (r == 0) 0 else ((((r * s) shr 8) + nonzeroscale) and 0xFF)
        g = if (g == 0) 0 else ((((g * s) shr 8) + nonzeroscale) and 0xFF)
        b = if (b == 0) 0 else ((((b * s) shr 8) + nonzeroscale) and 0xFF)
        return this
    }

    fun fadeLightBy(fadefactor: Int): CRGB = nscale8_video((255 - (fadefactor and 0xFF)) and 0xFF)

    fun fadeToBlackBy(fadefactor: Int): CRGB {
        val scale = (255 - (fadefactor and 0xFF)) and 0xFF
        val sf = scale + 1
        r = ((r * sf) shr 8) and 0xFF
        g = ((g * sf) shr 8) and 0xFF
        b = ((b * sf) shr 8) and 0xFF
        return this
    }

    /** In-place saturating add: FastLED `existing += overlay`. */
    fun addInPlace(o: CRGB): CRGB {
        r = qadd8(r, o.r)
        g = qadd8(g, o.g)
        b = qadd8(b, o.b)
        return this
    }

    fun addRGB(rr: Int, gg: Int, bb: Int): CRGB {
        r = qadd8(r, rr)
        g = qadd8(g, gg)
        b = qadd8(b, bb)
        return this
    }

    fun subtractFromRGB(d: Int): CRGB {
        r = qsub8(r, d)
        g = qsub8(g, d)
        b = qsub8(b, d)
        return this
    }

    val isEmpty: Boolean get() = r == 0 && g == 0 && b == 0

    fun getLuma(): Int = ((54 * r + 183 * g + 18 * b) shr 8) and 0xFF

    operator fun plus(o: CRGB): CRGB = CRGB(qadd8(r, o.r), qadd8(g, o.g), qadd8(b, o.b))

    operator fun minus(o: CRGB): CRGB = CRGB(qsub8(r, o.r), qsub8(g, o.g), qsub8(b, o.b))

    operator fun times(d: Int): CRGB = CRGB(qmul8(r, d), qmul8(g, d), qmul8(b, d))

    // NOTE: only `plus` (not `plusAssign(CRGB)`) is defined, otherwise `leds[i] += c` is ambiguous
    // for the Kotlin compiler. `leds[i] += c` compiles to `leds[i] = leds[i] + c` and mutates nothing
    // in place, which matches the C++ semantics closely enough for the effects.
    operator fun plusAssign(hsv: CHSV) {
        val c = CRGB(hsv)
        r = qadd8(r, c.r)
        g = qadd8(g, c.g)
        b = qadd8(b, c.b)
    }

    fun copyFrom(o: CRGB) {
        r = o.r
        g = o.g
        b = o.b
    }

    fun toPackedInt(): Int = (r shl 16) or (g shl 8) or b

    companion object {
        val BLACK = CRGB(0x000000)
        val WHITE = CRGB(0xFFFFFF)
        val RED = CRGB(0xFF0000)
        val GREEN = CRGB(0x008000)
        val BLUE = CRGB(0x0000FF)
        val YELLOW = CRGB(0xFFFF00)
        val ORANGE = CRGB(0xFFA500)
        val ORANGE_RED = CRGB(0xFF4500)
        val PINK = CRGB(0xFFC0CB)
        val DEEP_PINK = CRGB(0xFF1493)
        val GOLD = CRGB(0xFFD700)
        val GOLDENROD = CRGB(0xDAA520)
        val GRAY = CRGB(0x808080)
        val SILVER = CRGB(0xC0C0C0)
        val AZURE = CRGB(0xF0FFFF)
        val DARK_BLUE = CRGB(0x00008B)
        val DARK_CYAN = CRGB(0x008B8B)
        val DARK_GREEN = CRGB(0x006400)
        val DARK_RED = CRGB(0x8B0000)
        val DARK_SLATE_GRAY = CRGB(0x2F4F4F)
        val DARK_OLIVE_GREEN = CRGB(0x556B2F)
        val DEEP_SKY_BLUE = CRGB(0x00BFFF)
        val DIM_GRAY = CRGB(0x696969)
        val FIRE_BRICK = CRGB(0xB22222)
        val FOREST_GREEN = CRGB(0x228B22)
        val GHOST_WHITE = CRGB(0xF8F8FF)
        val GREEN_YELLOW = CRGB(0xADFF2F)
        val INDIGO = CRGB(0x4B0082)
        val LAVENDER = CRGB(0xE6E6FA)
        val LAWN_GREEN = CRGB(0x7CFC00)
        val LIGHT_BLUE = CRGB(0xADD8E6)
        val LIGHT_GREEN = CRGB(0x90EE90)
        val LIGHT_GREY = CRGB(0xD3D3D3)
        val LIGHT_SKY_BLUE = CRGB(0x87CEFA)
        val LIGHT_SLATE_GRAY = CRGB(0x778899)
        val LIME_GREEN = CRGB(0x32CD32)
        val MAROON = CRGB(0x800000)
        val MEDIUM_AQUAMARINE = CRGB(0x66CDAA)
        val MEDIUM_BLUE = CRGB(0x0000CD)
        val MEDIUM_PURPLE = CRGB(0x9370DB)
        val MIDNIGHT_BLUE = CRGB(0x191970)
        val NAVY = CRGB(0x000080)
        val OLIVE_DRAB = CRGB(0x6B8E23)
        val ROYAL_BLUE = CRGB(0x4169E1)
        val SEA_GREEN = CRGB(0x2E8B57)
        val SKY_BLUE = CRGB(0x87CEEB)
        val TEAL = CRGB(0x008080)
        val CADET_BLUE = CRGB(0x5F9EA0)
        val CORNFLOWER_BLUE = CRGB(0x6495ED)
        val AQUAMARINE = CRGB(0x7FFFD4)
        val AQUA = CRGB(0x00FFFF)
        val YELLOW_GREEN = CRGB(0x9ACD32)
        val WHITE_SMOKE = CRGB(0xF5F5F5)

        // FastLED-style CamelCase aliases (same objects as the UPPER_CASE names above).
        val Black = BLACK
        val White = WHITE
        val Red = RED
        val Green = GREEN
        val Blue = BLUE
        val Yellow = YELLOW
        val Orange = ORANGE
        val OrangeRed = ORANGE_RED
        val Pink = PINK
        val DeepPink = DEEP_PINK
        val Gold = GOLD
        val Goldenrod = GOLDENROD
        val Gray = GRAY
        val Silver = SILVER
        val Azure = AZURE
        val DarkBlue = DARK_BLUE
        val DarkCyan = DARK_CYAN
        val DarkGreen = DARK_GREEN
        val DarkRed = DARK_RED
        val DarkSlateGray = DARK_SLATE_GRAY
        val DarkOliveGreen = DARK_OLIVE_GREEN
        val DeepSkyBlue = DEEP_SKY_BLUE
        val DimGray = DIM_GRAY
        val FireBrick = FIRE_BRICK
        val ForestGreen = FOREST_GREEN
        val GhostWhite = GHOST_WHITE
        val GreenYellow = GREEN_YELLOW
        val Indigo = INDIGO
        val Lavender = LAVENDER
        val LawnGreen = LAWN_GREEN
        val LightBlue = LIGHT_BLUE
        val LightGreen = LIGHT_GREEN
        val LightGrey = LIGHT_GREY
        val LightSkyBlue = LIGHT_SKY_BLUE
        val LightSlateGray = LIGHT_SLATE_GRAY
        val LimeGreen = LIME_GREEN
        val Maroon = MAROON
        val MediumAquamarine = MEDIUM_AQUAMARINE
        val MediumBlue = MEDIUM_BLUE
        val MediumPurple = MEDIUM_PURPLE
        val MidnightBlue = MIDNIGHT_BLUE
        val Navy = NAVY
        val OliveDrab = OLIVE_DRAB
        val RoyalBlue = ROYAL_BLUE
        val SeaGreen = SEA_GREEN
        val SkyBlue = SKY_BLUE
        val Teal = TEAL
        val CadetBlue = CADET_BLUE
        val CornflowerBlue = CORNFLOWER_BLUE
        val Aquamarine = AQUAMARINE
        val Aqua = AQUA
        val YellowGreen = YELLOW_GREEN
        val WhiteSmoke = WHITE_SMOKE
    }
}

// ---------------------------------------------------------------------------
// HSV -> RGB (hsv2rgb.cpp, C implementations)
// ---------------------------------------------------------------------------
fun hsv2rgb_raw(hsv: CHSV, rgb: CRGB) {
    val value = hsv.v and 0xFF
    val saturation = hsv.s and 0xFF
    val invsat = (255 - saturation) and 0xFF
    val brightness_floor = (value * invsat) / 256
    val color_amplitude = value - brightness_floor
    val section = (hsv.h and 0xFF) / 0x40
    val offset = (hsv.h and 0xFF) % 0x40
    val rampup = offset
    val rampdown = 0x3F - offset
    val rampup_amp_adj = (rampup * color_amplitude) / (256 / 4)
    val rampdown_amp_adj = (rampdown * color_amplitude) / (256 / 4)
    val rampup_adj_with_floor = (rampup_amp_adj + brightness_floor) and 0xFF
    val rampdown_adj_with_floor = (rampdown_amp_adj + brightness_floor) and 0xFF
    if (section != 0) {
        if (section == 1) {
            rgb.r = brightness_floor
            rgb.g = rampdown_adj_with_floor
            rgb.b = rampup_adj_with_floor
        } else {
            rgb.r = rampup_adj_with_floor
            rgb.g = brightness_floor
            rgb.b = rampdown_adj_with_floor
        }
    } else {
        rgb.r = rampdown_adj_with_floor
        rgb.g = rampup_adj_with_floor
        rgb.b = brightness_floor
    }
}

fun hsv2rgb_spectrum(hsv: CHSV, rgb: CRGB) {
    val h2 = CHSV(hsv.h and 0xFF, hsv.s and 0xFF, hsv.v and 0xFF)
    h2.h = scale8(h2.h, 191)
    hsv2rgb_raw(h2, rgb)
}

fun hsv2rgb_rainbow(hsv: CHSV, rgb: CRGB) {
    val K255 = 255
    val K171 = 171
    val K170 = 170
    val K85 = 85
    val hue = hsv.h and 0xFF
    val sat = hsv.s and 0xFF
    var `val` = hsv.v and 0xFF
    val offset = hue and 0x1F
    val offset8 = (offset shl 3) and 0xFF
    val third = scale8(offset8, 256 / 3)
    var r: Int
    var g: Int
    var b: Int
    if ((hue and 0x80) == 0) {
        if ((hue and 0x40) == 0) {
            if ((hue and 0x20) == 0) {
                r = K255 - third
                g = third
                b = 0
            } else {
                // Y1 == 1, Y2 == 0 in the bundled library
                r = K171
                g = K85 + third
                b = 0
            }
        } else {
            if ((hue and 0x20) == 0) {
                val twothirds = scale8(offset8, (256 * 2) / 3)
                r = K171 - twothirds
                g = K170 + third
                b = 0
            } else {
                r = 0
                g = K255 - third
                b = third
            }
        }
    } else {
        if ((hue and 0x40) == 0) {
            if ((hue and 0x20) == 0) {
                r = 0
                val twothirds = scale8(offset8, (256 * 2) / 3)
                g = K171 - twothirds
                b = K85 + twothirds
            } else {
                r = third
                g = 0
                b = K255 - third
            }
        } else {
            if ((hue and 0x20) == 0) {
                r = K85 + third
                g = 0
                b = K171 - third
            } else {
                r = K170 + third
                g = 0
                b = K85 - third
            }
        }
    }
    r = r and 0xFF
    g = g and 0xFF
    b = b and 0xFF
    if (sat != 255) {
        if (sat == 0) {
            r = 255; b = 255; g = 255
        } else {
            // FASTLED_SCALE8_FIXED == 1: no +1 after scale8
            if (r != 0) r = scale8(r, sat)
            if (g != 0) g = scale8(g, sat)
            if (b != 0) b = scale8(b, sat)
            var desat = 255 - sat
            desat = scale8(desat, desat)
            val brightness_floor = desat
            r = (r + brightness_floor) and 0xFF
            g = (g + brightness_floor) and 0xFF
            b = (b + brightness_floor) and 0xFF
        }
    }
    if (`val` != 255) {
        `val` = scale8_video(`val`, `val`)
        if (`val` == 0) {
            r = 0; g = 0; b = 0
        } else {
            if (r != 0) r = scale8(r, `val`)
            if (g != 0) g = scale8(g, `val`)
            if (b != 0) b = scale8(b, `val`)
        }
    }
    rgb.r = r and 0xFF
    rgb.g = g and 0xFF
    rgb.b = b and 0xFF
}

// ---------------------------------------------------------------------------
// Palettes: ColorFromPalette (colorutils.cpp, FASTLED_SCALE8_FIXED = 1)
// ---------------------------------------------------------------------------
const val NOBLEND = 0
const val LINEARBLEND = 1

fun ColorFromPalette(pal: CRGBPalette16, indexIn: Int, brightness: Int = 255, blendType: Int = LINEARBLEND): CRGB {
    val index = indexIn and 0xFF
    val hi4 = index shr 4
    val lo4 = index and 0x0F
    val blend = lo4 != 0 && blendType != NOBLEND
    var red1 = pal.entries[hi4].r
    var green1 = pal.entries[hi4].g
    var blue1 = pal.entries[hi4].b
    if (blend) {
        val next = pal.entries[(hi4 + 1) and 0x0F]
        val f2 = (lo4 shl 4) and 0xFF
        val f1 = 255 - f2
        val red2 = scale8(next.r, f2)
        red1 = (scale8(red1, f1) + red2) and 0xFF
        val green2 = scale8(next.g, f2)
        green1 = (scale8(green1, f1) + green2) and 0xFF
        val blue2 = scale8(next.b, f2)
        blue1 = (scale8(blue1, f1) + blue2) and 0xFF
    }
    val bri = brightness and 0xFF
    if (bri != 255) {
        if (bri != 0) {
            val b2 = (bri + 1) and 0xFF
            if (red1 != 0) red1 = scale8(red1, b2)
            if (green1 != 0) green1 = scale8(green1, b2)
            if (blue1 != 0) blue1 = scale8(blue1, b2)
        } else {
            red1 = 0; green1 = 0; blue1 = 0
        }
    }
    return CRGB(red1, green1, blue1)
}

/** FastLED HeatColor(temperature). */
fun HeatColor(temperature: Int): CRGB {
    val t192 = scale8_video(temperature, 191)
    var heatramp = t192 and 0x3F
    heatramp = heatramp shl 2
    return when {
        (t192 and 0x80) != 0 -> CRGB(255, 255, heatramp)
        (t192 and 0x40) != 0 -> CRGB(255, heatramp, 0)
        else -> CRGB(heatramp, 0, 0)
    }
}

// ---------------------------------------------------------------------------
// Array helpers (colorutils.cpp)
// ---------------------------------------------------------------------------
fun scale8(arr: Array<CRGB>, n: Int, scale: Int) {
    for (i in 0 until n) arr[i].nscale8(scale)
}

fun nscale8_video(arr: Array<CRGB>, n: Int, scale: Int) {
    for (i in 0 until n) arr[i].nscale8_video(scale)
}

fun fadeToBlackBy(arr: Array<CRGB>, n: Int, fadeBy: Int) {
    val scale = (255 - (fadeBy and 0xFF)) and 0xFF
    for (i in 0 until n) arr[i].nscale8(scale)
}

fun fade_raw(arr: Array<CRGB>, n: Int, fadeBy: Int) = fadeToBlackBy(arr, n, fadeBy)

fun fadeUsingColor(arr: Array<CRGB>, n: Int, colormask: CRGB) {
    for (i in 0 until n) {
        arr[i].r = scale8(arr[i].r, colormask.r)
        arr[i].g = scale8(arr[i].g, colormask.g)
        arr[i].b = scale8(arr[i].b, colormask.b)
    }
}

fun fill_solid(arr: Array<CRGB>, n: Int, c: CRGB) {
    for (i in 0 until n) arr[i].setRGB(c.r, c.g, c.b)
}

fun fill_rainbow(arr: Array<CRGB>, n: Int, initialHue: Int, deltaHue: Int = -5) {
    val hsv = CHSV(initialHue and 0xFF, 240, 255)
    for (i in 0 until n) {
        hsv2rgb_rainbow(hsv, arr[i])
        hsv.h = (hsv.h + deltaHue) and 0xFF
    }
}

fun fill_gradient_RGB(arr: Array<CRGB>, startIdx: Int, c1: CRGB, endIdx: Int, c2: CRGB) {
    var startpos = startIdx
    var endpos = endIdx
    var startcolor = c1
    var endcolor = c2
    if (endpos < startpos) {
        val t = endpos
        val tc = endcolor
        endcolor = startcolor
        endpos = startpos
        startpos = t
        startcolor = tc
    }
    val rdistance87 = i16((endcolor.r - startcolor.r) shl 7)
    val gdistance87 = i16((endcolor.g - startcolor.g) shl 7)
    val bdistance87 = i16((endcolor.b - startcolor.b) shl 7)
    val pixeldistance = (endpos - startpos) and 0xFFFF
    val divisor = if (pixeldistance != 0) pixeldistance else 1
    var rdelta87 = i16((rdistance87 / divisor) * 2)
    var gdelta87 = i16((gdistance87 / divisor) * 2)
    var bdelta87 = i16((bdistance87 / divisor) * 2)
    var r88 = (startcolor.r shl 8) and 0xFFFF
    var g88 = (startcolor.g shl 8) and 0xFFFF
    var b88 = (startcolor.b shl 8) and 0xFFFF
    var i = startpos
    while (i <= endpos) {
        arr[i].setRGB((r88 shr 8) and 0xFF, (g88 shr 8) and 0xFF, (b88 shr 8) and 0xFF)
        r88 = (r88 + rdelta87) and 0xFFFF
        g88 = (g88 + gdelta87) and 0xFFFF
        b88 = (b88 + bdelta87) and 0xFFFF
        i++
    }
}

fun nblend(existing: CRGB, overlay: CRGB, amount: Int): CRGB {
    val amountOfOverlay = amount and 0xFF
    if (amountOfOverlay == 0) return existing
    if (amountOfOverlay == 255) {
        existing.setRGB(overlay.r, overlay.g, overlay.b)
        return existing
    }
    existing.r = blend8(existing.r, overlay.r, amountOfOverlay)
    existing.g = blend8(existing.g, overlay.g, amountOfOverlay)
    existing.b = blend8(existing.b, overlay.b, amountOfOverlay)
    return existing
}

/** FastLED's XY(x, y) for a 16x16 zigzag matrix (MATRIX_TYPE=0, CONNECTION_ANGLE=0, STRIP_DIRECTION=0). */
private fun fastledXY(x: Int, y: Int, w: Int): Int =
    if ((y and 0x01) == 0) y * w + x else y * w + w - 1 - x

fun blur1d(arr: Array<CRGB>, n: Int, blurAmount: Int) {
    val keep = (255 - (blurAmount and 0xFF)) and 0xFF
    val seep = (blurAmount and 0xFF) shr 1
    val carryover = CRGB()
    for (i in 0 until n) {
        var cur = CRGB(arr[i])
        val part = CRGB(cur)
        part.nscale8(seep)
        cur.nscale8(keep)
        cur += carryover
        if (i != 0) arr[i - 1] += part
        arr[i].setRGB(cur.r, cur.g, cur.b)
        carryover.setRGB(part.r, part.g, part.b)
    }
}

private fun blurRows(arr: Array<CRGB>, width: Int, height: Int, blurAmount: Int) {
    val keep = (255 - (blurAmount and 0xFF)) and 0xFF
    val seep = (blurAmount and 0xFF) shr 1
    for (row in 0 until height) {
        val carryover = CRGB()
        for (i in 0 until width) {
            var cur = CRGB(arr[fastledXY(i, row, width)])
            val part = CRGB(cur)
            part.nscale8(seep)
            cur.nscale8(keep)
            cur += carryover
            if (i != 0) arr[fastledXY(i - 1, row, width)] += part
            arr[fastledXY(i, row, width)].setRGB(cur.r, cur.g, cur.b)
            carryover.setRGB(part.r, part.g, part.b)
        }
    }
}

private fun blurColumns(arr: Array<CRGB>, width: Int, height: Int, blurAmount: Int) {
    val keep = (255 - (blurAmount and 0xFF)) and 0xFF
    val seep = (blurAmount and 0xFF) shr 1
    for (col in 0 until width) {
        val carryover = CRGB()
        for (i in 0 until height) {
            var cur = CRGB(arr[fastledXY(col, i, width)])
            val part = CRGB(cur)
            part.nscale8(seep)
            cur.nscale8(keep)
            cur += carryover
            if (i != 0) arr[fastledXY(col, i - 1, width)] += part
            arr[fastledXY(col, i, width)].setRGB(cur.r, cur.g, cur.b)
            carryover.setRGB(part.r, part.g, part.b)
        }
    }
}

fun blur2d(arr: Array<CRGB>, w: Int, h: Int, blurAmount: Int) {
    blurRows(arr, w, h, blurAmount)
    blurColumns(arr, w, h, blurAmount)
}

// ---------------------------------------------------------------------------
// Firmware helpers (utility.ino)
// ---------------------------------------------------------------------------

/** Fast approximate square root from utility.ino (bit trick on the IEEE-754 representation). */
fun sqrt3(x: Float): Float {
    var bits = java.lang.Float.floatToRawIntBits(x)
    bits = (1 shl 29) + (bits shr 1) - (1 shl 22)
    return java.lang.Float.intBitsToFloat(bits)
}

fun square(x: Float): Float = x * x

/** Unused-import guard for min (kept for API symmetry). */
@Suppress("unused")
private fun minCompat(a: Int, b: Int): Int = min(a, b)
