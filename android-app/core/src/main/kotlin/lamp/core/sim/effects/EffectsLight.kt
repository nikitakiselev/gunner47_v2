package lamp.core.sim.effects

import lamp.core.sim.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/*
 * EffectsLight.kt — gunner47 v2 firmware "light" slice:
 *   ID 0   whiteColorStripeRoutine            (effects.ino 2450-2502)
 *   ID 1   colorRoutine                       (effects.ino 1775-1793)
 *   ID 2   colorsRoutine2                     (effects.ino 1711-1773)
 *   ID 3-11 noise effects                     (noiseEffects.ino, entire file)
 *   ID 12  BBallsRoutine                      (effects.ino 2983-3080)
 *   ID 13  bounceRoutine                      (effects.ino 4976-5053)
 *   ID 14  popcornRoutine                     (effects.ino 7061-7165)
 *   ID 15  spiroRoutine                       (effects.ino 3097-3180)
 *   ID 16  PrismataRoutine                    (effects.ino 3707-3739)
 *   ID 17  smokeballsRoutine                  (effects.ino 7604-7666)
 *   ID 18  execStringsFlame                   (effects.ino 8763-8868)
 *   ID 84  rainbowRoutine (+ vert/hor/vert-hor helpers) (effects.ino 592-676)
 *
 * All USE_RANDOM_SETS_IN_APP / RANDOM_SETTINGS_IN_CYCLE_MODE / USE_BLYNK blocks are omitted:
 * selectedSettings is always 0 in normal runs and USE_BLYNK is not defined for the 16x16 build.
 */

// =====================================================================================
// ID 0 — whiteColorStripeRoutine (effects.ino 2450-2502)
// =====================================================================================
class Sim000_WhiteColor : EffectBase(0) {
    companion object {
        private const val BORDERLAND = 2
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            clear() // FastLED.clear()

            var thisSize = HEIGHT
            var halfScale = scale
            if (halfScale > 50) {
                thisSize = WIDTH
                halfScale = (101 - halfScale) and 0xFF
            }
            halfScale = constrain(halfScale, 0, 50 - BORDERLAND)

            val center = (round(thisSize / 2.0f).toInt() - 1) and 0xFF
            val offset = if ((thisSize and 0x01) == 0) 1 else 0

            val fullFill = (center / (50.0 - BORDERLAND) * halfScale).toInt() and 0xFF
            val iPol = ((center / (50.0 - BORDERLAND) * halfScale - fullFill) * 255).toInt() and 0xFF

            for (i in center downTo 0) {
                val v = if (i > center - fullFill - 1) 255
                        else (iPol * (if (i > center - fullFill - 2) 1 else 0)) and 0xFF
                val color = CRGB(CHSV(45, map(speed, 0, 255, 0, 170), v))

                if (scale <= 50) {
                    for (x in 0 until WIDTH) {
                        drawPixelXY(x, i, color)
                        drawPixelXY(x, HEIGHT + offset - i - 2, color)
                    }
                } else {
                    for (y in 0 until HEIGHT) {
                        drawPixelXY(((i + speed - 1) % WIDTH + WIDTH) % WIDTH, y, color)
                        drawPixelXY(((WIDTH + offset - i + speed - 3) % WIDTH + WIDTH) % WIDTH, y, color)
                    }
                }
            }
        }
    }
}

// =====================================================================================
// ID 1 — colorRoutine (effects.ino 1775-1793)
// =====================================================================================
class Sim001_Color : EffectBase(1) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            fillAll(CHSV((scale * 2.55).toInt() and 0xFF, speed, 255))
        }
    }
}

// =====================================================================================
// ID 2 — colorsRoutine2 (effects.ino 1711-1773)
// =====================================================================================
class Sim002_Colors : EffectBase(2) {
    companion object {
        private const val DELAY_MULTIPLIER = 20
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            deltaValue = (255 - speed + 1) and 0xFF
            step = deltaValue
            deltaHue = 1
            hue2 = 0
        }

        if (scale < 10 || scale > 245) {
            if (step >= deltaValue) {
                hue = (hue + scale) and 0xFF
                step = 0
                fillAll(CHSV(hue, 255, 255))
            } else {
                step = (step + 1) and 0xFF
            }
        } else {
            if (deltaHue != 0) {
                if (deltaHue > 127) {
                    hue = (hue - 1) and 0xFF
                    deltaHue = (deltaHue + 1) and 0xFF
                } else {
                    hue = (hue + 1) and 0xFF
                    deltaHue = (deltaHue - 1) and 0xFF
                }
                fillAll(CHSV(hue, 255, 255))
            } else {
                if (step >= deltaValue) {
                    deltaHue = scale and 0xFF
                    step = 0
                } else {
                    if (hue2 >= DELAY_MULTIPLIER) {
                        step = (step + 1) and 0xFF
                        hue2 = 0
                    } else {
                        hue2 = (hue2 + 1) and 0xFF
                    }
                }
            }
        }
    }
}

