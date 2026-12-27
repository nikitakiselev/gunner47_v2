package lamp.core.catalog

internal object SpecsSpaceAbstract {
    fun all(): List<EffectSpec> = listOf(
        comet56(), comet57(), comet58(), comet59(), fountain54(), matrix38(), attract60(), confetti64(), twinkles65(),
        pulse50(), pulse51(), pulse52(), liquid35(), liquid36(), madness3(), plasma6(), rainbow3d7(), peacock8(), zebra9(),
        spider33(), metaballs31(), sinusoid30(), prismata16(), spiro15(), waves69(), shadows21(), dna22(), picasso68(), oscillator53(),
    )

    // ---------------- SPACE ----------------

    private fun comet56(): EffectSpec = plain(
        56, "comet", Section.SPACE, "Комета", "Радужная",
        speedLabel = "Скорость", scaleLabel = "Скорость смены цвета", scaleMode = SliderMode.REVERSED,
        keywords = listOf("комета", "радужная", "хвост", "космос"),
        description = "Радужная комета с длинным хвостом.",
    )

    private fun comet57(): EffectSpec = hueEffect(
        57, "comet", Section.SPACE, "Комета", "Одноцветная",
        speedLabel = "Скорость", hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Белая", 100)),
        keywords = listOf("комета", "одноцветная", "хвост", "космос"),
        description = "Одноцветная комета; на максимуме оттенка — белая.",
    )

    private fun comet58(): EffectSpec = plain(
        58, "comet", Section.SPACE, "Комета", "Две",
        speedLabel = "Скорость", scaleLabel = "Длина следа", scaleMode = SliderMode.REVERSED,
        keywords = listOf("комета", "две", "хвост", "космос"),
        description = "Две кометы навстречу друг другу.",
    )

    private fun comet59(): EffectSpec = plain(
        59, "comet", Section.SPACE, "Комета", "Три",
        speedLabel = "Скорость", scaleLabel = "Длина следа", scaleMode = SliderMode.REVERSED,
        keywords = listOf("комета", "три", "хвост", "космос"),
        description = "Три кометы.",
    )

    private fun fountain54(): EffectSpec {
        val speed = Slider("speed", "Скорость", 100, 252, 234, step = 2, mode = SliderMode.LOG_FRAME)
        val parity = Choice("parity", "Цвет частиц", listOf(ChoiceOption("У каждой свой", 0), ChoiceOption("Общий для всех", 1)), 1)
        val count = Slider("scale", "Количество частиц", 1, 100, 77)
        val defaults = mapOf("speed" to 234, "parity" to 1, "scale" to 77)
        return effect(
            54, "fountain", Section.SPACE, "Источник",
            controls = listOf(speed, parity, count), defaults = defaults,
            encode = { st -> intArrayOf((st["speed"] ?: 234).coerceIn(100, 252) - (st["parity"] ?: 1), (st["scale"] ?: 77).coerceIn(1, 100)) },
            decode = { S, M ->
                val s = S.coerceIn(99, 252)
                mapOf("speed" to (s + (s and 1)).coerceIn(100, 252), "parity" to (s and 1), "scale" to M.coerceIn(1, 100))
            },
            keywords = listOf("источник", "фонтан", "частицы", "звёзды", "космос"),
            description = "Источник частиц: общий цвет или у каждой частицы свой.",
        )
    }

    private fun matrix38(): EffectSpec = plain(
        38, "matrix", Section.SPACE, "Матрица",
        speedLabel = "Скорость", scaleLabel = "Густота цепочек",
        keywords = listOf("матрица", "код", "цифры", "хакер"),
        description = "Падающие зелёные цепочки в стиле Матрицы.",
    )

    private fun attract60(): EffectSpec = pal9Effect(
        60, "attract", Section.SPACE, "Притяжение",
        speedLabel = "Скорость", kLabel = "Количество",
        keywords = listOf("притяжение", "частицы", "космос", "палитра"),
        description = "Частицы, притягивающиеся к центру.",
    )

    private fun confetti64(): EffectSpec = plain(
        64, "confetti", Section.SPACE, "Конфетти",
        speedLabel = "Скорость", scaleLabel = "Количество",
        keywords = listOf("конфетти", "салют", "искры", "праздник"),
        description = "Вспышки цветного конфетти.",
    )

