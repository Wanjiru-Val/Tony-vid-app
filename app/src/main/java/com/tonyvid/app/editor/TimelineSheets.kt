package com.tonyvid.app.editor

import com.tonyvid.app.ui.sheetMaxHeight
import com.tonyvid.app.ui.theme.Palette
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.Ducking
import com.tonyvid.core.model.Easing
import com.tonyvid.core.model.Keyframe
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.Motion
import com.tonyvid.core.model.MotionPreset
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.Track
import com.tonyvid.core.model.Transition
import com.tonyvid.core.model.TransitionType
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelSheet(title: String, onDismiss: () -> Unit, dismissable: Boolean = true, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { if (dismissable) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { dismissable || it != androidx.compose.material3.SheetValue.Hidden }),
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
                if (dismissable) TextButton(onClick = onDismiss) { Text("Done") }
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
}

@Composable
fun MotionSheet(clip: Clip, onChange: (Motion) -> Unit, onDone: () -> Unit) {
    var motion by remember { mutableStateOf(clip.motion) }
    fun update(m: Motion) {
        motion = m
        onChange(m)
    }
    val duration = clip.durationUs
    PanelSheet("Motion", onDone) {
        Text("Moves the picture within the clip, like a camera zoom or pan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotionPreset.entries.forEach { p ->
                FilterChip(motion.preset == p, {
                    val keyframes = if (p == MotionPreset.CUSTOM && motion.keyframes.isEmpty()) {
                        // Start custom from the current preset so the user has something to tweak.
                        motion.keyframesFor(duration).ifEmpty { listOf(Keyframe(0), Keyframe(duration, scale = 1.3f)) }
                    } else motion.keyframes
                    update(motion.copy(preset = p, keyframes = keyframes))
                }, { Text(p.label) })
            }
        }
        when (motion.preset) {
            MotionPreset.NONE -> Unit
            MotionPreset.CUSTOM -> {
                val start = motion.keyframes.firstOrNull() ?: Keyframe(0)
                val end = motion.keyframes.lastOrNull()?.takeIf { motion.keyframes.size > 1 } ?: Keyframe(duration)
                KeyframeEditor("Start", start) { k -> update(motion.copy(keyframes = listOf(k.copy(timeUs = 0), end.copy(timeUs = duration)))) }
                KeyframeEditor("End", end) { k -> update(motion.copy(keyframes = listOf(start.copy(timeUs = 0), k.copy(timeUs = duration)))) }
                SectionLabel("Easing")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Easing.entries.forEach { e ->
                        FilterChip(start.easing == e, {
                            update(motion.copy(keyframes = listOf(start.copy(timeUs = 0, easing = e), end.copy(timeUs = duration))))
                        }, { Text(e.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) })
                    }
                }
            }
            else -> {
                SectionLabel("Strength ${(motion.strength * 100).roundToInt()}%")
                Slider(value = motion.strength, onValueChange = { update(motion.copy(strength = it)) })
            }
        }
    }
}

