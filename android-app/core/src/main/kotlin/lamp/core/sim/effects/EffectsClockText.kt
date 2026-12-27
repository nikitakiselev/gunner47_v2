package lamp.core.sim.effects

import lamp.core.sim.*

// =====================================================================================================
// ID 85 — clockRoutine (effects.ino 5448-5596), 16x16 matrix configuration:
//   CLOCK_SAVE_MODE defined, CLOCK_BLINKING defined (HEIGHT=16 > 12), HEIGHT > 10 branch.
// =====================================================================================================

/** clockFont3x5[10][3] from effects.ino (digits mirrored and lying on their left side). */
private val CLOCK_FONT_3X5: Array<IntArray> = arrayOf(
    intArrayOf(0b11111, 0b10001, 0b11111),
    intArrayOf(0b01001, 0b11111, 0b00001),
    intArrayOf(0b10011, 0b10101, 0b01001),
    intArrayOf(0b10001, 0b10101, 0b01010),
    intArrayOf(0b11100, 0b00100, 0b11111),
    intArrayOf(0b11101, 0b10101, 0b10010),
    intArrayOf(0b01111, 0b10101, 0b10111),
    intArrayOf(0b10011, 0b10100, 0b11000),
    intArrayOf(0b11111, 0b10101, 0b11111),
    intArrayOf(0b11101, 0b10101, 0b11110),
)

class Sim085_Clock : EffectBase(85) {
    // The UI supplies device-local time. Standalone replays retain their deterministic epoch.
    internal var localSecondOfDay: Int? = null
    private var poleX: Int = 0
    private var poleY: Int = 0

    private fun drawDig3x5(x: Int, y: Int, num: Int, color: CRGB) {
        for (i in 0 until 3) {
            val m = CLOCK_FONT_3X5[num][i]
            for (j in 0 until 5) {
                if (((m shr j) and 0x01) != 0) {
                    drawPixelXY((x + i) % WIDTH, (y + j) % HEIGHT, color)
                }
            }
        }
    }

    override fun draw() {
        if (loadingFlag) {
            // NOTE: firmware's USE_RANDOM_SETS_IN_APP / RANDOM_SETTINGS_IN_CYCLE_MODE block
            // (setModeSettings(random8(20) ? 7U+random8(86U) : 100U, speed)) is compile-time disabled.
            loadingFlag = false
            poleX = ((speed - 1) and 0xFF) % WIDTH
            // CLOCK_BLINKING defined && HEIGHT > 13: (speed - 1U) / WIDTH % (HEIGHT - 13U)
            poleY = (((speed - 1) and 0xFF) / WIDTH) % (HEIGHT - 13)
            hue2 = 255                       // minute currently shown (initially out-of-range value)
            deltaHue2 = 0                    // brightness of the blinking dots
            deltaValue = (scale * 2.55).toInt() and 0xFF   // selected digit hue
        }

        val currentLocalTime = localSecondOfDay?.toLong() ?: (12L * 3600L + millis() / 1000L)
        val hour = ((currentLocalTime / 3600L) % 24L).toInt()
        val minute = ((currentLocalTime / 60L) % 60L).toInt()

        if (minute != hue2 || hour != hue) {
            // CLOCK_SAVE_MODE && CLOCK_BLINKING && HEIGHT > 13
            poleY = (poleY + 1) % (HEIGHT - 13)
            step = 1
            hue = hour
            hue2 = minute
        }
        if (step > 0) { // digits on the clock are redrawn here
            step--
            val sat = if (scale == 100) 0 else 255

            clear()
            // draw digits (CLOCK_BLINKING, HEIGHT > 11)
            drawDig3x5(poleX, poleY + 8, hue / 10 % 10, CRGB(CHSV(deltaValue, sat, 255)))
            drawDig3x5((poleX + 4) % WIDTH, poleY + 8, hue % 10, CRGB(CHSV(deltaValue, sat, 255)))
            drawDig3x5(poleX, poleY, hue2 / 10 % 10, CRGB(CHSV(deltaValue, sat, 255)))
            drawDig3x5((poleX + 4) % WIDTH, poleY, hue2 % 10, CRGB(CHSV(deltaValue, sat, 255)))
        }

        // CLOCK_BLINKING: blinking dots
        if ((deltaHue2 and 0x01) != 0) {
            deltaHue2 = (deltaHue2 - (if (deltaHue2 > 15) 16 else 15)) and 0xFF
        } else {
            deltaHue2 = (deltaHue2 + (if (deltaHue2 < 240) 16 else 15)) and 0xFF
        }
        val dotSat = if (scale == 100) 0 else 255
        drawPixelXY((poleX + 2) % WIDTH, poleY + 6, CHSV(deltaValue, dotSat, deltaHue2))
        drawPixelXY((poleX + 4) % WIDTH, poleY + 6, CHSV(deltaValue, dotSat, deltaHue2))
    }
}