    private fun twinkles65(): EffectSpec = pal9Effect(
        65, "twinkles", Section.SPACE, "Мерцание",
        speedLabel = "Скорость", kLabel = "Частота мерцания", kReversed = true,
        keywords = listOf("мерцание", "звёзды", "искры", "ночь", "космос"),
        description = "Мерцающие звёзды: палитра и редкость вспышек.",
    )

    // ---------------- ABSTRACT ----------------

    private fun pulse50(): EffectSpec = plain(
        50, "pulse", Section.ABSTRACT, "Пульс", "Круги",
        speedLabel = "Скорость", scaleLabel = "Шаг смены цвета",
        keywords = listOf("пульс", "круги", "волны", "абстракция"),
        description = "Расходящиеся цветные круги.",
    )

    private fun pulse51(): EffectSpec = plain(
        51, "pulse", Section.ABSTRACT, "Пульс", "Радужный",
        speedLabel = "Скорость", scaleLabel = "Ширина радуги в кольцах",
        keywords = listOf("пульс", "радужный", "круги", "волны"),
        description = "Радужные кольца, расходящиеся от центра.",
    )

    private fun pulse52(): EffectSpec = plain(
        52, "pulse", Section.ABSTRACT, "Пульс", "Белый (пузыри)",
        speedLabel = "Скорость", scaleLabel = "Шаг смены цвета ободка",
        keywords = listOf("пульс", "белый", "пузыри", "круги"),
        description = "Белые пузыри с цветным ободком.",
    )

