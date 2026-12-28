package com.tonyvid.app.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tonyvid.app.engine.ThumbnailLoader
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.TextItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tonyvid.core.model.sourceOffsetFor
import com.tonyvid.app.ui.theme.Palette
import com.tonyvid.app.ui.theme.TextStyles
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.TextFields
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

private val ClipHeight = 56.dp
private val RulerHeight = 28.dp
private val HandleWidth = 14.dp

/**
 * Horizontal timeline with a fixed playhead in the centre. Scrolling moves the playhead
 * (scrubbing), pinching zooms, tapping a clip selects it, and the handles on a selected clip
 * trim it.
 */
@Composable
fun Timeline(
    project: Project,
    selection: Selection?,
    positionUs: Long,
    thumbnails: ThumbnailLoader,
    onSeek: (Long) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    onSelect: (Selection?) -> Unit,
    onTrim: (clipId: String, sourceStartUs: Long, sourceEndUs: Long) -> Unit,
    onMoveAudio: (clipId: String, startUs: Long) -> Unit,
    onTrimAudio: (clipId: String, sourceStartUs: Long, sourceEndUs: Long) -> Unit,
    onMoveText: (id: String, startUs: Long) -> Unit,
    onMoveLayer: (clipId: String, startUs: Long) -> Unit,
    onMoveEffect: (id: String, startUs: Long) -> Unit,
    onTrimEffect: (id: String, startUs: Long, endUs: Long) -> Unit,
    waveforms: Map<String, FloatArray> = emptyMap(),
    missing: Set<String> = emptySet(),
    onTrimText: (id: String, startUs: Long, endUs: Long) -> Unit,
    onGestureEnd: () -> Unit,
    onCutTap: (clipIdBefore: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedClipId = selection?.takeIf { it.kind == SelectionKind.MAIN }?.id
    val onTrimEnd = onGestureEnd
    val density = LocalDensity.current
    val minPxPerSecond = with(density) { 4.dp.toPx() }
    val maxPxPerSecond = with(density) { 1000.dp.toPx() }
    var pxPerSecond by remember { mutableFloatStateOf(with(density) { 60.dp.toPx() }) }
    val scroll = rememberScrollState()
    var userScrolling by remember { mutableStateOf(false) }
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }

    // Moving text or audio snaps to cuts, markers, the playhead and the start.
    val snapPoints = remember(project, positionUs) {
        (project.mainTrack.startTimesUs() + project.durationUs + project.markers + positionUs + 0L).distinct()
    }
    val snapThresholdUs = (with(density) { 10.dp.toPx() } / pxPerSecond * MICROS_PER_SECOND).toLong()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var lastSnap by remember { mutableStateOf<Long?>(null) }
    fun snap(startUs: Long, durationUs: Long): Long {
        val snapped = snapRaw(startUs, durationUs, snapPoints, snapThresholdUs)
        if (snapped != startUs && snapped != lastSnap) {
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        }
        lastSnap = if (snapped != startUs) snapped else null
        return snapped
    }

    val currentPxPerSecond by rememberUpdatedState(pxPerSecond)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnScrubbing by rememberUpdatedState(onScrubbing)

    // A user drag starts scrubbing; it ends once dragging and any fling have stopped.
    LaunchedEffect(scroll) {
        scroll.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start && !userScrolling) {
                userScrolling = true
                currentOnScrubbing(true)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress }.collectLatest { inProgress ->
            if (!inProgress && userScrolling) {
                delay(80) // Bridges the gap between the end of a drag and the start of its fling.
                userScrolling = false
                currentOnScrubbing(false)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value }.collect { value ->
            if (userScrolling) currentOnSeek((value / currentPxPerSecond * MICROS_PER_SECOND).toLong())
        }
    }
    // Follow playback and external seeks while the user isn't scrolling.
    LaunchedEffect(positionUs, pxPerSecond, project.durationUs) {
        if (!userScrolling) {
            withFrameNanos { } // Let a zoom or edit lay out first, so the new width is known.
            scroll.scrollTo((positionUs / MICROS_PER_SECOND.toFloat() * pxPerSecond).roundToInt())
        }
    }

    BoxWithConstraints(
        modifier
            .pointerInput(Unit) {
                // Two-finger pinch zooms the timeline; the playhead time stays put.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) {
                                pxPerSecond = (pxPerSecond * zoom).coerceIn(minPxPerSecond, maxPxPerSecond)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) { detectTapGestures { onSelect(null) } },
    ) {
        val viewportPx = constraints.maxWidth
        val halfViewport: Dp = maxWidth / 2

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(scroll)) {
            val totalWidthPx = project.durationUs / MICROS_PER_SECOND.toFloat() * pxPerSecond
            Row {
                Spacer(Modifier.width(halfViewport))
                Ruler(totalWidthPx, pxPerSecond, scroll, viewportPx, with(density) { halfViewport.toPx() }, project.markers)
                Spacer(Modifier.width(halfViewport))
            }
            Row(Modifier.padding(top = 6.dp)) {
                Spacer(Modifier.width(halfViewport))
                var clipStartPx = with(density) { halfViewport.toPx() }
                project.mainTrack.clips.forEach { clip ->
                    val widthPx = clip.durationUs / MICROS_PER_SECOND.toFloat() * pxPerSecond
                    ClipBlock(
                        clip = clip,
                        widthPx = widthPx,
                        contentStartPx = clipStartPx,
                        pxPerSecond = pxPerSecond,
                        scroll = scroll,
                        viewportPx = viewportPx,
                        selected = clip.id == selectedClipId,
                        thumbs = thumbs,
                        thumbnails = thumbnails,
                        onTap = { onSelect(Selection(SelectionKind.MAIN, clip.id)) },
                        isMissing = clip.mediaUri in missing,
                        position = "Clip ${project.mainTrack.clips.indexOf(clip) + 1} of ${project.mainTrack.clips.size}",
                        onTrim = onTrim,
                        onTrimEnd = onTrimEnd,
                    )
                    clipStartPx += widthPx
                    if (clip !== project.mainTrack.clips.last()) {
                        CutButton(hasTransition = clip.transitionOut != null, onTap = { onCutTap(clip.id) })
                    }
                }
                Spacer(Modifier.width(halfViewport))
            }

            val leadPx = with(density) { halfViewport.toPx() }
            val laneWidthPx = leadPx * 2 + maxOf(totalWidthPx, laneEndPx(project, pxPerSecond))

            // Effects from the library, on their own lane.
            if (project.effects.isNotEmpty()) {
                Lane(laneWidthPx) {
                    project.effects.forEach { e ->
                        LaneItem(
                            startUs = e.startUs,
                            durationUs = e.durationUs,
                            label = e.fx.label,
                            icon = Icons.Outlined.AutoAwesome,
                            color = Palette.surface3,
                            selected = selection == Selection(SelectionKind.EFFECT, e.id),
                            leadPx = leadPx,
                            pxPerSecond = pxPerSecond,
                            onTap = { onSelect(Selection(SelectionKind.EFFECT, e.id)) },
                            onMove = { onMoveEffect(e.id, snap(it, e.durationUs)) },
                            onTrimStart = { onTrimEffect(e.id, it, e.endUs) },
                            onTrimEnd = { onTrimEffect(e.id, e.startUs, it) },
                            onGestureEnd = onGestureEnd,
                        )
                    }
                }
            }

            // Picture-in-picture layers, topmost first.
            project.tracks.filter { it.kind == com.tonyvid.core.model.TrackKind.OVERLAY }.reversed().forEach { track ->
                Lane(laneWidthPx) {
                    track.clips.forEach { clip ->
                        LaneItem(
                            startUs = clip.startUs,
                            durationUs = clip.durationUs,
                            label = clip.name ?: if (clip.mediaType == MediaType.IMAGE) "Photo layer" else "Video layer",
                            icon = Icons.Outlined.Layers,
                            color = LayerLaneColor,
                            selected = selection == Selection(SelectionKind.LAYER, clip.id),
                            leadPx = leadPx,
                            pxPerSecond = pxPerSecond,
                            onTap = { onSelect(Selection(SelectionKind.LAYER, clip.id)) },
                            onMove = { onMoveLayer(clip.id, snap(it, clip.durationUs)) },
                            onTrimStart = { newStart ->
                                onTrimAudio(clip.id, clip.sourceStartUs + ((newStart - clip.startUs) * clip.speed).toLong(), clip.sourceEndUs)
                            },
                            onTrimEnd = { newEnd ->
                                onTrimAudio(clip.id, clip.sourceStartUs, clip.sourceStartUs + ((newEnd - clip.startUs) * clip.speed).toLong())
                            },
                            onGestureEnd = onGestureEnd,
                        )
                    }
                }
            }

            // Text lanes: overlapping titles stack on separate rows.
            textRows(project.texts).forEach { row ->
                Lane(laneWidthPx) {
                    row.forEach { item ->
                        LaneItem(
                            startUs = item.startUs,
                            durationUs = item.durationUs,
                            label = item.text.lineSequence().firstOrNull().orEmpty().ifBlank { "Text" },
                            icon = if (item.isCaption) Icons.Outlined.ClosedCaption else Icons.Outlined.TextFields,
                            color = TextLaneColor,
                            selected = selection == Selection(SelectionKind.TEXT, item.id),
                            leadPx = leadPx,
                            pxPerSecond = pxPerSecond,
                            onTap = { onSelect(Selection(SelectionKind.TEXT, item.id)) },
                            onMove = { onMoveText(item.id, snap(it, item.durationUs)) },
                            onTrimStart = { onTrimText(item.id, it, item.endUs) },
                            onTrimEnd = { onTrimText(item.id, item.startUs, it) },
                            onGestureEnd = onGestureEnd,
                        )
                    }
                }
            }

            // Audio lanes, one per audio track.
            project.audioTracks.forEach { track ->
                Lane(laneWidthPx) {
                    track.clips.forEach { clip ->
                        LaneItem(
                            startUs = clip.startUs,
                            durationUs = clip.durationUs,
                            label = clip.name ?: "Audio",
                            icon = if (track.isVoice) Icons.Outlined.Mic else Icons.Outlined.MusicNote,
                            waveform = waveforms[clip.mediaUri]?.let { Waveform(it, clip.sourceStartUs, clip.speed) },
                            color = AudioLaneColor,
                            selected = selection == Selection(SelectionKind.AUDIO, clip.id),
                            leadPx = leadPx,
                            pxPerSecond = pxPerSecond,
                            muted = clip.volume == 0f,
                            onTap = { onSelect(Selection(SelectionKind.AUDIO, clip.id)) },
                            onMove = { onMoveAudio(clip.id, snap(it, clip.durationUs)) },
                            onTrimStart = { newStart ->
                                onTrimAudio(clip.id, clip.sourceStartUs + ((newStart - clip.startUs) * clip.speed).toLong(), clip.sourceEndUs)
                            },
                            onTrimEnd = { newEnd ->
                                onTrimAudio(clip.id, clip.sourceStartUs, clip.sourceStartUs + ((newEnd - clip.startUs) * clip.speed).toLong())
                            },
                            onGestureEnd = onGestureEnd,
                        )
                    }
                }
            }
        }

        // Playhead: the app's signature, an amber line with its timecode riding on top.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(2.dp)
                .fillMaxHeight()
                .background(Palette.amber),
        )
        Text(
            formatClock(positionUs),
            style = TextStyles.timecodeSmall,
            color = Palette.onAmber,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .background(Palette.amber, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Second marks with labels; the spacing adapts to the zoom level. */
@Composable
private fun Ruler(totalWidthPx: Float, pxPerSecond: Float, scroll: ScrollState, viewportPx: Int, leadPx: Float, markers: List<Long>) {
    val measurer = rememberTextMeasurer()
    val labelColor = Palette.muted
    val density = LocalDensity.current
    val widthDp = with(density) { totalWidthPx.toDp() }
    val minLabelSpacingPx = with(density) { 64.dp.toPx() }
    val labelStep = listOf(0.5f, 1f, 2f, 5f, 10f, 15f, 30f, 60f, 120f, 300f).firstOrNull { it * pxPerSecond >= minLabelSpacingPx } ?: 600f
    Canvas(Modifier.width(widthDp).height(RulerHeight)) {
        // Only draw what is on screen.
        val visibleStart = (scroll.value - leadPx).coerceAtLeast(0f)
        val visibleEnd = visibleStart + viewportPx + leadPx
        val tickStep = labelStep / 5f
        var i = floor(visibleStart / pxPerSecond / tickStep).toInt()
        while (true) {
            val seconds = i * tickStep
            val x = seconds * pxPerSecond
            if (x > visibleEnd || x > size.width) break
            val isLabel = i % 5 == 0
            drawLine(labelColor, Offset(x, size.height), Offset(x, size.height - if (isLabel) 8.dp.toPx() else 4.dp.toPx()), 1.dp.toPx())
            if (isLabel) {
                drawText(measurer, formatRulerTime(seconds), Offset(x + 3.dp.toPx(), 0f), TextStyles.timecodeSmall.copy(color = labelColor))
            }
            i++
        }
        // Markers: small dots in their own row under the time labels, so dense beat markers stay readable.
        val markerY = 17.dp.toPx()
        for (m in markers) {
            val x = m / MICROS_PER_SECOND.toFloat() * pxPerSecond
            if (x < visibleStart - 10f || x > visibleEnd + 10f) continue
            drawCircle(Palette.ink2, radius = 2.dp.toPx(), center = Offset(x, markerY))
        }
    }
}

private fun formatRulerTime(seconds: Float): String {
    val whole = seconds.toInt()
    val tenths = ((seconds - whole) * 10).roundToInt()
    return if (seconds < 60 && tenths != 0) "${whole}.${tenths}s" else "%d:%02d".format(whole / 60, whole % 60)
}

@Composable
private fun ClipBlock(
    clip: Clip,
    widthPx: Float,
    contentStartPx: Float,
    pxPerSecond: Float,
    scroll: ScrollState,
    viewportPx: Int,
    selected: Boolean,
    thumbs: MutableMap<String, ImageBitmap>,
    thumbnails: ThumbnailLoader,
    onTap: () -> Unit,
    onTrim: (String, Long, Long) -> Unit,
    onTrimEnd: () -> Unit,
    isMissing: Boolean = false,
    position: String = "Clip",
) {
    val density = LocalDensity.current
    val heightPx = with(density) { ClipHeight.roundToPx() }
    val tileWidthPx = heightPx.toFloat()
    val shape = RoundedCornerShape(6.dp)

    // Thumbnail tiles currently on screen.
    val visibleTiles by remember(clip, widthPx, contentStartPx, pxPerSecond, viewportPx) {
        derivedStateOf {
            val left = scroll.value - contentStartPx
            val right = left + viewportPx
            val first = floor(max(0f, left) / tileWidthPx).toInt()
            val last = ceil(minOf(widthPx, right) / tileWidthPx).toInt() - 1
            if (last < first) emptyList() else (first..last).map { k ->
                val timelineUs = ((k + 0.5f) * tileWidthPx / pxPerSecond * MICROS_PER_SECOND).toLong()
                val sourceUs = clip.sourceStartUs + clip.sourceOffsetFor(timelineUs)
                k to thumbKey(clip, sourceUs, heightPx)
            }
        }
    }
    LaunchedEffect(visibleTiles) {
        for ((_, key) in visibleTiles) {
            if (key in thumbs) continue
            val (uri, timeUs) = parseThumbKey(key)
            thumbnails.load(uri, clip.mediaType, timeUs, heightPx)?.let { thumbs[key] = it.asImageBitmap() }
        }
    }

    val latestClip by rememberUpdatedState(clip)
    val latestPxPerSecond by rememberUpdatedState(pxPerSecond)

    Box(
        Modifier
            .width(with(density) { widthPx.toDp() })
            .height(ClipHeight)
            .padding(horizontal = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(clip.id) { detectTapGestures { onTap() } }
            .semantics {
                contentDescription = "$position, ${if (clip.mediaType == MediaType.IMAGE) "photo" else "video"}, ${formatClock(clip.durationUs)} long" +
                    (if (isMissing) ", file missing" else "")
                this.selected = selected
                onClick { onTap(); true }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            for ((k, key) in visibleTiles) {
                val bmp = thumbs[key] ?: continue
                // Centre-crop each frame into a square tile.
                val side = minOf(bmp.width, bmp.height)
                drawImage(
                    bmp,
                    srcOffset = IntOffset((bmp.width - side) / 2, (bmp.height - side) / 2),
                    srcSize = IntSize(side, side),
                    dstOffset = IntOffset((k * tileWidthPx).roundToInt(), 0),
                    dstSize = IntSize(tileWidthPx.roundToInt(), heightPx),
                )
            }
        }
        ClipBadges(clip, Modifier.align(Alignment.BottomStart))
        if (isMissing) {
            Text(
                "Missing",
                style = MaterialTheme.typography.labelSmall,
                color = Palette.ink,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(Palette.danger.copy(alpha = 0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
        }

        if (selected) {
            Box(Modifier.fillMaxSize().border(2.dp, Palette.amber, shape))
            TrimHandle(Modifier.align(Alignment.CenterStart))
            TrimHandle(Modifier.align(Alignment.CenterEnd))
        }
    }

    if (selected) {
        // Drag targets over the clip's edges.
        TrimHandles(
            widthPx = widthPx,
            onDrag = { isStart, totalDx, start0, end0 ->
                val c = latestClip
                val deltaUs = (totalDx / latestPxPerSecond * MICROS_PER_SECOND * c.speed).toLong()
                if (isStart) onTrim(c.id, start0 + deltaUs, end0) else onTrim(c.id, start0, end0 + deltaUs)
            },
            sourceRange = { latestClip.sourceStartUs to latestClip.sourceEndUs },
            onEnd = onTrimEnd,
        )
    }
}

/** The visible edge bar of a selected clip; [TrimHandles] handles the dragging. */
@Composable
private fun TrimHandle(modifier: Modifier) {
    Box(modifier.width(HandleWidth).fillMaxHeight().background(Palette.amber), contentAlignment = Alignment.Center) {
        Box(Modifier.width(2.dp).height(18.dp).background(Palette.onAmber.copy(alpha = 0.7f), RoundedCornerShape(1.dp)))
    }
}

/**
 * Invisible drag targets laid over the left and right edges of the selected clip. They sit in
 * the same Row slot as the clip by using a negative offset, so they line up with its edges.
 */
@Composable
private fun TrimHandles(
    widthPx: Float,
    onDrag: (isStart: Boolean, totalDx: Float, start0: Long, end0: Long) -> Unit,
    sourceRange: () -> Pair<Long, Long>,
    onEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val handlePx = with(density) { (HandleWidth + 10.dp).toPx() }
    Box(
        Modifier
            .width(0.dp)
            .height(ClipHeight),
    ) {
        for (isStart in listOf(true, false)) {
            var total by remember { mutableFloatStateOf(0f) }
            var start0 by remember { mutableStateOf(0L) }
            var end0 by remember { mutableStateOf(0L) }
            val x = if (isStart) -widthPx else -handlePx
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), 0) }
                    .width(with(density) { handlePx.toDp() })
                    .height(ClipHeight)
                    .pointerInput(isStart) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                total = 0f
                                sourceRange().let { (s, e) -> start0 = s; end0 = e }
                            },
                            onDragEnd = onEnd,
                            onDragCancel = onEnd,
                        ) { change, dx ->
                            change.consume()
                            total += dx
                            onDrag(isStart, total, start0, end0)
                        }
                    },
            )
        }
    }
}