// =====================================================================================================
// ID 86 — text_running (effects.ino 3740-3754) + runningText.ino (fillString, drawLetter, getFont)
// =====================================================================================================

class Sim086_RunningText : EffectBase(86) {
    private companion object {
        const val TEXT_DIRECTION = true          // TEXT_DIRECTION (1U): horizontal
        const val MIRR_V = false                 // MIRR_V (0U)
        const val MIRR_H = false                 // MIRR_H (0U)
        const val TEXT_HEIGHT = 2                // TEXT_HEIGHT (2U): text row from the bottom
        const val LET_WIDTH = 5                  // LET_WIDTH (5U)
        const val LET_HEIGHT = 8                 // LET_HEIGHT (8U)
        const val SPACE = 1                      // SPACE (1U)
        const val RUNNING_TEXT_DEFAULT = "Датути"
    }

    private var textTicker: String = RUNNING_TEXT_DEFAULT
    private var offset: Int = WIDTH              // int16_t offset = WIDTH;
    private var scrollTimer: Long = 0L           // uint32_t scrollTimer = 0LL;

    internal fun setPreviewText(value: String?) {
        val next = value ?: RUNNING_TEXT_DEFAULT
        if (textTicker == next) return
        textTicker = next
        offset = WIDTH
        scrollTimer = millis()
        clear()
    }

    private fun fillString(text: String, letterColor: CRGB, itsText: Boolean): Boolean {
        if (text.isEmpty()) return true
        if (loadingFlag && !itsText) {
            offset = WIDTH                     // rewind to the right edge
            loadingFlag = false
        }

        if (millis() - scrollTimer >= speed) {
            scrollTimer = millis()
            clear()                            // FastLED.clear();
            val bytes = text.toByteArray(Charsets.UTF_8)
            var i = 0
            var j = 0
            while (i < bytes.size && bytes[i].toInt() != 0) {
                val c = bytes[i].toInt() and 0xFF
                if (c > 191) {                 // UTF-8 lead byte: skip it, draw the next (continuation) byte
                    i++
                } else {
                    // drawLetter(text[i], offset + j * (LET_WIDTH + SPACE), letterColor)
                    // the second parameter is int8_t in firmware -> wrap the sum to a signed byte
                    val letterOffset = (offset + j * (LET_WIDTH + SPACE)).toByte().toInt()
                    drawLetter(c, letterOffset, letterColor)
                    i++
                    j++
                }
            }

            offset--
            if (offset < -j * (LET_WIDTH + SPACE)) {   // the string has run off the screen
                offset = WIDTH + 3
                return true
            }
            // FastLED.show(); omitted
        }

        return false
    }

    private fun drawLetter(letter: Int, offset: Int, letterColor: CRGB) {
        var startPos = 0
        var finishPos = LET_WIDTH

        if (offset < -LET_WIDTH || offset > WIDTH) {
            return
        }
        if (offset < 0) {
            startPos = -offset
        }
        if (offset > WIDTH - LET_WIDTH) {
            finishPos = WIDTH - offset
        }
        for (i in startPos until finishPos) {
            val thisByte = if (MIRR_V) getFont(letter, LET_WIDTH - 1 - i) else getFont(letter, i)

            for (j in 0 until LET_HEIGHT) {
                val thisBit = if (MIRR_H) {
                    (thisByte and (1 shl j)) != 0
                } else {
                    (thisByte and (1 shl (LET_HEIGHT - 1 - j))) != 0
                }

                // draw the column (i - horizontal position, j - vertical)
                if (TEXT_DIRECTION) {
                    if (thisBit) {
                        drawPixelXY(offset + i, TEXT_HEIGHT + j, letterColor)
                    } else {
                        drawPixelXY(offset + i, TEXT_HEIGHT + j, 0x000000)
                    }
                } else {
                    if (thisBit) {
                        drawPixelXY(i, offset + TEXT_HEIGHT + j, letterColor)
                    } else {
                        drawPixelXY(i, offset + TEXT_HEIGHT + j, 0x000000)
                    }
                }
            }
        }
    }

    override fun draw() {
        // text_running(): while (!fillString(TextTicker, CHSV(Scale * 2.55, 255U, 255U), true) && currentMode == EFF_TEXT)
        //   { parseUDP(); buttonTick(); }
        // SIMPLIFIED: the firmware blocks in that while-loop until the string runs off the screen;
        // in the simulation one fillString() step is performed per frame (parseUDP/buttonTick are UI-side).
        val letterColor = CRGB(CHSV((scale * 2.55).toInt() and 0xFF, 255, 255))
        fillString(textTicker, letterColor, true)
    }
}
