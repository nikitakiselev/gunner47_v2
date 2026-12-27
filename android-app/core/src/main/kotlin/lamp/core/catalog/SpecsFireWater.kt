package lamp.core.catalog

internal object SpecsFireWater {
    fun all(): List<EffectSpec> = listOf(
        fire42(), fire39(), fire40(), fire2020(), fire19(), flame18(), firefly61(), firefly62(),
        whirl43(), whirl44(), magma45(), lava5(), lavalamp34(),
        waterfall47(), waterfall48(), ocean11(), pacific20(), pool49(), drops37(), boil46(),
    )

    private val COMMON39 = intArrayOf(5, 11, 16, 22, 27, 33, 38, 44, 50)
    private val FIRE39 = intArrayOf(55, 61, 66, 72, 77, 83, 88, 94, 100)
    private val FIRE9_ORDER = intArrayOf(0, 7, 1, 6, 2, 5, 3, 4)

    private fun fire42(): EffectSpec = hueEffect(
        42, "fire", Section.FIRE, "Огонь", "Одноцветный",
        speedLabel = "Скорость", hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Белый", 100)),
        keywords = listOf("огонь", "пламя", "костёр", "камин", "тёплый", "белый огонь"),
        description = "Ламповый огонь одного оттенка; на максимуме оттенка — белый огонь.",
    )

