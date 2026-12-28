package lamp.core.catalog

internal object Pal {
    val PAL9: List<PaletteOption> = listOf(
        PaletteOption("Party", listOf(0x5500AB, 0x84007C, 0xE5001B, 0x1B5AE5)),
        PaletteOption("Ocean", listOf(0x001040, 0x00308A, 0x0060C0, 0x40D0FF)),
        PaletteOption("Lava", listOf(0x000000, 0x6A0000, 0xE5001B, 0xFF9A00)),
        PaletteOption("Heat", listOf(0x000000, 0x990000, 0xFF0000, 0xFFB000)),
        PaletteOption("Waterfall", listOf(0x060707, 0x242A28, 0x6B6C70, 0xDEDFE0)),
        PaletteOption("Cloud", listOf(0x0A1A8A, 0x3A7AD0, 0x9AD0F0, 0xFFFFFF)),
        PaletteOption("Forest", listOf(0x003000, 0x006000, 0x2F9A0F, 0x90FF40)),
        PaletteOption("Rainbow", listOf(0xFF0000, 0xABAB00, 0x00FF00, 0x0055FF)),
        PaletteOption("RainbowStripe", listOf(0xFF0000, 0x000000, 0x00FF00, 0x0000FF)),
    )

    /** FIRE9 for ids 19, 41, 45: WoodFire, NormalFire, NormalFire2, Heat, Waterfall, CopperFire, AlcoholFire, RubidiumFire, PotassiumFire. */
    val FIRE9: List<PaletteOption> = listOf(
        PaletteOption("WoodFire", listOf(0x330E00, 0xCC3700, 0xFF7F00, 0xFFCD00)),
        PaletteOption("NormalFire", listOf(0x330000, 0xCC0000, 0xFF3C00, 0xFF7800)),
        PaletteOption("NormalFire2", listOf(0x560000, 0x9A0011, 0xF0350F, 0xFFD400)),
        PaletteOption("Heat", listOf(0x000000, 0x990000, 0xFF0000, 0xFFB000)),
        PaletteOption("Waterfall", listOf(0x060707, 0x242A28, 0x6B6C70, 0xDEDFE0)),
        PaletteOption("CopperFire", listOf(0x001A00, 0x006600, 0x45B313, 0x94F530)),
        PaletteOption("AlcoholFire", listOf(0x000033, 0x0000CC, 0x004CFF, 0x36C5FD)),
        PaletteOption("RubidiumFire", listOf(0x0F001A, 0x3C0068, 0x3C0084, 0x0F0089)),
        PaletteOption("PotassiumFire", listOf(0x0F001A, 0x3C0068, 0x7643B7, 0xBE4BBE)),
    )

    /** Fire set for ids 39 and 82: WoodFire, NormalFire, NormalFire2, LithiumFire, SodiumFire, CopperFire, AlcoholFire, RubidiumFire, PotassiumFire. */
    val FIRE9_39: List<PaletteOption> = listOf(
        PaletteOption("WoodFire", listOf(0x330E00, 0xCC3700, 0xFF7F00, 0xFFCD00)),
        PaletteOption("NormalFire", listOf(0x330000, 0xCC0000, 0xFF3C00, 0xFF7800)),
        PaletteOption("NormalFire2", listOf(0x560000, 0x9A0011, 0xF0350F, 0xFFD400)),
        PaletteOption("LithiumFire", listOf(0x240707, 0x8E1B1B, 0xF0A0A9, 0xFF369E)),
        PaletteOption("SodiumFire", listOf(0x332100, 0x996300, 0xFFB900, 0xF8CD06)),
        PaletteOption("CopperFire", listOf(0x001A00, 0x006600, 0x45B313, 0x94F530)),
        PaletteOption("AlcoholFire", listOf(0x000033, 0x0000CC, 0x004CFF, 0x36C5FD)),
        PaletteOption("RubidiumFire", listOf(0x0F001A, 0x3C0068, 0x3C0084, 0x0F0089)),
        PaletteOption("PotassiumFire", listOf(0x0F001A, 0x3C0068, 0x7643B7, 0xBE4BBE)),
    )

