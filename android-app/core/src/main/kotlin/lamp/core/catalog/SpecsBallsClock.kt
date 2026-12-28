package lamp.core.catalog

internal object SpecsBallsClock {
    fun all(): List<EffectSpec> = listOf(
        balls12(), balls13(), spheres29(), popcorn14(), sand70(), rings71(), cube72(), nexus28(), lumenjer82(), paintball83(),
        clock85(), text86(),
    )

    private fun balls12(): EffectSpec {
        val colorMode = Choice("colorMode", "Цвет", listOf(ChoiceOption("Белые", 0), ChoiceOption("Цветные", 1)), 1)
        val trailW = Slider("trailW", "Длина следа", 1, 127, 127, visibleWhen = Visibility.Eq("colorMode", 0))
        val trailC = Slider("trailC", "Длина следа", 0, 127, 0, visibleWhen = Visibility.Eq("colorMode", 1))
        val count = Slider("scale", "Количество", 1, 100, 26)
        val defaults = mapOf("colorMode" to 1, "trailW" to 127, "trailC" to 0, "scale" to 26)
        return effect(
            12, "balls", Section.BALLS, "Мячики",
            controls = listOf(colorMode, trailW, trailC, count), defaults = defaults,
            encode = { st ->
                val s = if ((st["colorMode"] ?: 1) == 0) 128 - (st["trailW"] ?: 127).coerceIn(1, 127)
                else 128 + (127 - (st["trailC"] ?: 0).coerceIn(0, 127))
                intArrayOf(s, (st["scale"] ?: 26).coerceIn(1, 100))
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                if (s < 128) mapOf("colorMode" to 0, "trailW" to (128 - s), "trailC" to 0, "scale" to M.coerceIn(1, 100))
                else mapOf("colorMode" to 1, "trailW" to 127, "trailC" to (255 - s).coerceIn(0, 127), "scale" to M.coerceIn(1, 100))
            },
            keywords = listOf("мячики", "шарики", "мячи", "прыгают"),
            description = "Прыгающие мячики: белые или цветные, длина следа и количество.",
            stateValid = { st ->
                if ((st["colorMode"] ?: 1) == 0) (st["trailC"] ?: 0) == 0 else (st["trailW"] ?: 127) == 127
            },
        )
    }

    private fun balls13(): EffectSpec = pal9Effect(
        13, "balls", Section.BALLS, "Мячики", "Без границ",
        speedLabel = "Длина следа", speedMode = SliderMode.REVERSED, kLabel = "Количество",
        keywords = listOf("мячики", "без границ", "шарики", "отскок"),
        description = "Мячики без границ с палитрой, количеством и длиной следа.",
    )

    private fun spheres29(): EffectSpec = pal9Effect(
        29, "spheres", Section.BALLS, "Шары",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, kLabel = "Количество",
        keywords = listOf("шары", "сферы", "шарики"),
        description = "Цветные шары с палитрой и количеством.",
    )

