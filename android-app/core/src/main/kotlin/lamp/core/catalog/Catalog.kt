package lamp.core.catalog

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class Section(val title: String) {
    LIGHT("Свет и цвет"),
    FIRE("Огонь и лава"),
    WATER("Вода"),
    SKY("Небо и погода"),
    LIFE("Живое"),
    SPACE("Космос и частицы"),
    ABSTRACT("Абстракция"),
    BALLS("Шарики и механика"),
    CLOCK("Часы и текст"),
}

sealed interface Visibility {
    data object Always : Visibility
    data class Eq(val controlId: String, val value: Int) : Visibility

    fun isActive(state: Map<String, Int>): Boolean = when (this) {
        Always -> true
        is Eq -> state[controlId] == value
    }
}

enum class SliderMode { RAW, REVERSED, LOG_FRAME }

sealed interface ControlSpec {
    val id: String
    val label: String
    val visibleWhen: Visibility
}

/**
 * Integer slider. The state value is always the value the user sees (right = more of the label):
 *  - RAW: state == registry raw value;
 *  - REVERSED: raw = min + max - state (firmware's "обратная" parameters are flipped for the UI);
 *  - LOG_FRAME: state == raw registry speed, UI renders the position on a logarithmic pause scale
 *    (pause = 256 - speed for effects with id >= 38).
 */
data class Slider(
    override val id: String,
    override val label: String,
    val min: Int,
    val max: Int,
    val default: Int,
    val step: Int = 1,
    val mode: SliderMode = SliderMode.RAW,
    override val visibleWhen: Visibility = Visibility.Always,
) : ControlSpec {
    fun toRaw(value: Int): Int = when (mode) {
        SliderMode.RAW, SliderMode.LOG_FRAME -> value.coerceIn(min, max)
        SliderMode.REVERSED -> (min + max - value).coerceIn(min, max)
    }

    fun fromRaw(raw: Int): Int = when (mode) {
        SliderMode.RAW, SliderMode.LOG_FRAME -> raw.coerceIn(min, max)
        SliderMode.REVERSED -> (min + max - raw).coerceIn(min, max)
    }

    fun values(): List<Int> = (min..max step step).toList()

    /** Compose's real gesture coordinate, including the logarithmic frame-pause scale. */
    fun valueAtPosition(position: Float): Int {
        val last = (max - min) / step
        if (last == 0) return min
        val index = if (mode == SliderMode.LOG_FRAME) {
            val t = (position / 1000.0).coerceIn(0.0, 1.0)
            val a = ln((256 - min).toDouble())
            val b = ln((256 - max).toDouble())
            val raw = (256 - exp(a + (b - a) * t)).roundToInt()
            (raw - min + step / 2) / step
        } else position.roundToInt()
        return min + step * index.coerceIn(0, last)
    }
}

data class ChoiceOption(val label: String, val value: Int)

data class Choice(
    override val id: String,
    override val label: String,
    val options: List<ChoiceOption>,
    val default: Int,
    override val visibleWhen: Visibility = Visibility.Always,
) : ControlSpec

data class HueSpecial(val label: String, val value: Int)

/** Hue slider: state is the raw registry value (min..max); colour of a value = HSV(hueOffset + value * hueScale). */
data class Hue(
    override val id: String,
    override val label: String,
    val min: Int = 1,
    val max: Int = 100,
    val default: Int,
    val step: Int = 1,
    val hueScale: Float = 2.55f,
    val hueOffset: Int = 0,
    val specials: List<HueSpecial> = emptyList(),
    override val visibleWhen: Visibility = Visibility.Always,
) : ControlSpec {
    fun hueOf(value: Int): Int = (hueOffset + value * hueScale).toInt().coerceIn(0, 255)
    fun values(): List<Int> = (min..max step step).toList()
}

data class PaletteOption(val label: String, val swatches: List<Int>)

/**
 * Palette selector with optional second parameter k.
 * State keys: [id] = option index, and when [kLabel] != null: [id]_k = displayed k value.
 */
