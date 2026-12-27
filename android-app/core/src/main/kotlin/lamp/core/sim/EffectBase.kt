package lamp.core.sim

const val WIDTH = 16
const val HEIGHT = 16
const val NUM_LEDS = WIDTH * HEIGHT
const val MAX_DIMENSION = 16
const val CENTER_X_MINOR = 7
const val CENTER_Y_MINOR = 7
const val CENTER_X_MAJOR = 8
const val CENTER_Y_MAJOR = 8
const val TRACKING_OBJECT_MAX_COUNT = 100
const val ENLARGED_OBJECT_MAX_COUNT = WIDTH * 2
const val NUM_LAYERSMAX = 2

/**
 * Base class for all ported firmware effects.
 * Mirrors the globals of effects.ino / noiseEffects.ino that were shared between routines:
 * in the simulation every effect instance owns its own copy (no cross-effect leakage).
 */
abstract class EffectBase(val id: Int) {
    val leds: Array<CRGB> = Array(NUM_LEDS) { CRGB() }
    val ledsbuff: Array<CRGB> = Array(NUM_LEDS) { CRGB() }

    var speed: Int = 0
    var scale: Int = 0
    var brightness: Int = 0
    var loadingFlag: Boolean = true
    var on: Boolean = true

    /** Virtual millis(); also feeds the top-level FastLED beat functions (beatsin*, beat8/16). */
    var timeMs: Long = 0L
        set(value) {
            field = value
            simMillis = value
        }

    /** FastLED random16 seed. */
    var rand16seed: Int = ((id + 1) * 977 + 12345) and 0xFFFF
    private var arduinoSeed: Int = (id * 7919 + 17) and 0x7FFFFFFF

    // ---- shared firmware globals (effects.ino) ----
    var hue: Int = 0
    var hue2: Int = 0
    var deltaHue: Int = 0
    var deltaHue2: Int = 0
    var step: Int = 0
    var pcnt: Int = 0
    var deltaValue: Int = 0
    var speedfactor: Float = 0f
    var emitterX: Float = 0f
    var emitterY: Float = 0f
    val noise3d: Array<Array<IntArray>> = Array(NUM_LAYERSMAX) { Array(WIDTH) { IntArray(HEIGHT) } }
    val line: IntArray = IntArray(WIDTH)
    val shiftHue: IntArray = IntArray(HEIGHT)
    val shiftValue: IntArray = IntArray(HEIGHT)
    var ff_x: Int = 0
    var ff_y: Int = 0
    var ff_z: Int = 0

    // tracking objects
    val trackingObjectPosX: FloatArray = FloatArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectPosY: FloatArray = FloatArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectSpeedX: FloatArray = FloatArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectSpeedY: FloatArray = FloatArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectShift: FloatArray = FloatArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectHue: IntArray = IntArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectState: IntArray = IntArray(TRACKING_OBJECT_MAX_COUNT)
    val trackingObjectIsShift: BooleanArray = BooleanArray(TRACKING_OBJECT_MAX_COUNT)

    // enlarged objects
    var enlargedObjectNUM: Int = 0
    val enlargedObjectTime: LongArray = LongArray(ENLARGED_OBJECT_MAX_COUNT)
    val liquidLampHot: FloatArray = FloatArray(ENLARGED_OBJECT_MAX_COUNT)
    val liquidLampSpf: FloatArray = FloatArray(ENLARGED_OBJECT_MAX_COUNT)
    val liquidLampMX: IntArray = IntArray(ENLARGED_OBJECT_MAX_COUNT)
    val liquidLampSC: IntArray = IntArray(ENLARGED_OBJECT_MAX_COUNT)
    val liquidLampTR: IntArray = IntArray(ENLARGED_OBJECT_MAX_COUNT)

