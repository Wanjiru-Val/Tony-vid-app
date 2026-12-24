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

private enum class Sheet { SPEED, VOLUME, CANVAS, PHOTO_DURATION, EXPORT }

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

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val project = state.project
    val selectedClip = project?.mainTrack?.clips?.firstOrNull { it.id == state.selectedClipId }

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
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            Transport(
                positionUs = positionUs,
                durationUs = project.durationUs,
                isPlaying = isPlaying,
                onTogglePlay = viewModel.preview::togglePlay,
            )
            Timeline(
                project = project,
                selectedClipId = state.selectedClipId,
                positionUs = positionUs,
                thumbnails = viewModel.thumbnails,
                onSeek = viewModel.preview::seekTo,
                onScrubbing = { scrubbing ->
                    if (scrubbing) viewModel.preview.pause()
                    viewModel.preview.setScrubbing(scrubbing)
                },
                onSelect = viewModel::select,
                onTrim = viewModel::trimTransient,
                onTrimEnd = viewModel::commitTransient,
                modifier = Modifier.fillMaxWidth().height(110.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest),
            )
            Toolbar(
                selectedClip = selectedClip,
                importing = state.importing,
                onAddMedia = pickMedia,
                onSplit = viewModel::split,
                onCanvas = { sheet = Sheet.CANVAS },
                onSpeed = { sheet = Sheet.SPEED },
                onVolume = { sheet = Sheet.VOLUME },
                onPhotoDuration = { sheet = Sheet.PHOTO_DURATION },
                onToggleFit = { clip -> viewModel.setFit(if (clip.fit == FitMode.FIT) FitMode.FILL else FitMode.FIT) },
                onDuplicate = viewModel::duplicateSelected,
                onDelete = viewModel::deleteSelected,
                onMoveLeft = { viewModel.moveSelected(-1) },
                onMoveRight = { viewModel.moveSelected(1) },
            )
        }
    }

    when (sheet) {
        Sheet.SPEED -> selectedClip?.let { clip ->
            SpeedSheet(clip.speed, onDismiss = { sheet = null }, onApply = { viewModel.setSpeed(it); sheet = null })
        }
        Sheet.VOLUME -> selectedClip?.let { clip ->
            VolumeSheet(clip.volume, onDismiss = { sheet = null }, onApply = { viewModel.setVolume(it); sheet = null })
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
                onExport = { viewModel.export(it); sheet = null },
            )
        }
        null -> Unit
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
    modifier: Modifier,
) {
    val aspect = project.canvas.aspectRatio.let { it.width.toFloat() / it.height }
    BoxWithConstraints(modifier.background(Color.Black).padding(8.dp), contentAlignment = Alignment.Center) {
        // Largest box of the canvas shape that fits the available space.
        val boxModifier = if (maxWidth / maxHeight > aspect) Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = true)
        else Modifier.fillMaxWidth().aspectRatio(aspect)
        Box(boxModifier.background(Color.Black), contentAlignment = Alignment.Center) {
            if (hasClips) {
                PlayerSurface(player = viewModel.preview.player, modifier = Modifier.fillMaxSize())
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
private fun Transport(positionUs: Long, durationUs: Long, isPlaying: Boolean, onTogglePlay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${formatClock(positionUs)} / ${formatClock(durationUs)}",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        FilledIconButton(onClick = onTogglePlay) {
            Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (isPlaying) "Pause" else "Play")
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun Toolbar(
    selectedClip: Clip?,
    importing: Boolean,
    onAddMedia: () -> Unit,
    onSplit: () -> Unit,
    onCanvas: () -> Unit,
    onSpeed: () -> Unit,
    onVolume: () -> Unit,
    onPhotoDuration: () -> Unit,
    onToggleFit: (Clip) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
) {
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selectedClip == null) {
                Tool(Icons.Filled.AddPhotoAlternate, if (importing) "Adding…" else "Add", enabled = !importing, onClick = onAddMedia)
                Tool(Icons.Filled.ContentCut, "Split", onClick = onSplit)
                Tool(Icons.Filled.AspectRatio, "Canvas", onClick = onCanvas)
            } else {
                Tool(Icons.Filled.ContentCut, "Split", onClick = onSplit)
                if (selectedClip.mediaType == MediaType.IMAGE) {
                    Tool(Icons.Filled.Timer, "Duration", onClick = onPhotoDuration)
                } else {
                    Tool(Icons.Filled.Speed, "Speed", onClick = onSpeed)
                    Tool(Icons.AutoMirrored.Filled.VolumeUp, "Volume", onClick = onVolume)
                }
                Tool(Icons.Filled.CropFree, if (selectedClip.fit == FitMode.FIT) "Fill" else "Fit", onClick = { onToggleFit(selectedClip) })
                Tool(Icons.Filled.ContentCopy, "Duplicate", onClick = onDuplicate)
                Tool(Icons.Filled.ChevronLeft, "Move left", onClick = onMoveLeft)
                Tool(Icons.Filled.ChevronRight, "Move right", onClick = onMoveRight)
                Tool(Icons.Filled.Delete, "Delete", onClick = onDelete)
            }
        }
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