data class Palette(
    override val id: String,
    override val label: String,
    val options: List<PaletteOption>,
    val defaultOption: Int,
    val kLabel: String? = null,
    val kMin: Int = 1,
    val kMax: Int = 11,
    val kDefault: Int = 1,
    val kReversed: Boolean = false,
    override val visibleWhen: Visibility = Visibility.Always,
) : ControlSpec {
    val kKey: String get() = "${id}_k"
    /** raw k from displayed k. */
    fun rawK(displayK: Int): Int = if (kReversed) kMin + kMax - displayK else displayK
    /** displayed k from raw k. */
    fun displayK(rawK: Int): Int = if (kReversed) (kMin + kMax - rawK).coerceIn(kMin, kMax) else rawK.coerceIn(kMin, kMax)
    fun valuesK(): List<Int> = if (kLabel == null) emptyList() else (kMin..kMax).toList()
}

data class EffectSpec(
    val id: Int,
    val cardId: String,
    val section: Section,
    val cardTitle: String,
    val variant: String?,
    val speedMin: Int,
    val speedMax: Int,
    val speedDefault: Int,
    val scaleMin: Int,
    val scaleMax: Int,
    val scaleDefault: Int,
    val brightnessDefault: Int,
    val controls: List<ControlSpec>,
    val defaults: Map<String, Int>,
    val encode: (Map<String, Int>) -> IntArray,
    val decode: (Int, Int) -> Map<String, Int>,
    val keywords: List<String> = emptyList(),
    val description: String = "",
    /** Extra validity constraint for UI state (e.g. coupled sliders). */
    val stateValid: (Map<String, Int>) -> Boolean = { true },
) {
    /** Determine numeric bounds with the other controls fixed. All declared constrained grids are contiguous. */
    fun allowedSlider(state: Map<String, Int>, control: Slider): Slider? {
        val grid = control.min..control.max step control.step
        val lo = grid.firstOrNull { stateValid(state + (control.id to it)) } ?: return null
        val hi = grid.reversed().first { stateValid(state + (control.id to it)) }
        return when {
            lo == hi -> null
            lo == control.min && hi == control.max -> control
            else -> control.copy(min = lo, max = hi)
        }
    }

    /**
     * A discrete choice owns its mode. When it changes, project the dependent numeric setting,
     * not the mode encoded in the same byte. Never send a silently clamped, inconsistent state.
     */
    fun applyEdit(previous: Map<String, Int>, proposed: Map<String, Int>): Map<String, Int> {
        val changed = proposed.keys.filter { proposed[it] != previous[it] }
        if (changed.isEmpty()) return previous
        val next = proposed.toMutableMap()
        for (c in controls) if (!c.visibleWhen.isActive(next)) {
            next[c.id] = defaults.getValue(c.id)
            if (c is Palette && c.kLabel != null) next[c.kKey] = defaults.getValue(c.kKey)
        }
        if (stateValid(next)) return next
        val dimensions = controls.filter { it.visibleWhen.isActive(next) }.mapNotNull { c ->
            when (c) {
                is Slider -> c.id to c.values()
                is Palette -> if (c.kLabel != null) c.kKey to c.valuesK() else null
                else -> null
            }
        }
        // If the gesture itself was numeric, clamp it before considering a companion.
        for ((key, values) in dimensions.sortedBy { if (it.first in changed) 0 else 1 }) {
            val target = next.getValue(key)
            val best = values.filter { stateValid(next + (key to it)) }.minByOrNull { abs(it - target) }
            if (best != null) return next + (key to best)
        }
        return previous
    }

    val name: String get() = if (variant == null) cardTitle else "$cardTitle · $variant"
    val speedLabel: String get() = controls.firstOrNull { it.id == "speed" }?.label ?: "Скорость"
    val scaleLabel: String get() = controls.firstOrNull { it.id == "scale" || it.id == "hue" || it.id == "palette" }?.label ?: "Масштаб"
}

