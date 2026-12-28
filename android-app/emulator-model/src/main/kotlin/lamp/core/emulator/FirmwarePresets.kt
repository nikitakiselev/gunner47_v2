package lamp.core.emulator

import lamp.core.catalog.Defaults
import lamp.core.protocol.EffectSetting
import java.util.Random

/**
 * Supported random scale/speed choices from the selectedSettings branches in
 * effects.ino and noiseEffects.ino (dispatch order: effectTicker.ino, 87-in-1).
 * This models protocol-visible fields, not FastLED's RNG state inside the renderer.
 * Each inclusive interval represents base + random8(count).
 */
internal class FirmwarePresets(private val rng: Random) {
    private fun draw(n: Int) = rng.nextInt(n)
    private fun pick(lo: Int, hi: Int) = lo + draw(hi - lo + 1)
    private fun oneIn(n: Int) = draw(n) == 0
    private fun squared(n: Int) = draw(n).let { it * it }
    private fun palette(n: Int) = draw(n).let { if (it > 1) it + 3 else it }
    private fun after(v: Int, threshold: Int, gap: Int) = if (v > threshold) v + gap else v

    fun next(id: Int, old: EffectSetting): EffectSetting {
        // Each branch yields scale then speed; brightness belongs to the user.
        val (scale, speed) = when (id) {
            0 -> pick(11, 93) to 1 + 16 * draw(16)
            1 -> pick(1, 100) to pick(96, 255)
            2 -> pick(1, 255) to pick(210, 255)
            3 -> 30 + squared(9) to pick(20, 60)
            4 -> pick(15, 50) to pick(1, 10)
            5 -> 10 + squared(9) to pick(5, 20)
            6 -> 20 + squared(10) to pick(1, 27)
            7 -> 20 + squared(10) to pick(1, 23)
            8 -> pick(8, 24) to pick(1, 9)
            9 -> pick(12, 27) to pick(1, 9)
            10 -> pick(70, 100) to pick(2, 25)
            11 -> pick(6, 30) to pick(4, 11)
            12 -> pick(26, 57) to if (oneIn(3)) {
                if (oneIn(4)) 127 else 255
            } else (if (oneIn(4)) 0 else 127) + pick(9, 20)
            13 -> draw(9) * 11 + pick(3, 11) to if (oneIn(4)) 255 else pick(3, 28)
            14 -> draw(9) * 11 + pick(3, 11) to 5 + 2 * draw(67) + (if (oneIn(4)) 1 else 0)
            15 -> after(after(draw(6), 1, 1), 3, 1) * 11 + 3 to if (oneIn(10)) 255 else pick(2, 27)
            16 -> pick(1, 100) to pick(35, 134)
            17 -> draw(9) * 11 + pick(3, 11) to pick(1, 255)
            18 -> pick(1, 255) to pick(20, 255)
            19 -> after(pick(1, 89), 44, 11) to pick(42, 196)
            20 -> 100 to pick(1, 255)
            21 -> 1 to pick(1, 255)
            22 -> pick(1, 100) to pick(1, 200)
            23, 24 -> palette(5) * 11 + pick(2, 11) to pick(1, 255)
            25 -> pick(66, 148).let { s -> (if (s % 2 == 1) pick(65, 100) else pick(15, 40)) to s }
            26 -> (if (oneIn(21)) 100 else if (oneIn(3)) 1 else pick(2, 99)) to pick(20, 174)
            27 -> 8 + squared(8) to pick(20, 139)
            28 -> (if (oneIn(2)) pick(26, 80) else pick(11, 25)) to pick(1, 161)
            29 -> draw(8) * 11 + pick(6, 11) to pick(1, 255)
            30 -> pick(1, 100) to pick(4, 186)
            31 -> draw(8) * 11 + pick(1, 11) to pick(50, 170)
            32 -> (if (oneIn(3)) 100 else pick(1, 99)) to pick(1, 170)
            33 -> palette(5) * 11 + pick(3, 9) to pick(1, 180)
            34 -> (if (oneIn(30)) 100 else if (oneIn(3)) 1 else pick(2, 99)) to pick(50, 245)
            35 -> after(after(after(draw(28), 9, 21), 38, 7), 48, 44) to pick(30, 199)
            36 -> pick(27, 80) to pick(30, 199)
            37 -> (if (oneIn(30)) 100 else if (oneIn(40)) 1 else pick(2, 100)) to pick(12, 79)
            38 -> pick(1, 90) to pick(165, 230)
            39 -> after(pick(17, 71), 22, 28) to pick(185, 234)
            40 -> pick(1, 50) to pick(195, 238)
            41 -> pick(1, 100) to pick(195, 234)
            42 -> (if (oneIn(30)) 100 else pick(1, 100)) to pick(200, 234)
            43 -> (if (oneIn(30)) 100 else pick(1, 99)) to pick(221, 252)
            44 -> palette(5) * 11 + 3 to pick(221, 252)
            45 -> palette(6) * 11 + pick(2, 8) to pick(185, 232)
            46 -> (palette(6) * 11 + pick(4, 11)).let { if (it > 97) 94 else it } to pick(200, 245)
            47 -> (if (oneIn(7)) 100 else pick(46, 71)) to pick(195, 234)
            48 -> when (draw(3)) { 0 -> pick(16, 31); 1 -> 48; else -> pick(80, 83) } to pick(185, 224)
            49 -> pick(47, 74) to pick(201, 238)
            50, 51, 52 -> pick(1, 100) to pick(170, 231)
            53 -> when (draw(6)) { 0 -> 1; 1 -> 7; 2 -> 37; 3 -> 43; 4 -> pick(51, 99); else -> 100 } to pick(185, 224)
            54 -> pick(25, 100) to 185 + draw(30) * 2 + (if (oneIn(6)) 1 else 0)
            55 -> pick(14, 100) to pick(190, 229)
            56 -> pick(10, 100) to pick(185, 235)
            57 -> (if (oneIn(20)) 100 else pick(1, 99)) to pick(185, 235)
            58, 59 -> pick(1, 25) to pick(185, 220)
            60 -> after(draw(8), 3, 1) * 11 + pick(3, 11) to pick(180, 235)
            61, 62 -> pick(1, 26) to pick(180, 224)
            63 -> (if (oneIn(2)) pick(2, 100) else 1) to pick(155, 230)
            64 -> pick(4, 100) to pick(99, 223)
            65 -> draw(8) * 11 + pick(2, 10) to pick(180, 248)
            66 -> (if (oneIn(10)) 100 else pick(1, 99)) to pick(145, 200)
            67 -> 1 + squared(9) to pick(145, 200)
            68 -> when (draw(3)) {
                2 -> pick(4, 45) to pick(190, 230)
                1 -> pick(39, 46) to pick(185, 230)
                else -> pick(73, 82) to pick(150, 212)
            }
            69 -> palette(5) * 11 + pick(1, 4) to 220 + draw(17) * 2
            70 -> pick(1, 100) to pick(140, 239)
            71 -> pick(90, 95) to pick(175, 235)
            72 -> (draw(9) * 11 + draw(8)).let { if (it == 45) 100 else it } to pick(175, 240)
            73 -> (if (oneIn(2)) pick(9, 78) else pick(2, 8)) to pick(220, 241)
            74 -> (if (oneIn(2)) pick(17, 80) else pick(2, 16)) to pick(220, 241)
            75 -> pick(1, 255).let { if (it % 8 == 4) it - 1 else it } to pick(165, 240)
            76 -> (if (oneIn(10)) 1 else pick(2, 100)) to pick(185, 236)
            77 -> pick(88, 96) to pick(170, 205)
            78 -> pick(175, 213).let { s -> (if (s % 2 == 1) pick(50, 100) else pick(50, 73)) to s }
            79 -> draw(8) * 11 + pick(5, 11) to pick(185, 240)
            80 -> pick(14, 56) to pick(100, 180)
            81 -> pick(1, 100) to pick(190, 220)
            82 -> (after(draw(17), 2, 2) * 5.556 + 3).toInt().coerceAtMost(100) to pick(190, 245)
            83 -> pick(1, 100) to pick(230, 245)
            84 -> after(after(pick(7, 56), 14, 19), 67, 6) to pick(150, 235)
            85 -> (if (oneIn(20)) 100 else pick(7, 92)) to old.speed
            86 -> pick(1, 100) to pick(50, 149)
            else -> error("Unknown effect: $id")
        }
        // setModeSettings(0, ...) and (..., 0) restore the corresponding factory field.
        val factory = Defaults.EFFECTS[id]
        return old.copy(speed = if (speed == 0) factory.speed else speed,
            scale = if (scale == 0) factory.scale else scale)
    }
}
