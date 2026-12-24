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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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

private enum class Sheet { SPEED, VOLUME, CANVAS, PHOTO_DURATION, EXPORT, FILTERS, ADJUST, FADE, TEXT, TRANSITION, MOTION, SLIP, MIXER, VOICEOVER, PLACEMENT, CHROMA, MASK, SOUND, LUT, CAPTIONS }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.name.orEmpty(), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = viewModel::undo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                    IconButton(onClick = viewModel::redo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
                    Button(
                        onClick = { sheet = Sheet.EXPORT },
                        enabled = project?.mainTrack?.clips?.isNotEmpty() == true,
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text("Export") }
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
            Preview(
                viewModel = viewModel,
                project = project,
                hasClips = project.mainTrack.clips.isNotEmpty(),
                error = playbackError,
                onAddMedia = pickMedia,
                positionUs = positionUs,
                selectedText = selectedText,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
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
                onTrimText = viewModel::trimTextTransient,
                onGestureEnd = viewModel::commitTransient,
                onCutTap = { clipId -> viewModel.selectCut(clipId); sheet = Sheet.TRANSITION },
                modifier = Modifier.fillMaxWidth().height(170.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest),
            )
            Toolbar {
                when {
                    selectedClip != null -> {
                        Tool(Icons.Filled.ContentCut, "Split", onClick = viewModel::split)
                        Tool(Icons.Filled.AutoAwesome, "Filters", onClick = { sheet = Sheet.FILTERS })
                        Tool(Icons.Filled.Tune, "Adjust", onClick = { sheet = Sheet.ADJUST })
                        Tool(Icons.Filled.Gradient, "LUT", onClick = { sheet = Sheet.LUT })
                        Tool(Icons.Filled.ZoomIn, "Motion", onClick = { sheet = Sheet.MOTION })
                        Tool(Icons.Filled.SwapHoriz, "Transition", onClick = { sheet = Sheet.TRANSITION })
                        if (selectedClip.mediaType == MediaType.IMAGE) {
                            Tool(Icons.Filled.Timer, "Duration", onClick = { sheet = Sheet.PHOTO_DURATION })
                        } else {
                            Tool(Icons.Filled.Speed, "Speed", onClick = { sheet = Sheet.SPEED })
                            Tool(Icons.Filled.SyncAlt, "Slip", onClick = { sheet = Sheet.SLIP })
                            Tool(Icons.AutoMirrored.Filled.VolumeUp, "Volume", onClick = { sheet = Sheet.VOLUME })
                            Tool(Icons.Filled.GraphicEq, "Sound fx", onClick = { sheet = Sheet.SOUND })
                            Tool(Icons.Filled.MusicNote, "Extract sound", onClick = viewModel::detachAudio)
                            Tool(Icons.Filled.PauseCircle, "Freeze", onClick = viewModel::freezeFrame)
                            Tool(Icons.Filled.PhotoCamera, "Save still", onClick = viewModel::saveStill)
                        }
                        Tool(Icons.Filled.CropFree, if (selectedClip.fit == FitMode.FIT) "Fill" else "Fit", onClick = {
                            viewModel.setFit(if (selectedClip.fit == FitMode.FIT) FitMode.FILL else FitMode.FIT)
                        })
                        Tool(Icons.Filled.ContentCopy, "Duplicate", onClick = viewModel::duplicateSelected)
                        Tool(Icons.Filled.ChevronLeft, "Move left", onClick = { viewModel.moveSelected(-1) })
                        Tool(Icons.Filled.ChevronRight, "Move right", onClick = { viewModel.moveSelected(1) })
                        Tool(Icons.Filled.Delete, "Delete", onClick = viewModel::deleteSelected)
                    }
                    selectedAudio != null -> {
                        Tool(Icons.Filled.ContentCut, "Split", onClick = viewModel::split)
                        Tool(Icons.AutoMirrored.Filled.VolumeUp, "Volume", onClick = { sheet = Sheet.VOLUME })
                        Tool(Icons.Filled.GraphicEq, "Fade", onClick = { sheet = Sheet.FADE })
                        Tool(Icons.Filled.Equalizer, "Sound fx", onClick = { sheet = Sheet.SOUND })
                        Tool(Icons.Filled.Delete, "Delete", onClick = viewModel::deleteSelected)
                    }
                    selectedLayer != null -> {
                        Tool(Icons.Filled.OpenWith, "Placement", onClick = { sheet = Sheet.PLACEMENT })
                        Tool(Icons.Filled.Colorize, "Chroma key", onClick = { sheet = Sheet.CHROMA })
                        Tool(Icons.Filled.Crop, "Mask", onClick = { sheet = Sheet.MASK })
                        Tool(Icons.Filled.AutoAwesome, "Filters", onClick = { sheet = Sheet.FILTERS })
                        Tool(Icons.Filled.Tune, "Adjust", onClick = { sheet = Sheet.ADJUST })
                        if (selectedLayer.mediaType == MediaType.VIDEO) {
                            Tool(Icons.AutoMirrored.Filled.VolumeUp, "Volume", onClick = { sheet = Sheet.VOLUME })
                        }
                        Tool(Icons.Filled.ContentCut, "Split", onClick = viewModel::split)
                        Tool(Icons.Filled.Delete, "Delete", onClick = viewModel::deleteSelected)
                    }
                    selectedText != null -> {
                        Tool(Icons.Filled.Edit, "Edit", onClick = { sheet = Sheet.TEXT })
                        Tool(Icons.Filled.ContentCopy, "Duplicate", onClick = viewModel::duplicateSelected)
                        Tool(Icons.Filled.Delete, "Delete", onClick = viewModel::deleteSelected)
                    }
                    else -> {
                        Tool(Icons.Filled.AddPhotoAlternate, if (state.importing) "Adding…" else "Media", enabled = !state.importing, onClick = pickMedia)
                        Tool(Icons.Filled.LibraryMusic, "Audio", enabled = !state.importing, onClick = pickAudio)
                        Tool(Icons.Filled.Layers, "Layer", enabled = !state.importing, onClick = pickLayer)
                        Tool(Icons.Filled.TextFields, "Text", onClick = viewModel::addText)
                        Tool(Icons.Filled.Mic, "Voiceover", onClick = openVoiceover)
                        Tool(Icons.Filled.ClosedCaption, "Captions", onClick = { sheet = Sheet.CAPTIONS })
                        Tool(Icons.Filled.ContentCut, "Split", onClick = viewModel::split)
                        Tool(Icons.Filled.AspectRatio, "Canvas", onClick = { sheet = Sheet.CANVAS })
                        Tool(Icons.Filled.Equalizer, "Mixer", onClick = { sheet = Sheet.MIXER })
                        Tool(Icons.Filled.BookmarkAdd, "Marker", onClick = viewModel::toggleMarker)
                        Tool(Icons.Filled.Dashboard, "Save template", onClick = { templateDialog = true })
                    }
                }
            }
        }
    }

    when (sheet) {
        Sheet.SPEED -> selectedClip?.let { clip ->
            SpeedSheet(clip.speed, onDismiss = { sheet = null }, onApply = { viewModel.setSpeed(it); sheet = null })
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
            TransitionSheet(clip.transitionOut, onApply = { t, all -> viewModel.setTransition(t, all); sheet = null }, onDismiss = { sheet = null })
        }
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
    BoxWithConstraints(modifier.background(Color.Black).padding(8.dp), contentAlignment = Alignment.Center) {
        // Largest box of the canvas shape that fits the available space.
        val boxModifier = if (maxWidth / maxHeight > aspect) Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = true)
        else Modifier.fillMaxWidth().aspectRatio(aspect)
        Box(boxModifier.background(Color.Black), contentAlignment = Alignment.Center) {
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
                    Text("Add videos or photos to start", color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onAddMedia) {
                        Icon(Icons.Filled.AddPhotoAlternate, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add media")
                    }
                }
            }
            if (error != null) {
                Surface(color = Color.Black.copy(alpha = 0.75f), modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)) {
                    Text("Preview problem: $error", color = Color.White, modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Transport(positionUs: Long, durationUs: Long, isPlaying: Boolean, onTogglePlay: () -> Unit, onJump: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${formatClock(positionUs)} / ${formatClock(durationUs)}",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onJump(false) }) { Icon(Icons.Filled.SkipPrevious, "Previous cut or marker") }
        FilledIconButton(onClick = onTogglePlay) {
            Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (isPlaying) "Pause" else "Play")
        }
        IconButton(onClick = { onJump(true) }) { Icon(Icons.Filled.SkipNext, "Next cut or marker") }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Toolbar(content: @Composable () -> Unit) {
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { content() }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.width(76.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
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
