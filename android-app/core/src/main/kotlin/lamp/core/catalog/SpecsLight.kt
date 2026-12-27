package lamp.core.catalog

internal object SpecsLight {
    fun all(): List<EffectSpec> = listOf(white(), color(), colors(), rainbow())

    private fun white(): EffectSpec {
        val mode = Choice("mode", "Полоса", listOf(ChoiceOption("Горизонтальная", 0), ChoiceOption("Вертикальная", 1)), 0)
        val thickness = Slider("thickness", "Толщина", 1, 50, 26)
        val warmth = Slider("warmth", "Теплота", 1, 255, 207, visibleWhen = Visibility.Eq("mode", 0))
        val warmthV = Slider("warmthV", "Теплота", 0, 15, 12, visibleWhen = Visibility.Eq("mode", 1))
        val rotation = Slider("rotation", "Поворот", 0, 15, 14, visibleWhen = Visibility.Eq("mode", 1))
        val defaults = mapOf("mode" to 0, "thickness" to 26, "warmth" to 207, "warmthV" to 12, "rotation" to 14)
        return effect(
            id = 0, cardId = "white", section = Section.LIGHT, title = "Белый свет",
            controls = listOf(mode, thickness, warmth, warmthV, rotation),
            defaults = defaults,
            encode = { st ->
                if ((st["mode"] ?: 0) == 0) {
                    intArrayOf((st["warmth"] ?: 207).coerceIn(1, 255), (st["thickness"] ?: 26).coerceIn(1, 50))
                } else {
                    val w = (st["warmthV"] ?: 12).coerceIn(0, 15)
                    val r = (st["rotation"] ?: 14).coerceIn(0, 15)
                    intArrayOf((1 + r + 16 * w).coerceAtMost(255), 101 - (st["thickness"] ?: 26).coerceIn(1, 50))
                }
            },
            decode = { S, M ->
                if (M <= 50) {
                    mapOf("mode" to 0, "thickness" to M.coerceIn(1, 50), "warmth" to S.coerceIn(1, 255), "warmthV" to 12, "rotation" to 14)
                } else {
                    val s = S.coerceIn(1, 255)
                    mapOf(
                        "mode" to 1,
                        "thickness" to (101 - M).coerceIn(1, 50),
                        "rotation" to ((s - 1) % 16),
                        "warmthV" to ((s - 1) / 16).coerceIn(0, 15),
                        "warmth" to 207,
                    )
                }
            },
            stateValid = { st ->
                if ((st["mode"] ?: 0) == 0) {
                    // in horizontal mode warmthV/rotation are not used and decode() pins them to defaults
                    (st["warmthV"] ?: 12) == 12 && (st["rotation"] ?: 14) == 14
                } else {
                    // in vertical mode warmth is not used and decode() pins it to its default
                    (st["warmth"] ?: 207) == 207 && 1 + (st["rotation"] ?: 0) + 16 * (st["warmthV"] ?: 0) <= 255
                }
            },
            keywords = listOf("лампа", "ночник", "белая полоса", "направленный свет", "тёплый", "холодный"),
            description = "Горизонтальная или вертикальная полоса белого света: теплота оттенка, толщина полосы и поворот вертикальной полосы.",
        )
    }

    private fun color(): EffectSpec = hueEffect(
        id = 1, cardId = "onecolor", section = Section.LIGHT, title = "Один цвет",
        speedLabel = "Насыщенность", speedMode = SliderMode.RAW,
        hueLabel = "Оттенок", hueMin = 1, hueMax = 100,
        keywords = listOf("цвет", "заливка", "однотонный", "насыщенность"),
        description = "Вся лампа одним цветом: оттенок и насыщенность (чем меньше, тем белее).",
    )