    // eNs (noise streams) state
    var noisesmooth: Int = 0
    var eNs_isSetupped: Boolean = false
    var zD: Int = 0
    var zF: Int = 0
    val noise32_x: LongArray = LongArray(NUM_LAYERSMAX)
    val noise32_y: LongArray = LongArray(NUM_LAYERSMAX)
    val noise32_z: LongArray = LongArray(NUM_LAYERSMAX)
    val scale32_x: LongArray = LongArray(NUM_LAYERSMAX)
    val scale32_y: LongArray = LongArray(NUM_LAYERSMAX)

    /** Current palette pointer (firmware `curPalette`). */
    var curPalette: CRGBPalette16 = palette_arr[0]

    // ---- time ----
    fun millis(): Long = timeMs
    fun micros(): Long = timeMs * 1000L

    // ---- FastLED RNG ----
    fun random16(): Int {
        rand16seed = (rand16seed * 2053 + 13849) and 0xFFFF
        return rand16seed
    }

    fun random8(): Int {
        rand16seed = (rand16seed * 2053 + 13849) and 0xFFFF
        return (((rand16seed and 0xFF) + (rand16seed shr 8)) and 0xFF)
    }

    fun random8(lim: Int): Int {
        val r = random8()
        return (r * (lim and 0xFF)) shr 8
    }

    fun random8(min: Int, lim: Int): Int {
        val delta = (lim - min) and 0xFF
        return (random8(delta) + min) and 0xFF
    }

    fun random16(lim: Int): Int {
        val r = random16()
        return ((lim and 0xFFFF).toLong() * r.toLong() ushr 16).toInt() and 0xFFFF
    }

    // ---- Arduino random() ----
    private fun nextArduino(): Int {
        arduinoSeed = (arduinoSeed * 1103515245 + 12345) and 0x7FFFFFFF
        return arduinoSeed
    }

    fun random(max: Int): Int = if (max <= 0) 0 else ((nextArduino() ushr 8) % max)
    fun random(min: Int, max: Int): Int = if (max <= min) min else min + random(max - min)
    fun randomf(min: Float, max: Float): Float = min + (max - min) * (nextArduino() and 0xFFFFFF) / 16777216.0f

    // ---- drawing ----
    fun XY(x: Int, y: Int): Int {
        // MATRIX_TYPE = 0 (zigzag), CONNECTION_ANGLE = 0, STRIP_DIRECTION = 0
        return if ((y and 0x01) == 0) y * WIDTH + x else y * WIDTH + WIDTH - x - 1
    }

    fun drawPixelXY(x: Int, y: Int, c: CRGB) {
        if (x < 0 || x > WIDTH - 1 || y < 0 || y > HEIGHT - 1) return
        leds[XY(x, y)].setRGB(c.r, c.g, c.b)
    }

    fun drawPixelXY(x: Int, y: Int, c: CHSV) {
        drawPixelXY(x, y, CRGB(c))
    }

    fun drawPixelXY(x: Int, y: Int, rgb: Int) {
        drawPixelXY(x, y, CRGB((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF))
    }

    fun fillAll(c: CRGB) {
        for (i in 0 until NUM_LEDS) leds[i].setRGB(c.r, c.g, c.b)
    }

    fun fillAll(c: CHSV) {
        fillAll(CRGB(c))
    }

    fun clear() {
        for (i in 0 until NUM_LEDS) leds[i].setRGB(0, 0, 0)
    }

    fun dimAll(value: Int) {
        scale8(leds, NUM_LEDS, value)
    }

    fun blurScreen(amount: Int) {
        blur2d(leds, WIDTH, HEIGHT, amount)
    }

    fun getPixColor(thisPixel: Int): Int {
        if (thisPixel >= NUM_LEDS || thisPixel < 0) return 0
        val c = leds[thisPixel]
        return (c.r shl 16) or (c.g shl 8) or c.b
    }

    fun getPixColorXY(x: Int, y: Int): Int {
        if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) return 0
        return getPixColor(XY(x, y))
    }

    /** One effectsTick() frame. */
    abstract fun draw()
}
