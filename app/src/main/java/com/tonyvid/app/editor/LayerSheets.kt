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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tonyvid.core.model.AudioEffect
import com.tonyvid.core.model.ColorGrade
import com.tonyvid.core.model.MaskShape
import com.tonyvid.core.model.OverlayStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, onDone: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = Color.Transparent,
        containerColor = Palette.surface1,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight()).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onDone) { Text("Done") }
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(92.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(display, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
    }
}

/** Shared editor for a layer's [OverlayStyle]; [section] picks which part to show. */
enum class LayerSection { PLACEMENT, CHROMA, MASK }

@Composable
fun LayerSheet(section: LayerSection, initial: OverlayStyle, onChange: (OverlayStyle) -> Unit, onDone: () -> Unit) {
    var style by remember { mutableStateOf(initial) }
    fun update(s: OverlayStyle) {
        style = s
        onChange(s)
    }
    when (section) {
        LayerSection.PLACEMENT -> Sheet("Placement", onDone) {
            SliderRow("Left/right", style.x, 0f..1f, "${(style.x * 100).roundToInt()}") { update(style.copy(x = it)) }
            SliderRow("Up/down", style.y, 0f..1f, "${(style.y * 100).roundToInt()}") { update(style.copy(y = it)) }
            SliderRow("Size", style.scale, 0.1f..1.5f, "${(style.scale * 100).roundToInt()}%") { update(style.copy(scale = it)) }
            SliderRow("Rotate", style.rotation, -180f..180f, "${style.rotation.roundToInt()}°") { update(style.copy(rotation = it)) }
            SliderRow("Opacity", style.opacity, 0f..1f, "${(style.opacity * 100).roundToInt()}%") { update(style.copy(opacity = it)) }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Top left" to (0.22f to 0.22f), "Top right" to (0.78f to 0.22f), "Centre" to (0.5f to 0.5f), "Bottom left" to (0.22f to 0.78f), "Bottom right" to (0.78f to 0.78f))
                    .forEach { (name, pos) -> FilterChip(false, { update(style.copy(x = pos.first, y = pos.second)) }, { Text(name) }) }
            }
        }

        LayerSection.CHROMA -> Sheet("Chroma key", onDone) {
            val key = style.chromaKey
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Remove a background colour", modifier = Modifier.weight(1f))
                Switch(checked = key.enabled, onCheckedChange = { update(style.copy(chromaKey = key.copy(enabled = it))) })
            }
            if (key.enabled) {
                Spacer(Modifier.height(8.dp))
                Text("Colour", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0xFF00FF00, 0xFF00B140, 0xFF0047BB, 0xFF0000FF, 0xFFFFFFFF, 0xFF000000).forEach { argb ->
                        val selected = key.colorArgb == argb
                        Box(
                            Modifier.size(36.dp).background(Color(argb.toInt()), CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                .clickable { update(style.copy(chromaKey = key.copy(colorArgb = argb))) },
                        )
                    }
                }
                SliderRow("Tolerance", key.tolerance, 0f..1f, "${(key.tolerance * 100).roundToInt()}") { update(style.copy(chromaKey = key.copy(tolerance = it))) }
                SliderRow("Softness", key.softness, 0f..1f, "${(key.softness * 100).roundToInt()}") { update(style.copy(chromaKey = key.copy(softness = it))) }
                SliderRow("Spill", key.spill, 0f..1f, "${(key.spill * 100).roundToInt()}") { update(style.copy(chromaKey = key.copy(spill = it))) }
            }
        }

        LayerSection.MASK -> Sheet("Mask", onDone) {
            val m = style.mask
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MaskShape.entries.forEach { shape -> FilterChip(m.shape == shape, { update(style.copy(mask = m.copy(shape = shape))) }, { Text(shape.label) }) }
            }
            if (m.shape != MaskShape.NONE) {
                if (m.shape == MaskShape.LINEAR) {
                    SliderRow("Angle", m.angle, -180f..180f, "${m.angle.roundToInt()}°") { update(style.copy(mask = m.copy(angle = it))) }
                } else {
                    SliderRow("Width", m.width, 0.1f..1f, "${(m.width * 100).roundToInt()}%") { update(style.copy(mask = m.copy(width = it))) }
                    SliderRow("Height", m.height, 0.1f..1f, "${(m.height * 100).roundToInt()}%") { update(style.copy(mask = m.copy(height = it))) }
                }
                SliderRow("Feather", m.feather, 0f..1f, "${(m.feather * 100).roundToInt()}") { update(style.copy(mask = m.copy(feather = it))) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Invert", modifier = Modifier.weight(1f))
                    Switch(checked = m.invert, onCheckedChange = { update(style.copy(mask = m.copy(invert = it))) })
                }
            }
        }
    }
}

@Composable
fun AudioEffectSheet(current: AudioEffect, onPick: (AudioEffect) -> Unit, onDone: () -> Unit) {
    Sheet("Sound", onDone) {
        Text("Clean up or change the character of this clip's sound.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioEffect.entries.forEach { e -> FilterChip(current == e, { onPick(e) }, { Text(e.label) }) }
        }
    }
}

@Composable
fun LutSheet(grade: ColorGrade, library: List<com.tonyvid.app.data.Asset>, onPick: (com.tonyvid.app.data.Asset) -> Unit, onChoose: () -> Unit, onRemove: () -> Unit, onDone: () -> Unit) {
    Sheet("LUT", onDone) {
        Text(
            "Apply a colour lookup table (.cube) from your phone, such as a camera log-to-normal LUT or a film look.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(grade.lutName?.let { "Current: $it" } ?: "No LUT applied", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (grade.lutPath != null) OutlinedButton(onClick = onRemove, modifier = Modifier.weight(1f)) { Text("Remove") }
            Button(onClick = onChoose, modifier = Modifier.weight(1f)) { Text("Import .cube file") }
        }
        if (library.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Your LUTs", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                library.forEach { a -> FilterChip(grade.lutPath == a.path, { onPick(a) }, { Text(a.name) }) }
            }
        }
    }
}

@Composable
fun CaptionsSheet(
    progress: Float?,
    hasCaptions: Boolean,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onExportSrt: () -> Unit,
    onDone: () -> Unit,
) {
    Sheet("Captions", onDone) {
        Text(
            "Turns speech in the video and voiceover into captions, on the phone. Uses the phone's language setting. " +
                "Each caption can then be edited like any text.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (progress != null) {
            androidx.compose.material3.LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("Listening… ${(progress * 100).roundToInt()}%")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        } else {
            Button(onClick = onGenerate, modifier = Modifier.fillMaxWidth()) { Text(if (hasCaptions) "Generate again (replaces captions)" else "Generate captions") }
            if (hasCaptions) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRemove, modifier = Modifier.weight(1f)) { Text("Remove all") }
                    OutlinedButton(onClick = onExportSrt, modifier = Modifier.weight(1f)) { Text("Save .srt") }
                }
                Spacer(Modifier.height(8.dp))
                Text("To restyle every caption, edit one and tap \"Use this style for all captions\".", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