data class CardSpec(
    val id: String,
    val title: String,
    val section: Section,
    val effectIds: List<Int>,
    val keywords: List<String>,
)

object Catalog {
    val effects: List<EffectSpec> by lazy { SpecsLight.all() + SpecsFireWater.all() + SpecsSkyLife.all() + SpecsSpaceAbstract.all() + SpecsBallsClock.all() }
    val byId: Map<Int, EffectSpec> by lazy { effects.associateBy { it.id } }
    val cards: List<CardSpec> by lazy {
        val order = ArrayList<String>()
        val map = LinkedHashMap<String, MutableList<EffectSpec>>()
        for (e in effects) {
            if (!map.containsKey(e.cardId)) { order.add(e.cardId); map[e.cardId] = ArrayList() }
            map[e.cardId]!!.add(e)
        }
        order.map { id ->
            val list = map[id]!!
            CardSpec(
                id = id,
                title = list.first().cardTitle,
                section = list.first().section,
                effectIds = list.map { it.id },
                keywords = list.flatMap { it.keywords + it.name.lowercase() }.distinct(),
            )
        }
    }
    val cardsBySection: Map<Section, List<CardSpec>> by lazy { cards.groupBy { it.section } }
    val sections: List<Section> get() = Section.values().toList()

    /** Search by effect name, variant, card title and keywords (e.g. "камин", "дождь", "спокойное"). */
    fun search(query: String): List<EffectSpec> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return effects.filter { e ->
            val hay = (e.name + " " + e.keywords.joinToString(" ") + " " + e.description).lowercase()
            q.split(' ').filter { it.isNotEmpty() }.all { hay.contains(it) }
        }
    }

    fun cardsFor(query: String): List<CardSpec> {
        val ids = search(query).map { it.cardId }.toSet()
        return cards.filter { it.id in ids }
    }
}