// =====================================================================================
// ID 3 — madnessNoiseRoutine (noiseEffects.ino 37-62) + fillnoise8 (290-302)
// =====================================================================================
class Sim003_Madness : EffectBase(3) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 1
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillnoise8() {
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                noise[i][j] = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
            }
        }
        z = (z + speed) and 0xFFFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // scale = modes[currentMode].Scale; speed = modes[currentMode].Speed; (already the EffectBase fields)
        }
        fillnoise8()
        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                val thisColor = CRGB(CHSV(noise[j][i], 255, noise[i][j]))
                drawPixelXY(i, j, thisColor)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }
}

// =====================================================================================
// ID 4 — cloudsNoiseRoutine (noiseEffects.ino 187-204)
// =====================================================================================
class Sim004_Clouds : EffectBase(4) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        // apply slow drift to X and Y, just for visual variation.
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = CloudColors_p
            colorLoop = 0
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 5 — lavaNoiseRoutine (noiseEffects.ino 206-224)
// =====================================================================================
class Sim005_Lava : EffectBase(5) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = LavaColors_p
            colorLoop = 0
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 6 — plasmaNoiseRoutine (noiseEffects.ino 167-185)
// =====================================================================================
class Sim006_Plasma : EffectBase(6) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = PartyColors_p
            colorLoop = 1
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 7 — rainbowNoiseRoutine (noiseEffects.ino 64-82)
// =====================================================================================
class Sim007_RainbowNoise : EffectBase(7) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = RainbowColors_p
            colorLoop = 1
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 8 — rainbowStripeNoiseRoutine (noiseEffects.ino 84-101)
// =====================================================================================
class Sim008_RainbowStripeNoise : EffectBase(8) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = RainbowStripeColors_p
            colorLoop = 1
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 9 — zebraNoiseRoutine (noiseEffects.ino 103-126)
// =====================================================================================
class Sim009_Zebra : EffectBase(9) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            // 'black out' all 16 palette entries... and set every fourth one to white.
            // (fresh palette instance: the shared RainbowStripeColors_p etc. must not be mutated)
            val entries = Array(16) { CRGB(0, 0, 0) }
            entries[0] = CRGB(255, 255, 255)
            entries[4] = CRGB(255, 255, 255)
            entries[8] = CRGB(255, 255, 255)
            entries[12] = CRGB(255, 255, 255)
            currentPalette = CRGBPalette16(entries)
            colorLoop = 1
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 10 — forestNoiseRoutine (noiseEffects.ino 128-145)
// =====================================================================================
class Sim010_Forest : EffectBase(10) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = ForestColors_p
            colorLoop = 0
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 11 — oceanNoiseRoutine (noiseEffects.ino 147-165)
// =====================================================================================
class Sim011_Ocean : EffectBase(11) {
    private val noise: Array<IntArray> = Array(MAX_DIMENSION) { IntArray(MAX_DIMENSION) }
    private var colorLoop = 0
    private var ihue = 0
    private var x = 0
    private var y = 0
    private var z = 0
    private var currentPalette: CRGBPalette16 = PartyColors_p

    private fun fillNoiseLED() {
        var dataSmoothing = 0
        if (speed < 50) {
            dataSmoothing = 200 - (speed * 4)
        }
        for (i in 0 until MAX_DIMENSION) {
            val ioffset = scale * i
            for (j in 0 until MAX_DIMENSION) {
                val joffset = scale * j
                var data = inoise8((x + ioffset) and 0xFFFF, (y + joffset) and 0xFFFF, z) and 0xFF
                data = qsub8(data, 16)
                data = qadd8(data, scale8(data, 39))
                if (dataSmoothing != 0) {
                    val olddata = noise[i][j]
                    val newdata = (scale8(olddata, dataSmoothing) + scale8(data, 256 - dataSmoothing)) and 0xFF
                    data = newdata
                }
                noise[i][j] = data
            }
        }
        z = (z + speed) and 0xFFFF
        x = (x + speed / 8) and 0xFFFF
        y = (y - speed / 16) and 0xFFFF

        for (i in 0 until WIDTH) {
            for (j in 0 until HEIGHT) {
                var index = noise[j][i]
                var bri = noise[i][j]
                if (colorLoop != 0) {
                    index = (index + ihue) and 0xFF
                }
                if (bri > 127) {
                    bri = 255
                } else {
                    bri = dim8_raw(bri * 2)
                }
                val color = ColorFromPalette(currentPalette, index, bri)
                drawPixelXY(i, j, color)
            }
        }
        ihue = (ihue + 1) and 0xFF
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            currentPalette = OceanColors_p
            colorLoop = 0
        }
        fillNoiseLED()
    }
}

