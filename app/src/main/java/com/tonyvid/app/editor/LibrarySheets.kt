package com.tonyvid.app.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brightness3
import androidx.compose.material.icons.outlined.Brightness7
import androidx.compose.material.icons.outlined.FilterTiltShift
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tonyvid.app.ui.sheetMaxHeight
import com.tonyvid.app.ui.theme.Palette
import com.tonyvid.app.ui.theme.Radius
import com.tonyvid.app.ui.theme.Space
import com.tonyvid.core.model.FxCategory
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.TransitionCategory
import com.tonyvid.core.model.TransitionType
import com.tonyvid.core.model.VideoFx
import kotlin.math.roundToInt

/** One tile in a library: a stable key (for favourites), a name and its category's glyph. */
data class BankItem(
    val key: String,
    val label: String,
    val category: String,
    val icon: ImageVector,
    val preview: androidx.compose.ui.graphics.ImageBitmap? = null,
    /** Show the whole preview (for text) instead of cropping it to fill the tile. */
    val fit: Boolean = false,
)

private fun fxIcon(c: FxCategory) = when (c) {
    FxCategory.MOTION -> Icons.Outlined.OpenWith
    FxCategory.RETRO -> Icons.Outlined.Tv
    FxCategory.GLITCH -> Icons.Outlined.BrokenImage
    FxCategory.LIGHT -> Icons.Outlined.WbSunny
    FxCategory.COLOUR -> Icons.Outlined.Palette
    FxCategory.FRAME -> Icons.Outlined.Crop
}

private fun transitionIcon(c: TransitionCategory) = when (c) {
    TransitionCategory.BASIC -> Icons.Outlined.Contrast
    TransitionCategory.MOTION -> Icons.Outlined.SwapHoriz
    TransitionCategory.GLITCH -> Icons.Outlined.BrokenImage
}

val EffectItems: List<BankItem> = VideoFx.entries.map { BankItem("fx:${it.name}", it.label, it.category.label, fxIcon(it.category)) }

private fun transitionGlyph(t: TransitionType): ImageVector = when (t) {
    TransitionType.DIP_BLACK -> Icons.Outlined.Brightness3
    TransitionType.DIP_WHITE -> Icons.Outlined.Brightness7
    TransitionType.FLASH -> Icons.Outlined.FlashOn
    TransitionType.BLUR -> Icons.Outlined.BlurOn
    TransitionType.ZOOM -> Icons.Outlined.ZoomIn
    TransitionType.ZOOM_BLUR -> Icons.Outlined.FilterTiltShift
    TransitionType.SPIN -> Icons.Outlined.Autorenew
    TransitionType.WHIP_LEFT -> Icons.AutoMirrored.Outlined.ArrowBack
    TransitionType.WHIP_RIGHT -> Icons.AutoMirrored.Outlined.ArrowForward
    TransitionType.WHIP_UP -> Icons.Outlined.ArrowUpward
    TransitionType.WHIP_DOWN -> Icons.Outlined.ArrowDownward
    TransitionType.GLITCH -> Icons.Outlined.BrokenImage
    TransitionType.COLOUR_SPLIT -> Icons.Outlined.Gradient
    TransitionType.PIXELATE -> Icons.Outlined.GridOn
    TransitionType.SHAKE -> Icons.Outlined.Vibration
    TransitionType.STROBE -> Icons.Outlined.Highlight
}

val TransitionItems: List<BankItem> = TransitionType.entries.map { BankItem("tr:${it.name}", it.label, it.category.label, transitionGlyph(it)) }

