package lamp.core.sim.effects

import lamp.core.sim.*

// ============================================================================
// Effects 56..63: comets / noise streams.
// Ported line-by-line from gunner47_v2.87in1/effects.ino:
//   56 RainbowCometRoutine (2905-2928)  -> Sim056_CometRainbow
//   57 ColorCometRoutine   (2931-2956)  -> Sim057_CometColor
//   58 MultipleStream      (2682-2736)  -> Sim058_CometTwo
//   59 MultipleStream2     (2738-2796)  -> Sim059_CometThree
//   61 MultipleStream3     (2798-2820)  -> Sim061_Firefly
//   62 MultipleStream5     (2822-2846)  -> Sim062_FireflyTop
//   63 MultipleStream8     (2865-2900)  -> Sim063_Snake
// ============================================================================

// Кометы обычные
class Sim056_CometRainbow : EffectBase(56) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        dimAll(254) // < -- затухание эффекта для последующего кадра
        // SIMPLIFIED: guard against division by zero when scale == 0 (firmware divides by modes[currentMode].Scale)
        val theta = if (scale == 0) 0 else ((((millis() / scale) * 2) and 0xFFL).toInt())
        val eNsColor = CRGB(CHSV(theta, 255, 255))
        leds[XY(CENTER_X_MINOR, CENTER_Y_MINOR)] += eNsColor
        leds[XY(CENTER_X_MINOR + 1, CENTER_Y_MINOR)] += eNsColor
        leds[XY(CENTER_X_MINOR, CENTER_Y_MINOR + 1)] += eNsColor
        leds[XY(CENTER_X_MINOR + 1, CENTER_Y_MINOR + 1)] += eNsColor

        // Noise
        noise32_x[0] += 1500L
        noise32_y[0] += 1500L
        noise32_z[0] += 1500L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        MoveFractionalNoiseX(WIDTH / 2 - 1)
        MoveFractionalNoiseY(HEIGHT / 2 - 1)
    }
}

// Кометы белые и одноцветные
class Sim057_CometColor : EffectBase(57) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        dimAll(254) // < -- затухание эффекта для последующего кадра
        var eNsColor = CRGB.WHITE

        if (scale < 100) eNsColor = CRGB(CHSV(((scale * 2.57).toInt()) and 0xFF, 255, 255)) // 2.57 вместо 2.55, потому что при 100 будет белый цвет
        leds[XY(CENTER_X_MINOR, CENTER_Y_MINOR)] += eNsColor
        leds[XY(CENTER_X_MINOR + 1, CENTER_Y_MINOR)] += eNsColor
        leds[XY(CENTER_X_MINOR, CENTER_Y_MINOR + 1)] += eNsColor
        leds[XY(CENTER_X_MINOR + 1, CENTER_Y_MINOR + 1)] += eNsColor

        // Noise
        noise32_x[0] += 1500L
        noise32_y[0] += 1500L
        noise32_z[0] += 1500L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        MoveFractionalNoiseX(WIDTH / 2 - 1)
        MoveFractionalNoiseY(HEIGHT / 2 - 1)
    }
}

// NoiseSmearing(by StefanPetrick) Effect mod for GyverLamp by PalPalych
// 2 comets
class Sim058_CometTwo : EffectBase(58) {
    override fun draw() {
        if (loadingFlag) {
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation;
            // the firmware's non-random branch (fixed hues) is used
            hue = 0 // 0xFF0000
            hue2 = 43 // 0xFFFF00

            loadingFlag = false
            trackingObjectState[0] = WIDTH / 8
            trackingObjectState[1] = HEIGHT / 8
            trackingObjectShift[0] = 255f / (WIDTH - 1f - trackingObjectState[0] - trackingObjectState[0])
            trackingObjectShift[1] = 255f / (HEIGHT - 1f - trackingObjectState[1] - trackingObjectState[1])
            trackingObjectState[2] = WIDTH / 4
            trackingObjectState[3] = HEIGHT / 4
            trackingObjectShift[2] = 255f / (WIDTH - 1f - trackingObjectState[2] - trackingObjectState[2])
            trackingObjectShift[3] = 255f / (HEIGHT - 1f - trackingObjectState[3] - trackingObjectState[3])
        }

        //dimAll(192); // < -- затухание эффекта для последующего кадрв
        dimAll((255 - scale * 2) and 0xFF)

        // gelb im Kreis
        var xx = (((trackingObjectState[0] + sin8(((millis() / 10) and 0xFFL).toInt()) / trackingObjectShift[0]).toInt()) and 0xFF)
        var yy = (((trackingObjectState[1] + cos8(((millis() / 10) and 0xFFL).toInt()) / trackingObjectShift[1]).toInt()) and 0xFF)
        if (xx < WIDTH && yy < HEIGHT)
            leds[XY(xx, yy)] = CRGB(CHSV(hue2, 255, 255)) // 0xFFFF00

        // rot in einer Acht
        xx = (((trackingObjectState[2] + sin8(((millis() / 46) and 0xFFL).toInt()) / trackingObjectShift[2]).toInt()) and 0xFF)
        yy = (((trackingObjectState[3] + cos8(((millis() / 15) and 0xFFL).toInt()) / trackingObjectShift[3]).toInt()) and 0xFF)
        if (xx < WIDTH && yy < HEIGHT)
            leds[XY(xx, yy)] = CRGB(CHSV(hue, 255, 255)) // 0xFF0000

        // Noise
        noise32_x[0] += 3000L
        noise32_y[0] += 3000L
        noise32_z[0] += 3000L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        MoveFractionalNoiseX(3, 0.33f)
        MoveFractionalNoiseY(3)
    }
}