    private fun fire39(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 225, mode = SliderMode.LOG_FRAME)
        val set = Choice("set", "Набор палитр", listOf(ChoiceOption("Общие", 0), ChoiceOption("Огненные", 1)), 1)
        val common = Palette("common", "Палитра", Pal.PAL9, 0, visibleWhen = Visibility.Eq("set", 0))
        val fire = Palette("fire", "Палитра", Pal.FIRE9_39, 1, visibleWhen = Visibility.Eq("set", 1))
        val defaults = mapOf("speed" to 225, "set" to 1, "common" to 0, "fire" to 1)
        return effect(
            39, "fire", Section.FIRE, "Огонь", "2012",
            controls = listOf(speed, set, common, fire),
            defaults = defaults,
            encode = { st ->
                val m = if ((st["set"] ?: 1) == 0) {
                    COMMON39[(st["common"] ?: 0).coerceIn(0, 8)]
                } else {
                    FIRE39[(st["fire"] ?: 1).coerceIn(0, 8)]
                }
                intArrayOf((st["speed"] ?: 225).coerceIn(99, 252), m)
            },
            decode = { S, M ->
                val sp = S.coerceIn(99, 252)
                if (M <= 50) {
                    val p = ((M.coerceAtLeast(1) * 8.99) / 50.0).toInt().coerceIn(0, 8)
                    mapOf("speed" to sp, "set" to 0, "common" to p, "fire" to 1)
                } else {
                    val p = (((M.coerceAtMost(100) - 50) * 8.99) / 50.0).toInt().coerceIn(0, 8)
                    mapOf("speed" to sp, "set" to 1, "common" to 0, "fire" to p)
                }
            },
            stateValid = { st ->
                if ((st["set"] ?: 1) == 0) (st["fire"] ?: 1) == 1 && (st["common"] ?: 0) in 0..8
                else (st["common"] ?: 0) == 0 && (st["fire"] ?: 1) in 0..8
            },
            keywords = listOf("огонь", "пламя", "2012", "камин", "костёр", "палитра"),
            description = "Классический огонь 2012 года с общими или огненными палитрами.",
        )
    }

    private fun fire40(): EffectSpec = plain(
        40, "fire", Section.FIRE, "Огонь", "2018",
        speedLabel = "Скорость", scaleLabel = "Примесь зелёного",
        keywords = listOf("огонь", "пламя", "2018", "камин", "костёр"),
        description = "Огонь 2018 года; примесь зелёного уводит цвет от красного к жёлтому.",
    )

    private fun fire2020(): EffectSpec {
        val speed = Slider("speed", "Скорость", 120, 252, 220, mode = SliderMode.LOG_FRAME)
        val pal = Palette("palette", "Палитра", Pal.FIRE9, 1, kLabel = "Размер языков", kDefault = 9)
        val defaults = mapOf("speed" to 220, "palette" to 1, "palette_k" to 9)
        return effect(
            41, "fire", Section.FIRE, "Огонь", "2020",
            controls = listOf(speed, pal), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 1).coerceIn(0, 8)
                val k = pal.rawK(st["palette_k"] ?: 9).coerceIn(1, 11)
                intArrayOf((st["speed"] ?: 220).coerceIn(120, 252), p * 11 + k)
            },
            decode = { S, M ->
                val m = M.coerceIn(1, 100)
                val p = ((m - 1) / 11).coerceIn(0, 8)
                val k = ((m - 1) % 11) + 1
                mapOf("speed" to S.coerceIn(120, 252), "palette" to p, "palette_k" to k)
            },
            keywords = listOf("огонь", "пламя", "2020", "камин", "палитра"),
            description = "Огонь 2020 года с огненными палитрами и регулируемым размером языков.",
        )
    }

    private fun fire19(): EffectSpec {
        val speed = Slider("speed", "Скорость", 0, 254, 50, step = 2, mode = SliderMode.RAW)
        val parity = Choice(
            "parity", "Высота пламени",
            listOf(ChoiceOption("Растёт с размером языков", 0), ChoiceOption("Фиксированная", 1)), 1,
        )
        val pal = Palette("palette", "Палитра", Pal.FIRE9, 0, kLabel = "Размер языков", kDefault = 11)
        val defaults = mapOf("speed" to 50, "parity" to 1, "palette" to 0, "palette_k" to 11)
        return effect(
            19, "fire", Section.FIRE, "Огонь", "2021",
            controls = listOf(speed, parity, pal), defaults = defaults,
            encode = { st ->
                val s = (st["speed"] ?: 50).coerceIn(0, 254)
                val rawS = (s + (st["parity"] ?: 1)).coerceIn(1, 255)
                val p = (st["palette"] ?: 0).coerceIn(0, 8)
                val k = pal.rawK(st["palette_k"] ?: 11).coerceIn(1, 11)
                intArrayOf(rawS, p * 11 + k)
            },
            decode = { S, M ->
                val s = S.coerceIn(1, 255)
                val base = (s and 1.inv()).coerceIn(0, 254)
                val parity = s and 1
                val m = M.coerceIn(1, 100)
                val p = ((m - 1) / 11).coerceIn(0, 8)
                val k = ((m - 1) % 11) + 1
                mapOf("speed" to base, "parity" to parity, "palette" to p, "palette_k" to k)
            },
            stateValid = { st -> st.getValue("speed") + st.getValue("parity") in 1..255 },
            keywords = listOf("огонь", "пламя", "2021", "камин", "палитра"),
            description = "Огонь 2021 года: фиксированная высота пламени или зависящая от размера языков.",
        )
    }

    private fun flame18(): EffectSpec {
        val speed = Slider("speed", "Количество языков", 1, 255, 53)
        val color = Hue("color", "Оттенок", 0, 31, 0, hueScale = 8f)
        val height = Slider("height", "Высота языков", 0, 7, 3)
        val defaults = mapOf("speed" to 53, "color" to 0, "height" to 3)
        return effect(
            18, "fire", Section.FIRE, "Огонь", "Языки пламени",
            controls = listOf(speed, color, height), defaults = defaults,
            encode = { st ->
                val c = (st["color"] ?: 0).coerceIn(0, 31)
                val h = (st["height"] ?: 3).coerceIn(0, 7)
                val r = (FIRE9_ORDER[h] - 3 + 8) % 8
                intArrayOf((st["speed"] ?: 53).coerceIn(1, 255), c * 8 + r)
            },
            decode = { S, M ->
                val m = M.coerceIn(0, 255)
                val c = (m / 8).coerceIn(0, 31)
                val r = (m + 3) % 8
                val h = FIRE9_ORDER.indexOf(r).let { if (it < 0) 3 else it }
                mapOf("speed" to S.coerceIn(1, 255), "color" to c, "height" to h)
            },
            keywords = listOf("огонь", "пламя", "языки", "искры", "костёр", "камин"),
            description = "Живые языки пламени: количество, оттенок и высота языков.",
        )
    }

    private fun firefly61(): EffectSpec = plain(
        61, "firefly", Section.FIRE, "Парящий огонь", "Парящий",
        speedLabel = "Скорость", scaleLabel = "Длина следа", scaleMode = SliderMode.REVERSED,
        keywords = listOf("огонь", "искры", "парящий", "угольки"),
        description = "Парящие искры с затухающим следом.",
    )

    private fun firefly62(): EffectSpec = plain(
        62, "firefly", Section.FIRE, "Парящий огонь", "Верховой",
        speedLabel = "Скорость", scaleLabel = "Длина следа", scaleMode = SliderMode.REVERSED,
        keywords = listOf("огонь", "искры", "верховой", "угольки"),
        description = "Верховой огонь: искры поднимаются вверх и оставляют след.",
    )

    private fun whirl43(): EffectSpec = hueEffect(
        43, "whirl", Section.FIRE, "Вихри", "Одноцветные",
        speedLabel = "Скорость", hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Белый", 100)),
        keywords = listOf("вихри", "пламя", "огонь", "спираль"),
        description = "Одноцветные вихри пламени.",
    )

    private fun whirl44(): EffectSpec = pal9Effect(
        44, "whirl", Section.FIRE, "Вихри", "Палитра",
        speedLabel = "Скорость", kLabel = null,
        keywords = listOf("вихри", "разноцветные", "палитра", "спираль"),
        description = "Разноцветные вихри по выбранной палитре.",
    )

    private fun magma45(): EffectSpec {
        val speed = Slider("speed", "Скорость", 150, 252, 198, mode = SliderMode.LOG_FRAME)
        val pal = Palette("palette", "Палитра", Pal.FIRE9, 1, kLabel = "Количество частиц", kDefault = 9)
        val defaults = mapOf("speed" to 198, "palette" to 1, "palette_k" to 9)
        return effect(
            45, "magma", Section.FIRE, "Магма",
            controls = listOf(speed, pal), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 1).coerceIn(0, 8)
                val k = pal.rawK(st["palette_k"] ?: 9).coerceIn(1, 11)
                intArrayOf((st["speed"] ?: 198).coerceIn(150, 252), p * 11 + k)
            },
            decode = { S, M ->
                val m = M.coerceIn(1, 100)
                mapOf("speed" to S.coerceIn(150, 252), "palette" to ((m - 1) / 11).coerceIn(0, 8), "palette_k" to (((m - 1) % 11) + 1))
            },
            keywords = listOf("магма", "лава", "огонь", "вулкан", "палитра"),
            description = "Кипящая магма с огненными палитрами.",
        )
    }

    private fun lava5(): EffectSpec = plain(
        5, "lava", Section.FIRE, "Лава",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("лава", "огонь", "вулкан"),
        description = "Медленно текущая лава.",
    )

    private fun lavalamp34(): EffectSpec = hueEffect(
        34, "lavalamp", Section.FIRE, "Лавовая лампа",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Цвет меняется сам", 1), HueSpecial("Белый", 100)),
        keywords = listOf("лавовая лампа", "лава", "пузыри", "спокойное"),
        description = "Плавные пузыри лавовой лампы; цвет можно задать или доверить автоматической смене.",
    )

    // ---------------- WATER ----------------

    private fun waterfall47(): EffectSpec = hueEffect(
        47, "waterfall", Section.WATER, "Водопад", "Свой цвет",
        speedLabel = "Скорость", hueLabel = "Оттенок",
        hueSpecials = listOf(HueSpecial("Натуральная вода", 100)),
        keywords = listOf("водопад", "вода", "поток", "река"),
        description = "Огненный водопад в выбранном цвете; на максимуме — натуральная вода.",
    )

    private fun waterfall48(): EffectSpec {
        val speed = Slider("speed", "Скорость", 99, 252, 197, mode = SliderMode.LOG_FRAME)
        val pal = Palette("palette", "Палитра", Pal.WATERFALL7, 1, kLabel = "Охлаждение", kMin = 0, kMax = 15, kDefault = 6)
        val defaults = mapOf("speed" to 197, "palette" to 1, "palette_k" to 6)
        val bases = intArrayOf(1, 16, 32, 48, 64, 80, 96)
        return effect(
            48, "waterfall", Section.WATER, "Водопад", "Готовые палитры",
            controls = listOf(speed, pal), defaults = defaults,
            encode = { st ->
                val p = (st["palette"] ?: 1).coerceIn(0, 6)
                val k = pal.rawK(st["palette_k"] ?: 6).coerceIn(0, 15)
                // firmware: palette by ranges [<16, <32, ... <96, else] and cooling = Scale % 16;
                // Lava occupies 1..15 (Scale=0 never occurs), other palettes start at their base (16,32,...,96).
                val rawScale = if (p == 0) k.coerceIn(1, 15) else (bases[p] + k).coerceAtMost(100)
                intArrayOf((st["speed"] ?: 197).coerceIn(99, 252), rawScale)
            },
            decode = { S, M ->
                val m = M.coerceIn(0, 100)
                val p = when {
                    m <= 15 -> 0
                    m <= 31 -> 1
                    m <= 47 -> 2
                    m <= 63 -> 3
                    m <= 79 -> 4
                    m <= 95 -> 5
                    else -> 6
                }
                val k = if (p == 6) (m - 96).coerceIn(0, 4) else m % 16
                mapOf("speed" to S.coerceIn(99, 252), "palette" to p, "palette_k" to k)
            },
            stateValid = { st ->
                val p = st["palette"] ?: 0
                val k = st["palette_k"] ?: 0
                (p != 0 || k in 1..15) && (p != 6 || k in 0..4) && k in 0..15
            },
            keywords = listOf("водопад", "вода", "палитра", "лава", "огонь", "небо", "лес", "радуга"),
            description = "Водопад 4 в 1: готовая палитра (лава, огонь, вода, небо, лес, радуга) и охлаждение.",
        )
    }

    private fun ocean11(): EffectSpec = plain(
        11, "ocean", Section.WATER, "Океан",
        speedLabel = "Скорость", speedMode = SliderMode.RAW, scaleLabel = "Мелкость узора",
        keywords = listOf("океан", "море", "вода", "волны"),
        description = "Спокойные волны океана.",
    )

    private fun pacific20(): EffectSpec {
        val speed = Slider("speed", "Скорость", 1, 255, 127)
        return effect(
            20, "pacific", Section.WATER, "Тихий океан",
            controls = listOf(speed), defaults = mapOf("speed" to 127),
            encode = { st -> intArrayOf((st["speed"] ?: 127).coerceIn(1, 255), 100) },
            decode = { S, _ -> mapOf("speed" to S.coerceIn(1, 255)) },
            keywords = listOf("тихий океан", "море", "вода", "спокойное", "волны", "медленно"),
            description = "Медленные волны тихого океана; у эффекта только скорость.",
        )
    }

    private fun pool49(): EffectSpec = hueEffect(
        49, "pool", Section.WATER, "Бассейн",
        speedLabel = "Скорость", hueLabel = "Оттенок воды",
        keywords = listOf("бассейн", "вода", "блики", "волны"),
        description = "Блики на воде в бассейне выбранного оттенка.",
    )

    private fun drops37(): EffectSpec {
        val speed = Slider("speed", "Количество капель", 1, 255, 71)
        val hue = Hue("hue", "Оттенок", 1, 100, 59, specials = listOf(HueSpecial("Радуга", 1), HueSpecial("Белые", 100)))
        val defaults = mapOf("speed" to 71, "hue" to 59)
        return effect(
            37, "drops", Section.WATER, "Капли на стекле",
            controls = listOf(speed, hue), defaults = defaults,
            encode = { st -> intArrayOf((st["speed"] ?: 71).coerceIn(1, 255), (st["hue"] ?: 59).coerceIn(1, 100)) },
            decode = { S, M -> mapOf("speed" to S.coerceIn(1, 255), "hue" to M.coerceIn(1, 100)) },
            keywords = listOf("капли", "стекло", "дождь", "роса"),
            description = "Капли на стекле: количество капель и оттенок (радуга или белые).",
        )
    }

    private fun boil46(): EffectSpec = pal9Effect(
        46, "boil", Section.WATER, "Кипение",
        speedLabel = "Скорость", kLabel = "Размер узора",
        keywords = listOf("кипение", "вода", "пузыри", "лава"),
        description = "Кипящая поверхность с палитрой и размером узора.",
    )
}
