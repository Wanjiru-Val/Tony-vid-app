package com.tonyvid.app.editor

import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tonyvid.core.model.AspectRatio
import com.tonyvid.core.model.Canvas
import com.tonyvid.core.model.CanvasBackground
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.Quality
import com.tonyvid.core.model.Resolution
import com.tonyvid.core.model.VideoCodec
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.surface1, scrimColor = androidx.compose.ui.graphics.Color.Transparent) {
        Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight()).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
fun SpeedSheet(
    initial: Float,
    curve: com.tonyvid.core.model.SpeedCurve?,
    onCurve: (com.tonyvid.core.model.SpeedCurve?) -> Unit,
    onDismiss: () -> Unit,
    onApply: (Float) -> Unit,
) {
    var speed by remember { mutableFloatStateOf(initial) }
    EditorSheet("Speed", onDismiss) {
        Text("Ramp", style = MaterialTheme.typography.titleSmall)
        Text("Speeds up and slows down within the clip, on top of the speed below.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = curve == null, onClick = { onCurve(null) }, label = { Text("None") })
            com.tonyvid.core.model.SpeedCurve.entries.forEach { c -> FilterChip(selected = curve == c, onClick = { onCurve(c) }, label = { Text(c.label) }) }
        }
        Spacer(Modifier.height(12.dp))
        Text("Speed", style = MaterialTheme.typography.titleSmall)
        Text("%.2fx".format(speed), style = MaterialTheme.typography.headlineSmall)
        // Slider is logarithmic so 0.25x–1x and 1x–4x get equal room.
        Slider(
            value = kotlin.math.log2(speed),
            onValueChange = { speed = (Math.pow(2.0, it.toDouble()).toFloat() * 20).roundToInt() / 20f },
            valueRange = -2f..2f,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f).forEach { preset ->
                FilterChip(selected = speed == preset, onClick = { speed = preset }, label = { Text("${preset}x") })
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onApply(speed) }, modifier = Modifier.fillMaxWidth()) { Text("Apply") }
    }
}

@Composable
fun VolumeSheet(initial: Float, onDismiss: () -> Unit, onApply: (Float) -> Unit) {
    var volume by remember { mutableFloatStateOf(initial) }
    EditorSheet("Volume", onDismiss) {
        Text(if (volume == 0f) "Muted" else "${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.headlineSmall)
        Slider(value = volume, onValueChange = { volume = (it * 20).roundToInt() / 20f }, valueRange = 0f..2f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = volume == 0f, onClick = { volume = 0f }, label = { Text("Mute") })
            FilterChip(selected = volume == 1f, onClick = { volume = 1f }, label = { Text("100%") })
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onApply(volume) }, modifier = Modifier.fillMaxWidth()) { Text("Apply") }
    }
}

@Composable
fun PhotoDurationSheet(initialUs: Long, onDismiss: () -> Unit, onApply: (Long) -> Unit) {
    var seconds by remember { mutableFloatStateOf(initialUs / MICROS_PER_SECOND.toFloat()) }
    EditorSheet("Photo duration", onDismiss) {
        Text("%.1f s".format(seconds), style = MaterialTheme.typography.headlineSmall)
        Slider(value = seconds, onValueChange = { seconds = (it * 10).roundToInt() / 10f }, valueRange = 0.5f..30f)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onApply((seconds * MICROS_PER_SECOND).toLong()) }, modifier = Modifier.fillMaxWidth()) { Text("Apply") }
    }
}

private val BackgroundColours = listOf(0xFF000000, 0xFFFFFFFF, 0xFF1E1E2E, 0xFFF5C542, 0xFFE57373, 0xFF64B5F6, 0xFF81C784)