// =====================================================================================
// ID 12 — BBallsRoutine (effects.ino 2965-3080)
// =====================================================================================
class Sim012_BBalls : EffectBase(12) {
    companion object {
        private const val bballsGRAVITY = -9.81   // Downward (negative) acceleration of gravity in m/s^2
        private const val bballsH0 = 1            // Starting height, in meters
    }

    // bballsVImpact0 = SQRT_VARIANT(-2 * bballsGRAVITY * bballsH0) = sqrt3(19.62)
    private val bballsVImpact0: Float = sqrt3(19.62f)

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            enlargedObjectNUM = (((((scale - 1).toLong() and 0xFFFFFFFFL) / 99.0) * (ENLARGED_OBJECT_MAX_COUNT - 1)) + 1).toInt()
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT
            for (i in 0 until enlargedObjectNUM) { // Initialize variables
                trackingObjectHue[i] = random8()
                trackingObjectState[i] = random8(0, WIDTH)
                enlargedObjectTime[i] = millis()
                trackingObjectPosY[i] = 0f                             // Balls start on the ground
                trackingObjectSpeedY[i] = bballsVImpact0               // And "pop" up at vImpact0
                trackingObjectShift[i] = (0.90 - i.toFloat() / enlargedObjectNUM.toDouble().pow(2.0)).toFloat()
                trackingObjectIsShift[i] = false
                hue2 = if (speed > 127) 255 else 0                     // цветные или белые мячики
                hue = if (speed == 128) 255 else (254 - speed % 128 * 2) and 0xFF // скорость угасания хвостов
            }
        }

        var bballsHi: Float
        var bballsTCycle: Float
        val dv = deltaValue
        deltaValue = (deltaValue + 1) and 0xFF
        if ((dv and 0x01) != 0) deltaHue = (deltaHue + 1) and 0xFF // постепенное изменение оттенка мячиков
        dimAll(hue)
        for (i in 0 until enlargedObjectNUM) {
            bballsTCycle = ((millis() - enlargedObjectTime[i]) / 1000.0).toFloat()

            // bballsHi = 0.5 * bballsGRAVITY * t^2 + speedY * t  (double math, stored into float)
            bballsHi = (0.5 * bballsGRAVITY * bballsTCycle * bballsTCycle + trackingObjectSpeedY[i] * bballsTCycle).toFloat()

            if (bballsHi < 0f) {
                enlargedObjectTime[i] = millis()
                bballsHi = 0f // If the ball crossed the threshold of the "ground," put it back on the ground
                trackingObjectSpeedY[i] = trackingObjectShift[i] * trackingObjectSpeedY[i]

                if (trackingObjectSpeedY[i] < 0.01f) { // If the ball is barely moving, "pop" it back up at vImpact0
                    trackingObjectShift[i] = (0.90 - random8(9).toFloat() / random8(4, 9).toDouble().pow(2.0)).toFloat()
                    trackingObjectIsShift[i] = trackingObjectShift[i] >= 0.89f
                    trackingObjectSpeedY[i] = bballsVImpact0
                }
            }

            // constrain(round(bballsHi * (HEIGHT - 1) / bballsH0), 0, HEIGHT - 1) — firmware constrain() is type-generic (float)
            trackingObjectPosY[i] = min(max(round(bballsHi * (HEIGHT - 1) / bballsH0), 0f), (HEIGHT - 1).toFloat())
            if (trackingObjectIsShift[i] && (trackingObjectPosY[i] == (HEIGHT - 1).toFloat())) {
                trackingObjectIsShift[i] = false
                if ((trackingObjectHue[i] and 0x01) != 0) { // нечётные налево, чётные направо
                    if (trackingObjectState[i] == 0) trackingObjectState[i] = WIDTH - 1
                    else trackingObjectState[i] = (trackingObjectState[i] - 1) and 0xFF
                } else {
                    if (trackingObjectState[i] == WIDTH - 1) trackingObjectState[i] = 0
                    else trackingObjectState[i] = (trackingObjectState[i] + 1) and 0xFF
                }
            }
            leds[XY(trackingObjectState[i], trackingObjectPosY[i].toInt())]
                .setHSV((trackingObjectHue[i] + deltaHue) and 0xFF, hue2, 255)
        }
    }
}

// =====================================================================================
// ID 13 — bounceRoutine (effects.ino 3911-4203 Vector2/Boid, 4976-5053)
// =====================================================================================
class Sim013_Bounce : EffectBase(13) {
    companion object {
        private const val AVAILABLE_BOID_COUNT = 20
    }

    /** Vector2<float> (effects.ino 3760-3900) — only the members used by Boid/bounceRoutine. */
    private class Vec2(var x: Float = 0f, var y: Float = 0f) {
        fun set(nx: Float, ny: Float) {
            x = nx
            y = ny
        }

        fun magSq(): Float = x * x + y * y

        fun length(): Float = sqrt(x * x + y * y)

        fun normalize() {
            if (length() == 0f) return
            val s = 1.0 / length().toDouble()
            x = (x * s).toFloat()
            y = (y * s).toFloat()
        }