@Composable
private fun ClipBadges(clip: Clip, modifier: Modifier) {
    Row(modifier.padding(start = 4.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.labelSmall
        val badge = Modifier
            .background(Palette.preview.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp)
        Text(formatClock(clip.durationUs), style = TextStyles.timecodeSmall, color = Palette.ink, modifier = badge)
        if (clip.speed != 1f) {
            Spacer(Modifier.width(3.dp))
            Text("%.2gx".format(clip.speed), style = TextStyles.timecodeSmall, color = Palette.ink, modifier = badge)
        }
        if (clip.volume == 0f && clip.mediaType == MediaType.VIDEO) {
            Spacer(Modifier.width(3.dp))
            Icon(Icons.AutoMirrored.Outlined.VolumeOff, null, tint = Palette.ink, modifier = badge.height(14.dp))
        }
    }
}

private fun thumbKey(clip: Clip, sourceUs: Long, heightPx: Int): String {
    val t = if (clip.mediaType == MediaType.IMAGE) 0 else (sourceUs / 500_000) * 500_000
    return "${clip.mediaUri}|$t|$heightPx"
}

private fun parseThumbKey(key: String): Pair<String, Long> {
    val parts = key.split('|')
    return parts[0] to parts[1].toLong()
}

/** m:ss.t */
fun formatClock(us: Long): String {
    val tenths = us / 100_000
    val totalSeconds = tenths / 10
    return "%d:%02d.%d".format(totalSeconds / 60, totalSeconds % 60, tenths % 10)
}

private val LaneHeight = 30.dp
// Lanes are neutral steps told apart by their icon; amber is kept for the selection.
private val TextLaneColor = Palette.surface3
private val AudioLaneColor = Palette.surface3
private val LayerLaneColor = Palette.surface4

/** Greedy row assignment so overlapping text items don't cover each other. */
private fun textRows(texts: List<TextItem>): List<List<TextItem>> {
    val rows = mutableListOf<MutableList<TextItem>>()
    for (item in texts.sortedBy { it.startUs }) {
        val row = rows.firstOrNull { r -> r.last().endUs <= item.startUs }
        if (row != null) row += item else rows += mutableListOf(item)
    }
    return rows
}

/** The furthest point any audio or text reaches, so lanes are wide enough to reach it. */
private fun laneEndPx(project: Project, pxPerSecond: Float): Float {
    val endUs = maxOf(
        project.texts.maxOfOrNull { it.endUs } ?: 0L,
        project.effects.maxOfOrNull { it.endUs } ?: 0L,
        project.tracks.filter { it.kind != com.tonyvid.core.model.TrackKind.MAIN }.flatMap { it.clips }.maxOfOrNull { it.endUs } ?: 0L,
    )
    return endUs / MICROS_PER_SECOND.toFloat() * pxPerSecond
}

@Composable
private fun Lane(widthPx: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Box(Modifier.padding(top = 4.dp).width(with(density) { widthPx.toDp() }).height(LaneHeight)) { content() }
}

/**
 * A text or audio item on a lane. Tap selects it; once selected, dragging the middle moves it
 * and dragging an edge trims it.
 */
@Composable
private fun LaneItem(
    startUs: Long,
    durationUs: Long,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    selected: Boolean,
    leadPx: Float,
    pxPerSecond: Float,
    muted: Boolean = false,
    waveform: Waveform? = null,
    onTap: () -> Unit,
    onMove: (Long) -> Unit,
    onTrimStart: (Long) -> Unit,
    onTrimEnd: (Long) -> Unit,
    onGestureEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val xPx = leadPx + startUs / MICROS_PER_SECOND.toFloat() * pxPerSecond
    val widthPx = (durationUs / MICROS_PER_SECOND.toFloat() * pxPerSecond).coerceAtLeast(with(density) { 8.dp.toPx() })
    val shape = RoundedCornerShape(5.dp)
    val latestStart by rememberUpdatedState(startUs)
    val latestEnd by rememberUpdatedState(startUs + durationUs)
    val latestPx by rememberUpdatedState(pxPerSecond)
    val latestMove by rememberUpdatedState(onMove)
    val latestTrimStart by rememberUpdatedState(onTrimStart)
    val latestTrimEnd by rememberUpdatedState(onTrimEnd)

    fun dxToUs(dx: Float) = (dx / latestPx * MICROS_PER_SECOND).toLong()

    Box(
        Modifier
            .offset { IntOffset(xPx.roundToInt(), 0) }
            .width(with(density) { widthPx.toDp() })
            .fillMaxHeight()
            .clip(shape)
            .background(if (muted) color.copy(alpha = 0.45f) else color)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.amber else Palette.hairline, shape)
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .semantics {
                contentDescription = "$label, from ${formatClock(startUs)}, ${formatClock(durationUs)} long"
                this.selected = selected
                onClick { onTap(); true }
            }
            .then(
                if (!selected) Modifier else Modifier.pointerInput("move") {
                    var origin = 0L
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { origin = latestStart; total = 0f },
                        onDragEnd = onGestureEnd,
                        onDragCancel = onGestureEnd,
                    ) { change, dx ->
                        change.consume()
                        total += dx
                        latestMove(origin + dxToUs(total))
                    }
                },
            ),
    ) {
        if (waveform != null) {
            // The clip's sound as bars, mapped from timeline to source time.
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val step = 3.dp.toPx()
                val barW = 2.dp.toPx()
                val mid = size.height / 2
                var x = 0f
                while (x < size.width) {
                    val sourceUs = waveform.sourceStartUs + (x / pxPerSecond * MICROS_PER_SECOND * waveform.speed).toLong()
                    val peak = waveform.peaks.getOrElse((sourceUs / com.tonyvid.app.engine.AudioInfo.BUCKET_US).toInt()) { 0f }
                    val h = (peak * size.height * 0.85f).coerceAtLeast(1f)
                    drawRect(Palette.ink2.copy(alpha = 0.32f), topLeft = androidx.compose.ui.geometry.Offset(x, mid - h / 2), size = androidx.compose.ui.geometry.Size(barW, h))
                    x += step
                }
            }
        }
        Row(
            Modifier.align(Alignment.CenterStart).padding(horizontal = if (selected) HandleWidth + 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Palette.ink2, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Palette.ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        if (selected) {
            for (isStart in listOf(true, false)) {
                Box(
                    Modifier
                        .align(if (isStart) Alignment.CenterStart else Alignment.CenterEnd)
                        .width(HandleWidth + 6.dp)
                        .fillMaxHeight()
                        .pointerInput(isStart) {
                            var origin = 0L
                            var total = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { origin = if (isStart) latestStart else latestEnd; total = 0f },
                                onDragEnd = onGestureEnd,
                                onDragCancel = onGestureEnd,
                            ) { change, dx ->
                                change.consume()
                                total += dx
                                if (isStart) latestTrimStart(origin + dxToUs(total)) else latestTrimEnd(origin + dxToUs(total))
                            }
                        },
                    contentAlignment = if (isStart) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Box(Modifier.width(HandleWidth).fillMaxHeight().background(Palette.amber))
                }
            }
        }
    }
}