    private fun liquid35(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 255, 63)
        // Scale = even hue base + selected palette; the two edge values are conditional.
        val scale = Slider("scale", "Оттенок", 0, 100, 0, step = 2)
        val parity = Choice("parity", "Палитра", listOf(ChoiceOption("Палитра 1", 0), ChoiceOption("Палитра 2", 1)), 1)
        val defaults = mapOf("speed" to 63, "scale" to 0, "parity" to 1)
        return effect(
            35, "liquidlamp", Section.ABSTRACT, "Жидкая лампа", "Свой цвет",
            controls = listOf(speed, scale, parity), defaults = defaults,
            encode = { st ->
                // M=0 is outside registry (scaleMin=1), so parity 0 with hue 0 is sent as hue 2.
                val p = st["parity"] ?: 1
                val h = if (p == 0) (st["scale"] ?: 0).coerceIn(2, 100) else (st["scale"] ?: 0).coerceIn(0, 100)
                intArrayOf((st["speed"] ?: 63).coerceIn(1, 255), h + p)
            },
            decode = { S, M ->
                val m = M.coerceIn(0, 100)
                mapOf("speed" to S.coerceIn(1, 255), "scale" to (m and 1.inv()).coerceIn(0, 100), "parity" to (m and 1))
            },
            stateValid = { st -> (st.getValue("scale") + st.getValue("parity")) in 1..100 },
            keywords = listOf("жидкая лампа", "пузыри", "лава", "абстракция"),
            description = "Жидкая лампа в своём оттенке; тип палитры переключается отдельно.",
        )
    }

    private fun liquid36(): EffectSpec = plain(
        36, "liquidlamp", Section.ABSTRACT, "Жидкая лампа", "Авто",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Количество пузырей",
        keywords = listOf("жидкая лампа", "авто", "пузыри", "лава"),
        description = "Жидкая лампа с автоматической сменой цветов.",
    )

    private fun madness3(): EffectSpec = plain(
        3, "madness", Section.ABSTRACT, "Безумие",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("безумие", "шум", "цвет", "абстракция"),
        description = "Разноцветный шум.",
    )

    private fun plasma6(): EffectSpec = plain(
        6, "plasma", Section.ABSTRACT, "Плазма",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("плазма", "шум", "цвет", "абстракция"),
        description = "Цветная плазма.",
    )

    private fun rainbow3d7(): EffectSpec = plain(
        7, "rainbow3d", Section.ABSTRACT, "Радуга 3D",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("радуга 3d", "радуга", "шум", "абстракция"),
        description = "Объёмная радуга на шуме.",
    )

    private fun peacock8(): EffectSpec = plain(
        8, "peacock", Section.ABSTRACT, "Павлин",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("павлин", "перья", "радуга", "абстракция"),
        description = "Радужные полосы как хвост павлина.",
    )

    private fun zebra9(): EffectSpec = plain(
        9, "zebra", Section.ABSTRACT, "Зебра",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("зебра", "полосы", "чёрно-белое", "абстракция"),
        description = "Чёрно-белые полосы зебры.",
    )

    private fun spider33(): EffectSpec = pal9Effect(
        33, "spider", Section.ABSTRACT, "Плазменная лампа",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, kLabel = "Количество линий",
        keywords = listOf("плазменная лампа", "спид", "линии", "абстракция"),
        description = "Плазменные линии в плазменной лампе.",
    )

    private fun metaballs31(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 255, 85)
        val options = Pal.PAL9 + PaletteOption("Оригинальные цвета", listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00))
        val pal = Palette("palette", "Палитра", options, 0)
        val defaults = mapOf("speed" to 85, "palette" to 0)
        return effect(
            31, "metaballs", Section.ABSTRACT, "Метаболз",
            controls = listOf(speed, pal), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 0).coerceIn(0, 9)
                intArrayOf((st["speed"] ?: 85).coerceIn(1, 255), if (p == 9) 100 else p * 11 + 1)
            },
            decode = { S, M ->
                val p = if (M >= 100) 9 else ((M.coerceAtLeast(1) - 1) / 11).coerceIn(0, 8)
                mapOf("speed" to S.coerceIn(1, 255), "palette" to p)
            },
            keywords = listOf("метаболз", "капли", "шар", "абстракция"),
            description = "Плавающие сливающиеся шары; можно выбрать палитру или оригинальные цвета.",
        )
    }

    private fun sinusoid30(): EffectSpec {
        val figures = (0 until 9).map { ChoiceOption("Фигура ${it + 1}", it) }
        val figure = Choice("figure", "Фигура", figures, 7)
        val speed = Slider("speed", "Скорость", 1, 29, 10)
        val densities = (0 until 9).map { ChoiceOption("Узор ${it + 1}", it) }
        val density = Choice("density", "Плотность узора", densities, 1)
        val amplitude = Slider("amplitude", "Размах", 1, 12, 10)
        val defaults = mapOf("figure" to 7, "speed" to 10, "density" to 1, "amplitude" to 10)
        return effect(
            30, "sinusoid", Section.ABSTRACT, "Синусоид",
            controls = listOf(figure, speed, density, amplitude), defaults = defaults,
            encode = { st ->
                val f = (st["figure"] ?: 7).coerceIn(0, 8)
                val idx = (st["speed"] ?: 10).coerceIn(1, 29)
                val d = (st["density"] ?: 1).coerceIn(0, 8)
                val a = (st["amplitude"] ?: 10).coerceIn(1, 12)
                intArrayOf(1 + f + 9 * (idx - 1), 1 + d + 9 * (a - 1))
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                val m = M.coerceIn(1, 100)
                mapOf(
                    "figure" to ((s - 1) % 9), "speed" to (((s - 1) / 9) + 1).coerceIn(1, 29),
                    "density" to ((m - 1) % 9), "amplitude" to (((m - 1) / 9) + 1).coerceIn(1, 12),
                )
            },
            stateValid = { st ->
                val s = 1 + (st["figure"] ?: 0) + 9 * ((st["speed"] ?: 1) - 1)
                val m = 1 + (st["density"] ?: 0) + 9 * ((st["amplitude"] ?: 1) - 1)
                s <= 255 && m <= 100
            },
            keywords = listOf("синусоид", "лиссажу", "кривые", "абстракция"),
            description = "Фигуры Лиссажу: 9 форм, плотность узора и размах.",
        )
    }

    private fun prismata16(): EffectSpec = pal9Effect(
        16, "prismata", Section.ABSTRACT, "Призмата",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, kLabel = "Длина следа", kReversed = true,
        keywords = listOf("призмата", "призма", "след", "абстракция"),
        description = "Цветные призмы с палитрой и длиной следа.",
    )

    private fun spiro15(): EffectSpec {
        val speed = Slider("speed", "Длина следа", 1, 255, 210, mode = SliderMode.REVERSED)
        val pal = Palette("palette", "Палитра", Pal.PAL9, 0)
        val defaults = mapOf("speed" to 210, "palette" to 0)
        return effect(
            15, "spiro", Section.ABSTRACT, "Спирали",
            controls = listOf(speed, pal), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 0).coerceIn(0, 8)
                intArrayOf(speed.toRaw(st["speed"] ?: 210), p * 11 + 1)
            },
            decode = { S, M -> mapOf("speed" to speed.fromRaw(S), "palette" to ((M.coerceAtLeast(1) - 1) / 11).coerceIn(0, 8)) },
            keywords = listOf("спирали", "спираль", "узоры", "абстракция"),
            description = "Вращающиеся спирали; вместо скорости — длина следа.",
        )
    }

    private fun waves69(): EffectSpec {
        val speed = Slider("speed", "Скорость", 220, 252, 236, step = 2, mode = SliderMode.LOG_FRAME)
        val parity = Choice("parity", "Волны", listOf(ChoiceOption("Две зеркальные", 0), ChoiceOption("Одна", 1)), 0)
        val pal = Palette("palette", "Палитра", Pal.PAL9, 7)
        val direction = Choice(
            "direction", "Направление",
            listOf(ChoiceOption("Направление 1", 0), ChoiceOption("Направление 2", 1), ChoiceOption("Направление 3", 2), ChoiceOption("Направление 4", 3)), 3,
        )
        val defaults = mapOf("speed" to 236, "parity" to 0, "palette" to 7, "direction" to 3)
        return effect(
            69, "waves", Section.ABSTRACT, "Волны",
            controls = listOf(speed, parity, pal, direction), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 7).coerceIn(0, 8)
                val d = (st["direction"] ?: 3).coerceIn(0, 3)
                val offset = if (d == 0) 4 else d
                intArrayOf((st["speed"] ?: 236).coerceIn(220, 252) + (st["parity"] ?: 0), p * 11 + offset)
            },
            decode = { S, M ->
                val s = S.coerceIn(220, 252)
                val m = M.coerceIn(1, 100)
                val p = ((m - 1) / 11).coerceIn(0, 8)
                val d = (m % 11) % 4
                mapOf(
                    "speed" to (s and 1.inv()).coerceIn(220, 252), "parity" to (s and 1),
                    "palette" to p, "direction" to d,
                )
            },
            stateValid = { st -> st.getValue("speed") + st.getValue("parity") <= 252 },
            keywords = listOf("волны", "абстракция", "палитра", "направление"),
            description = "Волны по выбранной палитре: одна или две зеркальные, направление поворота.",
        )
    }

    private fun shadows21(): EffectSpec = plain(
        21, "shadows", Section.ABSTRACT, "Тени",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Яркость рисунка",
        keywords = listOf("тени", "абстракция", "узоры"),
        description = "Плавные переливающиеся тени.",
    )

    private fun dna22(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 255, 77)
        val direction = Choice("direction", "Ось спирали", listOf(ChoiceOption("Вертикальная", 0), ChoiceOption("Горизонтальная", 1)), 1)
        val level = Slider("level", "Яркость и контраст", 1, 50, 6)
        val defaults = mapOf("speed" to 77, "direction" to 1, "level" to 6)
        return effect(
            22, "dna", Section.ABSTRACT, "ДНК",
            controls = listOf(speed, direction, level), defaults = defaults,
            encode = { st ->
                val l = (st["level"] ?: 6).coerceIn(1, 50)
                val m = if ((st["direction"] ?: 1) == 0) l else 101 - l
                intArrayOf((st["speed"] ?: 77).coerceIn(1, 255), m)
            },
            decode = { S, M ->
                val sp = S.coerceIn(1, 255)
                if (M <= 50) mapOf("speed" to sp, "direction" to 0, "level" to M.coerceIn(1, 50))
                else mapOf("speed" to sp, "direction" to 1, "level" to (101 - M).coerceIn(1, 50))
            },
            keywords = listOf("днк", "спираль", "абстракция", "наука"),
            description = "Двойная спираль ДНК: ориентация и яркость-контраст.",
        )
    }

    private fun picasso68(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 189, mode = SliderMode.LOG_FRAME)
        val picture = Choice(
            "picture", "Рисунок",
            listOf(ChoiceOption("Первый", 0), ChoiceOption("Второй", 1), ChoiceOption("Третий", 2)), 1,
        )
        val a = Slider("densityA", "Количество фигур", 1, 33, 1, visibleWhen = Visibility.Eq("picture", 0))
        val b = Slider("densityB", "Количество фигур", 34, 67, 43, visibleWhen = Visibility.Eq("picture", 1))
        val c = Slider("densityC", "Количество фигур", 68, 100, 68, visibleWhen = Visibility.Eq("picture", 2))
        val defaults = mapOf("speed" to 189, "picture" to 1, "densityA" to 1, "densityB" to 43, "densityC" to 68)
        return effect(
            68, "picasso", Section.ABSTRACT, "Пикассо",
            controls = listOf(picture, speed, a, b, c), defaults = defaults,
            encode = { st ->
                val m = when (st["picture"] ?: 1) {
                    0 -> (st["densityA"] ?: 1).coerceIn(1, 33)
                    2 -> (st["densityC"] ?: 68).coerceIn(68, 100)
                    else -> (st["densityB"] ?: 43).coerceIn(34, 67)
                }
                intArrayOf((st["speed"] ?: 189).coerceIn(99, 252), m)
            },
            decode = { S, M ->
                val sp = S.coerceIn(99, 252)
                when {
                    M <= 33 -> mapOf("speed" to sp, "picture" to 0, "densityA" to M.coerceIn(1, 33), "densityB" to 43, "densityC" to 68)
                    M <= 67 -> mapOf("speed" to sp, "picture" to 1, "densityA" to 1, "densityB" to M.coerceIn(34, 67), "densityC" to 68)
                    else -> mapOf("speed" to sp, "picture" to 2, "densityA" to 1, "densityB" to 43, "densityC" to M.coerceIn(68, 100))
                }
            },
            keywords = listOf("пикассо", "фигуры", "кубизм", "абстракция"),
            description = "Три разных рисунка Пикассо; внутри рисунка — количество фигур.",
            stateValid = { st ->
                when (st["picture"] ?: 1) {
                    0 -> (st["densityB"] ?: 43) == 43 && (st["densityC"] ?: 68) == 68
                    2 -> (st["densityA"] ?: 1) == 1 && (st["densityB"] ?: 43) == 43
                    else -> (st["densityA"] ?: 1) == 1 && (st["densityC"] ?: 68) == 68
                }
            },
        )
    }

    private fun oscillator53(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 208, mode = SliderMode.LOG_FRAME)
        val mode = Choice(
            "mode", "Цвет",
            listOf(ChoiceOption("Палитра", 0), ChoiceOption("Свой цвет", 1), ChoiceOption("Меняется сам", 2)), 2,
        )
        val pal = Palette("palette", "Палитра", Pal.PAL9, 0, visibleWhen = Visibility.Eq("mode", 0))
        val hue = Slider("hue", "Оттенок", 51, 99, 51, visibleWhen = Visibility.Eq("mode", 1))
        val common = intArrayOf(5, 11, 16, 22, 27, 33, 38, 44, 50)
        val defaults = mapOf("speed" to 208, "mode" to 2, "palette" to 0, "hue" to 51)
        return effect(
            53, "oscillator", Section.ABSTRACT, "Осциллятор",
            controls = listOf(speed, mode, pal, hue), defaults = defaults,
            encode = { st ->
                val m = when (st["mode"] ?: 2) {
                    0 -> common[(st["palette"] ?: 0).coerceIn(0, 8)]
                    1 -> (st["hue"] ?: 51).coerceIn(51, 99)
                    else -> 100
                }
                intArrayOf((st["speed"] ?: 208).coerceIn(99, 252), m)
            },
            decode = { S, M ->
                val sp = S.coerceIn(99, 252)
                when {
                    M <= 50 -> mapOf("speed" to sp, "mode" to 0, "palette" to ((M.coerceAtLeast(1) * 8.99) / 50.0).toInt().coerceIn(0, 8), "hue" to 51)
                    M < 100 -> mapOf("speed" to sp, "mode" to 1, "palette" to 0, "hue" to M.coerceIn(51, 99))
                    else -> mapOf("speed" to sp, "mode" to 2, "palette" to 0, "hue" to 51)
                }
            },
            keywords = listOf("осциллятор", "клетки", "абстракция", "палитра"),
            description = "Клеточный осциллятор: палитра, свой оттенок или автоматическая смена цвета.",
            stateValid = { st ->
                when (st["mode"] ?: 2) {
                    0 -> (st["hue"] ?: 51) == 51
                    1 -> (st["palette"] ?: 0) == 0
                    else -> (st["palette"] ?: 0) == 0 && (st["hue"] ?: 51) == 51
                }
            },
        )
    }
}