        fun limit(max: Float) {
            if (magSq() > max * max) {
                normalize()
                x = (x * max.toDouble()).toFloat()
                y = (y * max.toDouble()).toFloat()
            }
        }

        fun addAssign(o: Vec2) {
            x += o.x
            y += o.y
        }
    }

    /** Boid (effects.ino 3911-3966) — only update()/applyForce() and fields used by bounceRoutine. */
    private class Boid {
        val location = Vec2()
        val velocity = Vec2()
        val acceleration = Vec2()
        var maxforce = 0.05f
        var maxspeed = 1.5f
        var colorIndex = 0

        fun update() {
            // Update velocity
            velocity.addAssign(acceleration)
            // Limit speed
            velocity.limit(maxspeed)
            location.addAssign(velocity)
            // Reset acceleration to 0 each cycle
            acceleration.set(0f, 0f)
        }

        fun applyForce(force: Vec2) {
            acceleration.addAssign(force)
        }

        fun copyFrom(o: Boid) {
            location.set(o.location.x, o.location.y)
            velocity.set(o.velocity.x, o.velocity.y)
            acceleration.set(o.acceleration.x, o.acceleration.y)
            maxforce = o.maxforce
            maxspeed = o.maxspeed
            colorIndex = o.colorIndex
        }
    }

    private val gravity = Vec2(0f, -0.0125f)
    private val boids: Array<Boid> = Array(AVAILABLE_BOID_COUNT) { Boid() }

    // Boid::mapfloat (effects.ino 3941-3943)
    private fun mapfloat(x: Float, in_min: Float, in_max: Float, out_min: Float, out_max: Float): Float {
        return (x - in_min) * (out_max - out_min) / (in_max - in_min) + out_min
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100 // firmware setCurrentPalette() clamps modes[currentMode].Scale to 100
            setCurrentPalette()
            val m = (((scale - 1).toLong() and 0xFFFFFFFFL) % 11L).toInt()
            enlargedObjectNUM = (m / 10.0 * (AVAILABLE_BOID_COUNT - 1) + 1).toInt()
            val colorWidth = (256 / enlargedObjectNUM) and 0xFF
            for (i in 0 until enlargedObjectNUM) {
                // Boid boid = Boid(i % WIDTH, 0);
                val boid = Boid()
                // Boid(float x, float y): acceleration = PVector(0,0); velocity = PVector(randomf(), randomf());
                //                           location = PVector(x, y); maxspeed = 1.5; maxforce = 0.05;
                boid.acceleration.set(0f, 0f)
                val rx = mapfloat(random(0, 255).toFloat(), 0f, 255f, -0.5f, 0.5f)
                val ry = mapfloat(random(0, 255).toFloat(), 0f, 255f, -0.5f, 0.5f)
                boid.velocity.set(rx, ry)
                boid.location.set((i % WIDTH).toFloat(), 0f)
                boid.maxspeed = 1.5f
                boid.maxforce = 0.05f

                boid.velocity.x = 0f
                boid.velocity.y = (i * -0.01).toFloat()
                boid.colorIndex = (colorWidth * i) and 0xFF
                boid.maxforce = 10f
                boid.maxspeed = 10f
                boids[i].copyFrom(boid)
            }
        }
        blurScreen(beatsin8(5, 1, 5))
        dimAll(255 - speed)
        for (i in 0 until enlargedObjectNUM) {
            val boid = Boid()
            boid.copyFrom(boids[i])
            boid.applyForce(gravity)
            boid.update()
            if (boid.location.x >= WIDTH) boid.location.x = boid.location.x - WIDTH
            else if (boid.location.x < 0f) boid.location.x = boid.location.x + WIDTH
            val color = ColorFromPalette(curPalette, boid.colorIndex)
            drawPixelXYF(boid.location.x, boid.location.y, color)

            if (boid.location.y <= 0f) {
                boid.location.y = 0f
                boid.velocity.y = -boid.velocity.y
                boid.velocity.x = (boid.velocity.x * 0.9).toFloat()
                if (random8() == 0 || boid.velocity.y.toDouble() < 0.01) {
                    // e_bnc_SIDEJUMP == true
                    val fx = random(127).toFloat() / 255f - 0.25f
                    val fy = random(255).toFloat() / 255f
                    boid.applyForce(Vec2(fx, fy))
                }
            }
            boids[i].copyFrom(boid)
        }
    }
}