/**
 * A browsable library: search, category tabs (with Favourites first when there are any), and a
 * grid of tiles. Tapping a tile applies it; long-pressing stars it. [footer] holds per-library
 * controls such as strength or length.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BankSheet(
    title: String,
    hint: String,
    items: List<BankItem>,
    selectedKeys: Set<String>,
    favourites: Set<String>,
    onPick: (BankItem) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onDone: () -> Unit,
    footer: @Composable () -> Unit = {},
) {
    val categories = buildList {
        if (items.any { it.key in favourites }) add("Favourites")
        addAll(items.map { it.category }.distinct())
    }
    var tab by remember {
        val firstSelected = items.firstOrNull { it.key in selectedKeys }?.category
        mutableIntStateOf(categories.indexOf(firstSelected).coerceAtLeast(0))
    }
    var query by remember { mutableStateOf("") }
    val tabName = categories.getOrNull(tab.coerceIn(0, categories.size - 1))
    val shown = when {
        query.isNotBlank() -> items.filter { it.label.contains(query.trim(), ignoreCase = true) }
        tabName == "Favourites" -> items.filter { it.key in favourites }
        else -> items.filter { it.category == tabName }
    }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = Color.Transparent,
        containerColor = Palette.surface1,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight()).padding(horizontal = Space.xl).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onDone) { Text("Done", color = Palette.ink) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search ${title.lowercase()}", color = Palette.muted) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Palette.muted, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(Radius.control),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Palette.rule, focusedBorderColor = Palette.ink2),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            )
            if (query.isBlank()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.xl),
                ) {
                    categories.forEachIndexed { i, name ->
                        val on = i == tab
                        Column(
                            Modifier.clickable { tab = i }.padding(vertical = Space.s),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(name, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.ink else Palette.muted)
                            Spacer(Modifier.height(Space.xs))
                            Box(Modifier.height(2.dp).width(16.dp).background(if (on) Palette.ink else Color.Transparent, RoundedCornerShape(1.dp)))
                        }
                    }
                }
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(vertical = Space.xs))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 76.dp),
                modifier = Modifier.weight(1f, fill = false).heightIn(max = 280.dp),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                items(shown, key = { it.key }) { item ->
                    Tile(
                        item = item,
                        selected = item.key in selectedKeys,
                        favourite = item.key in favourites,
                        onClick = { onPick(item) },
                        onLongClick = { onToggleFavourite(item.key) },
                    )
                }
            }
            if (shown.isEmpty()) {
                Text("Nothing matches “$query”.", style = MaterialTheme.typography.bodyMedium, color = Palette.ink2, modifier = Modifier.padding(vertical = Space.l))
            }
            Spacer(Modifier.height(Space.s))
            footer()
            Spacer(Modifier.height(Space.l))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(item: BankItem, selected: Boolean, favourite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Palette.surface2, RoundedCornerShape(Radius.control))
                .border(if (selected) 2.dp else 1.dp, if (selected) Palette.amber else Palette.hairline, RoundedCornerShape(Radius.control)),
            contentAlignment = Alignment.Center,
        ) {
            if (item.preview != null) {
                androidx.compose.foundation.Image(
                    item.preview,
                    contentDescription = null,
                    contentScale = if (item.fit) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize().padding(if (item.fit) 8.dp else if (selected) 2.dp else 1.dp).clip(RoundedCornerShape(Radius.control - 2.dp)),
                )
            } else {
                Icon(item.icon, null, tint = if (selected) Palette.ink else Palette.ink2, modifier = Modifier.size(24.dp))
            }
            if (favourite) {
                Icon(Icons.Outlined.Star, "Favourite", tint = Palette.ink2, modifier = Modifier.align(Alignment.TopEnd).padding(Space.xs).size(14.dp))
            }
        }
        Spacer(Modifier.height(Space.xs))
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Palette.ink else Palette.ink2,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

/** The video effects library. Tapping a tile adds it at the playhead, or swaps the selected effect. */
@Composable
fun EffectsBankSheet(
    selected: com.tonyvid.core.model.EffectItem?,
    previews: Map<VideoFx, androidx.compose.ui.graphics.ImageBitmap>,
    favourites: Set<String>,
    onPick: (VideoFx) -> Unit,
    onIntensity: (Float, Boolean) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onDone: () -> Unit,
) {
    BankSheet(
        title = "Effects",
        hint = if (selected == null) "Tap to add at the playhead and preview it. Long-press to star." else "Tap another effect to swap it. Long-press to star.",
        items = EffectItems.map { item -> item.copy(preview = previews[VideoFx.valueOf(item.key.removePrefix("fx:"))]) },
        selectedKeys = setOfNotNull(selected?.let { "fx:${it.fx.name}" }),
        favourites = favourites,
        onPick = { onPick(VideoFx.valueOf(it.key.removePrefix("fx:"))) },
        onToggleFavourite = onToggleFavourite,
        onDone = onDone,
    ) {
        if (selected != null) {
            var strength by remember(selected.id) { mutableFloatStateOf(selected.intensity) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Strength", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(80.dp))
                Slider(
                    value = strength,
                    onValueChange = { strength = it; onIntensity(it, false) },
                    onValueChangeFinished = { onIntensity(strength, true) },
                    modifier = Modifier.weight(1f),
                )
                Text("${(strength * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
            }
        }
    }
}

/** The transitions library, for the cut after the selected clip. */
@Composable
fun TransitionsBankSheet(
    current: com.tonyvid.core.model.Transition?,
    favourites: Set<String>,
    onApply: (TransitionType?, Long, Boolean) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onDone: () -> Unit,
) {
    var seconds by remember { mutableFloatStateOf((current?.durationUs ?: 600_000L) / MICROS_PER_SECOND.toFloat()) }
    var type by remember { mutableStateOf(current?.type) }
    BankSheet(
        title = "Transitions",
        hint = "Tap to apply to this cut and preview it. Long-press to star.",
        items = TransitionItems,
        selectedKeys = setOfNotNull(type?.let { "tr:${it.name}" }),
        favourites = favourites,
        onPick = {
            type = TransitionType.valueOf(it.key.removePrefix("tr:"))
            onApply(type, (seconds * MICROS_PER_SECOND).toLong(), false)
        },
        onToggleFavourite = onToggleFavourite,
        onDone = onDone,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Length", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(80.dp))
            Slider(
                value = seconds,
                onValueChange = { seconds = (it * 10).roundToInt() / 10f },
                onValueChangeFinished = { type?.let { t -> onApply(t, (seconds * MICROS_PER_SECOND).toLong(), false) } },
                valueRange = 0.2f..2f,
                modifier = Modifier.weight(1f),
            )
            Text("%.1f s".format(seconds), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            OutlinedButton(onClick = { onApply(null, 0, false); type = null }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(Radius.control)) { Text("Remove") }
            OutlinedButton(
                onClick = { type?.let { onApply(it, (seconds * MICROS_PER_SECOND).toLong(), true) } },
                enabled = type != null,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(Radius.control),
            ) { Text("Apply to all cuts") }
        }
    }
}

private fun animGlyph(a: com.tonyvid.core.model.ClipAnim): ImageVector = when (a) {
    com.tonyvid.core.model.ClipAnim.FADE_IN, com.tonyvid.core.model.ClipAnim.FADE_OUT -> Icons.Outlined.Opacity
    com.tonyvid.core.model.ClipAnim.ZOOM_IN, com.tonyvid.core.model.ClipAnim.ZOOM_OUT -> Icons.Outlined.ZoomIn
    com.tonyvid.core.model.ClipAnim.ZOOM_OUT_IN, com.tonyvid.core.model.ClipAnim.SHRINK_OUT -> Icons.Outlined.ZoomOut
    com.tonyvid.core.model.ClipAnim.SLIDE_LEFT_IN, com.tonyvid.core.model.ClipAnim.SLIDE_LEFT_OUT -> Icons.AutoMirrored.Outlined.ArrowBack
    com.tonyvid.core.model.ClipAnim.SLIDE_RIGHT_IN, com.tonyvid.core.model.ClipAnim.SLIDE_RIGHT_OUT -> Icons.AutoMirrored.Outlined.ArrowForward
    com.tonyvid.core.model.ClipAnim.SLIDE_UP_IN, com.tonyvid.core.model.ClipAnim.SLIDE_UP_OUT -> Icons.Outlined.ArrowUpward
    com.tonyvid.core.model.ClipAnim.SLIDE_DOWN_IN, com.tonyvid.core.model.ClipAnim.SLIDE_DOWN_OUT -> Icons.Outlined.ArrowDownward
    com.tonyvid.core.model.ClipAnim.SPIN_IN, com.tonyvid.core.model.ClipAnim.SPIN_OUT -> Icons.Outlined.Autorenew
    com.tonyvid.core.model.ClipAnim.POP_IN -> Icons.Outlined.OpenInFull
    com.tonyvid.core.model.ClipAnim.BLUR_IN, com.tonyvid.core.model.ClipAnim.BLUR_OUT -> Icons.Outlined.BlurOn
    com.tonyvid.core.model.ClipAnim.ROCK -> Icons.Outlined.Rotate90DegreesCw
    com.tonyvid.core.model.ClipAnim.PULSE -> Icons.Outlined.RadioButtonChecked
    com.tonyvid.core.model.ClipAnim.SWAY -> Icons.Outlined.SwapHoriz
    com.tonyvid.core.model.ClipAnim.BREATHE -> Icons.Outlined.Air
}

/** Clip animations: one In, one Out and one Combo can be on at once. Tapping an active one turns it off. */
@Composable
fun AnimationBankSheet(
    animations: com.tonyvid.core.model.ClipAnimations,
    favourites: Set<String>,
    onChange: (com.tonyvid.core.model.ClipAnimations) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onDone: () -> Unit,
) {
    var current by remember { mutableStateOf(animations) }
    val items = com.tonyvid.core.model.ClipAnim.entries.map { BankItem("an:${it.name}", it.label, it.kind.label, animGlyph(it)) }
    BankSheet(
        title = "Animation",
        hint = "Tap to try one on the clip. Tap again to remove. One of each kind.",
        items = items,
        selectedKeys = setOfNotNull(current.animIn, current.animOut, current.combo).map { "an:${it.name}" }.toSet(),
        favourites = favourites,
        onPick = { item ->
            val anim = com.tonyvid.core.model.ClipAnim.valueOf(item.key.removePrefix("an:"))
            val existing = when (anim.kind) {
                com.tonyvid.core.model.AnimKind.IN -> current.animIn
                com.tonyvid.core.model.AnimKind.OUT -> current.animOut
                com.tonyvid.core.model.AnimKind.COMBO -> current.combo
            }
            current = current.with(if (existing == anim) null else anim, anim.kind)
            onChange(current)
        },
        onToggleFavourite = onToggleFavourite,
        onDone = onDone,
    ) {
        if (current.animIn != null || current.animOut != null) {
            if (current.animIn != null) DurationRow("In", current.inUs) { current = current.copy(inUs = it); onChange(current) }
            if (current.animOut != null) DurationRow("Out", current.outUs) { current = current.copy(outUs = it); onChange(current) }
        }
    }
}

@Composable
private fun DurationRow(label: String, valueUs: Long, onChange: (Long) -> Unit) {
    var seconds by remember(label) { mutableFloatStateOf(valueUs / MICROS_PER_SECOND.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(48.dp))
        Slider(
            value = seconds,
            onValueChange = { seconds = (it * 10).roundToInt() / 10f },
            onValueChangeFinished = { onChange((seconds * MICROS_PER_SECOND).toLong()) },
            valueRange = 0.2f..2f,
            modifier = Modifier.weight(1f),
        )
        Text("%.1f s".format(seconds), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
    }
}

/** Ready-made title looks for the selected text. */
@Composable
fun TextStylesBankSheet(
    sample: com.tonyvid.core.model.TextItem?,
    favourites: Set<String>,
    onPick: (com.tonyvid.core.model.TextPreset) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onDone: () -> Unit,
) {
    var picked by remember { mutableStateOf<String?>(null) }
    // Each tile shows the selected title's first word in that style, drawn by the same renderer as the video.
    val previews = remember(sample?.text) {
        val base = sample ?: com.tonyvid.core.model.TextItem(id = "p", text = "Title", startUs = 0)
        val word = base.text.split(Regex("\\s+")).firstOrNull { it.isNotBlank() }?.take(8) ?: "Title"
        val renderer = com.tonyvid.app.engine.TextRenderer(220)
        com.tonyvid.core.model.TextPreset.entries.associateWith { p ->
            runCatching { renderer.render(p.applyTo(base.copy(text = word)).copy(size = 0.16f)).asImageBitmap() }.getOrNull()
        }
    }
    BankSheet(
        title = "Text styles",
        hint = "Tap to restyle the selected title. Its words and timing stay.",
        items = com.tonyvid.core.model.TextPreset.entries.map { BankItem("ts:${it.name}", it.label, "Styles", Icons.Outlined.Palette, previews[it], fit = true) },
        selectedKeys = setOfNotNull(picked),
        favourites = favourites,
        onPick = { picked = it.key; onPick(com.tonyvid.core.model.TextPreset.valueOf(it.key.removePrefix("ts:"))) },
        onToggleFavourite = onToggleFavourite,
        onDone = onDone,
    )
}
