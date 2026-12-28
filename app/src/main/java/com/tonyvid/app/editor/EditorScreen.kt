package com.tonyvid.app.editor

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SyncAlt
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.tonyvid.app.ui.AccentButton
import com.tonyvid.app.ui.ToolGroup
import com.tonyvid.app.ui.ToolGroups
import com.tonyvid.app.ui.ToolSpec
import com.tonyvid.app.ui.theme.Palette
import com.tonyvid.app.ui.theme.Radius
import com.tonyvid.app.ui.theme.Space
import com.tonyvid.app.ui.theme.TextStyles
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.FitMode
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project

private enum class Sheet { SPEED, VOLUME, CANVAS, PHOTO_DURATION, EXPORT, FILTERS, ADJUST, FADE, TEXT, TRANSITION, MOTION, SLIP, MIXER, VOICEOVER, PLACEMENT, CHROMA, MASK, SOUND, LUT, CAPTIONS, EFFECTS, ANIMATION, TEXT_STYLES, BEATS }

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: EditorViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val positionUs by viewModel.preview.positionUs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.preview.isPlaying.collectAsStateWithLifecycle()
    val playbackError by viewModel.preview.error.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.addMedia(uris)
    }
    val pickMedia = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.addAudio(uris)
    }
    val pickAudio = { audioPicker.launch(arrayOf("audio/*")) }
    val layerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris -> viewModel.addLayers(uris) }
    val pickLayer = { layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importLut) }
    val pickLut = { lutPicker.launch(arrayOf("*/*")) }
    var fontTarget by remember { mutableStateOf<String?>(null) }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = fontTarget
        if (uri != null && target != null) viewModel.importFont(uri, target)
    }
    val captionProgress by viewModel.captioning.collectAsStateWithLifecycle()
    var templateDialog by remember { mutableStateOf(false) }
    // Export progress shows in a notification; ask once, and export either way.
    var pendingExport by remember { mutableStateOf<com.tonyvid.core.model.ExportSettings?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingExport?.let(viewModel::export)
        pendingExport = null
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val startExport = { settings: com.tonyvid.core.model.ExportSettings ->
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.export(settings) else {
            pendingExport = settings
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val recording by viewModel.recording.collectAsStateWithLifecycle()
    var recordStartUs by remember { mutableStateOf(0L) }
    LaunchedEffect(recording) { if (recording) recordStartUs = positionUs }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            !granted -> viewModel.showMessage("Microphone access is needed for voiceover and captions.")
            sheet == Sheet.CAPTIONS -> viewModel.generateCaptions()
            else -> sheet = Sheet.VOICEOVER
        }
    }
    val openVoiceover = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) sheet = Sheet.VOICEOVER else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(state.editTextId) {
        if (state.editTextId != null) {
            sheet = Sheet.TEXT
            viewModel.textEditorOpened()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val project = state.project
    val selectedClip = state.selectedClip
    val selectedAudio = state.selectedAudio
    val selectedText = state.selectedText
    val selectedLayer = state.selectedLayer
    val selectedEffect = state.selectedEffect
    val favourites by viewModel.favourites.collectAsStateWithLifecycle()
    val fxPreviews by viewModel.fxPreviews.collectAsStateWithLifecycle()
    val audioInfo by viewModel.audioInfo.collectAsStateWithLifecycle()
    val missingMedia by viewModel.missingMedia.collectAsStateWithLifecycle()
    val relinkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::relink) }
    // Save at once when the app leaves the screen, so a killed app loses nothing.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { viewModel.saveNow() }
    LaunchedEffect(sheet) { if (sheet == Sheet.EFFECTS) viewModel.loadFxPreviews() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1) },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Palette.bg),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = viewModel::undo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo", tint = if (state.canUndo) Palette.ink2 else Palette.muted.copy(alpha = 0.4f)) }
                    IconButton(onClick = viewModel::redo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo", tint = if (state.canRedo) Palette.ink2 else Palette.muted.copy(alpha = 0.4f)) }
                    AccentButton(
                        "Export",
                        onClick = { sheet = Sheet.EXPORT },
                        enabled = project?.mainTrack?.clips?.isNotEmpty() == true,
                        modifier = Modifier.padding(end = Space.s),
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (project == null) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (missingMedia.isNotEmpty()) {
                val count = project.tracks.sumOf { t -> t.clips.count { it.mediaUri in missingMedia } }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xs).background(Palette.surface2, RoundedCornerShape(Radius.control)).padding(start = Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (count == 1) "1 clip can't find its file." else "$count clips can't find their files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.ink,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { relinkPicker.launch(arrayOf("video/*", "image/*", "audio/*")) }) { Text("Relink", color = Palette.ink) }
                }
            }
            Preview(
                viewModel = viewModel,
                project = project,
                hasClips = project.mainTrack.clips.isNotEmpty(),
                error = playbackError,
                onAddMedia = pickMedia,
                positionUs = positionUs,
                selectedText = selectedText,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio((project.canvas.aspectRatio.width.toFloat() / project.canvas.aspectRatio.height).coerceAtLeast(1.2f))
                    .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp),
            )
            val proxiesPending by viewModel.preview.proxies.pending.collectAsStateWithLifecycle()
            if (proxiesPending > 0) {
                Text(
                    "Making a light copy of 4K footage for a smoother preview ($proxiesPending left). Export uses the originals.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.muted,
                    modifier = Modifier.padding(horizontal = Space.l),
                )
            }
            Transport(
                positionUs = positionUs,
                durationUs = project.durationUs,
                isPlaying = isPlaying,
                onTogglePlay = viewModel.preview::togglePlay,
                onJump = viewModel::jump,
            )
            Timeline(
                project = project,
                selection = state.selection,
                positionUs = positionUs,
                thumbnails = viewModel.thumbnails,
                onSeek = viewModel.preview::seekTo,
                onScrubbing = { scrubbing ->
                    if (scrubbing) viewModel.preview.pause()
                    viewModel.preview.setScrubbing(scrubbing)
                },
                onSelect = { sel -> if (sel == null) viewModel.clearSelection() else viewModel.select(sel.kind, sel.id) },
                onTrim = viewModel::trimTransient,
                onMoveAudio = viewModel::moveAudioTransient,
                onTrimAudio = viewModel::trimAudioTransient,
                onMoveText = viewModel::moveTextTransient,
                onMoveLayer = viewModel::moveLayerTransient,
                onMoveEffect = viewModel::moveEffectTransient,
                onTrimEffect = viewModel::trimEffectTransient,
                waveforms = audioInfo.mapValues { it.value.peaks },
                missing = missingMedia,
                onTrimText = viewModel::trimTextTransient,
                onGestureEnd = viewModel::commitTransient,
                onCutTap = { clipId -> viewModel.selectCut(clipId); sheet = Sheet.TRANSITION },
                modifier = Modifier.fillMaxWidth().weight(1f).background(Palette.bg),
            )
            val selKey = state.selection?.kind
            var groupIndex by remember(selKey) { mutableStateOf(0) }
            val T = ::ToolSpec
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            val split = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                viewModel.split()
            }
            val groups: List<ToolGroup> = when {
                selectedClip != null -> listOf(
                    ToolGroup("Edit", listOfNotNull(
                        T(Icons.Outlined.ContentCut, "Split", true, split),
                        if (selectedClip.mediaType == MediaType.IMAGE) T(Icons.Outlined.Timer, "Duration", true) { sheet = Sheet.PHOTO_DURATION }
                        else T(Icons.Outlined.Speed, "Speed", true) { sheet = Sheet.SPEED },
                        if (selectedClip.mediaType == MediaType.VIDEO) T(Icons.Outlined.SyncAlt, "Slip", true) { sheet = Sheet.SLIP } else null,
                        if (selectedClip.mediaType == MediaType.VIDEO) T(Icons.Outlined.PauseCircle, "Freeze", true, viewModel::freezeFrame) else null,
                        T(Icons.Outlined.ContentCopy, "Duplicate", true, viewModel::duplicateSelected),
                        T(Icons.Outlined.ChevronLeft, "Move left", true) { viewModel.moveSelected(-1) },
                        T(Icons.Outlined.ChevronRight, "Move right", true) { viewModel.moveSelected(1) },
                        T(Icons.Outlined.Delete, "Delete", true, viewModel::deleteSelected),
                    )),
                    ToolGroup("Look", listOf(
                        T(Icons.Outlined.AutoAwesome, "Filters", true) { sheet = Sheet.FILTERS },
                        T(Icons.Outlined.Tune, "Adjust", true) { sheet = Sheet.ADJUST },
                        T(Icons.Outlined.Gradient, "LUT", true) { sheet = Sheet.LUT },
                        T(Icons.Outlined.Animation, "Animation", true) { sheet = Sheet.ANIMATION },
                        T(Icons.Outlined.ZoomIn, "Motion", true) { sheet = Sheet.MOTION },
                        T(Icons.Outlined.SwapHoriz, "Transition", true) { sheet = Sheet.TRANSITION },
                        T(Icons.Outlined.CropFree, if (selectedClip.fit == FitMode.FIT) "Fill" else "Fit", true) {
                            viewModel.setFit(if (selectedClip.fit == FitMode.FIT) FitMode.FILL else FitMode.FIT)
                        },
                    )),
                    ToolGroup("Audio", if (selectedClip.mediaType == MediaType.VIDEO) listOf(
                        T(Icons.AutoMirrored.Outlined.VolumeUp, "Volume", true) { sheet = Sheet.VOLUME },
                        T(Icons.Outlined.GraphicEq, "Sound fx", true) { sheet = Sheet.SOUND },
                        T(Icons.Outlined.MusicNote, "Extract sound", true, viewModel::detachAudio),
                        T(Icons.Outlined.PhotoCamera, "Save still", true, viewModel::saveStill),
                    ) else listOf(T(Icons.Outlined.PhotoCamera, "No sound in photos", false) {})),
                )
                selectedAudio != null -> listOf(ToolGroup("Audio", listOf(
                    T(Icons.Outlined.ContentCut, "Split", true, split),
                    T(Icons.AutoMirrored.Outlined.VolumeUp, "Volume", true) { sheet = Sheet.VOLUME },
                    T(Icons.Outlined.GraphicEq, "Fade", true) { sheet = Sheet.FADE },
                    T(Icons.Outlined.Timeline, "Beats", true) { sheet = Sheet.BEATS },
                    T(Icons.Outlined.Equalizer, "Sound fx", true) { sheet = Sheet.SOUND },
                    T(Icons.Outlined.Delete, "Delete", true, viewModel::deleteSelected),
                )))
                selectedLayer != null -> listOf(
                    ToolGroup("Place", listOfNotNull(
                        T(Icons.Outlined.OpenWith, "Placement", true) { sheet = Sheet.PLACEMENT },
                        T(Icons.Outlined.Crop, "Mask", true) { sheet = Sheet.MASK },
                        T(Icons.Outlined.Colorize, "Chroma key", true) { sheet = Sheet.CHROMA },
                        if (selectedLayer.mediaType == MediaType.VIDEO) T(Icons.AutoMirrored.Outlined.VolumeUp, "Volume", true) { sheet = Sheet.VOLUME } else null,
                        T(Icons.Outlined.ContentCut, "Split", true, split),
                        T(Icons.Outlined.Delete, "Delete", true, viewModel::deleteSelected),
                    )),
                    ToolGroup("Look", listOf(
                        T(Icons.Outlined.AutoAwesome, "Filters", true) { sheet = Sheet.FILTERS },
                        T(Icons.Outlined.Tune, "Adjust", true) { sheet = Sheet.ADJUST },
                        T(Icons.Outlined.Gradient, "LUT", true) { sheet = Sheet.LUT },
                    )),
                )
                selectedEffect != null -> listOf(ToolGroup("Effect", listOf(
                    T(Icons.Outlined.AutoAwesome, "Replace", true) { sheet = Sheet.EFFECTS },
                    T(Icons.Outlined.Tune, "Strength", true) { sheet = Sheet.EFFECTS },
                    T(Icons.Outlined.ContentCopy, "Duplicate", true, viewModel::duplicateSelected),
                    T(Icons.Outlined.Delete, "Delete", true, viewModel::deleteSelected),
                )))
                selectedText != null -> listOf(ToolGroup("Text", listOf(
                    T(Icons.Outlined.Edit, "Edit", true) { sheet = Sheet.TEXT },
                    T(Icons.Outlined.Palette, "Styles", true) { sheet = Sheet.TEXT_STYLES },
                    T(Icons.Outlined.ContentCopy, "Duplicate", true, viewModel::duplicateSelected),
                    T(Icons.Outlined.Delete, "Delete", true, viewModel::deleteSelected),
                )))
                else -> listOf(
                    ToolGroup("Edit", listOf(
                        T(Icons.Outlined.AddPhotoAlternate, if (state.importing) "Adding…" else "Media", !state.importing, pickMedia),
                        T(Icons.Outlined.ContentCut, "Split", true, split),
                        T(Icons.Outlined.AspectRatio, "Canvas", true) { sheet = Sheet.CANVAS },
                        T(Icons.Outlined.BookmarkAdd, "Marker", true, viewModel::toggleMarker),
                        T(Icons.Outlined.Dashboard, "Template", true) { templateDialog = true },
                    )),
                    ToolGroup("Effects", listOf(
                        T(Icons.Outlined.AutoAwesome, "Effects", true) { viewModel.clearSelection(); sheet = Sheet.EFFECTS },
                        T(Icons.Outlined.SwapHoriz, "Transitions", true) { if (viewModel.selectNearestCut()) sheet = Sheet.TRANSITION },
                    )),
                    ToolGroup("Audio", listOf(
                        T(Icons.Outlined.LibraryMusic, "Music", !state.importing, pickAudio),
                        T(Icons.Outlined.Mic, "Voiceover", true, openVoiceover),
                        T(Icons.Outlined.Equalizer, "Mixer", true) { sheet = Sheet.MIXER },
                    )),
                    ToolGroup("Text", listOf(
                        T(Icons.Outlined.TextFields, "Title", true, viewModel::addText),
                        T(Icons.Outlined.ClosedCaption, "Captions", true) { sheet = Sheet.CAPTIONS },
                    )),
                    ToolGroup("Layers", listOf(
                        T(Icons.Outlined.Layers, "Add layer", !state.importing, pickLayer),
                    )),
                )
            }
            Box(Modifier.navigationBarsPadding().background(Palette.surface1)) {
                ToolGroups(
                    groups = groups,
                    selected = groupIndex,
                    onSelect = { groupIndex = it },
                    leading = if (state.selection != null) ({
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelLarge,
                            color = Palette.ink,
                            modifier = Modifier
                                .background(Palette.surface3, RoundedCornerShape(Radius.control))
                                .clickable { viewModel.clearSelection() }
                                .padding(horizontal = Space.m, vertical = Space.xs),
                        )
                    }) else null,
                )
            }
        }
    }

    when (sheet) {
        Sheet.SPEED -> selectedClip?.let { clip ->
            SpeedSheet(clip.speed, clip.speedCurve, onCurve = viewModel::setSpeedCurve, onDismiss = { sheet = null }, onApply = { viewModel.setSpeed(it); sheet = null })
        }
        Sheet.PLACEMENT, Sheet.CHROMA, Sheet.MASK -> selectedLayer?.let { layer ->
            val section = when (sheet) { Sheet.CHROMA -> LayerSection.CHROMA; Sheet.MASK -> LayerSection.MASK; else -> LayerSection.PLACEMENT }
            LayerSheet(section, layer.overlay, onChange = { viewModel.setLayerStyle(it, commit = false) }, onDone = { viewModel.commitTransient(); sheet = null })
        }
        Sheet.CAPTIONS -> CaptionsSheet(
            progress = captionProgress,
            hasCaptions = project?.texts?.any { it.isCaption } == true,
            onGenerate = {
                val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.generateCaptions() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
            },
            onCancel = viewModel::cancelCaptions,
            onRemove = viewModel::removeCaptions,
            onExportSrt = viewModel::exportSrt,
            onDone = { sheet = null },
        )
        Sheet.SOUND -> (selectedClip ?: selectedAudio ?: selectedLayer)?.let { clip ->
            AudioEffectSheet(clip.audioEffect, onPick = viewModel::setAudioEffect, onDone = { sheet = null })
        }
        Sheet.LUT -> (selectedClip ?: selectedLayer)?.let { clip ->
            LutSheet(
                clip.color,
                library = remember(sheet) { viewModel.assets.luts() },
                onPick = { viewModel.applyLut(it.path, it.name) },
                onChoose = { pickLut() },
                onRemove = viewModel::clearLut,
                onDone = { sheet = null },
            )
        }
        Sheet.VOLUME -> (selectedClip ?: selectedAudio ?: selectedLayer)?.let { clip ->
            VolumeSheet(clip.volume, onDismiss = { sheet = null }, onApply = { viewModel.setVolume(it); sheet = null })
        }
        Sheet.FILTERS -> (selectedClip ?: selectedLayer)?.let { clip ->
            FilterSheet(
                initial = clip.color,
                onChange = { viewModel.setColor(it, commit = false) },
                onApplyToAll = { viewModel.setColor(it, commit = true, applyToAll = true); viewModel.showMessage("Applied to all clips.") },
                onDone = { viewModel.commitTransient(); sheet = null },
            )
        }
        Sheet.ADJUST -> (selectedClip ?: selectedLayer)?.let { clip ->
            AdjustSheet(
                initial = clip.color,
                onChange = { viewModel.setColor(it, commit = false) },
                onApplyToAll = { viewModel.setColor(it, commit = true, applyToAll = true); viewModel.showMessage("Applied to all clips.") },
                onDone = { viewModel.commitTransient(); sheet = null },
            )
        }
        Sheet.TRANSITION -> selectedClip?.let { clip ->
            TransitionsBankSheet(
                current = clip.transitionOut,
                favourites = favourites,
                onApply = { type, duration, all ->
                    if (type == null) viewModel.setTransition(null, all) else viewModel.applyTransition(type, duration, all)
                },
                onToggleFavourite = viewModel::toggleFavourite,
                onDone = { sheet = null },
            )
        }
        Sheet.BEATS -> selectedAudio?.let { clip ->
            BeatSheet(
                info = audioInfo[clip.mediaUri],
                markerCount = project?.markers?.size ?: 0,
                onMark = viewModel::markBeats,
                onFit = viewModel::fitClipsToBeats,
                onClear = viewModel::clearMarkers,
                onDone = { sheet = null },
            )
        }
        Sheet.ANIMATION -> selectedClip?.let { clip ->
            AnimationBankSheet(
                animations = clip.animations,
                favourites = favourites,
                onChange = viewModel::setAnimations,
                onToggleFavourite = viewModel::toggleFavourite,
                onDone = { sheet = null },
            )
        }
        Sheet.TEXT_STYLES -> TextStylesBankSheet(
            sample = selectedText,
            favourites = favourites,
            onPick = viewModel::applyTextPreset,
            onToggleFavourite = viewModel::toggleFavourite,
            onDone = { sheet = null },
        )
        Sheet.EFFECTS -> EffectsBankSheet(
            selected = selectedEffect,
            previews = fxPreviews,
            favourites = favourites,
            onPick = viewModel::applyEffect,
            onIntensity = { v, commit -> viewModel.setEffectIntensity(v, commit) },
            onToggleFavourite = viewModel::toggleFavourite,
            onDone = { viewModel.commitTransient(); sheet = null },
        )
        Sheet.MOTION -> selectedClip?.let { clip ->
            MotionSheet(clip, onChange = { viewModel.setMotion(it, commit = false) }, onDone = { viewModel.commitTransient(); sheet = null })
        }
        Sheet.SLIP -> selectedClip?.let { clip ->
            SlipSheet(clip, onChange = viewModel::slipTransient, onDone = { viewModel.commitTransient(); sheet = null })
        }
        Sheet.MIXER -> project?.let { p ->
            MixerSheet(
                project = p,
                onTrackVolume = viewModel::setTrackVolume,
                onTrackMuted = viewModel::setTrackMuted,
                onDucking = viewModel::setDucking,
                onFades = viewModel::setProjectFades,
                onDismiss = { sheet = null },
            )
        }
        Sheet.VOICEOVER -> VoiceoverSheet(
            recording = recording,
            elapsedUs = if (recording) (positionUs - recordStartUs).coerceAtLeast(0) else 0,
            onStart = viewModel::startVoiceover,
            onStop = viewModel::stopVoiceover,
            onDismiss = { sheet = null },
        )
        Sheet.FADE -> selectedAudio?.let { clip ->
            FadeSheet(clip.fadeInUs, clip.fadeOutUs, clip.durationUs, onDismiss = { sheet = null }, onApply = { i, o -> viewModel.setAudioFades(i, o); sheet = null })
        }
        Sheet.TEXT -> selectedText?.let { item ->
            TextEditorSheet(
                item = item,
                fonts = remember(sheet) { viewModel.assets.fonts() },
                onImportFont = { fontTarget = item.id; fontPicker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream", "*/*")) },
                onStyleAllCaptions = { style -> viewModel.styleAllCaptions(style); viewModel.showMessage("All captions restyled.") },
                onChange = { updated -> viewModel.editText(item.id, commit = false) { updated.copy(startUs = it.startUs, durationUs = it.durationUs) } },
                onDone = { viewModel.commitTransient(); sheet = null },
            )
        }
        Sheet.PHOTO_DURATION -> selectedClip?.let { clip ->
            PhotoDurationSheet(clip.durationUs, onDismiss = { sheet = null }, onApply = { viewModel.setPhotoDuration(it); sheet = null })
        }
        Sheet.CANVAS -> project?.let { p ->
            CanvasSheet(
                canvas = p.canvas,
                onDismiss = { sheet = null },
                onAspectRatio = viewModel::setAspectRatio,
                onBackground = viewModel::setBackground,
            )
        }
        Sheet.EXPORT -> project?.let { p ->
            ExportSheet(
                onAspect = viewModel::setAspectRatio,
                initial = p.exportSettings,
                aspectRatio = p.canvas.aspectRatio,
                durationUs = p.durationUs,
                onDismiss = { sheet = null },
                onExport = { startExport(it); sheet = null },
            )
        }
        null -> Unit
    }

    if (templateDialog) {
        var name by remember { mutableStateOf(project?.name.orEmpty() + " template") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { templateDialog = false },
            title = { Text("Save as template") },
            text = {
                Column {
                    Text("Keeps the clip slots, looks, transitions, text and music. New projects from it ask you for your own clips.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.saveAsTemplate(name); templateDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { templateDialog = false }) { Text("Cancel") } },
        )
    }

    ExportProgressDialog(
        state = state.export,
        onCancel = viewModel::cancelExport,
        onDismiss = viewModel::dismissExport,
    )
}

@UnstableApi
@Composable
private fun Preview(
    viewModel: EditorViewModel,
    project: Project,
    hasClips: Boolean,
    error: String?,
    onAddMedia: () -> Unit,
    positionUs: Long,
    selectedText: com.tonyvid.core.model.TextItem?,
    modifier: Modifier,
) {
    val aspect = project.canvas.aspectRatio.let { it.width.toFloat() / it.height }
    BoxWithConstraints(modifier.background(Palette.bg).padding(horizontal = Space.l, vertical = Space.s), contentAlignment = Alignment.Center) {
        // Largest box of the canvas shape that fits the available space.
        val boxModifier = if (maxWidth / maxHeight > aspect) Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = true)
        else Modifier.fillMaxWidth().aspectRatio(aspect)
        Box(boxModifier.clip(RoundedCornerShape(Radius.control)).background(Palette.preview), contentAlignment = Alignment.Center) {
            if (hasClips) {
                val player by viewModel.preview.playerFlow.collectAsStateWithLifecycle()
                PlayerSurface(player = player, modifier = Modifier.fillMaxSize())
                TextTouchLayer(
                    project = project,
                    positionUs = positionUs,
                    selectedText = selectedText,
                    onSelect = { viewModel.select(SelectionKind.TEXT, it) },
                    onClear = viewModel::clearSelection,
                    onDrag = { id, dx, dy -> viewModel.editText(id, commit = false) { t -> t.copy(x = (t.x + dx).coerceIn(0f, 1f), y = (t.y + dy).coerceIn(0f, 1f)) } },
                    onDragEnd = viewModel::commitTransient,
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Add clips from your gallery to start.", color = Palette.ink2, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(Space.m))
                    androidx.compose.material3.OutlinedButton(onClick = onAddMedia, shape = RoundedCornerShape(Radius.control)) {
                        Icon(Icons.Outlined.AddPhotoAlternate, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Space.s))
                        Text("Add clips")
                    }
                }
            }
            if (error != null) {
                Surface(color = Palette.surface2, shape = RoundedCornerShape(Radius.control), modifier = Modifier.align(Alignment.BottomCenter).padding(Space.s)) {
                    Text("Preview stopped: $error", color = Palette.ink2, modifier = Modifier.padding(Space.s), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Transport(positionUs: Long, durationUs: Long, isPlaying: Boolean, onTogglePlay: () -> Unit, onJump: (Boolean) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xs), contentAlignment = Alignment.Center) {
        Row(Modifier.align(Alignment.CenterStart)) {
            Text(formatClock(positionUs), style = TextStyles.timecode, color = Palette.ink, maxLines = 1, softWrap = false)
            Text(" / ${formatClock(durationUs)}", style = TextStyles.timecode, color = Palette.muted, maxLines = 1, softWrap = false)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onJump(false) }) { Icon(Icons.Outlined.SkipPrevious, "Previous cut or marker", tint = Palette.ink2) }
            FilledIconButton(
                onClick = onTogglePlay,
                colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = Palette.surface3, contentColor = Palette.ink),
            ) {
                Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (isPlaying) "Pause" else "Play")
            }
            IconButton(onClick = { onJump(true) }) { Icon(Icons.Outlined.SkipNext, "Next cut or marker", tint = Palette.ink2) }
        }
    }
}