// =====================================================================================
// ID 14 — popcornRestart_rocket + popcornRoutine (effects.ino 7061-7165)
// =====================================================================================
class Sim014_Popcorn : EffectBase(14) {
    private fun popcornRestart_rocket(r: Int) {
        trackingObjectSpeedX[r] = random(-(WIDTH * HEIGHT + (WIDTH * 2)), WIDTH * HEIGHT + (WIDTH * 2)).toFloat() / 256f
        if ((trackingObjectPosX[r] < 0 && trackingObjectSpeedX[r] < 0) ||
            (trackingObjectPosX[r] > WIDTH - 1 && trackingObjectSpeedX[r] > 0)) { // меняем направление только после выхода за пределы экрана
            // leap towards the centre of the screen
            trackingObjectSpeedX[r] = -trackingObjectSpeedX[r]
        }
        // controls the leap height
        trackingObjectSpeedY[r] = (random8() * 8 + HEIGHT * 10).toFloat() / 256f
        trackingObjectHue[r] = random8()
        trackingObjectPosX[r] = random8(WIDTH).toFloat()
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            speedfactor = fmap(speed.toFloat(), 1f, 255f, 0.25f, 1.0f)
            if (scale > 100) scale = 100 // firmware setCurrentPalette() clamps modes[currentMode].Scale to 100
            setCurrentPalette()
            val m = (((scale - 1).toLong() and 0xFFFFFFFFL) % 11L).toInt()
            enlargedObjectNUM = (m / 10.0 * (ENLARGED_OBJECT_MAX_COUNT - 1) + 1).toInt()
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT

            for (r in 0 until enlargedObjectNUM) {
                trackingObjectPosX[r] = random8(WIDTH).toFloat()
                trackingObjectPosY[r] = random8(HEIGHT).toFloat()
                trackingObjectSpeedX[r] = 0f
                trackingObjectSpeedY[r] = -1f
                trackingObjectHue[r] = random8()
            }
        }
        val popcornGravity = (0.1 * speedfactor).toFloat()
        fadeToBlackBy(leds, NUM_LEDS, 60)

        for (r in 0 until enlargedObjectNUM) {
            // add the X & Y velocities to the positions
            trackingObjectPosX[r] += trackingObjectSpeedX[r]
            if (trackingObjectPosX[r] > WIDTH - 1)
                trackingObjectPosX[r] = trackingObjectPosX[r] - (WIDTH - 1)
            if (trackingObjectPosX[r] < 0)
                trackingObjectPosX[r] = WIDTH - 1 + trackingObjectPosX[r]
            trackingObjectPosY[r] += trackingObjectSpeedY[r] * speedfactor

            if (trackingObjectPosY[r] > HEIGHT - 1) {
                trackingObjectPosY[r] = HEIGHT + HEIGHT - 2 - trackingObjectPosY[r]
                trackingObjectSpeedY[r] = -trackingObjectSpeedY[r]
            }

            // bounce off the floor?
            if (trackingObjectPosY[r] < 0 && trackingObjectSpeedY[r].toDouble() < -0.7) {
                trackingObjectSpeedY[r] = ((-trackingObjectSpeedY[r]) * 0.9375).toFloat()
                trackingObjectPosY[r] = -trackingObjectPosY[r]
            }

            // settled on the floor?
            if (trackingObjectPosY[r] <= -1f)
                popcornRestart_rocket(r)

            // popcornGravity
            trackingObjectSpeedY[r] -= popcornGravity

            // viscosity
            trackingObjectSpeedX[r] = (trackingObjectSpeedX[r] * 0.875).toFloat()
            trackingObjectSpeedY[r] = (trackingObjectSpeedY[r] * 0.875).toFloat()

            // make the acme gray, because why not
            if (-0.004 > trackingObjectSpeedY[r].toDouble() && trackingObjectSpeedY[r].toDouble() < 0.004)
                drawPixelXYF(trackingObjectPosX[r], trackingObjectPosY[r],
                    if ((speed and 0x01) != 0) ColorFromPalette(curPalette, trackingObjectHue[r])
                    else CRGB.PINK)
            else
                drawPixelXYF(trackingObjectPosX[r], trackingObjectPosY[r],
                    if ((speed and 0x01) != 0) CRGB.GRAY
                    else ColorFromPalette(curPalette, trackingObjectHue[r]))
        }
    }
}

// =====================================================================================
// ID 15 — spiroRoutine (effects.ino 3059-3180)
// =====================================================================================
class Sim015_Spiro : EffectBase(15) {
    private var spirotheta1 = 0
    private var spirotheta2 = 0

    private val spiroradiusx = WIDTH / 4
    private val spiroradiusy = HEIGHT / 4
    private val spirocenterX = WIDTH / 2
    private val spirocenterY = HEIGHT / 2
    private val spirominx = spirocenterX - spiroradiusx
    private val spiromaxx = spirocenterX + spiroradiusx - (if (WIDTH % 2 == 0) 1 else 0)
    private val spirominy = spirocenterY - spiroradiusy
    private val spiromaxy = spirocenterY + spiroradiusy - (if (HEIGHT % 2 == 0) 1 else 0)

    private var spirocount = 1
    private var spirooffset = (256 / spirocount) and 0xFF // uint8_t: 256 / 1 = 256 -> 0
    private var spiroincrement = false
    private var spirohandledChange = false

    // EVERY_N_MILLIS(75) static timer (CEveryNMillis)
    private var spiroTimerPrev = -1L

