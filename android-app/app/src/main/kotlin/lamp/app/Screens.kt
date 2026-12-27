package lamp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lamp.core.catalog.CardSpec
import lamp.core.catalog.Catalog
import lamp.core.catalog.Choice
import lamp.core.catalog.ControlSpec
import lamp.core.catalog.EffectSpec
import lamp.core.catalog.Hue
import lamp.core.catalog.Palette
import lamp.core.catalog.Section
import lamp.core.catalog.Slider as SliderSpec
import lamp.core.catalog.Visibility
import lamp.core.control.ConnectionState
import kotlin.math.roundToInt

// ------------------------------------------------------------------ shared

@Composable
fun ConnectionPill(vm: AppViewModel) {
    val cs = MaterialTheme.colorScheme
    val (text, dot) = when {
        vm.host == null -> "Лампа не выбрана" to cs.outline
        vm.lamp.connection == ConnectionState.ONLINE -> "На связи" to Color(0xFF34C759)
        vm.lamp.connection == ConnectionState.CONNECTING -> "Подключаемся…" to cs.secondary
        vm.lamp.connection == ConnectionState.NO_LINK -> "Нет связи" to cs.onSurfaceVariant
        else -> "Подключаемся…" to cs.secondary
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(cs.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun StarButton(active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (active) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = if (active) "Убрать из избранного" else "В избранное",
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------------ home

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, onOpenEffect: (Int) -> Unit, onGoEffects: () -> Unit, onGoMore: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val lamp = vm.lamp
    val currentId = lamp.currentEffectId
    val spec = Catalog.byId[currentId]
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) homeContent@{
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Лампа", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground, modifier = Modifier.weight(1f))
                ConnectionPill(vm)
            }
            Spacer(Modifier.height(12.dp))

            if (vm.host == null) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(20.dp),
                ) {
                    Column {
                        Text("Лампа ещё не подключена", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Включите лампу, убедитесь, что телефон в той же Wi-Fi сети, и найдите её — или введите адрес вручную.",
                            fontSize = 14.sp, color = cs.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        ActionButton("Найти лампу", onClick = onGoMore, primary = true)
                    }
                }
                return@homeContent
            }

            SimPreview(
                effectId = currentId,
                speed = lamp.effect.speed,
                scale = lamp.effect.scale,
                brightness = lamp.effect.brightness,
                on = lamp.on,
                tickerText = vm.confirmedTickerText,
                lampTime = vm.lamp.lampTime.takeIf { vm.lamp.connection == ConnectionState.ONLINE },
                lampTimeReceivedAtMs = vm.lamp.lampTimeReceivedAtMs,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
            if (currentId == 86 && vm.confirmedTickerText == null) Text("Пример строки", fontSize = 13.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surface)
                    .clickable { onOpenEffect(currentId) }.padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(spec?.name ?: "Эффект", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
                        if (spec != null && spec.description.isNotEmpty()) {
                            Text(spec.description, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text("Настроить ›", fontSize = 14.sp, color = cs.primary)
                }
            }
            Spacer(Modifier.height(16.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Яркость", fontSize = 15.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                Text("${lamp.effect.brightness} из 255", fontSize = 13.sp, color = cs.onSurfaceVariant)
            }
            Slider(
                value = lamp.effect.brightness.toFloat().coerceIn(1f, 255f),
                onValueChange = { vm.controller.updateBrightness(it.roundToInt()) },
                onValueChangeFinished = { vm.controller.commitBrightness() },
                valueRange = 1f..255f,
                colors = SliderDefaults.colors(
                    thumbColor = cs.primary, activeTrackColor = cs.primary, inactiveTrackColor = cs.outlineVariant,
                ),
            )
            Spacer(Modifier.height(12.dp))

            SectionTitle("Избранные эффекты")
            if (vm.favorites.isEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surface).padding(14.dp)) {
                    Text("Здесь появятся эффекты, которые вы отметите звёздочкой.", fontSize = 14.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    ActionButton("Открыть каталог", onClick = onGoEffects)
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.favorites.sorted().forEach { id ->
                        val name = Catalog.byId[id]?.name ?: return@forEach
                        PillButton(name, selected = id == currentId, onClick = { onOpenEffect(id) })
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        // Keep the primary action fixed above navigation, even on a short screen.
        if (vm.host != null) ActionButton(
            text = if (lamp.on) "Выключить" else "Включить",
            onClick = { vm.controller.setPower(!lamp.on) },
            modifier = Modifier.fillMaxWidth().height(60.dp),
            primary = true,
        )
        Spacer(Modifier.height(16.dp))
    }
}

// ------------------------------------------------------------------ effects catalog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectsScreen(vm: AppViewModel, onOpenEffect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            placeholder = { Text("Поиск: камин, дождь, спокойное", fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            shape = RoundedCornerShape(14.dp),
        )
        val q = query.trim()
        if (q.isNotEmpty()) {
            val found = Catalog.cardsFor(q)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (found.isEmpty()) {
                    item {
                        Text(
                            "Ничего не нашлось. Попробуйте другое слово — например, «огонь», «дождь» или «спокойное».",
                            fontSize = 14.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                }
                items(found, key = { "s_" + it.id }) { card -> EffectCard(vm, card, onOpenEffect) }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.favorites.isNotEmpty()) {
                item { SectionTitle("Избранное") }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        vm.favorites.sorted().forEach { id ->
                            val name = Catalog.byId[id]?.name ?: return@forEach
                            PillButton(name, selected = false, onClick = { onOpenEffect(id) })
                        }
                    }
                }
            }
            if (vm.recents.isNotEmpty()) {
                item { SectionTitle("Недавние") }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        vm.recents.forEach { id ->
                            val name = Catalog.byId[id]?.name ?: return@forEach
                            PillButton(name, selected = false, onClick = { onOpenEffect(id) })
                        }
                    }
                }
            }
            for (section in Section.values()) {
                val cards = Catalog.cardsBySection[section] ?: continue
                item(key = "h_" + section.name) { SectionTitle(section.title) }
                items(cards, key = { it.id }) { card -> EffectCard(vm, card, onOpenEffect) }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectCard(vm: AppViewModel, card: CardSpec, onOpenEffect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val currentId = vm.variantForCard(card.id, card.effectIds)
    val spec = Catalog.byId[currentId] ?: return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface)
            .clickable { onOpenEffect(currentId) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SimPreview(
            effectId = currentId,
            speed = spec.speedDefault,
            scale = spec.scaleDefault,
            // Thumbnails are a visual index, not a brightness reference: lift dim factory defaults so the effect is readable.
            brightness = spec.brightnessDefault.coerceAtLeast(180),
            on = true,
            modifier = Modifier.size(76.dp),
            thumbnail = true,
            tickerText = vm.confirmedTickerText,
            lampTime = vm.lamp.lampTime.takeIf { vm.lamp.connection == ConnectionState.ONLINE },
            lampTimeReceivedAtMs = vm.lamp.lampTimeReceivedAtMs,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (currentId == 86 && vm.confirmedTickerText == null) Text("Пример строки", fontSize = 12.sp, color = cs.onSurfaceVariant)
            Text(card.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
            if (card.effectIds.size > 1) {
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (id in card.effectIds) {
                        val variant = Catalog.byId[id]?.variant ?: continue
                        PillButton(
                            text = variant,
                            selected = id == currentId,
                            onClick = { vm.selectEffect(id) },
                        )
                    }
                }
            } else if (spec.description.isNotEmpty()) {
                Text(spec.description, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        StarButton(active = currentId in vm.favorites) { vm.toggleFavorite(currentId) }
    }
}

// ------------------------------------------------------------------ effect detail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectDetailScreen(vm: AppViewModel, effectId: Int, onBack: () -> Unit, onOpenEffect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val spec = Catalog.byId[effectId] ?: return
    val lamp = vm.lamp

    LaunchedEffect(effectId) {
        if (vm.controller.state.currentEffectId != effectId) vm.selectEffect(effectId)
    }

    // Local UI truth for the controls: incoming CURR packets never move a slider while dragging
    // (LampController locks its own state during drag and for 1.5 s after release).
    var uiState by remember(effectId) { mutableStateOf(spec.decode(lamp.effect.speed, lamp.effect.scale)) }

    LaunchedEffect(effectId, lamp.effect.speed, lamp.effect.scale, lamp.currentEffectId) {
        if (lamp.currentEffectId == effectId) {
            val cur = spec.encode(uiState)
            if (lamp.effect.speed != cur[0] || lamp.effect.scale != cur[1]) {
                uiState = spec.decode(lamp.effect.speed, lamp.effect.scale)
            }
        }
    }

    fun apply(newState: Map<String, Int>, dragging: Boolean) {
        val old = spec.encode(uiState)
        val valid = spec.applyEdit(uiState, newState)
        val nw = spec.encode(valid)
        uiState = valid
        if (nw[0] != old[0]) vm.controller.updateSpeed(nw[0])
        if (nw[1] != old[1]) vm.controller.updateScale(nw[1])
        if (!dragging) vm.controller.commitSliders()
    }

    val encoded = spec.encode(uiState)
    val brightness = if (lamp.currentEffectId == effectId) lamp.effect.brightness else spec.brightnessDefault
    val cardEffects = Catalog.byId.values.filter { it.cardId == spec.cardId }.sortedBy { it.id }
    val active = lamp.currentEffectId == effectId

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Назад") }
            Column(Modifier.weight(1f)) {
                Text(spec.cardTitle, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                spec.variant?.let { v -> Text(v, fontSize = 13.sp, color = cs.onSurfaceVariant) }
            }
            StarButton(active = effectId in vm.favorites) { vm.toggleFavorite(effectId) }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                SimPreview(
                    effectId = effectId,
                    speed = encoded[0],
                    scale = encoded[1],
                    brightness = brightness,
                    on = !active || lamp.on,
                    tickerText = vm.confirmedTickerText,
                    lampTime = vm.lamp.lampTime.takeIf { vm.lamp.connection == ConnectionState.ONLINE },
                    lampTimeReceivedAtMs = vm.lamp.lampTimeReceivedAtMs,
                    modifier = Modifier.fillMaxSize(),
                )
                if (effectId == 85) {
                    // Часы: положение цифр перетаскивается прямо по превью (x 0..15, y 0..2).
                    ClockDragOverlay(
                        x = uiState["x"] ?: 4,
                        y = uiState["y"] ?: 0,
                        onDragTo = { nx, ny -> apply(uiState + ("x" to nx) + ("y" to ny), true) },
                        onDragEnd = { vm.controller.commitSliders() },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (effectId == 86 && vm.confirmedTickerText == null) Text("Пример строки", fontSize = 13.sp, color = cs.onSurfaceVariant)
            if (spec.description.isNotEmpty()) {
                Text(spec.description, fontSize = 14.sp, color = cs.onSurfaceVariant)
            }
            if (!active) {
                Spacer(Modifier.height(6.dp))
                Text("Лампа ещё не переключилась на этот эффект — правки уйдут вместе с переключением.", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }

            if (cardEffects.size > 1) {
                SectionTitle("Варианты")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (e in cardEffects) {
                        PillButton(
                            text = e.variant ?: e.cardTitle,
                            selected = e.id == effectId,
                            onClick = { if (e.id != effectId) onOpenEffect(e.id) },
                        )
                    }
                }
            }

            SectionTitle("Настройки")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Яркость", fontSize = 14.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                Text("$brightness из 255", fontSize = 13.sp, color = cs.onSurfaceVariant)
            }
            Slider(
                value = brightness.toFloat().coerceIn(1f, 255f),
                onValueChange = { vm.controller.updateBrightness(it.roundToInt()) },
                onValueChangeFinished = { vm.controller.commitBrightness() },
                valueRange = 1f..255f,
                colors = SliderDefaults.colors(thumbColor = cs.primary, activeTrackColor = cs.primary, inactiveTrackColor = cs.outlineVariant),
            )

            for (c in spec.controls) {
                if (!c.visibleWhen.isActive(uiState)) continue
                Spacer(Modifier.height(10.dp))
                when (c) {
                    is SliderSpec -> remember(spec, c, uiState) { spec.allowedSlider(uiState, c) }?.let { slider -> ControlSlider(
                        spec = slider,
                        wireValue = if (c.id == "speed") encoded[0] else uiState[c.id] ?: c.default,
                        value = uiState[c.id] ?: c.default,
                        onChange = { v -> apply(uiState + (c.id to v), true) },
                        onFinished = { vm.controller.commitSliders() },
                    ) }
                    is Choice -> ChoiceControl(c, uiState[c.id] ?: c.default) { v -> apply(uiState + (c.id to v), false) }
                    is Hue -> HueControl(c, uiState[c.id] ?: c.default, { v -> apply(uiState + (c.id to v), true) }, { vm.controller.commitSliders() })
                    is Palette -> PaletteControl(vm, spec, c, uiState, { st, dr -> apply(st, dr) })
                }
            }

            SectionTitle("Действия")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Сбросить", onClick = {
                    uiState = spec.defaults
                    vm.resetEffect(effectId)
                })
                ActionButton("Случайно", onClick = {
                    if (vm.controller.state.currentEffectId != effectId) vm.selectEffect(effectId)
                    vm.controller.randomSettings()
                })
                ActionButton("Сохранить пресет", onClick = { vm.savePreset(effectId) })
                if (vm.presets.containsKey(effectId)) {
                    ActionButton("Мой пресет", onClick = {
                        uiState = spec.decode(vm.presets[effectId]!!.speed, vm.presets[effectId]!!.scale)
                        vm.applyPreset(effectId)
                    })
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceControl(c: Choice, value: Int, onChange: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(c.label, fontSize = 14.sp, color = cs.onSurface)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (opt in c.options) {
                PillButton(opt.label, selected = opt.value == value, onClick = { if (opt.value != value) onChange(opt.value) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HueControl(c: Hue, value: Int, onChange: (Int) -> Unit, onFinished: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(c.label, fontSize = 14.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color.hsv(c.hueOf(value).toFloat() / 255f * 360f, 1f, 1f)))
            Spacer(Modifier.width(8.dp))
            Text("$value", fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        val colors = remember(c.min, c.max, c.hueScale, c.hueOffset) {
            val list = ArrayList<Color>(17)
            for (i in 0..16) {
                val v = c.min + (c.max - c.min) * i / 16
                list.add(Color.hsv(c.hueOf(v).toFloat() / 255f * 360f, 1f, 1f))
            }
            list
        }
        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Brush.horizontalGradient(colors)))
            Slider(
                value = value.toFloat().coerceIn(c.min.toFloat(), c.max.toFloat()),
                onValueChange = { onChange(it.roundToInt().coerceIn(c.min, c.max)) },
                onValueChangeFinished = onFinished,
                valueRange = c.min.toFloat()..c.max.toFloat(),
                steps = if (c.step > 1) (((c.max - c.min) / c.step) - 1).coerceAtLeast(0) else 0,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
            )
        }
        if (c.specials.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (sp in c.specials) {
                    PillButton(sp.label, selected = value == sp.value, onClick = {
                        if (value != sp.value) {
                            onChange(sp.value)
                            onFinished()
                        }
                    })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteControl(vm: AppViewModel, spec: EffectSpec, c: Palette, uiState: Map<String, Int>, apply: (Map<String, Int>, Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val selectedIdx = uiState[c.id] ?: c.defaultOption
    Column {
        Text(c.label, fontSize = 14.sp, color = cs.onSurface)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            c.options.forEachIndexed { idx, opt ->
                val sel = idx == selectedIdx
                Column(
                    Modifier.width(IntrinsicSize.Max).widthIn(min = 76.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (sel) 1.5.dp else 0.5.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(10.dp))
                        .clickable { if (!sel) apply(uiState + (c.id to idx), false) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp))
                            .background(Brush.horizontalGradient(opt.swatches.map { Color(0xFF000000L or it.toLong()) })),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        opt.label, fontSize = 12.sp,
                        color = if (sel) cs.onSurface else cs.onSurfaceVariant,
                    )
                }
            }
        }
        val kLabel = c.kLabel
        if (kLabel != null) {
            Spacer(Modifier.height(6.dp))
            val kSpec = remember(spec, c, uiState) { spec.allowedSlider(uiState, SliderSpec(c.kKey, kLabel, c.kMin, c.kMax, c.kDefault)) } ?: return@Column
            ControlSlider(
                spec = kSpec,
                value = uiState[c.kKey] ?: c.kDefault,
                onChange = { v -> apply(uiState + (c.kKey to v), true) },
                onFinished = { vm.controller.commitSliders() },
            )
        }
    }
}
