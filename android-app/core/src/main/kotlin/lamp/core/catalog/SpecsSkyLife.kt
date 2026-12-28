package lamp.core.catalog

internal object SpecsSkyLife {
    fun all(): List<EffectSpec> = listOf(
        clouds4(), aurora32(), rain76(), rain75(), rainjar73(), storm74(), snow77(), starfall78(),
        smoke66(), smoke67(), smokeballs17(),
        forest10(), flock23(), flock24(), butterfly25(), butterfly26(), lighters80(), lighters81(),
        snakes27(), snake63(), fairy55(), leapers79(),
    )

    private fun clouds4(): EffectSpec = plain(
        4, "clouds", Section.SKY, "Облака",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("облака", "небо", "спокойное", "погода"),
        description = "Медленно плывущие облака.",
    )

    private fun aurora32(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 255, 73)
        val auto = Choice("auto", "Цвет", listOf(ChoiceOption("По ползунку", 0), ChoiceOption("Меняется сам", 1)), 0)
        // M register = hue (0..98 even) + parity (palette); slider id is "scale" because it drives the M register.
        val scale = Slider("scale", "Оттенок", 0, 98, 38, step = 2, visibleWhen = Visibility.Eq("auto", 0))
        val parity = Choice("parity", "Палитра", listOf(ChoiceOption("Палитра 1", 0), ChoiceOption("Палитра 2", 1)), 0, visibleWhen = Visibility.Eq("auto", 0))
        val defaults = mapOf("speed" to 73, "auto" to 0, "scale" to 38, "parity" to 0)
        return effect(
            32, "aurora", Section.SKY, "Северное сияние",
            controls = listOf(speed, auto, scale, parity), defaults = defaults,
            encode = { st ->
                val s = (st["speed"] ?: 73).coerceIn(1, 255)
                val m = if ((st["auto"] ?: 0) == 1) 100 else (st["scale"] ?: 38).coerceIn(0, 98) + (st["parity"] ?: 0)
                intArrayOf(s, m)
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                if (M >= 100) mapOf("speed" to s, "auto" to 1, "scale" to 38, "parity" to 0)
                else {
                    val base = (M and 1.inv()).coerceIn(0, 98)
                    mapOf("speed" to s, "auto" to 0, "scale" to base, "parity" to (M and 1))
                }
            },
            stateValid = { st -> st.getValue("auto") == 1 || st.getValue("scale") + st.getValue("parity") in 1..99 },
            keywords = listOf("северное сияние", "аврора", "небо", "спокойное", "полярное"),
            description = "Северное сияние: оттенок, тип палитры и автоматическая смена цвета.",
        )
    }

    private fun rain76(): EffectSpec = hueEffect(
        76, "rain", Section.SKY, "Дождь", "Простой",
        speedLabel = "Скорость", hueLabel = "Цвет",
        hueSpecials = listOf(HueSpecial("Радужный", 1), HueSpecial("Снег", 100)),
        keywords = listOf("дождь", "капли", "погода", "снег", "радуга"),
        description = "Разноцветный дождь: свой оттенок, радужный или снег.",
    )

    private fun rain75(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 198, mode = SliderMode.LOG_FRAME)
        val color = Choice("color", "Цвет капель", listOf(ChoiceOption("Цветной", 0), ChoiceOption("Белый", 1)), 0)
        val hue = Hue("hue", "Оттенок", 0, 30, 12, hueScale = 8f, visibleWhen = Visibility.Eq("color", 0))
        val tail = Slider("tail", "Длина хвоста", 0, 7, 6)
        val order = intArrayOf(0, 7, 1, 6, 2, 5, 3, 4)
        val defaults = mapOf("speed" to 198, "color" to 0, "hue" to 12, "tail" to 6)
        return effect(
            75, "rain", Section.SKY, "Дождь", "С хвостами",
            controls = listOf(speed, color, hue, tail), defaults = defaults,
            encode = { st ->
                val s = (st["speed"] ?: 198).coerceIn(99, 252)
                val base = if ((st["color"] ?: 0) == 1) 248 else (st["hue"] ?: 12).coerceIn(0, 30) * 8
                val m = base + order[(st["tail"] ?: 6).coerceIn(0, 7)]
                intArrayOf(s, m)
            },
            decode = { S, M ->
                val s = S.coerceIn(99, 252)
                if (M > 247) mapOf("speed" to s, "color" to 1, "hue" to 12, "tail" to order.indexOf(M.coerceAtMost(255) % 8))
                else {
                    val h = (M.coerceIn(0, 255) / 8).coerceIn(0, 30)
                    val r = M.coerceIn(0, 255) % 8
                    val t = order.indexOf(r).let { if (it < 0) 6 else it }
                    mapOf("speed" to s, "color" to 0, "hue" to h, "tail" to t)
                }
            },
            keywords = listOf("осадки", "дождь", "капли", "хвосты", "белый дождь"),
            description = "Осадки: цветной дождь с хвостами (оттенок и длина хвоста) или белый.",
        )
    }

    private fun rainjar73(): EffectSpec = plain(
        73, "rainjar", Section.SKY, "Дождь в банке", "Тучка",
        speedLabel = "Скорость", scaleLabel = "Сила дождя",
        keywords = listOf("дождь", "тучка", "банка", "погода"),
        description = "Дождь под тучкой: сила дождя.",
    )

    private fun storm74(): EffectSpec = plain(
        74, "rainjar", Section.SKY, "Дождь в банке", "Гроза",
        speedLabel = "Скорость", scaleLabel = "Сила дождя",
        keywords = listOf("гроза", "молния", "дождь", "погода"),
        description = "Гроза в банке: дождь и вспышки молний.",
    )

    private fun snow77(): EffectSpec = plain(
        77, "snow", Section.SKY, "Снегопад",
        speedLabel = "Скорость", scaleLabel = "Густота снега",
        keywords = listOf("снег", "снегопад", "зима", "погода"),
        description = "Падающий снег.",
    )

    private fun starfall78(): EffectSpec {
        val speed = Slider("speed", "Скорость", 100, 252, 200, step = 2, mode = SliderMode.LOG_FRAME)
        val parity = Choice("parity", "Режим", listOf(ChoiceOption("Метель", 0), ChoiceOption("Звездопад", 1)), 1)
        val star = Slider("scaleStar", "Насыщенность звёзд", 1, 100, 54, visibleWhen = Visibility.Eq("parity", 1))
        val storm = Slider("scaleStorm", "Длина хвоста метели", 1, 100, 54, visibleWhen = Visibility.Eq("parity", 0))
        val defaults = mapOf("speed" to 200, "parity" to 1, "scaleStar" to 54, "scaleStorm" to 54)
        return effect(
            78, "starfall", Section.SKY, "Звездопад / Метель",
            controls = listOf(parity, speed, star, storm), defaults = defaults,
            encode = { st ->
                val p = st["parity"] ?: 1
                val m = if (p == 1) (st["scaleStar"] ?: 54).coerceIn(1, 100) else (st["scaleStorm"] ?: 54).coerceIn(1, 100)
                val rawS = (st["speed"] ?: 200).coerceIn(100, 252) - p
                intArrayOf(rawS, m)
            },
            decode = { S, M ->
                val s = S.coerceIn(99, 252)
                val p = s and 1
                val base = s + p
                val m = M.coerceIn(1, 100)
                if (p == 1) mapOf("speed" to base, "parity" to 1, "scaleStar" to m, "scaleStorm" to 54)
                else mapOf("speed" to base, "parity" to 0, "scaleStar" to 54, "scaleStorm" to m)
            },
            keywords = listOf("звездопад", "метель", "звёзды", "снег", "ночь"),
            description = "Звездопад с насыщенными звёздами или белая метель с длинными хвостами.",
            stateValid = { st ->
                val p = st["parity"] ?: 1
                if (p == 1) (st["scaleStorm"] ?: 54) == 54 else (st["scaleStar"] ?: 54) == 54
            },
        )
    }

    private fun smoke66(): EffectSpec = hueEffect(
        66, "smoke", Section.SKY, "Дым", "Одноцветный",
        speedLabel = "Скорость", hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Белый", 100)),
        keywords = listOf("дым", "дымок", "туман"),
        description = "Клубы дыма одного оттенка.",
    )

    private fun smoke67(): EffectSpec = plain(
        67, "smoke", Section.SKY, "Дым", "Разноцветный",
        speedLabel = "Скорость", scaleLabel = "Как долго держится цвет",
        keywords = listOf("дым", "разноцветный", "цветной дым"),
        description = "Разноцветный дым: как долго держится один цвет.",
    )

    private fun smokeballs17(): EffectSpec {
        val speed = Slider("speed", "Скорость", 0, 254, 44, step = 2)
        val parity = Choice("parity", "Размытие", listOf(ChoiceOption("Без размытия", 0), ChoiceOption("С размытием", 1)), 0)
        val pal = Palette("palette", "Палитра", Pal.PAL9, 1, kLabel = "Количество", kDefault = 6)
        val defaults = mapOf("speed" to 44, "parity" to 0, "palette" to 1, "palette_k" to 6)
        return effect(
            17, "smokeballs", Section.SKY, "Дымовые шашки",
            controls = listOf(speed, parity, pal), defaults = defaults,
            encode = { st ->
                val rawS = (st["speed"] ?: 44).coerceIn(0, 254) + (st["parity"] ?: 0)
                val p = (st["palette"] ?: 1).coerceIn(0, 8)
                val k = pal.rawK(st["palette_k"] ?: 6).coerceIn(1, 11)
                intArrayOf(rawS, p * 11 + k)
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                val m = M.coerceIn(1, 100)
                mapOf(
                    "speed" to (s and 1.inv()).coerceIn(0, 254), "parity" to (s and 1),
                    "palette" to ((m - 1) / 11).coerceIn(0, 8), "palette_k" to (((m - 1) % 11) + 1),
                )
            },
            stateValid = { st -> st.getValue("speed") + st.getValue("parity") in 1..255 },
            keywords = listOf("дымовые шашки", "дым", "дымок", "палитра"),
            description = "Цветные дымовые шашки: палитра, количество и размытие.",
        )
    }

    // ---------------- LIFE ----------------

    private fun forest10(): EffectSpec = plain(
        10, "forest", Section.LIFE, "Лес",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("лес", "деревья", "природа", "спокойное"),
        description = "Шумящий лес.",
    )

    private fun flock23(): EffectSpec = pal9Effect(
        23, "flock", Section.LIFE, "Стая", "Мирная",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, kLabel = "Длина следа", kReversed = true,
        keywords = listOf("стая", "птицы", "рыбки", "мирная", "живое"),
        description = "Стая мирных частиц с палитрой и длиной следа.",
    )

    private fun flock24(): EffectSpec = pal9Effect(
        24, "flock", Section.LIFE, "Стая", "С хищником",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, kLabel = "Длина следа", kReversed = true,
        keywords = listOf("стая", "хищник", "птицы", "рыбки", "живое"),
        description = "Стая и хищник: частицы убегают от преследователя.",
    )

    private fun butterfly25() = moth(25)
    private fun butterfly26() = moth(26)

    /** Both firmware branches read Speed's low bit, even on a white background. */
    private fun moth(id: Int): EffectSpec {
        val dark = id == 25
        val base = if (dark) 52 else 60
        val valueKey = if (dark) "scale" else "hue"
        val valueDefault = if (dark) 87 else 100
        val speed = Slider("speed", "Скорость", 0, 254, base, step = 2)
        val wings = Choice("parity", "Крылышки", listOf(ChoiceOption("Без крылышек", 0), ChoiceOption("С крылышками", 1)), 1)
        val value = if (dark) Slider(valueKey, "Количество", 1, 100, valueDefault)
            else Hue(valueKey, "Цвет лампы", default = valueDefault,
                specials = listOf(HueSpecial("Меняется сам", 1), HueSpecial("Тёплый", 100)))
        val defaults = mapOf("speed" to base, "parity" to 1, valueKey to valueDefault)
        return effect(
            id, "butterfly", Section.LIFE, "Мотыльки", if (dark) "В темноте" else "В лампе",
            controls = listOf(wings, speed, value), defaults = defaults,
            encode = { st -> intArrayOf(st.getValue("speed") + st.getValue("parity"), st.getValue(valueKey)) },
            decode = { S, M -> val s = S.coerceIn(1, 255)
                mapOf("speed" to (s and 254), "parity" to (s and 1), valueKey to M.coerceIn(1, 100)) },
            stateValid = { st -> st.getValue("speed") + st.getValue("parity") >= 1 },
            keywords = listOf("мотыльки", "бабочки", "лампа", "живое"),
            description = if (dark) "Мотыльки в темноте: количество и крылышки." else "Мотыльки кружатся в лампе выбранного цвета.",
        )
    }

    private fun lighters80(): EffectSpec = plain(
        80, "lighters", Section.LIFE, "Светлячки", "Рой",
        speedLabel = "Скорость", scaleLabel = "Количество",
        keywords = listOf("светлячки", "рой", "искры", "живое"),
        description = "Рой светлячков.",
    )

    private fun lighters81(): EffectSpec = plain(
        81, "lighters", Section.LIFE, "Светлячки", "Со шлейфом",
        speedLabel = "Скорость", scaleLabel = "Сдвиг набора цветов",
        keywords = listOf("светлячки", "шлейф", "искры", "живое"),
        description = "Светлячки с длинными цветными шлейфами.",
    )

    private fun snakes27(): EffectSpec = plain(
        27, "snakes", Section.LIFE, "Змейки",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Количество",
        keywords = listOf("змейки", "змеи", "живое"),
        description = "Ползающие цветные змейки.",
    )

    private fun snake63(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 178, mode = SliderMode.LOG_FRAME)
        val auto = Choice("auto", "Цвет", listOf(ChoiceOption("Сдвиг оттенка", 0), ChoiceOption("Меняется сам", 1)), 1)
        val shift = Slider("shift", "Сдвиг оттенка", 2, 100, 2, visibleWhen = Visibility.Eq("auto", 0))
        val defaults = mapOf("speed" to 178, "auto" to 1, "shift" to 2)
        return effect(
            63, "snake", Section.LIFE, "Радужный змей",
            controls = listOf(speed, auto, shift), defaults = defaults,
            encode = { st ->
                val m = if ((st["auto"] ?: 1) == 1) 1 else (st["shift"] ?: 2).coerceIn(2, 100)
                intArrayOf((st["speed"] ?: 178).coerceIn(99, 252), m)
            },
            decode = { S, M ->
                if (M <= 1) mapOf("speed" to S.coerceIn(99, 252), "auto" to 1, "shift" to 2)
                else mapOf("speed" to S.coerceIn(99, 252), "auto" to 0, "shift" to M.coerceIn(2, 100))
            },
            keywords = listOf("радужный змей", "змей", "змейка", "радуга", "живое"),
            description = "Радужный змей: автоматическая смена цвета или сдвиг оттенка.",
            stateValid = { st -> (st["auto"] ?: 1) == 0 || (st["shift"] ?: 2) == 2 },
        )
    }

    private fun fairy55(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 212, mode = SliderMode.LOG_FRAME)
        val parity = Choice("parity", "Гравитация", listOf(ChoiceOption("Без гравитации", 0), ChoiceOption("С гравитацией", 1)), 0)
        val count = Slider("scale", "Количество частиц", 0, 100, 44, step = 2)
        val defaults = mapOf("speed" to 212, "parity" to 0, "scale" to 44)
        return effect(
            55, "fairy", Section.LIFE, "Фея",
            controls = listOf(speed, parity, count), defaults = defaults,
            encode = { st -> intArrayOf((st["speed"] ?: 212).coerceIn(99, 252), (st["scale"] ?: 44).coerceIn(0, 100) + (st["parity"] ?: 0)) },
            decode = { S, M ->
                val m = M.coerceIn(1, 100)
                mapOf("speed" to S.coerceIn(99, 252), "parity" to (m and 1), "scale" to (m and 1.inv()).coerceIn(0, 100))
            },
            stateValid = { st -> st.getValue("scale") + st.getValue("parity") in 1..100 },
            keywords = listOf("фея", "частицы", "искры", "волшебство", "живое"),
            description = "Волшебные частицы феи: количество и гравитация.",
        )
    }

    private fun leapers79(): EffectSpec = pal9Effect(
        79, "leapers", Section.LIFE, "Прыгуны",
        speedLabel = "Скорость", kLabel = "Количество",
        keywords = listOf("прыгуны", "мячики", "частицы", "живое"),
        description = "Прыгающие цветные частицы с палитрой и количеством.",
    )
}