    private fun everyNMillis(period: Long): Boolean {
        if (spiroTimerPrev < 0L) spiroTimerPrev = millis()
        val elapsed = millis() - spiroTimerPrev
        if (elapsed >= period) {
            spiroTimerPrev = millis()
            return true
        }
        return false
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100 // firmware setCurrentPalette() clamps modes[currentMode].Scale to 100
            setCurrentPalette()
        }

        blurScreen(20) // @Palpalych советует делать размытие
        dimAll(255 - speed / 10)

        var change = false

        for (i in 0 until spirocount) {
            val x = mapsin8((spirotheta1 + i * spirooffset) and 0xFF, spirominx, spiromaxx)
            val y = mapcos8((spirotheta1 + i * spirooffset) and 0xFF, spirominy, spiromaxy)

            val x2 = mapsin8((spirotheta2 + i * spirooffset) and 0xFF, (x - spiroradiusx) and 0xFF, (x + spiroradiusx) and 0xFF)
            val y2 = mapcos8((spirotheta2 + i * spirooffset) and 0xFF, (y - spiroradiusy) and 0xFF, (y + spiroradiusy) and 0xFF)

            if (x2 < WIDTH && y2 < HEIGHT) // добавил проверки. не знаю, почему эффект подвисает без них
                leds[XY(x2, y2)] += ColorFromPalette(curPalette, (hue + i * spirooffset) and 0xFF)

            if ((x2 == spirocenterX && y2 == spirocenterY) ||
                (x2 == spirocenterX && y2 == spirocenterY)) change = true
        }

        spirotheta2 = (spirotheta2 + 2) and 0xFF
        spirotheta1 = (spirotheta1 + 1) and 0xFF

        if (everyNMillis(75)) {
            if (change && !spirohandledChange) {
                spirohandledChange = true

                if (spirocount >= WIDTH || spirocount == 1) spiroincrement = !spiroincrement

                if (spiroincrement) {
                    if (spirocount >= 4)
                        spirocount *= 2
                    else
                        spirocount += 1
                } else {
                    if (spirocount > 4)
                        spirocount /= 2
                    else
                        spirocount -= 1
                }

                spirooffset = (256 / spirocount) and 0xFF
            }

            if (!change) spirohandledChange = false
        }

        hue = (hue + 1) and 0xFF
    }
}

// =====================================================================================
// ID 16 — PrismataRoutine (effects.ino 3707-3737)
// =====================================================================================
class Sim016_Prismata : EffectBase(16) {
    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100 // firmware setCurrentPalette() clamps modes[currentMode].Scale to 100
            setCurrentPalette()
        }

        hue = (hue + 1) and 0xFF
        blurScreen(20)
        val dimVal = ((((scale - 1).toLong() and 0xFFFFFFFFL) % 11L).toInt() * 3)
        dimAll(255 - dimVal)

        for (x in 0 until WIDTH) {
            // uint8_t beat = (GET_MILLIS() * (accum88(x + 1)) * 28 * modes[currentMode].Speed) >> 17;
            val beat = ((((millis() * (x + 1).toLong() * 28L * speed) and 0xFFFFFFFFL) shr 17).toInt()) and 0xFF
            val y = scale8(sin8(beat), HEIGHT - 1)
            drawPixelXY(x, y, ColorFromPalette(curPalette, (x * 7 + hue) and 0xFF))
        }
    }
}

// =====================================================================================
// ID 17 — smokeballsRoutine (effects.ino 7604-7653)
// =====================================================================================
class Sim017_SmokeBalls : EffectBase(17) {
    // EVERY_N_SECONDS(20) static timer (CEveryNSeconds: uint16_t seconds)
    private var smokeTimerPrev = -1

    private fun everyNSeconds(period: Int): Boolean {
        val now = ((millis() / 1000L) and 0xFFFFL).toInt()
        if (smokeTimerPrev < 0) smokeTimerPrev = now
        val elapsed = (now - smokeTimerPrev) and 0xFFFF
        if (elapsed >= period) {
            smokeTimerPrev = now
            return true
        }
        return false
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 100) scale = 100 // firmware setCurrentPalette() clamps modes[currentMode].Scale to 100
            setCurrentPalette()

