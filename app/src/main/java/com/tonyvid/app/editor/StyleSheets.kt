package com.tonyvid.app.editor

import com.tonyvid.app.ui.sheetMaxHeight
import com.tonyvid.app.ui.theme.Palette
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tonyvid.core.model.ColorGrade
import com.tonyvid.core.model.Filter
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.TextAlign
import com.tonyvid.core.model.TextAnimation
import com.tonyvid.core.model.TextBackground
import com.tonyvid.core.model.TextFont
import com.tonyvid.core.model.TextItem
import kotlin.math.roundToInt

/** A bottom sheet that doesn't dim the preview, so live changes can be watched. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = Color.Transparent,
        containerColor = Palette.surface1,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = sheetMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Done") }
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun FilterSheet(initial: ColorGrade, onChange: (ColorGrade) -> Unit, onApplyToAll: (ColorGrade) -> Unit, onDone: () -> Unit) {
    var grade by remember { mutableStateOf(initial) }
    fun update(g: ColorGrade) {
        grade = g
        onChange(g)
    }
    LiveSheet("Filters", onDone) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach { f ->
                FilterChip(selected = grade.filter == f, onClick = { update(grade.copy(filter = f)) }, label = { Text(f.label) })
            }
        }
        if (grade.filter != Filter.NONE) {
            Spacer(Modifier.height(12.dp))
            Text("Strength ${(grade.filterIntensity * 100).roundToInt()}%", style = MaterialTheme.typography.titleSmall)
            Slider(value = grade.filterIntensity, onValueChange = { update(grade.copy(filterIntensity = it)) })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { onApplyToAll(grade) }, modifier = Modifier.fillMaxWidth()) { Text("Apply to all clips") }
    }
}

private data class Adjustment(val label: String, val get: (ColorGrade) -> Float, val set: (ColorGrade, Float) -> ColorGrade, val min: Float = -1f)

private val Adjustments = listOf(
    Adjustment("Exposure", { it.exposure }, { g, v -> g.copy(exposure = v) }),
    Adjustment("Contrast", { it.contrast }, { g, v -> g.copy(contrast = v) }),
    Adjustment("Saturation", { it.saturation }, { g, v -> g.copy(saturation = v) }),
    Adjustment("Temperature", { it.temperature }, { g, v -> g.copy(temperature = v) }),
    Adjustment("Tint", { it.tint }, { g, v -> g.copy(tint = v) }),
    Adjustment("Highlights", { it.highlights }, { g, v -> g.copy(highlights = v) }),
    Adjustment("Shadows", { it.shadows }, { g, v -> g.copy(shadows = v) }),
    Adjustment("Vignette", { it.vignette }, { g, v -> g.copy(vignette = v) }, min = 0f),
    Adjustment("Sharpen", { it.sharpen }, { g, v -> g.copy(sharpen = v) }, min = 0f),
)

@Composable
fun AdjustSheet(initial: ColorGrade, onChange: (ColorGrade) -> Unit, onApplyToAll: (ColorGrade) -> Unit, onDone: () -> Unit) {
    var grade by remember { mutableStateOf(initial) }
    LiveSheet("Adjust", onDone) {
        Adjustments.forEach { a ->
            val value = a.get(grade)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                Slider(
                    value = value,
                    onValueChange = { v ->
                        // Snap to zero near the middle so "no change" is easy to hit.
                        val snapped = if (kotlin.math.abs(v) < 0.04f) 0f else v
                        grade = a.set(grade, snapped)
                        onChange(grade)
                    },
                    valueRange = a.min..1f,
                    modifier = Modifier.weight(1f),
                )
                Text("${(value * 100).roundToInt()}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(36.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                grade = ColorGrade(filter = grade.filter, filterIntensity = grade.filterIntensity)
                onChange(grade)
            }, modifier = Modifier.weight(1f)) { Text("Reset") }
            OutlinedButton(onClick = { onApplyToAll(grade) }, modifier = Modifier.weight(1f)) { Text("Apply to all") }
        }
    }
}

@Composable
fun FadeSheet(fadeInUs: Long, fadeOutUs: Long, maxUs: Long, onDismiss: () -> Unit, onApply: (Long, Long) -> Unit) {
    val maxSeconds = (maxUs / 2 / MICROS_PER_SECOND.toFloat()).coerceIn(0.1f, 10f)
    var fadeIn by remember { mutableFloatStateOf((fadeInUs / MICROS_PER_SECOND.toFloat()).coerceAtMost(maxSeconds)) }
    var fadeOut by remember { mutableFloatStateOf((fadeOutUs / MICROS_PER_SECOND.toFloat()).coerceAtMost(maxSeconds)) }
    LiveSheet("Fade", onDismiss) {
        Text("Fade in %.1f s".format(fadeIn), style = MaterialTheme.typography.titleSmall)
        Slider(value = fadeIn, onValueChange = { fadeIn = (it * 10).roundToInt() / 10f }, valueRange = 0f..maxSeconds)
        Text("Fade out %.1f s".format(fadeOut), style = MaterialTheme.typography.titleSmall)
        Slider(value = fadeOut, onValueChange = { fadeOut = (it * 10).roundToInt() / 10f }, valueRange = 0f..maxSeconds)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onApply((fadeIn * MICROS_PER_SECOND).toLong(), (fadeOut * MICROS_PER_SECOND).toLong()) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Apply") }
    }
}

private val TextColours = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF5C542, 0xFFFF5252, 0xFF40C4FF, 0xFF69F0AE, 0xFFE040FB, 0xFFFF9100)

/** Edits a text item live. Changes show on the preview as you make them. */
@Composable
fun TextEditorSheet(
    item: TextItem,
    fonts: List<com.tonyvid.app.data.Asset>,
    onChange: (TextItem) -> Unit,
    onImportFont: () -> Unit,
    onStyleAllCaptions: (TextItem) -> Unit,
    onDone: () -> Unit,
) {
    var text by remember { mutableStateOf(item) }
    fun update(t: TextItem) {
        text = t
        onChange(t)
    }
    LiveSheet("Text", onDone) {
        OutlinedTextField(
            value = text.text,
            onValueChange = { update(text.copy(text = it)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 4,
        )
        Spacer(Modifier.height(12.dp))
        Label("Font")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextFont.entries.forEach { f -> FilterChip(text.fontPath == null && text.font == f, { update(text.copy(font = f, fontPath = null)) }, { Text(f.label) }) }
            fonts.forEach { a -> FilterChip(text.fontPath == a.path, { update(text.copy(fontPath = a.path)) }, { Text(a.name) }) }
            FilterChip(false, onImportFont, { Text("Import font…") })
        }
        Label("Size")
        Slider(value = text.size, onValueChange = { update(text.copy(size = it)) }, valueRange = 0.03f..0.2f)
        Label("Colour")
        Swatches(text.colorArgb) { update(text.copy(colorArgb = it)) }
        Label("Style")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextBackground.entries.forEach { b -> FilterChip(text.background == b, { update(text.copy(background = b)) }, { Text(b.label) }) }
        }
        if (text.background != TextBackground.NONE) {
            Label(if (text.background == TextBackground.BOX) "Box colour" else "Outline/shadow colour")
            Swatches(text.accentArgb) { update(text.copy(accentArgb = it)) }
        }
        Label("Alignment")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextAlign.entries.forEach { a ->
                FilterChip(text.align == a, { update(text.copy(align = a)) }, { Text(a.name.lowercase().replaceFirstChar { it.uppercase() }) })
            }
        }
        Label("Position")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Top" to 0.15f, "Middle" to 0.5f, "Bottom" to 0.85f).forEach { (name, y) ->
                FilterChip(kotlin.math.abs(text.y - y) < 0.02f, { update(text.copy(x = 0.5f, y = y)) }, { Text(name) })
            }
        }
        Text("Or drag the text on the preview.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Label("Animation in")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextAnimation.entries.forEach { a -> FilterChip(text.animationIn == a, { update(text.copy(animationIn = a)) }, { Text(a.label) }) }
        }
        if (text.isCaption) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onStyleAllCaptions(text) }, modifier = Modifier.fillMaxWidth()) { Text("Use this style for all captions") }
        }
        Label("Animation out")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextAnimation.entries.filter { it != TextAnimation.TYPEWRITER }.forEach { a ->
                FilterChip(text.animationOut == a, { update(text.copy(animationOut = a)) }, { Text(a.label) })
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Swatches(selected: Long, onPick: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TextColours.forEach { argb ->
            val isSelected = argb == selected
            Box(
                Modifier
                    .size(36.dp)
                    .background(Color(argb.toInt()), CircleShape)
                    .border(if (isSelected) 3.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(argb) },
            )
        }
    }
}