/** A small button on a cut between clips; opens the transition for that cut. Takes no width. */
@Composable
private fun CutButton(hasTransition: Boolean, onTap: () -> Unit) {
    Box(Modifier.width(0.dp).height(ClipHeight)) {
        Box(
            Modifier
                .offset(x = (-11).dp, y = 17.dp)
                .width(22.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Palette.surface4)
                .border(1.dp, Palette.rule, RoundedCornerShape(4.dp))
                .pointerInput(Unit) { detectTapGestures { onTap() } },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (hasTransition) "◆" else "+", color = if (hasTransition) Palette.ink else Palette.ink2, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Snaps an item's start, or its end, to the nearest point within [thresholdUs]. */
private fun snapRaw(startUs: Long, durationUs: Long, points: List<Long>, thresholdUs: Long): Long {
    val bestStart = points.minByOrNull { kotlin.math.abs(it - startUs) }
    val bestEnd = points.minByOrNull { kotlin.math.abs(it - (startUs + durationUs)) }
    val dStart = bestStart?.let { kotlin.math.abs(it - startUs) } ?: Long.MAX_VALUE
    val dEnd = bestEnd?.let { kotlin.math.abs(it - (startUs + durationUs)) } ?: Long.MAX_VALUE
    return when {
        dStart <= thresholdUs && dStart <= dEnd -> bestStart!!
        dEnd <= thresholdUs -> bestEnd!! - durationUs
        else -> startUs
    }
}

/** Waveform peaks for an audio clip, plus where its trimmed range starts and its speed. */
class Waveform(val peaks: FloatArray, val sourceStartUs: Long, val speed: Float)