            enlargedObjectNUM = ((((scale - 1).toLong() and 0xFFFFFFFFL) % 11L).toInt()) + 1
            speedfactor = fmap(speed.toFloat(), 1f, 255f, 0.02f, 0.1f)
            for (j in 0 until enlargedObjectNUM) {
                trackingObjectShift[j] = random((WIDTH * 10) - ((WIDTH / 3) * 20)).toFloat()
                trackingObjectSpeedX[j] = random(25, 80 * WIDTH).toFloat() / 5f
                trackingObjectState[j] = random((WIDTH / 2) * 10, (WIDTH / 3) * 20)
                trackingObjectHue[j] = random8()
                trackingObjectPosX[j] = trackingObjectShift[j]
            }
        }

        // shiftUp();
        for (x in 0 until WIDTH) {
            var y = HEIGHT.toFloat()
            while (y > 0f) {
                drawPixelXY(x, y.toInt(), getPixColorXY(x, (y - 1f).toInt()))
                y -= speedfactor
            }
        }

        fadeToBlackBy(leds, NUM_LEDS, 128 / HEIGHT)
        if ((speed and 0x01) != 0)
            blurScreen(20)
        for (j in 0 until enlargedObjectNUM) {
            trackingObjectPosX[j] = beatsin16(
                (trackingObjectSpeedX[j] * (speedfactor * 5f)).toInt() and 0xFF,
                trackingObjectShift[j].toInt() and 0xFFFF,
                (trackingObjectState[j] + trackingObjectShift[j]).toInt() and 0xFFFF,
                (trackingObjectHue[j] * 256).toLong(),
                trackingObjectHue[j] * 8
            ).toFloat()
            drawPixelXYF((trackingObjectPosX[j] / 10.0).toFloat(), 0.05f, ColorFromPalette(curPalette, trackingObjectHue[j]))
        }

        if (everyNSeconds(20)) {
            for (j in 0 until enlargedObjectNUM) {
                trackingObjectShift[j] += random(-20, 20).toFloat()
                trackingObjectHue[j] = (trackingObjectHue[j] + 28) and 0xFF
            }
        }

        loadingFlag = random8() > 253
    }
}

// =====================================================================================
// ID 18 — execStringsFlame (effects.ino 8736-8859; wu_pixel_maxV is in EffectHelpers.kt)
// =====================================================================================
class Sim018_Flame : EffectBase(18) {
    companion object {
        private const val EFF_MATRIX = 38 // Constants.h: effects with currentMode >= EFF_MATRIX are "matrix" effects
        private const val FLAME_MAX_DY = 256
        private const val FLAME_MIN_DY = 128
        private const val FLAME_MAX_DX = 32
        private const val FLAME_MIN_DX = -FLAME_MAX_DX
        private const val FLAME_MAX_VALUE = 255
        private const val FLAME_MIN_VALUE = 176
    }

    // effects.ino 4810-4819
    private fun myScale8(xIn: Int): Int {
        val x = xIn and 0xFF
        val x8 = x % 8
        val x4 = x8 % 4
        return if (x4 == 0) {
            if (x8 == 0) 0 else 255
        } else if (x8 < 4) {
            (1 + x4 * 72) and 0xFF
        } else {
            (253 - x4 * 72) and 0xFF
        }
    }