// 3 comets
class Sim059_CometThree : EffectBase(59) {
    override fun draw() {
        if (loadingFlag) {
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation;
            // the firmware's non-random branch (fixed hues) is used
            hue = 0 // 0xFF0000
            hue2 = 43 // 0xFFFF00
            deltaHue = 171 // 0x0000FF

            loadingFlag = false
            trackingObjectState[0] = WIDTH / 8
            trackingObjectState[1] = HEIGHT / 8
            trackingObjectShift[0] = 255f / (WIDTH - 1f - trackingObjectState[0] - trackingObjectState[0])
            trackingObjectShift[1] = 255f / (HEIGHT - 1f - trackingObjectState[1] - trackingObjectState[1])
            trackingObjectState[2] = WIDTH / 4
            trackingObjectState[3] = HEIGHT / 4
            trackingObjectShift[2] = 255f / (WIDTH - 1f - trackingObjectState[2] - trackingObjectState[2])
            trackingObjectShift[3] = 255f / (HEIGHT - 1f - trackingObjectState[3] - trackingObjectState[3])
        }
        //dimAll(220); // < -- затухание эффекта для последующего кадрв
        dimAll((255 - scale * 2) and 0xFF)

        var xx = (((trackingObjectState[0] + sin8(((millis() / 10) and 0xFFL).toInt()) / trackingObjectShift[0]).toInt()) and 0xFF)
        var yy = (((trackingObjectState[1] + cos8(((millis() / 9) and 0xFFL).toInt()) / trackingObjectShift[1]).toInt()) and 0xFF)
        if (xx < WIDTH && yy < HEIGHT)
            leds[XY(xx, yy)] += CHSV(deltaHue, 255, 255) // 0x0000FF

        xx = (((trackingObjectState[2] + sin8(((millis() / 10) and 0xFFL).toInt()) / trackingObjectShift[2]).toInt()) and 0xFF)
        yy = (((trackingObjectState[3] + cos8(((millis() / 7) and 0xFFL).toInt()) / trackingObjectShift[3]).toInt()) and 0xFF)
        if (xx < WIDTH && yy < HEIGHT)
            leds[XY(xx, yy)] += CHSV(hue, 255, 255) // 0xFF0000
        leds[XY(CENTER_X_MINOR, CENTER_Y_MINOR)] += CHSV(hue2, 255, 255) // 0xFFFF00

        noise32_x[0] += 3000L
        noise32_y[0] += 3000L
        noise32_z[0] += 3000L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        MoveFractionalNoiseX(2)
        MoveFractionalNoiseY(2, 0.33f)
    }
}

// Fireline
class Sim061_Firefly : EffectBase(61) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        blurScreen(20) // без размытия как-то пиксельно, по-моему...
        //dimAll(160); // < -- затухание эффекта для последующего кадров
        dimAll((255 - scale * 2) and 0xFF)
        for (i in 1 until WIDTH step 3) {
            leds[XY(i, CENTER_Y_MINOR)] += CHSV((i * 2) and 0xFF, 255, 255)
        }
        // Noise
        noise32_x[0] += 3000L
        noise32_y[0] += 3000L
        noise32_z[0] += 3000L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        MoveFractionalNoiseY(3)
        MoveFractionalNoiseX(3)
    }
}

// Fractorial Fire
class Sim062_FireflyTop : EffectBase(62) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        blurScreen(20) // без размытия как-то пиксельно, по-моему...
        //dimAll(140); // < -- затухание эффекта для последующего кадрв
        dimAll((255 - scale * 2) and 0xFF)
        for (i in 1 until WIDTH step 2) {
            leds[XY(i, HEIGHT - 1)] += CHSV((i * 2) and 0xFF, 255, 255)
        }
        // Noise
        noise32_x[0] += 3000L
        noise32_y[0] += 3000L
        noise32_z[0] += 3000L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)
        //MoveX(1);
        //MoveY(1);
        MoveFractionalNoiseY(2, 1f)
        MoveFractionalNoiseX(2)
    }
}

// Windows ))
class Sim063_Snake : EffectBase(63) {
    override fun draw() {
        // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / selectedSettings branch (setModeSettings) is not applicable in the simulation
        if (loadingFlag) {
            loadingFlag = false
            if (scale > 1)
                hue = (((scale - 2) * 2.6).toInt()) and 0xFF
            else
                hue = random8()
        }
        if (scale <= 1)
            hue = (hue + 1) and 0xFF
        dimAll(96) // < -- затухание эффекта для последующего кадра на 96/255*100=37%
        //dimAll(255U - modes[currentMode].Scale * 2); // так какая-то хрень получается
        for (y in 2 until HEIGHT - 1 step 5) {
            for (x in 2 until WIDTH - 1 step 5) {
                leds[XY(x, y)] += CHSV((x * y + hue) and 0xFF, 255, 255)
                leds[XY(x + 1, y)] += CHSV(((x + 4) * y + hue) and 0xFF, 255, 255)
                leds[XY(x, y + 1)] += CHSV((x * (y + 4) + hue) and 0xFF, 255, 255)
                leds[XY(x + 1, y + 1)] += CHSV(((x + 4) * (y + 4) + hue) and 0xFF, 255, 255)
            }
        }
        // Noise
        noise32_x[0] += 3000L
        noise32_y[0] += 3000L
        noise32_z[0] += 3000L
        scale32_x[0] = 8000L
        scale32_y[0] = 8000L
        FillNoise(0)

        MoveFractionalNoiseX(3)
        MoveFractionalNoiseY(3)
    }
}