@Composable
private fun KeyframeEditor(title: String, k: Keyframe, onChange: (Keyframe) -> Unit) {
    SectionLabel(title)
    LabeledSlider("Zoom", k.scale, 0.5f..3f, "%.2fx".format(k.scale)) { onChange(k.copy(scale = it)) }
    LabeledSlider("Left/right", k.x, -0.5f..0.5f, "${(k.x * 100).roundToInt()}") { onChange(k.copy(x = it)) }
    LabeledSlider("Up/down", k.y, -0.5f..0.5f, "${(k.y * 100).roundToInt()}") { onChange(k.copy(y = it)) }
    LabeledSlider("Rotate", k.rotation, -45f..45f, "${k.rotation.roundToInt()}°") { onChange(k.copy(rotation = it)) }
    LabeledSlider("Opacity", k.opacity, 0f..1f, "${(k.opacity * 100).roundToInt()}%") { onChange(k.copy(opacity = it)) }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(88.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(display, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
    }
}

@Composable
fun SlipSheet(clip: Clip, onChange: (Long) -> Unit, onDone: () -> Unit) {
    val maxStart = (clip.sourceDurationUs - clip.sourceLengthUs).coerceAtLeast(0)
    var start by remember { mutableStateOf(clip.sourceStartUs.toFloat()) }
    PanelSheet("Slip", onDone) {
        Text(
            "Shows a different part of the original video, keeping the clip's length and place in the edit.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (maxStart <= 0) {
            Spacer(Modifier.height(8.dp))
            Text("This clip already uses the whole video. Trim it first to slip.")
        } else {
            SectionLabel("Starts at ${formatClock(start.toLong())} of ${formatClock(clip.sourceDurationUs)}")
            Slider(value = start, onValueChange = { start = it; onChange(it.toLong()) }, valueRange = 0f..maxStart.toFloat())
        }
    }
}

@Composable
fun MixerSheet(
    project: Project,
    onTrackVolume: (String, Float) -> Unit,
    onTrackMuted: (String, Boolean) -> Unit,
    onDucking: (Ducking) -> Unit,
    onFades: (Long, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    PanelSheet("Mixer", onDismiss) {
        TrackRow("Video sound", project.mainTrack, onTrackVolume, onTrackMuted)
        var musicIndex = 0
        project.audioTracks.forEach { t ->
            val name = if (t.isVoice) "Voiceover" else t.clips.firstOrNull()?.name ?: "Audio ${++musicIndex}"
            TrackRow(name, t, onTrackVolume, onTrackMuted)
        }
        SectionLabel("Auto-ducking")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lower other sound under voiceover", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = project.ducking.enabled, onCheckedChange = { onDucking(project.ducking.copy(enabled = it)) })
        }
        if (project.ducking.enabled) {
            LabeledSlider("Duck to", project.ducking.level, 0f..0.8f, "${(project.ducking.level * 100).roundToInt()}%") {
                onDucking(project.ducking.copy(level = (it * 20).roundToInt() / 20f))
            }
        }
        SectionLabel("Fade the whole video")
        val inS = project.fadeInUs / MICROS_PER_SECOND.toFloat()
        val outS = project.fadeOutUs / MICROS_PER_SECOND.toFloat()
        LabeledSlider("From black", inS, 0f..3f, "%.1f s".format(inS)) { onFades((((it * 10).roundToInt() / 10f) * MICROS_PER_SECOND).toLong(), project.fadeOutUs) }
        LabeledSlider("To black", outS, 0f..3f, "%.1f s".format(outS)) { onFades(project.fadeInUs, (((it * 10).roundToInt() / 10f) * MICROS_PER_SECOND).toLong()) }
    }
}

@Composable
private fun TrackRow(name: String, track: Track, onVolume: (String, Float) -> Unit, onMuted: (String, Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMuted(track.id, !track.muted) }) {
            Icon(if (track.muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp, if (track.muted) "Unmute" else "Mute")
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Slider(
                value = track.volume,
                onValueChange = { onVolume(track.id, (it * 20).roundToInt() / 20f) },
                valueRange = 0f..2f,
                enabled = !track.muted,
            )
        }
        Text("${(track.volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp))
    }
}

@Composable
fun VoiceoverSheet(recording: Boolean, elapsedUs: Long, onStart: () -> Unit, onStop: () -> Unit, onDismiss: () -> Unit) {
    PanelSheet("Voiceover", onDismiss, dismissable = !recording) {
        Text(
            if (recording) "Recording… the video plays silently so you can talk over it."
            else "Recording starts at the playhead. Use headphones or keep the phone close for clearer sound.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatClock(elapsedUs), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            FilledIconButton(
                onClick = { if (recording) onStop() else onStart() },
                modifier = Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE53935)),
            ) {
                Icon(if (recording) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord, if (recording) "Stop" else "Record", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(if (recording) "Tap to stop" else "Tap to record", style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.height(8.dp).background(Color.Transparent, CircleShape))
    }
}

/** Beat sync: mark the music's beats on the timeline, then line the cuts up with them. */
@Composable
fun BeatSheet(
    info: com.tonyvid.app.engine.AudioInfo?,
    markerCount: Int,
    onMark: (Int) -> Unit,
    onFit: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    PanelSheet("Beats", onDone) {
        when {
            info == null -> Text("Listening to this track for its beat…", style = MaterialTheme.typography.bodyMedium, color = com.tonyvid.app.ui.theme.Palette.ink2)
            info.beatsUs.isEmpty() -> Text("No steady beat found in this track.", style = MaterialTheme.typography.bodyMedium)
            else -> {
                val bpm = com.tonyvid.core.model.AudioAnalysis.bpm(info.beatsUs)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column {
                        Text("Tempo", style = MaterialTheme.typography.labelSmall, color = com.tonyvid.app.ui.theme.Palette.muted)
                        Text("${bpm.roundToInt()} BPM", style = com.tonyvid.app.ui.theme.TextStyles.timecode)
                    }
                    Column {
                        Text("Markers", style = MaterialTheme.typography.labelSmall, color = com.tonyvid.app.ui.theme.Palette.muted)
                        Text("$markerCount", style = com.tonyvid.app.ui.theme.TextStyles.timecode)
                    }
                }
                SectionLabel("Mark")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onMark(1) }, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text("Every beat", maxLines = 1, softWrap = false) }
                    OutlinedButton(onClick = { onMark(2) }, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text("Every 2nd", maxLines = 1, softWrap = false) }
                    OutlinedButton(onClick = { onMark(4) }, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text("Every bar", maxLines = 1, softWrap = false) }
                }
                SectionLabel("Cut to the beat")
                Text(
                    "Each clip is shortened or stretched so it ends on the next marker. Photos stretch; videos only shorten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = com.tonyvid.app.ui.theme.Palette.ink2,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f), enabled = markerCount > 0) { Text("Clear markers") }
                    Button(onClick = onFit, modifier = Modifier.weight(1f), enabled = markerCount > 0) { Text("Fit clips") }
                }
            }
        }
    }
}