@Composable
fun CanvasSheet(
    canvas: Canvas,
    onDismiss: () -> Unit,
    onAspectRatio: (AspectRatio) -> Unit,
    onBackground: (CanvasBackground) -> Unit,
) {
    EditorSheet("Canvas", onDismiss) {
        Text("Shape", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectRatio.entries.forEach { ratio ->
                FilterChip(
                    selected = canvas.aspectRatio == ratio,
                    onClick = { onAspectRatio(ratio) },
                    label = { Text("${ratio.label}${aspectHint(ratio)}") },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Background", style = MaterialTheme.typography.titleSmall)
        Text(
            "Shown around clips that don't fill the canvas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val blurSelected = canvas.background is CanvasBackground.Blur
            Box(
                Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .border(if (blurSelected) 3.dp else 1.dp, if (blurSelected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onBackground(CanvasBackground.Blur) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.BlurOn, "Blur") }
            BackgroundColours.forEach { argb ->
                val selected = (canvas.background as? CanvasBackground.Solid)?.argb == argb
                Box(
                    Modifier
                        .size(44.dp)
                        .background(Color(argb.toInt()), CircleShape)
                        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                        .clickable { onBackground(CanvasBackground.Solid(argb)) },
                )
            }
        }
    }
}

private fun aspectHint(ratio: AspectRatio) = when (ratio) {
    AspectRatio.LANDSCAPE_16_9 -> " YouTube"
    AspectRatio.PORTRAIT_9_16 -> " Reels, TikTok"
    AspectRatio.SQUARE_1_1 -> " Square"
    AspectRatio.PORTRAIT_4_5 -> " Feed"
    AspectRatio.CINEMA_21_9 -> " Cinema"
}

@Composable
fun ExportSheet(
    onAspect: (AspectRatio) -> Unit,
    initial: ExportSettings,
    aspectRatio: AspectRatio,
    durationUs: Long,
    onDismiss: () -> Unit,
    onExport: (ExportSettings) -> Unit,
) {
    var settings by remember { mutableStateOf(initial) }
    EditorSheet("Export", onDismiss) {
        var preset by remember { mutableStateOf<com.tonyvid.core.model.ExportPreset?>(null) }
        Text("For", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.tonyvid.core.model.ExportPreset.entries.forEach { p ->
                FilterChip(selected = preset == p, onClick = { preset = p; settings = p.settings.copy(hdr = false) }, label = { Text(p.label) })
            }
        }
        val wanted = preset?.aspect
        if (wanted != null && wanted != aspectRatio) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text("Your canvas is ${aspectRatio.label}; ${preset?.label} uses ${wanted.label}.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2, modifier = Modifier.weight(1f))
                TextButton(onClick = { onAspect(wanted) }) { Text("Use ${wanted.label}") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Resolution", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Resolution.entries.forEach { r ->
                FilterChip(selected = settings.resolution == r, onClick = { settings = settings.copy(resolution = r) }, label = { Text(r.label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Frame rate", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportSettings.FRAME_RATES.forEach { fps ->
                FilterChip(selected = settings.frameRate == fps, onClick = { settings = settings.copy(frameRate = fps) }, label = { Text("$fps") })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Quality", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Quality.entries.forEach { q ->
                FilterChip(selected = settings.quality == q, onClick = { settings = settings.copy(quality = q) }, label = { Text(q.label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Format", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoCodec.entries.forEach { c ->
                FilterChip(selected = settings.codec == c, onClick = { settings = settings.copy(codec = c) }, label = { Text(c.label) })
            }
        }
        Text(
            if (settings.codec == VideoCodec.HEVC) "Smaller files. Plays on most phones and computers made since 2017."
            else "Plays everywhere, including older devices and some websites. Larger files.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settings.codec == VideoCodec.HEVC) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Keep HDR", style = MaterialTheme.typography.titleSmall)
                    Text("For HDR clips (e.g. HDR10+ from the camera). Looks best on HDR screens.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(checked = settings.hdr, onCheckedChange = { settings = settings.copy(hdr = it) })
            }
        }
        Spacer(Modifier.height(16.dp))
        val size = settings.outputSize(aspectRatio)
        val megabytes = (settings.bitrate(aspectRatio) + AUDIO_BITRATE) / 8.0 * (durationUs / MICROS_PER_SECOND.toDouble()) / 1_000_000
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column {
                Text("Size", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                Text("${size.width} × ${size.height}", style = com.tonyvid.app.ui.theme.TextStyles.timecode, color = Palette.ink)
            }
            Column {
                Text("File, about", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                Text("${if (megabytes < 10) "%.1f".format(megabytes) else megabytes.roundToInt()} MB", style = com.tonyvid.app.ui.theme.TextStyles.timecode, color = Palette.ink)
            }
        }
        Spacer(Modifier.height(16.dp))
        com.tonyvid.app.ui.AccentButton("Export to Gallery", onClick = { onExport(settings) }, modifier = Modifier.fillMaxWidth())
    }
}

private const val AUDIO_BITRATE = 128_000

@Composable
fun ExportProgressDialog(state: ExportState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    when (state) {
        ExportState.Idle -> Unit
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Exporting…") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("${state.progress}%. You can leave the app; it keeps going.")
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Saved to Gallery") },
            text = { Text("It’s in your Gallery, in the Video Editor album under Movies.") },
            confirmButton = {
                TextButton(onClick = { context.startActivity(shareIntent(state.uri, view = true)) }) { Text("Play") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { context.startActivity(shareIntent(state.uri, view = false)) }) { Text("Share") }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            },
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Export failed") },
            text = { Text(state.message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
    }
}