    private fun popcorn14(): EffectSpec {
        val speed = Slider("speed", "Скорость", 0, 254, 32, step = 2)
        val parity = Choice("parity", "Раскраска", listOf(ChoiceOption("Раскраска 1", 0), ChoiceOption("Раскраска 2", 1)), 0)
        val pal = Palette("palette", "Палитра", Pal.PAL9, 1, kLabel = "Количество", kDefault = 5)
        val defaults = mapOf("speed" to 32, "parity" to 0, "palette" to 1, "palette_k" to 5)
        return effect(
            14, "popcorn", Section.BALLS, "Попкорн",
            controls = listOf(speed, parity, pal), defaults = defaults,
            encode = { st ->
                val rawS = (st["speed"] ?: 32).coerceIn(0, 254) + (st["parity"] ?: 0)
                val p = (st["palette"] ?: 1).coerceIn(0, 8)
                val k = pal.rawK(st["palette_k"] ?: 5).coerceIn(1, 11)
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
            keywords = listOf("попкорн", "кукуруза", "взрывы"),
            description = "Взрывающийся попкорн: палитра, количество и раскраска.",
        )
    }

    private fun sand70(): EffectSpec = plain(
        70, "sand", Section.BALLS, "Цветные драже",
        speedLabel = "Скорость", scaleLabel = "Высота насыпи",
        keywords = listOf("драже", "песок", "насыпь", "шарики"),
        description = "Цветные драже наполняют лампу до выбранной высоты и осыпаются.",
    )

    private fun rings71(): EffectSpec = pal9Effect(
        71, "rings", Section.BALLS, "Кодовый замок",
        speedLabel = "Скорость", kLabel = "Толщина колец",
        keywords = listOf("кодовый замок", "кольца", "код", "барабаны"),
        description = "Вращающиеся кодовые кольца: палитра и толщина колец.",
    )

    private fun cube72(): EffectSpec {
        val speed = Slider("speed", "Скорость", 100, 252, 232, step = 2, mode = SliderMode.LOG_FRAME)
        val parity = Choice("parity", "Ячейки", listOf(ChoiceOption("Квадратные", 0), ChoiceOption("Вытянутые", 1)), 1)
        val options = Pal.PAL9 + PaletteOption("Белый", listOf(0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF))
        val pal = Palette("palette", "Палитра", options, 8, kLabel = "Размер ячейки", kDefault = 1)
        val defaults = mapOf("speed" to 232, "parity" to 1, "palette" to 8, "palette_k" to 1)
        return effect(
            72, "cube", Section.BALLS, "Кубик Рубика",
            controls = listOf(speed, parity, pal), defaults = defaults,
            encode = { st ->
                val rawS = (st["speed"] ?: 232).coerceIn(100, 252) - (st["parity"] ?: 1)
                val p = (st["palette"] ?: 8).coerceIn(0, 9)
                val m = if (p == 9) 100 else p * 11 + pal.rawK(st["palette_k"] ?: 1).coerceIn(1, 11)
                intArrayOf(rawS, m)
            },
            decode = { S, M ->
                val s = S.coerceIn(99, 252)
                val base = (s + (s and 1)).coerceIn(100, 252)
                val parity = s and 1
                if (M >= 100) mapOf("speed" to base, "parity" to parity, "palette" to 9, "palette_k" to 1)
                else {
                    val m = M.coerceIn(1, 99)
                    mapOf("speed" to base, "parity" to parity, "palette" to ((m - 1) / 11).coerceIn(0, 8), "palette_k" to (((m - 1) % 11) + 1))
                }
            },
            keywords = listOf("кубик рубика", "кубик", "ячейки", "головоломка"),
            description = "Кубик Рубика: палитра, размер ячейки, квадратные или вытянутые ячейки, белый вариант.",
            stateValid = { st -> (st["palette"] ?: 8) != 9 || (st["palette_k"] ?: 1) == 1 },
        )
    }

    private fun nexus28(): EffectSpec = plain(
        28, "nexus", Section.BALLS, "Nexus",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Количество",
        keywords = listOf("nexus", "нексус", "частицы", "связи"),
        description = "Связанные частицы Nexus.",
    )

    private fun lumenjer82(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 252, 223, mode = SliderMode.LOG_FRAME)
        val set = Choice(
            "set", "Набор палитр",
            listOf(ChoiceOption("Общие", 0), ChoiceOption("Огненные", 1), ChoiceOption("Случайные цвета", 2)), 0,
        )
        val common = Palette("common", "Палитра", Pal.PAL9, 7, visibleWhen = Visibility.Eq("set", 0))
        val fire = Palette("fire", "Палитра", Pal.FIRE9_39, 1, visibleWhen = Visibility.Eq("set", 1))
        val commonM = intArrayOf(5, 11, 16, 22, 27, 33, 38, 44, 50)
        val fireM = intArrayOf(55, 61, 66, 72, 77, 83, 88, 94, 99)
        val defaults = mapOf("speed" to 223, "set" to 0, "common" to 7, "fire" to 1)
        return effect(
            82, "lumenjer", Section.BALLS, "Люменьер",
            controls = listOf(speed, set, common, fire), defaults = defaults,
            encode = { st ->
                val m = when (st["set"] ?: 0) {
                    0 -> commonM[(st["common"] ?: 7).coerceIn(0, 8)]
                    1 -> fireM[(st["fire"] ?: 1).coerceIn(0, 8)]
                    else -> 100
                }
                intArrayOf((st["speed"] ?: 223).coerceIn(1, 252), m)
            },
            decode = { S, M ->
                val sp = S.coerceIn(1, 252)
                when {
                    M <= 50 -> mapOf("speed" to sp, "set" to 0, "common" to ((M.coerceAtLeast(1) * 8.99) / 50.0).toInt().coerceIn(0, 8), "fire" to 1)
                    M < 100 -> mapOf("speed" to sp, "set" to 1, "common" to 7, "fire" to (((M - 50) * 8.99) / 50.0).toInt().coerceIn(0, 8))
                    else -> mapOf("speed" to sp, "set" to 2, "common" to 7, "fire" to 1)
                }
            },
            keywords = listOf("люменьер", "люмен", "искры", "палитра"),
            description = "Светящиеся точки: общие или огненные палитры либо случайные цвета.",
            stateValid = { st ->
                when (st["set"] ?: 0) {
                    0 -> (st["fire"] ?: 1) == 1
                    1 -> (st["common"] ?: 7) == 7
                    else -> (st["common"] ?: 7) == 7 && (st["fire"] ?: 1) == 1
                }
            },
        )
    }