    val WATERFALL7: List<PaletteOption> = listOf(
        PaletteOption("Лава", listOf(0x000000, 0x6A0000, 0xE5001B, 0xFF9A00)),
        PaletteOption("Огонь", listOf(0x000000, 0x990000, 0xFF3C00, 0xFFB000)),
        PaletteOption("Вода", listOf(0x060707, 0x242A28, 0x6B6C70, 0xDEDFE0)),
        PaletteOption("Небо", listOf(0x0A1A8A, 0x3A7AD0, 0x9AD0F0, 0xFFFFFF)),
        PaletteOption("Лес", listOf(0x003000, 0x006000, 0x2F9A0F, 0x90FF40)),
        PaletteOption("Радуга", listOf(0xFF0000, 0xABAB00, 0x00FF00, 0x0055FF)),
        PaletteOption("Радужные полосы", listOf(0xFF0000, 0x000000, 0x00FF00, 0x0000FF)),
    )
}

/** Plain effect with two sliders: "speed" and "scale". */
internal fun plain(
    id: Int,
    cardId: String,
    section: Section,
    title: String,
    variant: String? = null,
    speedLabel: String = "Скорость",
    speedMode: SliderMode = if (id >= 38) SliderMode.LOG_FRAME else SliderMode.RAW,
    scaleLabel: String = "Масштаб",
    scaleMode: SliderMode = SliderMode.RAW,
    keywords: List<String> = emptyList(),
    description: String = "",
): EffectSpec {
    val sMin = Reg.speedMin(id); val sMax = Reg.speedMax(id); val sDefRaw = Reg.speedDef(id)
    val mMin = Reg.scaleMin(id); val mMax = Reg.scaleMax(id); val mDefRaw = Reg.scaleDef(id)
    val sDef = if (speedMode == SliderMode.REVERSED) sMin + sMax - sDefRaw else sDefRaw
    val mDef = if (scaleMode == SliderMode.REVERSED) mMin + mMax - mDefRaw else mDefRaw
    val sp = Slider("speed", speedLabel, sMin, sMax, sDef, mode = speedMode)
    val sc = Slider("scale", scaleLabel, mMin, mMax, mDef, mode = scaleMode)
    return effect(
        id = id, cardId = cardId, section = section, title = title, variant = variant,
        controls = listOf(sp, sc),
        defaults = mapOf("speed" to sDef, "scale" to mDef),
        encode = { st -> intArrayOf(sp.toRaw(st["speed"] ?: sDef), sc.toRaw(st["scale"] ?: mDef)) },
        decode = { S, M -> mapOf("speed" to sp.fromRaw(S), "scale" to sc.fromRaw(M)) },
        keywords = keywords, description = description,
    )
}

/** Speed slider + hue slider. */
internal fun hueEffect(
    id: Int,
    cardId: String,
    section: Section,
    title: String,
    variant: String? = null,
    speedLabel: String = "Скорость",
    speedMode: SliderMode = if (id >= 38) SliderMode.LOG_FRAME else SliderMode.RAW,
    hueLabel: String = "Оттенок",
    hueMin: Int = 1,
    hueMax: Int = 100,
    hueSpecials: List<HueSpecial> = emptyList(),
    hueScale: Float = 2.55f,
    keywords: List<String> = emptyList(),
    description: String = "",
): EffectSpec {
    val sMin = Reg.speedMin(id); val sMax = Reg.speedMax(id); val sDefRaw = Reg.speedDef(id)
    val sDef = if (speedMode == SliderMode.REVERSED) sMin + sMax - sDefRaw else sDefRaw
    val hDefRaw = Reg.scaleDef(id)
    val sp = Slider("speed", speedLabel, sMin, sMax, sDef, mode = speedMode)
    val hue = Hue("hue", hueLabel, hueMin, hueMax, hDefRaw.coerceIn(hueMin, hueMax), hueScale = hueScale, specials = hueSpecials)
    return effect(
        id = id, cardId = cardId, section = section, title = title, variant = variant,
        controls = listOf(sp, hue),
        defaults = mapOf("speed" to sDef, "hue" to hue.default),
        encode = { st -> intArrayOf(sp.toRaw(st["speed"] ?: sDef), (st["hue"] ?: hue.default).coerceIn(hueMin, hueMax)) },
        decode = { S, M -> mapOf("speed" to sp.fromRaw(S), "hue" to M.coerceIn(hueMin, hueMax)) },
        keywords = keywords, description = description,
    )
}

