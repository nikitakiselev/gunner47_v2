package lamp.core.sim.effects

import lamp.core.sim.*

/*
 * EffectsRingsCube.kt — port of gunner47 v2 firmware effects.ino:
 *   ID 71  ringsRoutine   (effects.ino 5054-5143)  Sim071_Rings   «Кодовый замок»
 *   ID 72  cube2dRoutine  (effects.ino 5162-5446)  Sim072_Cube2D  «Кубик Рубика»
 *
 * Shared globals used (fields of EffectBase):
 *   rings: deltaHue2, deltaHue, hue, hue2, noise3d[0][0][*], shiftHue, shiftValue, step, deltaValue
 *   cube2d: noise3d[0][*][*], hue2, step, deltaValue, deltaHue, deltaHue2
 * File-scope statics of cube2dRoutine (razmerX..krutimVertikalno) are private fields of Sim072_Cube2D.
 */

/** effects.ino 5148: `#define PAUSE_MAX 7` */
private const val PAUSE_MAX = 7

private fun CRGB.setFrom(o: CRGB) {
    setRGB(o.r, o.g, o.b)
}

// =====================================================================================
// ID 71 — ringsRoutine (effects.ino 5054-5143)
// =====================================================================================

class Sim071_Rings : EffectBase(71) {
    override fun draw() {
        var h: Int
        var x: Int
        var y: Int

        if (loadingFlag) {
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / RANDOM_SETTINGS_IN_CYCLE_MODE not present (selectedSettings branch omitted)
            loadingFlag = false
            setCurrentPalette()

            // deltaHue2 = (modes[currentMode].Scale - 1U) % 11U + 1U; // толщина кольца от 1 до 11
            deltaHue2 = ((scale - 1) and 0xFF) % 11 + 1
            // deltaHue = HEIGHT / deltaHue2 + ((HEIGHT % deltaHue2 == 0U) ? 0U : 1U);
            deltaHue = HEIGHT / deltaHue2 + (if (HEIGHT % deltaHue2 == 0) 0 else 1)
            // hue2 = deltaHue2 - (deltaHue2 * deltaHue - HEIGHT) / 2U;
            hue2 = deltaHue2 - (deltaHue2 * deltaHue - HEIGHT) / 2
            // hue = HEIGHT - hue2 - (deltaHue - 2U) * deltaHue2;
            hue = HEIGHT - hue2 - (deltaHue - 2) * deltaHue2
            for (i in 0 until deltaHue) {
                noise3d[0][0][i] = random8(257 - WIDTH / 2)
                shiftHue[i] = random8()
                shiftValue[i] = 0
                step = 0
                deltaValue = random8(deltaHue)
            }
        }
        for (i in 0 until deltaHue) {
            if (i != deltaValue) { // если это не активное кольцо
                h = shiftHue[i] and 0x0F // сдвигаем оттенок внутри кольца
                if (h > 8)
                    noise3d[0][0][i] = (noise3d[0][0][i] - 1) and 0xFF
                else
                    noise3d[0][0][i] = (noise3d[0][0][i] + 1) and 0xFF
            } else {
                if (step == 0) { // если сдвиг активного кольца завершён, выбираем следующее
                    deltaValue = random8(deltaHue)
                    do {
                        step = (WIDTH - 3 - random8((WIDTH - 3) * 2)) and 0xFF
                    } while (step < WIDTH / 5 || step > 255 - WIDTH / 5)
                } else {
                    if (step > 127) {
                        step = (step + 1) and 0xFF
                        shiftValue[i] = (shiftValue[i] + 1) % WIDTH
                    } else {
                        step = (step - 1) and 0xFF
                        shiftValue[i] = (shiftValue[i] - 1 + WIDTH) % WIDTH
                    }
                }
            }
            // отрисовываем кольца
            h = (shiftHue[i] shr 4) and 0x0F // берём шаг для градиента внутри кольца
            if (h > 8)
                h = (7 - h) and 0xFF
            for (j in 0 until (if (i == 0) hue else if (i == deltaHue - 1) hue2 else deltaHue2)) {
                y = (i * deltaHue2 + j - (if (i == 0) 0 else deltaHue2 - hue)) and 0xFF
                for (k in 0 until WIDTH / 2) { // полукольцо
                    x = (shiftValue[i] + k) % WIDTH // первая половина кольца
                    leds[XY(x, y)].setFrom(ColorFromPalette(curPalette, noise3d[0][0][i] + k * h))
                    x = (WIDTH - 1 + shiftValue[i] - k) % WIDTH // вторая половина кольца (зеркальная первой)
                    leds[XY(x, y)].setFrom(ColorFromPalette(curPalette, noise3d[0][0][i] + k * h))
                }
                if ((WIDTH and 1) != 0) { // если число пикселей по ширине матрицы нечётное
                    x = (shiftValue[i] + WIDTH / 2) % WIDTH
                    leds[XY(x, y)].setFrom(ColorFromPalette(curPalette, noise3d[0][0][i] + WIDTH / 2 * h))
                }
            }
        }
    }
}