    private fun colors(): EffectSpec {
        val mode = Choice("mode", "Режим", listOf(ChoiceOption("Скачками с паузой", 1), ChoiceOption("Плавно", 0)), 1)
        val step = Slider("step", "Шаг оттенка", 10, 245, 32, visibleWhen = Visibility.Eq("mode", 1))
        val smooth = Slider("smooth", "Скорость смены", 1, 19, 1, visibleWhen = Visibility.Eq("mode", 0))
        val speed = Slider("speed", "Частота смены", 1, 255, 252)
        val defaults = mapOf("mode" to 1, "step" to 32, "smooth" to 1, "speed" to 252)
        return effect(
            id = 2, cardId = "colors", section = Section.LIGHT, title = "Смена цвета",
            controls = listOf(mode, step, smooth, speed),
            defaults = defaults,
            encode = { st ->
                val s = (st["speed"] ?: 252).coerceIn(1, 255)
                val m = if ((st["mode"] ?: 1) == 1) {
                    (st["step"] ?: 32).coerceIn(10, 245)
                } else {
                    val v = (st["smooth"] ?: 1).coerceIn(1, 19)
                    if (v <= 9) v else 265 - v
                }
                intArrayOf(s, m)
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                when {
                    M in 10..245 -> mapOf("mode" to 1, "step" to M, "smooth" to 1, "speed" to s)
                    M in 246..255 -> mapOf("mode" to 0, "step" to 32, "smooth" to 265 - M, "speed" to s)
                    else -> mapOf("mode" to 0, "step" to 32, "smooth" to M.coerceIn(1, 9), "speed" to s)
                }
            },
            stateValid = { st ->
                if ((st["mode"] ?: 1) == 1) (st["smooth"] ?: 1) == 1
                else (st["step"] ?: 32) == 32 && (st["smooth"] ?: 1) in 1..19
            },
            keywords = listOf("цвет", "плавная смена", "скачки", "радуга", "переливание"),
            description = "Вся лампа плавно меняет цвет или переключает оттенок скачками с паузой.",
        )
    }

    private fun rainbow(): EffectSpec {
        val speed = Slider("speed", "Скорость", 50, 252, 196, mode = SliderMode.LOG_FRAME)
        val orientation = Choice(
            "orientation", "Направление",
            listOf(ChoiceOption("Горизонтальная", 0), ChoiceOption("Диагональная", 1), ChoiceOption("Вертикальная", 2)), 1,
        )
        val densityH = Slider("densityH", "Плотность полос", 1, 33, 1, visibleWhen = Visibility.Eq("orientation", 0))
        val densityD = Slider("densityD", "Плотность полос", 34, 67, 56, visibleWhen = Visibility.Eq("orientation", 1))
        val densityV = Slider("densityV", "Плотность полос", 68, 100, 68, visibleWhen = Visibility.Eq("orientation", 2))
        val defaults = mapOf("speed" to 196, "orientation" to 1, "densityH" to 1, "densityD" to 56, "densityV" to 68)
        return effect(
            id = 84, cardId = "rainbow", section = Section.LIGHT, title = "Радуга",
            controls = listOf(speed, orientation, densityH, densityD, densityV),
            defaults = defaults,
            encode = { st ->
                val m = when (st["orientation"] ?: 1) {
                    0 -> (st["densityH"] ?: 1).coerceIn(1, 33)
                    2 -> (st["densityV"] ?: 68).coerceIn(68, 100)
                    else -> (st["densityD"] ?: 56).coerceIn(34, 67)
                }
                intArrayOf((st["speed"] ?: 196).coerceIn(50, 252), m)
            },
            decode = { S, M ->
                when {
                    M <= 33 -> mapOf("speed" to S.coerceIn(50, 252), "orientation" to 0, "densityH" to M.coerceIn(1, 33), "densityD" to 56, "densityV" to 68)
                    M <= 67 -> mapOf("speed" to S.coerceIn(50, 252), "orientation" to 1, "densityH" to 1, "densityD" to M.coerceIn(34, 67), "densityV" to 68)
                    else -> mapOf("speed" to S.coerceIn(50, 252), "orientation" to 2, "densityH" to 1, "densityD" to 56, "densityV" to M.coerceIn(68, 100))
                }
            },
            stateValid = { st ->
                when (st["orientation"] ?: 1) {
                    0 -> (st["densityD"] ?: 56) == 56 && (st["densityV"] ?: 68) == 68
                    2 -> (st["densityH"] ?: 1) == 1 && (st["densityD"] ?: 56) == 56
                    else -> (st["densityH"] ?: 1) == 1 && (st["densityV"] ?: 68) == 68
                }
            },
            keywords = listOf("радуга", "полосы", "цвет", "горизонтальная", "вертикальная", "диагональная"),
            description = "Радужные полосы: горизонтальные, диагональные или вертикальные, с регулируемой плотностью.",
        )
    }
}