/** Speed slider + PAL9 palette (+ optional k, optionally reversed). */
internal fun pal9Effect(
    id: Int,
    cardId: String,
    section: Section,
    title: String,
    variant: String? = null,
    speedLabel: String = "Скорость",
    speedMode: SliderMode = if (id >= 38) SliderMode.LOG_FRAME else SliderMode.RAW,
    kLabel: String? = null,
    kReversed: Boolean = false,
    paletteLabel: String = "Палитра",
    options: List<PaletteOption> = Pal.PAL9,
    keywords: List<String> = emptyList(),
    description: String = "",
): EffectSpec {
    val sMin = Reg.speedMin(id); val sMax = Reg.speedMax(id); val sDefRaw = Reg.speedDef(id)
    val sDef = if (speedMode == SliderMode.REVERSED) sMin + sMax - sDefRaw else sDefRaw
    val mDef = Reg.scaleDef(id)
    val defPal = ((mDef - 1).coerceAtLeast(0) / 11).coerceIn(0, 8)
    val defKRaw = ((mDef - 1).coerceAtLeast(0) % 11) + 1
    val pal = Palette("palette", paletteLabel, options, defPal, kLabel = kLabel, kDefault = if (kReversed) 12 - defKRaw else defKRaw, kReversed = kReversed)
    val sp = Slider("speed", speedLabel, sMin, sMax, sDef, mode = speedMode)
    val defs = LinkedHashMap<String, Int>()
    defs["speed"] = sDef
    defs["palette"] = defPal
    if (kLabel != null) defs[pal.kKey] = pal.kDefault
    return effect(
        id = id, cardId = cardId, section = section, title = title, variant = variant,
        controls = listOf(sp, pal),
        defaults = defs,
        encode = { st ->
            val p = (st["palette"] ?: defPal).coerceIn(0, 8)
            val kRaw = if (kLabel != null) pal.rawK(st[pal.kKey] ?: pal.kDefault).coerceIn(1, 11) else 1
            intArrayOf(sp.toRaw(st["speed"] ?: sDef), p * 11 + kRaw)
        },
        decode = { S, M ->
            val m = M.coerceIn(1, 100)
            val p = ((m - 1) / 11).coerceIn(0, 8)
            val kRaw = ((m - 1) % 11) + 1
            val out = LinkedHashMap<String, Int>()
            out["speed"] = sp.fromRaw(S)
            out["palette"] = p
            if (kLabel != null) out[pal.kKey] = pal.displayK(kRaw)
            out
        },
        keywords = keywords, description = description,
    )
}

/** Speed slider (even base values + parity choice) used by parity-in-speed effects. */
internal fun paritySpeed(id: Int, label: String, defaultParity: Int = 0, parityLabel: String = "Режим", options: List<ChoiceOption>): Pair<List<ControlSpec>, Map<String, Int>> {
    val sMin = Reg.speedMin(id); val sMax = Reg.speedMax(id); val sDefRaw = Reg.speedDef(id)
    val base = sDefRaw and 1.inv()
    val sp = Slider("speed", label, sMin, sMax, base, step = 2, mode = if (id >= 38) SliderMode.LOG_FRAME else SliderMode.RAW)
    val ch = Choice("parity", parityLabel, options, defaultParity)
    return listOf(sp, ch) to mapOf("speed" to base, "parity" to defaultParity)
}

/** Speed slider (even base values) + parity choice for parity-in-scale effects. */
internal fun parityScale(id: Int, label: String, parityLabel: String, options: List<ChoiceOption>, defaultParity: Int): Pair<List<ControlSpec>, Map<String, Int>> {
    val sMin = Reg.scaleMin(id); val sMax = Reg.scaleMax(id); val sDefRaw = Reg.scaleDef(id)
    val base = sDefRaw and 1.inv()
    val sp = Slider("scale", label, sMin, sMax, base, step = 2)
    val ch = Choice("parity", parityLabel, options, defaultParity)
    return listOf(sp, ch) to mapOf("scale" to base, "parity" to defaultParity)
}