// =====================================================================================
// ID 72 — cube2dRoutine (effects.ino 5162-5446)
// =====================================================================================

class Sim072_Cube2D : EffectBase(72) {
    // effects.ino 5155-5160 file-scope statics
    private var razmerX = 0
    private var razmerY = 0
    private var shtukX = 0
    private var shtukY = 0
    private var poleX = 0
    private var poleY = 0
    private var globalShiftX = 0
    private var globalShiftY = 0
    private var seamlessX = false
    private var krutimVertikalno = false

    override fun draw() {
        var x: Int
        var y: Int
        var anim0: Int
        var shift: Int
        var kudaVse: Int
        var color: CRGB
        var color2: CRGB

        if (loadingFlag) {
            // SIMPLIFIED: USE_RANDOM_SETS_IN_APP / RANDOM_SETTINGS_IN_CYCLE_MODE not present (selectedSettings branch omitted)
            loadingFlag = false
            setCurrentPalette()
            clear() // FastLED.clear()

            // razmerX = (modes[currentMode].Scale - 1U) % 11U + 1U; // размер ячейки от 1 до 11
            razmerX = ((scale - 1) and 0xFF) % 11 + 1
            razmerY = razmerX
            if ((speed and 0x01) != 0)
                razmerY = ((razmerY shl 1) + 1) and 0xFF

            shtukY = HEIGHT / (razmerY + 1)
            if (shtukY < 2)
                shtukY = 2
            y = HEIGHT / shtukY - 1
            if (razmerY > y)
                razmerY = y
            poleY = (razmerY + 1) * shtukY
            shtukX = WIDTH / (razmerX + 1)
            if (shtukX < 2)
                shtukX = 2
            x = WIDTH / shtukX - 1
            if (razmerX > x)
                razmerX = x
            poleX = (razmerX + 1) * shtukX
            seamlessX = poleX == WIDTH
            deltaHue = 0
            deltaHue2 = 0
            globalShiftX = 0
            globalShiftY = 0

            for (j in 0 until shtukY) {
                y = j * (razmerY + 1)
                for (i in 0 until shtukX) {
                    x = i * (razmerX + 1)
                    if (scale == 100)
                        color = CRGB(CHSV(45, 0, 128 + random8(128)))
                    else
                        color = ColorFromPalette(curPalette, random8())
                    for (k in 0 until razmerY)
                        for (m in 0 until razmerX)
                            leds[XY(x + m, y + k)].setFrom(color)
                }
            }
            step = 4 // текущий шаг сдвига первоначально с перебором
            deltaValue = 4 // всего шагов сдвига
            hue2 = 0 // осталось шагов паузы
        }

        // двигаем, что получилось...
        if (hue2 == 0 && step < deltaValue) { // если пауза закончилась, а цикл вращения ещё не завершён
            step++
            if (krutimVertikalno) {
                for (i in 0 until shtukX) {
                    x = (deltaHue + i * (razmerX + 1)) % WIDTH
                    if (noise3d[0][i][0] > 0) { // в нулевой ячейке храним оставшееся количество ходов прокрутки
                        noise3d[0][i][0] = (noise3d[0][i][0] - 1) and 0xFF
                        shift = noise3d[0][i][1] - 1 // в первой ячейке храним направление прокрутки

                        if (globalShiftY == 0)
                            anim0 = if (deltaHue2 == 0) 0 else deltaHue2 - 1
                        else if (globalShiftY > 0)
                            anim0 = deltaHue2
                        else
                            anim0 = deltaHue2 - 1

                        if (shift < 0) { // если крутим столбец вниз
                            color = CRGB(leds[XY(x, anim0)]) // берём цвет от нижней строчки
                            for (k in anim0 until anim0 + poleY - 1) {
                                color2 = CRGB(leds[XY(x, k + 1)]) // берём цвет от строчки над нашей
                                for (m in x until x + razmerX)
                                    leds[XY(m % WIDTH, k)].setFrom(color2) // копируем его на всю нашу строку
                            }
                            for (m in x until x + razmerX)
                                leds[XY(m % WIDTH, anim0 + poleY - 1)].setFrom(color) // цвет нижней строчки на всю верхнюю
                        } else if (shift > 0) { // если крутим столбец вверх
                            color = CRGB(leds[XY(x, anim0 + poleY - 1)]) // берём цвет от верхней строчки
                            for (k in (anim0 + poleY - 1) downTo (anim0 + 1)) {
                                color2 = CRGB(leds[XY(x, k - 1)]) // берём цвет от строчки под нашей
                                for (m in x until x + razmerX)
                                    leds[XY(m % WIDTH, k)].setFrom(color2) // копируем его на всю нашу строку
                            }
                            for (m in x until x + razmerX)
                                leds[XY(m % WIDTH, anim0)].setFrom(color) // цвет верхней строчки на всю нижнюю
                        }
                    }
                }
            } else {
                for (j in 0 until shtukY) {
                    y = deltaHue2 + j * (razmerY + 1)
                    if (noise3d[0][0][j] > 0) { // в нулевой ячейке храним оставшееся количество ходов прокрутки
                        noise3d[0][0][j] = (noise3d[0][0][j] - 1) and 0xFF
                        shift = noise3d[0][1][j] - 1 // в первой ячейке храним направление прокрутки

                        if (seamlessX)
                            anim0 = 0
                        else if (globalShiftX == 0)
                            anim0 = if (deltaHue == 0) 0 else deltaHue - 1
                        else if (globalShiftX > 0)
                            anim0 = deltaHue
                        else
                            anim0 = deltaHue - 1

                        if (shift < 0) { // если крутим строку влево
                            color = CRGB(leds[XY(anim0, y)]) // берём цвет от левой колонки (левого пикселя)
                            for (k in anim0 until anim0 + poleX - 1) {
                                color2 = CRGB(leds[XY(k + 1, y)]) // берём цвет от колонки (пикселя) правее
                                for (m in y until y + razmerY)
                                    leds[XY(k, m)].setFrom(color2) // копируем его на всю нашу колонку
                            }
                            for (m in y until y + razmerY)
                                leds[XY(anim0 + poleX - 1, m)].setFrom(color) // цвет левой колонки на всю правую
                        } else if (shift > 0) { // если крутим столбец вверх
                            color = CRGB(leds[XY(anim0 + poleX - 1, y)]) // берём цвет от правой колонки
                            for (k in (anim0 + poleX - 1) downTo (anim0 + 1)) {
                                color2 = CRGB(leds[XY(k - 1, y)]) // берём цвет от колонки левее
                                for (m in y until y + razmerY)
                                    leds[XY(k, m)].setFrom(color2) // копируем его на всю нашу колонку
                            }
                            for (m in y until y + razmerY)
                                leds[XY(anim0, m)].setFrom(color) // цвет правой колонки на всю левую
                        }
                    }
                }
            }
        } else if (hue2 != 0) { // пропускаем кадры после прокрутки кубика (делаем паузу)
            hue2 = (hue2 - 1) and 0xFF
        }

        if (step >= deltaValue) { // если цикл вращения завершён, меняем местами соответствующие ячейки и точку первой ячейки
            step = 0
            hue2 = PAUSE_MAX
            // если часть ячеек двигалась на 1 пиксель, пододвигаем глобальные координаты начала
            deltaHue2 = (deltaHue2 + globalShiftY) and 0xFF
            globalShiftY = 0
            deltaHue = (WIDTH + deltaHue + globalShiftX) % WIDTH
            globalShiftX = 0

            // пришла пора выбрать следующие параметры вращения
            kudaVse = 0
            krutimVertikalno = random8(2) != 0
            if (krutimVertikalno) { // идём по горизонтали, крутим по вертикали (столбцы двигаются)
                for (i in 0 until shtukX) {
                    noise3d[0][i][1] = random8(3)
                    shift = noise3d[0][i][1] - 1 // в первой ячейке храним направление прокрутки
                    if (kudaVse == 0)
                        kudaVse = shift
                    else if (shift != 0 && kudaVse != shift)
                        kudaVse = 50
                }
                deltaValue = razmerY + (if (deltaHue2 - kudaVse >= 0 && deltaHue2 - kudaVse + poleY < HEIGHT) random8(2) else 1)

                if (deltaValue == razmerY) { // kudaVse было = (-1, 0, +1) - двигаем весь куб на 1 пиксель
                    globalShiftY = 1 - kudaVse // временно на единичку больше, чем надо
                    for (i in 0 until shtukX)
                        if (noise3d[0][i][1] == 1) { // если ячейка никуда не планировала двигаться
                            noise3d[0][i][1] = globalShiftY and 0xFF
                            noise3d[0][i][0] = 1 // в нулевой ячейке храним количество ходов сдвига
                        } else
                            noise3d[0][i][0] = deltaValue // в нулевой ячейке храним количество ходов сдвига
                    globalShiftY--
                } else {
                    x = 0
                    for (i in 0 until shtukX)
                        if (noise3d[0][i][1] != 1) {
                            y = random8(shtukY)
                            if (y > x)
                                x = y
                            noise3d[0][i][0] = (deltaValue * (x + 1)) and 0xFF // в нулевой ячейке храним количество ходов сдвига
                        }
                    deltaValue = (deltaValue * (x + 1)) and 0xFF
                }
            } else { // идём по вертикали, крутим по горизонтали (строки двигаются)
                for (j in 0 until shtukY) {
                    noise3d[0][1][j] = random8(3)
                    shift = noise3d[0][1][j] - 1 // в первой ячейке храним направление прокрутки
                    if (kudaVse == 0)
                        kudaVse = shift
                    else if (shift != 0 && kudaVse != shift)
                        kudaVse = 50
                }
                if (seamlessX)
                    deltaValue = razmerX + (if (kudaVse < 50) random8(2) else 1)
                else
                    deltaValue = razmerX + (if (deltaHue - kudaVse >= 0 && deltaHue - kudaVse + poleX < WIDTH) random8(2) else 1)

                if (deltaValue == razmerX) { // kudaVse было = (-1, 0, +1) - двигаем весь куб на 1 пиксель
                    globalShiftX = 1 - kudaVse // временно на единичку больше, чем надо
                    for (j in 0 until shtukY)
                        if (noise3d[0][1][j] == 1) { // если ячейка никуда не планировала двигаться
                            noise3d[0][1][j] = globalShiftX and 0xFF
                            noise3d[0][0][j] = 1 // в нулевой ячейке храним количество ходов сдвига
                        } else
                            noise3d[0][0][j] = deltaValue // в нулевой ячейке храним количество ходов сдвига
                    globalShiftX--
                } else {
                    y = 0
                    for (j in 0 until shtukY)
                        if (noise3d[0][1][j] != 1) {
                            x = random8(shtukX)
                            if (x > y)
                                y = x
                            noise3d[0][0][j] = (deltaValue * (x + 1)) and 0xFF // в нулевой ячейке храним количество ходов сдвига
                        }
                    deltaValue = (deltaValue * (y + 1)) and 0xFF
                }
            }
        }
    }
}