/** Registry bounds and factory defaults from Constants.h (efList_1..3 + defaultSettings). */
internal object Reg {
    // id, speedMin, speedMax, scaleMin, scaleMax, brightnessDefault
    private val bounds = arrayOf(
        intArrayOf(0, 1, 255, 1, 100, 9), intArrayOf(1, 1, 255, 1, 100, 9), intArrayOf(2, 1, 255, 1, 255, 10), intArrayOf(3, 1, 150, 1, 100, 11),
        intArrayOf(4, 1, 15, 1, 50, 8), intArrayOf(5, 5, 60, 1, 100, 8), intArrayOf(6, 1, 30, 1, 100, 11), intArrayOf(7, 1, 70, 1, 100, 11),
        intArrayOf(8, 1, 15, 1, 30, 11), intArrayOf(9, 1, 30, 7, 40, 7), intArrayOf(10, 2, 30, 70, 100, 7), intArrayOf(11, 2, 15, 4, 30, 7),
        intArrayOf(12, 1, 255, 1, 100, 24), intArrayOf(13, 1, 255, 1, 100, 18), intArrayOf(14, 1, 255, 1, 100, 19), intArrayOf(15, 1, 255, 1, 100, 9),
        intArrayOf(16, 1, 255, 1, 100, 17), intArrayOf(17, 1, 255, 1, 100, 12), intArrayOf(18, 1, 255, 0, 255, 22), intArrayOf(19, 1, 255, 1, 100, 9),
        intArrayOf(20, 1, 255, 100, 100, 55), intArrayOf(21, 1, 255, 1, 100, 39), intArrayOf(22, 1, 255, 1, 100, 15), intArrayOf(23, 1, 255, 1, 100, 15),
        intArrayOf(24, 1, 255, 1, 100, 15), intArrayOf(25, 1, 255, 1, 100, 11), intArrayOf(26, 1, 255, 1, 100, 7), intArrayOf(27, 1, 255, 1, 100, 9),
        intArrayOf(28, 1, 255, 1, 100, 19), intArrayOf(29, 1, 255, 1, 100, 9), intArrayOf(30, 1, 255, 1, 100, 7), intArrayOf(31, 1, 255, 1, 100, 7),
        intArrayOf(32, 1, 255, 1, 100, 12), intArrayOf(33, 1, 255, 1, 100, 8), intArrayOf(34, 1, 255, 1, 100, 23), intArrayOf(35, 1, 255, 1, 100, 11),
        intArrayOf(36, 1, 255, 1, 100, 11), intArrayOf(37, 1, 255, 1, 100, 23), intArrayOf(38, 99, 240, 1, 100, 27), intArrayOf(39, 99, 252, 1, 100, 9),
        intArrayOf(40, 99, 252, 1, 100, 57), intArrayOf(41, 120, 252, 1, 100, 9), intArrayOf(42, 99, 252, 1, 100, 22), intArrayOf(43, 99, 252, 1, 100, 9),
        intArrayOf(44, 99, 252, 1, 100, 9), intArrayOf(45, 150, 252, 1, 100, 9), intArrayOf(46, 170, 252, 1, 100, 7), intArrayOf(47, 99, 252, 1, 100, 5),
        intArrayOf(48, 99, 252, 1, 100, 7), intArrayOf(49, 99, 252, 1, 100, 8), intArrayOf(50, 99, 252, 1, 100, 12), intArrayOf(51, 99, 252, 1, 100, 11),
        intArrayOf(52, 99, 252, 1, 100, 9), intArrayOf(53, 99, 252, 1, 100, 8), intArrayOf(54, 99, 252, 1, 100, 15), intArrayOf(55, 99, 252, 1, 100, 19),
        intArrayOf(56, 99, 252, 1, 100, 16), intArrayOf(57, 99, 252, 1, 100, 14), intArrayOf(58, 99, 252, 1, 100, 27), intArrayOf(59, 99, 252, 1, 100, 24),
        intArrayOf(60, 160, 252, 1, 100, 21), intArrayOf(61, 99, 252, 1, 100, 26), intArrayOf(62, 99, 252, 1, 100, 26), intArrayOf(63, 99, 252, 1, 100, 12),
        intArrayOf(64, 99, 252, 1, 100, 16), intArrayOf(65, 60, 252, 1, 100, 25), intArrayOf(66, 99, 252, 1, 100, 9), intArrayOf(67, 99, 252, 1, 100, 9),
        intArrayOf(68, 99, 252, 1, 100, 9), intArrayOf(69, 220, 252, 1, 100, 9), intArrayOf(70, 99, 252, 1, 100, 9), intArrayOf(71, 99, 252, 1, 100, 10),
        intArrayOf(72, 99, 252, 1, 100, 10), intArrayOf(73, 99, 252, 1, 100, 30), intArrayOf(74, 99, 252, 1, 100, 20), intArrayOf(75, 99, 252, 0, 255, 15),
        intArrayOf(76, 99, 252, 1, 100, 15), intArrayOf(77, 99, 252, 1, 100, 9), intArrayOf(78, 99, 252, 1, 100, 20), intArrayOf(79, 150, 252, 1, 100, 24),
        intArrayOf(80, 50, 252, 1, 100, 15), intArrayOf(81, 99, 252, 1, 100, 21), intArrayOf(82, 1, 252, 1, 100, 14), intArrayOf(83, 215, 252, 1, 100, 11),
        intArrayOf(84, 50, 252, 1, 100, 8), intArrayOf(85, 1, 245, 1, 100, 4), intArrayOf(86, 1, 252, 1, 100, 10),
    )
    // speedDefault, scaleDefault from defaultSettings[]
    private val defaults = arrayOf(
        intArrayOf(207, 26), intArrayOf(180, 99), intArrayOf(252, 32), intArrayOf(33, 58), intArrayOf(4, 34), intArrayOf(9, 24),
        intArrayOf(19, 59), intArrayOf(13, 60), intArrayOf(5, 12), intArrayOf(8, 21), intArrayOf(8, 95), intArrayOf(6, 12),
        intArrayOf(255, 26), intArrayOf(11, 70), intArrayOf(32, 16), intArrayOf(46, 3), intArrayOf(100, 2), intArrayOf(44, 17),
        intArrayOf(53, 3), intArrayOf(51, 11), intArrayOf(127, 100), intArrayOf(77, 1), intArrayOf(77, 95), intArrayOf(136, 4),
        intArrayOf(128, 80), intArrayOf(53, 87), intArrayOf(61, 100), intArrayOf(96, 31), intArrayOf(60, 20), intArrayOf(85, 85),
        intArrayOf(89, 83), intArrayOf(85, 3), intArrayOf(73, 38), intArrayOf(59, 18), intArrayOf(203, 1), intArrayOf(63, 1),
        intArrayOf(124, 39), intArrayOf(71, 59), intArrayOf(186, 23), intArrayOf(225, 59), intArrayOf(225, 15), intArrayOf(220, 20),
        intArrayOf(225, 1), intArrayOf(240, 1), intArrayOf(240, 86), intArrayOf(198, 20), intArrayOf(240, 18), intArrayOf(212, 54),
        intArrayOf(197, 22), intArrayOf(222, 63), intArrayOf(185, 6), intArrayOf(185, 31), intArrayOf(179, 11), intArrayOf(208, 100),
        intArrayOf(233, 77), intArrayOf(212, 44), intArrayOf(220, 28), intArrayOf(212, 69), intArrayOf(186, 19), intArrayOf(186, 9),
        intArrayOf(203, 65), intArrayOf(206, 15), intArrayOf(190, 15), intArrayOf(178, 1), intArrayOf(142, 63), intArrayOf(236, 4),
        intArrayOf(157, 100), intArrayOf(157, 30), intArrayOf(189, 43), intArrayOf(236, 80), intArrayOf(195, 80), intArrayOf(222, 92),
        intArrayOf(231, 89), intArrayOf(233, 2), intArrayOf(236, 25), intArrayOf(198, 99), intArrayOf(225, 1), intArrayOf(180, 90),
        intArrayOf(199, 54), intArrayOf(203, 5), intArrayOf(157, 23), intArrayOf(198, 93), intArrayOf(223, 40), intArrayOf(236, 7),
        intArrayOf(196, 56), intArrayOf(5, 100), intArrayOf(99, 38),
    )