    override fun draw() {
        if (loadingFlag) {
            loadingFlag = false
            enlargedObjectNUM = (((((speed - 1).toLong() and 0xFFFFFFFFL) / 254.0) * (TRACKING_OBJECT_MAX_COUNT - 1)) + 1).toInt()
            if (enlargedObjectNUM > ENLARGED_OBJECT_MAX_COUNT) enlargedObjectNUM = ENLARGED_OBJECT_MAX_COUNT
            if (id >= EFF_MATRIX) { // unreachable for id 18 (kept for fidelity)
                ff_x = (WIDTH * 2.4).toInt()
                enlargedObjectNUM = if (ff_x > ENLARGED_OBJECT_MAX_COUNT) ENLARGED_OBJECT_MAX_COUNT else ff_x
            }

            hue = map8(myScale8(scale + 3), 3, 10)  // минимальная живучесть/высота языка пламени ...ttl
            hue2 = map8(myScale8(scale + 3), 6, 31) // максимальная живучесть/высота языка пламени ...ttl
            for (i in 0 until TRACKING_OBJECT_MAX_COUNT) // чистим массив объектов от того, что не похоже на языки пламени
                if (trackingObjectState[i] > 30 || trackingObjectPosY[i] >= HEIGHT || trackingObjectPosX[i] >= WIDTH || trackingObjectPosY[i] <= 0f) {
                    trackingObjectHue[i] = 0
                    trackingObjectState[i] = random8(20)
                }
            for (i in 0 until WIDTH) // заполняем массив изображения из массива leds обратным преобразованием
                for (j in 0 until HEIGHT) {
                    val tHSV = lightRgb2hsvApproximate(leds[XY(i, j)])
                    noise3d[0][i][j] = tHSV.h
                    if (tHSV.v > 100) { // такая защита от пересвета более-менее достаточна
                        shiftValue[j] = tHSV.s
                        if (tHSV.s < 100) // для перехода с очень тусклых эффектов, использующих заливку белым или почти белым светом
                            noise3d[1][i][j] = tHSV.v / 3
                        else
                            noise3d[1][i][j] = tHSV.v - 32
                    } else {
                        noise3d[1][i][j] = 0
                    }
                }
        }

        // угасание предыдущего кадра
        for (i in 0 until WIDTH)
            for (j in 0 until HEIGHT)
                noise3d[1][i][j] = ((noise3d[1][i][j] and 0xFFFF) * 237) shr 8

        // цикл перебора языков пламени
        for (i in 0 until enlargedObjectNUM) {
            if (trackingObjectState[i] != 0) { // если ещё не закончилась его жизнь
                wu_pixel_maxV(i)

                val j = trackingObjectState[i]
                trackingObjectState[i] = (trackingObjectState[i] - 1) and 0xFF

                trackingObjectPosX[i] += trackingObjectSpeedX[i]
                trackingObjectPosY[i] += trackingObjectSpeedY[i]

                trackingObjectHue[i] = (trackingObjectState[i] * trackingObjectHue[i] + j / 2) / j

                // если вышел за верхнюю границу или потух, то и жизнь закончилась
                if (trackingObjectPosY[i] >= HEIGHT || trackingObjectHue[i] < 2)
                    trackingObjectState[i] = 0

                // если вылез за край матрицы по горизонтали, перекинем на другую сторону
                if (trackingObjectPosX[i] < 0f)
                    trackingObjectPosX[i] += WIDTH
                else if (trackingObjectPosX[i] >= WIDTH)
                    trackingObjectPosX[i] -= WIDTH
            } else { // если жизнь закончилась, перезапускаем
                trackingObjectState[i] = random8(hue, hue2)
                trackingObjectShift[i] = ((254 + scale + random8(20)) and 0xFF).toFloat()
                trackingObjectPosX[i] = (random(WIDTH * 255) / 255.0).toFloat()
                trackingObjectPosY[i] = -0.9f
                trackingObjectSpeedX[i] = (FLAME_MIN_DX + random8(FLAME_MAX_DX - FLAME_MIN_DX)).toFloat() / 256f
                trackingObjectSpeedY[i] = (FLAME_MIN_DY + random8(FLAME_MAX_DY - FLAME_MIN_DY)).toFloat() / 256f
                trackingObjectHue[i] = FLAME_MIN_VALUE + random8(FLAME_MAX_VALUE - FLAME_MIN_VALUE + 1)
            }
        }

        // выводим кадр на матрицу
        for (i in 0 until WIDTH)
            for (j in 0 until HEIGHT)
                hsv2rgb_spectrum(CHSV(noise3d[0][i][j], shiftValue[j], noise3d[1][i][j]), leds[XY(i, j)])
    }
}

// =====================================================================================
// ID 84 — rainbowRoutine + rainbowHorVertRoutine (effects.ino 589-671)
// =====================================================================================
class Sim084_Rainbow : EffectBase(84) {
    private val maxDim = max(WIDTH, HEIGHT) // gunner47_v2.87in1.ino 407: max(WIDTH, HEIGHT) = 16

    private fun rainbowHorVertRoutine(isVertical: Boolean) {
        for (i in 0 until (if (isVertical) WIDTH else HEIGHT)) {
            // CHSV((uint8_t)(hue + i * (modes[currentMode].Scale % 67U) * 2U), 255U, 255U)
            val thisColor = CHSV((hue + i * (scale % 67) * 2) and 0xFF, 255, 255)
            for (j in 0 until (if (isVertical) HEIGHT else WIDTH))
                drawPixelXY(if (isVertical) i else j, if (isVertical) j else i, thisColor)
        }
    }

    override fun draw() {
        hue = (hue + 4) and 0xFF
        if (scale < 34) {           // если масштаб до 34
            rainbowHorVertRoutine(false)
        } else if (scale > 67) {    // если масштаб больше 67
            rainbowHorVertRoutine(true)
        } else {                    // для масштабов посередине
            for (i in 0 until WIDTH)
                for (j in 0 until HEIGHT) {
                    val twirlFactor = 9.0f * ((scale - 33) / 100.0f)
                    // CHSV((uint8_t)(hue + ((float)WIDTH / (float)HEIGHT * i + j * twirlFactor) * ((float)255 / (float)maxDim)), 255U, 255U)
                    val h = (hue + ((WIDTH.toFloat() / HEIGHT.toFloat() * i + j * twirlFactor) * (255f / maxDim.toFloat()))).toInt() and 0xFF
                    val thisColor = CRGB(CHSV(h, 255, 255))
                    drawPixelXY(i, j, thisColor)
                }
        }
    }
}

// =====================================================================================
// Private helpers (unique names; FastLED hsv2rgb.cpp 429-457, 523-704)
// =====================================================================================

/** FastLED lib8tion sqrt16 (lib8tion/math8.h 429-457). */
private fun lightSqrt16(xIn: Int): Int {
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

/** FastLED rgb2hsv_approximate (hsv2rgb.cpp 523-704), used by execStringsFlame. */
private fun lightRgb2hsvApproximate(rgb: CRGB): CHSV {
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
        s = 255 - lightSqrt16((255 - s) * 256)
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
        if (v != 255) v = lightSqrt16(v * 256)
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