    private fun paintball83(): EffectSpec = plain(
        83, "paintball", Section.BALLS, "Пейнтбол",
        speedLabel = "Скорость", scaleLabel = "Скорость смены цвета", scaleMode = SliderMode.REVERSED,
        keywords = listOf("пейнтбол", "краска", "выстрелы", "шарики"),
        description = "Цветные шарики с краской, меняющие цвет.",
    )

    // ---------------- CLOCK ----------------

    private fun clock85(): EffectSpec {
        val x = Slider("x", "Положение по горизонтали", 0, 15, 4)
        val y = Slider("y", "Положение по вертикали", 0, 2, 0)
        val hue = Hue("hue", "Оттенок", 1, 100, 100, specials = listOf(HueSpecial("Белый", 100)))
        val defaults = mapOf("x" to 4, "y" to 0, "hue" to 100)
        return effect(
            85, "clock", Section.CLOCK, "Часы",
            controls = listOf(x, y, hue), defaults = defaults,
            encode = { st ->
                val px = (st["x"] ?: 4).coerceIn(0, 15)
                val py = (st["y"] ?: 0).coerceIn(0, 2)
                intArrayOf(1 + px + 16 * py, (st["hue"] ?: 100).coerceIn(1, 100))
            },
            decode = { S, M ->
                val s = (S.coerceIn(1, 245) - 1)
                mapOf("x" to (s % 16), "y" to ((s / 16) % 3), "hue" to M.coerceIn(1, 100))
            },
            keywords = listOf("часы", "время", "цифры"),
            description = "Цифровые часы; положение цифр можно сдвигать по горизонтали и вертикали.",
        )
    }

    private fun text86(): EffectSpec = hueEffect(
        86, "text", Section.CLOCK, "Бегущая строка",
        speedLabel = "Скорость", speedMode = SliderMode.REVERSED, hueLabel = "Оттенок",
        keywords = listOf("бегущая строка", "текст", "надпись"),
        description = "Бегущая строка с вашим текстом; чем выше скорость, тем быстрее бежит строка.",
    )
}