    fun speedMin(id: Int) = bounds[id][1]
    fun speedMax(id: Int) = bounds[id][2]
    fun scaleMin(id: Int) = bounds[id][3]
    fun scaleMax(id: Int) = bounds[id][4]
    fun brightness(id: Int) = bounds[id][5]
    fun speedDef(id: Int) = defaults[id][0]
    fun scaleDef(id: Int) = defaults[id][1]
}

internal fun effect(
    id: Int,
    cardId: String,
    section: Section,
    title: String,
    variant: String? = null,
    controls: List<ControlSpec>,
    defaults: Map<String, Int>,
    encode: (Map<String, Int>) -> IntArray,
    decode: (Int, Int) -> Map<String, Int>,
    keywords: List<String> = emptyList(),
    description: String = "",
    stateValid: (Map<String, Int>) -> Boolean = { true },
): EffectSpec {
    val enc: (Map<String, Int>) -> IntArray = { state ->
        val raw = encode(state)
        intArrayOf(
            raw[0].coerceIn(Reg.speedMin(id), Reg.speedMax(id)),
            raw[1].coerceIn(Reg.scaleMin(id), Reg.scaleMax(id)),
        )
    }
    return EffectSpec(
        id = id, cardId = cardId, section = section, cardTitle = title, variant = variant,
        speedMin = Reg.speedMin(id), speedMax = Reg.speedMax(id), speedDefault = Reg.speedDef(id),
        scaleMin = Reg.scaleMin(id), scaleMax = Reg.scaleMax(id), scaleDefault = Reg.scaleDef(id),
        brightnessDefault = Reg.brightness(id),
        controls = controls, defaults = defaults, encode = enc, decode = decode,
        keywords = keywords, description = description, stateValid = stateValid,
    )
}