/** Opens or shares an exported video. */
fun shareIntent(uri: android.net.Uri, view: Boolean): Intent =
    if (view) {
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } else {
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Share video",
        )
    }

/**
 * Sits over the preview: tap a title to select it, drag to move the selected title. Draws a
 * frame around the selected title while it's on screen.
 */
@Composable
private fun TextTouchLayer(
    project: Project,
    positionUs: Long,
    selectedText: com.tonyvid.core.model.TextItem?,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
    onDrag: (id: String, dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val renderer = remember(w, h) { com.tonyvid.app.engine.TextRenderer(minOf(w, h).toInt().coerceAtLeast(1)) }
        val visible = project.texts.filter { it.isVisibleAt(positionUs) }
        fun bounds(t: com.tonyvid.core.model.TextItem): androidx.compose.ui.geometry.Rect {
            val bmp = renderer.render(t)
            val cx = t.x * w
            val cy = t.y * h
            return androidx.compose.ui.geometry.Rect(cx - bmp.width / 2f, cy - bmp.height / 2f, cx + bmp.width / 2f, cy + bmp.height / 2f)
        }
        val latestVisible by androidx.compose.runtime.rememberUpdatedState(visible)
        val latestSelected by androidx.compose.runtime.rememberUpdatedState(selectedText)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val hit = latestVisible.lastOrNull { bounds(it).contains(pos) }
                        if (hit != null) onSelect(hit.id) else if (latestSelected != null) onClear()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, amount ->
                        val sel = latestSelected ?: return@detectDragGestures
                        change.consume()
                        onDrag(sel.id, amount.x / w, amount.y / h)
                    }
                },
        ) {
            val sel = selectedText?.takeIf { s -> visible.any { it.id == s.id } }
            if (sel != null) {
                val r = bounds(sel)
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    drawRect(
                        color = Color.White,
                        topLeft = r.topLeft,
                        size = r.size,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                        ),
                    )
                }
            }
        }
    }
}
