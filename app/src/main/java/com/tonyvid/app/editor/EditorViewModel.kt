package com.tonyvid.app.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tonyvid.app.data.ProjectStore
import com.tonyvid.app.data.AssetStore
import com.tonyvid.app.engine.ExportManager
import com.tonyvid.app.engine.FrameGrabber
import com.tonyvid.app.engine.MediaProbe
import com.tonyvid.app.engine.PreviewController
import com.tonyvid.app.engine.ThumbnailLoader
import com.tonyvid.app.engine.VoiceRecorder
import com.tonyvid.core.model.AspectRatio
import com.tonyvid.core.model.CanvasBackground
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.ColorGrade
import com.tonyvid.core.model.EditHistory
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.FitMode
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Micros
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.TextItem
import com.tonyvid.core.model.addEffect
import com.tonyvid.core.model.relinkMedia
import com.tonyvid.core.model.setSpeedCurve
import com.tonyvid.core.model.sourceOffsetFor
import com.tonyvid.core.model.addBeatMarkers
import com.tonyvid.core.model.fitClipsToMarkers
import com.tonyvid.core.model.setAnimations
import com.tonyvid.core.model.duplicateEffect
import com.tonyvid.core.model.moveEffect
import com.tonyvid.core.model.removeEffect
import com.tonyvid.core.model.replaceEffect
import com.tonyvid.core.model.setEffectIntensity
import com.tonyvid.core.model.trimEffect
import com.tonyvid.core.model.AudioEffect
import com.tonyvid.core.model.OverlayStyle
import com.tonyvid.core.model.addOverlayClip
import com.tonyvid.core.model.findOverlayClip
import com.tonyvid.core.model.setAudioEffect
import com.tonyvid.core.model.setOverlay
import com.tonyvid.core.model.Ducking
import com.tonyvid.core.model.Motion
import com.tonyvid.core.model.Transition
import com.tonyvid.core.model.addVoiceClip
import com.tonyvid.core.model.cuts
import com.tonyvid.core.model.setMotion
import com.tonyvid.core.model.setTrackMuted
import com.tonyvid.core.model.setTrackVolume
import com.tonyvid.core.model.setTransition
import com.tonyvid.core.model.setTransitionForAll
import com.tonyvid.core.model.slipClip
import com.tonyvid.core.model.toggleMarker
import com.tonyvid.core.model.addAudioClip
import com.tonyvid.core.model.addClips
import com.tonyvid.core.model.addText
import com.tonyvid.core.model.clipAt
import com.tonyvid.core.model.detachAudio
import com.tonyvid.core.model.duplicateClip
import com.tonyvid.core.model.duplicateText
import com.tonyvid.core.model.editText
import com.tonyvid.core.model.findAudioClip
import com.tonyvid.core.model.moveAudioClip
import com.tonyvid.core.model.moveClip
import com.tonyvid.core.model.moveText
import com.tonyvid.core.model.removeAudioClip
import com.tonyvid.core.model.removeClip
import com.tonyvid.core.model.removeText
import com.tonyvid.core.model.setAudioFades
import com.tonyvid.core.model.setAudioVolume
import com.tonyvid.core.model.setClipDuration
import com.tonyvid.core.model.setClipFit
import com.tonyvid.core.model.setClipSpeed
import com.tonyvid.core.model.setClipVolume
import com.tonyvid.core.model.splitAt
import com.tonyvid.core.model.splitAudioAt
import com.tonyvid.core.model.trimAudioClip
import com.tonyvid.core.model.trimClip
import com.tonyvid.core.model.trimText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asCoroutineDispatcher
import androidx.compose.ui.graphics.asImageBitmap
import java.util.UUID

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val message: String) : ExportState
}

enum class SelectionKind { MAIN, AUDIO, TEXT, LAYER, EFFECT }

data class Selection(val kind: SelectionKind, val id: String)

data class EditorUiState(
    val project: Project? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val selection: Selection? = null,
    val message: String? = null,
    val export: ExportState = ExportState.Idle,
    val importing: Boolean = false,
    /** A text item that was just added, so the screen can open its editor. */
    val editTextId: String? = null,
) {
    val selectedClip: Clip? get() = selection?.takeIf { it.kind == SelectionKind.MAIN }?.let { s -> project?.mainTrack?.clips?.firstOrNull { it.id == s.id } }
    val selectedAudio: Clip? get() = selection?.takeIf { it.kind == SelectionKind.AUDIO }?.let { s -> project?.findAudioClip(s.id) }
    val selectedLayer: Clip? get() = selection?.takeIf { it.kind == SelectionKind.LAYER }?.let { s -> project?.findOverlayClip(s.id) }
    val selectedEffect: com.tonyvid.core.model.EffectItem? get() = selection?.takeIf { it.kind == SelectionKind.EFFECT }?.let { s -> project?.effects?.firstOrNull { it.id == s.id } }
    val selectedText: TextItem? get() = selection?.takeIf { it.kind == SelectionKind.TEXT }?.let { s -> project?.texts?.firstOrNull { it.id == s.id } }
}

@UnstableApi
class EditorViewModel(private val app: Application, private val projectId: String) : AndroidViewModel(app) {

    private val store = ProjectStore(app.filesDir)
    private val probe = MediaProbe(app)
    private val frames = FrameGrabber(app)
    val thumbnails = ThumbnailLoader(app)
    val preview = PreviewController(app, viewModelScope)

    private var history: EditHistory<Project>? = null

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private var saveJob: Job? = null
    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            val project = store.load(projectId)
            if (project == null) {
                _state.update { it.copy(message = "This project could not be opened.") }
                return@launch
            }
            history = EditHistory(project)
            publish(project)
            preview.setProject(project)
            checkMedia(project)
        }
        // Swap stand-in copies into the preview as they become ready.
        viewModelScope.launch {
            preview.proxies.ready.collect { n -> if (n > 0 && !preview.isPlaying.value) preview.reload() }
        }
        viewModelScope.launch {
            ExportManager.state.collect { s ->
                val mapped = when (s) {
                    is ExportManager.State.Running -> if (s.projectId == projectId) ExportState.Running(s.progress) else ExportState.Idle
                    is ExportManager.State.Done -> if (s.projectId == projectId) ExportState.Done(s.uri) else ExportState.Idle
                    is ExportManager.State.Failed -> if (s.projectId == projectId) ExportState.Failed(s.message) else ExportState.Idle
                    ExportManager.State.Idle -> ExportState.Idle
                }
                _state.update { it.copy(export = mapped) }
            }
        }
    }

    // region Edit plumbing

    private val current: Project? get() = _state.value.project

    /** Applies an edit as one undo step. [failure] is shown if the edit isn't possible. */
    private fun edit(failure: String? = null, transform: (Project) -> Project?): Boolean {
        val project = current ?: return false
        val updated = transform(project)
        if (updated == null) {
            failure?.let { showMessage(it) }
            return false
        }
        commit(updated)
        return true
    }

    private fun commit(project: Project) {
        val h = history ?: return
        history = h.push(project)
        publish(project)
        scheduleSaveAndPreview(project)
    }

    /** Shows a change while a gesture is in progress, without adding an undo step. */
    private fun updateTransient(livePreview: Boolean = false, transform: (Project) -> Project?) {
        val project = current ?: return
        val updated = transform(project) ?: return
        _state.update { it.copy(project = updated) }
        if (livePreview) preview.setProject(updated)
    }

    /** Ends a gesture: the shown project becomes one undo step. */
    fun commitTransient() {
        current?.let { if (it != history?.present) commit(it) }
    }

    private fun publish(project: Project) {
        val h = history
        _state.update { s ->
            val sel = s.selection?.takeIf { sel ->
                when (sel.kind) {
                    SelectionKind.MAIN -> project.mainTrack.clips.any { it.id == sel.id }
                    SelectionKind.AUDIO -> project.findAudioClip(sel.id) != null
                    SelectionKind.TEXT -> project.texts.any { it.id == sel.id }
                    SelectionKind.LAYER -> project.findOverlayClip(sel.id) != null
                    SelectionKind.EFFECT -> project.effects.any { it.id == sel.id }
                }
            }
            s.copy(project = project, canUndo = h?.canUndo == true, canRedo = h?.canRedo == true, selection = sel)
        }
        analyseAudio(project)
    }

    private fun scheduleSaveAndPreview(project: Project) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(120)
            preview.setProject(project)
        }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(500)
            store.save(project)
        }
    }

    fun undo() {
        val h = history?.takeIf { it.canUndo } ?: return
        history = h.undo()
        publish(history!!.present)
        scheduleSaveAndPreview(history!!.present)
    }

    fun redo() {
        val h = history?.takeIf { it.canRedo } ?: return
        history = h.redo()
        publish(history!!.present)
        scheduleSaveAndPreview(history!!.present)
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun newId() = UUID.randomUUID().toString()

    private val playheadUs: Micros get() = preview.positionUs.value

    // endregion

    // region Selection

    fun select(kind: SelectionKind, id: String) = _state.update { it.copy(selection = Selection(kind, id)) }

    fun clearSelection() = _state.update { it.copy(selection = null) }

    private fun selectedId(kind: SelectionKind): String? = _state.value.selection?.takeIf { it.kind == kind }?.id

    // endregion

    // region Main track

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            val (clips, failed) = probe.toClips(uris)
            _state.update { it.copy(importing = false) }
            if (failed > 0) showMessage("$failed file(s) could not be added.")
            if (clips.isEmpty()) return@launch
            edit { project -> project.addClips(clips, insertIndex(project)) }
            select(SelectionKind.MAIN, clips.first().id)
        }
    }

    /** New clips go after the selected clip, or at the clip edge nearest the playhead. */
    private fun insertIndex(project: Project): Int {
        val clips = project.mainTrack.clips
        selectedId(SelectionKind.MAIN)?.let { id -> clips.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return it + 1 } }
        val pos = project.clipAt(playheadUs) ?: return clips.size
        return if (pos.offsetUs > pos.clip.durationUs / 2) pos.index + 1 else pos.index
    }

    /** Splits the selected audio clip, or the video clip under the playhead. */
    fun split() {
        val audioId = selectedId(SelectionKind.AUDIO) ?: selectedId(SelectionKind.LAYER)
        if (audioId != null) {
            edit("Move the playhead inside the audio clip, away from its edges, to split.") { it.splitAudioAt(audioId, playheadUs, newId()) }
        } else {
            edit("Move the playhead inside a clip, away from its edges, to split.") { it.splitAt(playheadUs, newId()) }
        }
    }

    fun deleteSelected() {
        val sel = _state.value.selection ?: return
        when (sel.kind) {
            SelectionKind.MAIN -> edit { it.removeClip(sel.id) }
            SelectionKind.AUDIO, SelectionKind.LAYER -> edit { it.removeAudioClip(sel.id) }
            SelectionKind.TEXT -> edit { it.removeText(sel.id) }
            SelectionKind.EFFECT -> edit { it.removeEffect(sel.id) }
        }
        clearSelection()
    }

    fun duplicateSelected() {
        val sel = _state.value.selection ?: return
        val id = newId()
        when (sel.kind) {
            SelectionKind.MAIN -> if (edit { it.duplicateClip(sel.id, id) }) select(SelectionKind.MAIN, id)
            SelectionKind.TEXT -> if (edit { it.duplicateText(sel.id, id) }) select(SelectionKind.TEXT, id)
            SelectionKind.EFFECT -> if (edit { it.duplicateEffect(sel.id, id) }) select(SelectionKind.EFFECT, id)
            SelectionKind.AUDIO, SelectionKind.LAYER -> Unit
        }
    }

    fun moveSelected(offset: Int) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        edit { project ->
            val from = project.mainTrack.clips.indexOfFirst { it.id == id }
            project.moveClip(from, from + offset)
        }
    }

    fun setSpeed(speed: Float) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        edit("That speed would make the clip too short.") { it.setClipSpeed(id, speed) }
    }

    fun setVolume(volume: Float) {
        selectedId(SelectionKind.MAIN)?.let { id -> edit { it.setClipVolume(id, volume) } }
        (selectedId(SelectionKind.AUDIO) ?: selectedId(SelectionKind.LAYER))?.let { id -> edit { it.setAudioVolume(id, volume) } }
    }

    fun setSpeedCurve(curve: com.tonyvid.core.model.SpeedCurve?) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        if (edit("That ramp would make the clip too short.") { it.setSpeedCurve(id, curve) }) {
            val project = current ?: return
            val index = project.mainTrack.clips.indexOfFirst { it.id == id }
            project.mainTrack.startTimesUs().getOrNull(index)?.let { playFrom(it) }
        }
    }

    fun setFit(fit: FitMode) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        edit { it.setClipFit(id, fit) }
    }

    fun setPhotoDuration(durationUs: Micros) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        edit { it.setClipDuration(id, durationUs) }
    }

    /** Previews a colour change live; [commit] makes it an undo step. */
    fun setColor(grade: ColorGrade, commit: Boolean, applyToAll: Boolean = false) {
        val id = selectedId(SelectionKind.MAIN) ?: selectedId(SelectionKind.LAYER) ?: return
        val transform: (Project) -> Project = { p ->
            p.copy(tracks = p.tracks.map { t ->
                val eligible = t.id == p.mainTrack.id || t.kind == com.tonyvid.core.model.TrackKind.OVERLAY
                if (!eligible) t
                else t.copy(clips = t.clips.map { c -> if ((applyToAll && t.id == p.mainTrack.id) || c.id == id) c.copy(color = grade) else c })
            })
        }
        if (commit) edit(transform = transform) else {
            updateTransient(transform = transform)
            previewSoon()
        }
    }

    private fun previewSoon() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(150)
            current?.let { preview.setProject(it) }
        }
    }

    fun trimTransient(clipId: String, sourceStartUs: Micros, sourceEndUs: Micros) =
        updateTransient { it.trimClip(clipId, sourceStartUs, sourceEndUs) }

    fun setAspectRatio(aspectRatio: AspectRatio) = edit { it.copy(canvas = it.canvas.copy(aspectRatio = aspectRatio)) }

    fun setBackground(background: CanvasBackground) = edit { it.copy(canvas = it.canvas.copy(background = background)) }

    /** Inserts a 3-second still of the current frame at the playhead. */
    fun freezeFrame() {
        val project = current ?: return
        val pos = project.clipAt(playheadUs)
        if (pos == null || pos.clip.mediaType != MediaType.VIDEO) {
            showMessage("Move the playhead over a video clip to freeze a frame.")
            return
        }
        viewModelScope.launch {
            val sourceUs = pos.clip.sourceStartUs + pos.clip.sourceOffsetFor(pos.offsetUs)
            val still = runCatching { frames.freezeFrame(pos.clip.mediaUri, sourceUs) }.getOrElse {
                showMessage(it.message ?: "Couldn't capture the frame.")
                return@launch
            }
            val stillClip = Clip.image(newId(), still.toString(), "image/jpeg").copy(fit = pos.clip.fit, color = pos.clip.color)
            edit { p ->
                // Split at the playhead if there's room, then put the still between the two parts.
                val split = p.splitAt(playheadUs, newId())
                if (split != null) split.addClips(listOf(stillClip), pos.index + 1)
                else p.addClips(listOf(stillClip), if (pos.offsetUs > pos.clip.durationUs / 2) pos.index + 1 else pos.index)
            }
            select(SelectionKind.MAIN, stillClip.id)
        }
    }

    /** Saves the frame under the playhead to the Gallery. */
    fun saveStill() {
        val project = current ?: return
        val pos = project.clipAt(playheadUs)?.takeIf { it.clip.mediaType == MediaType.VIDEO } ?: run {
            showMessage("Move the playhead over a video clip to save a still.")
            return
        }
        viewModelScope.launch {
            val sourceUs = pos.clip.sourceStartUs + pos.clip.sourceOffsetFor(pos.offsetUs)
            runCatching { frames.saveToGallery(pos.clip.mediaUri, sourceUs) }
                .onSuccess { showMessage("Still saved to Gallery.") }
                .onFailure { showMessage(it.message ?: "Couldn't save the still.") }
        }
    }

    fun detachAudio() {
        val id = selectedId(SelectionKind.MAIN) ?: return
        val audioId = newId()
        if (edit("This clip has no sound to extract.") { it.detachAudio(id, audioId, newId()) }) {
            select(SelectionKind.AUDIO, audioId)
            showMessage("Sound moved to an audio track.")
        }
    }

    // endregion

    // region Audio

    fun addAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            val (clips, failed) = probe.toClips(uris)
            _state.update { it.copy(importing = false) }
            if (failed > 0) showMessage("$failed file(s) could not be added.")
            var start = playheadUs
            var lastId: String? = null
            edit { p ->
                var project = p
                for (clip in clips) {
                    val audio = clip.copy(mediaType = MediaType.AUDIO, startUs = start)
                    project = project.addAudioClip(audio, newId())
                    start += audio.durationUs
                    lastId = audio.id
                }
                project
            }
            lastId?.let { select(SelectionKind.AUDIO, it) }
        }
    }

    fun moveAudioTransient(clipId: String, newStartUs: Micros) = updateTransient { it.moveAudioClip(clipId, newStartUs) }

    fun trimAudioTransient(clipId: String, sourceStartUs: Micros, sourceEndUs: Micros) =
        updateTransient { it.trimAudioClip(clipId, sourceStartUs, sourceEndUs) }

    fun setAudioFades(fadeInUs: Micros, fadeOutUs: Micros) {
        val id = selectedId(SelectionKind.AUDIO) ?: return
        edit { it.setAudioFades(id, fadeInUs, fadeOutUs) }
    }

    // endregion

    // region Text

    fun addText() {
        val item = TextItem(id = newId(), text = "Your text", startUs = playheadUs.coerceAtLeast(0))
        edit { it.addText(item) }
        _state.update { it.copy(selection = Selection(SelectionKind.TEXT, item.id), editTextId = item.id) }
    }

    fun textEditorOpened() = _state.update { it.copy(editTextId = null) }

    /** Live text change (typing, dragging on the preview). [commit] makes it an undo step. */
    fun editText(id: String, commit: Boolean, transform: (TextItem) -> TextItem) {
        if (commit) edit { it.editText(id, transform) } else updateTransient(livePreview = true) { it.editText(id, transform) }
    }

    fun moveTextTransient(id: String, newStartUs: Micros) = updateTransient(livePreview = true) { it.moveText(id, newStartUs) }

    fun trimTextTransient(id: String, startUs: Micros, endUs: Micros) = updateTransient(livePreview = true) { it.trimText(id, startUs, endUs) }

    // endregion

    // region Timeline depth: transitions, motion, mixer, markers, slip, voiceover

    fun setTransition(transition: Transition?, applyToAll: Boolean) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        if (applyToAll) edit { it.setTransitionForAll(transition) }
        else edit("The last clip has nothing after it to transition to.") { it.setTransition(id, transition) }
    }

    /** Selects the clip before a cut, for the transition button drawn on the cut. */
    fun selectCut(clipId: String) = select(SelectionKind.MAIN, clipId)

    fun setMotion(motion: Motion, commit: Boolean) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        if (commit) edit { it.setMotion(id, motion) } else {
            updateTransient { it.setMotion(id, motion) }
            previewSoon()
        }
    }

    fun slipTransient(newSourceStartUs: Micros) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        updateTransient { it.slipClip(id, newSourceStartUs) }
        previewSoon()
    }

    fun setTrackVolume(trackId: String, volume: Float) = edit { it.setTrackVolume(trackId, volume) }

    fun setTrackMuted(trackId: String, muted: Boolean) = edit { it.setTrackMuted(trackId, muted) }

    fun setDucking(ducking: Ducking) = edit { it.copy(ducking = ducking) }

    fun setProjectFades(fadeInUs: Micros, fadeOutUs: Micros) = edit { it.copy(fadeInUs = fadeInUs, fadeOutUs = fadeOutUs) }

    fun toggleMarker() = edit { it.toggleMarker(playheadUs) }

    /** Jumps to the next (or previous) marker or cut from the playhead. */
    fun jump(forward: Boolean) {
        val project = current ?: return
        val points = (project.markers + project.cuts().map { it.first } + 0L + project.durationUs).distinct().sorted()
        val now = playheadUs
        val target = if (forward) points.firstOrNull { it > now + 50_000 } else points.lastOrNull { it < now - 50_000 }
        target?.let { preview.seekTo(it) }
    }

    private val recorder = VoiceRecorder(app)
    private var recordStartUs = 0L
    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    fun startVoiceover() {
        if (recorder.isRecording) return
        runCatching { recorder.start() }.onFailure {
            showMessage("Couldn't start the microphone: ${it.message}")
            return
        }
        recordStartUs = playheadUs
        _recording.value = true
        preview.setMuted(true)
        preview.play()
    }

    fun stopVoiceover() {
        if (!recorder.isRecording) return
        val uri = recorder.stop()
        _recording.value = false
        preview.pause()
        preview.setMuted(false)
        if (uri == null) {
            showMessage("Nothing was recorded.")
            return
        }
        viewModelScope.launch {
            val (clips, _) = probe.toClips(listOf(uri))
            val clip = clips.firstOrNull() ?: run {
                showMessage("The recording couldn't be read.")
                return@launch
            }
            val voice = clip.copy(mediaType = MediaType.AUDIO, startUs = recordStartUs, name = "Voiceover")
            edit { it.addVoiceClip(voice, newId()) }
            select(SelectionKind.AUDIO, voice.id)
        }
    }

    // endregion

    // region Layers, LUTs, audio effects

    fun addLayers(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            val (clips, failed) = probe.toClips(uris)
            _state.update { it.copy(importing = false) }
            if (failed > 0) showMessage("$failed file(s) could not be added.")
            var lastId: String? = null
            edit { p ->
                var project = p
                clips.forEach { clip ->
                    val layer = clip.copy(startUs = playheadUs)
                    project = project.addOverlayClip(layer, newId())
                    lastId = layer.id
                }
                project
            }
            lastId?.let { select(SelectionKind.LAYER, it) }
            if (clips.any { it.mediaType == MediaType.VIDEO }) showMessage("Video layers are experimental. Photo layers are fully supported.")
        }
    }

    fun setLayerStyle(style: OverlayStyle, commit: Boolean) {
        val id = selectedId(SelectionKind.LAYER) ?: return
        if (commit) edit { it.setOverlay(id, style) } else {
            updateTransient { it.setOverlay(id, style) }
            previewSoon()
        }
    }

    fun moveLayerTransient(clipId: String, newStartUs: Micros) = updateTransient { it.moveAudioClip(clipId, newStartUs) }

    fun setAudioEffect(effect: AudioEffect) {
        val id = selectedId(SelectionKind.MAIN) ?: selectedId(SelectionKind.AUDIO) ?: selectedId(SelectionKind.LAYER) ?: return
        edit { it.setAudioEffect(id, effect) }
    }

    val assets = AssetStore(app)

    /** Copies a picked .cube file into the LUT library and applies it to the selected clip. */
    fun importLut(uri: Uri) {
        viewModelScope.launch {
            runCatching { assets.import("luts", uri, "cube") { f -> com.tonyvid.app.engine.CubeLut.parse(f.readText()) } }
                .onSuccess { applyLut(it.path, it.name) }
                .onFailure { showMessage("That LUT couldn't be read: ${it.message}") }
        }
    }

    fun applyLut(path: String, name: String) {
        val clip = _state.value.selectedClip ?: _state.value.selectedLayer ?: return
        setColor(clip.color.copy(lutPath = path, lutName = name), commit = true)
        showMessage("LUT \"$name\" applied.")
    }

    /** Imports a font file and uses it for the text being edited. */
    fun importFont(uri: Uri, textId: String) {
        viewModelScope.launch {
            runCatching { assets.import("fonts", uri, "ttf") { f -> android.graphics.Typeface.createFromFile(f) } }
                .onSuccess { a -> editText(textId, commit = true) { it.copy(fontPath = a.path) } }
                .onFailure { showMessage("That font couldn't be used: ${it.message}") }
        }
    }

    fun clearLut() {
        val clip = _state.value.selectedClip ?: _state.value.selectedLayer ?: return
        setColor(clip.color.copy(lutPath = null, lutName = null), commit = true)
    }


    // endregion

    // region Captions and templates

    private val transcriber = com.tonyvid.app.engine.Transcriber(app)
    private val _captioning = MutableStateFlow<Float?>(null)
    /** Progress 0–1 while captions are being generated, else null. */
    val captioning: StateFlow<Float?> = _captioning.asStateFlow()
    private var captionJob: Job? = null

    /** Transcribes the video's sound and voiceover into captions, replacing earlier captions. */
    fun generateCaptions() {
        val project = current ?: return
        val starts = project.mainTrack.startTimesUs()
        val sources = buildList {
            if (!project.mainTrack.muted) project.mainTrack.clips.forEachIndexed { i, c ->
                if (c.mediaType == MediaType.VIDEO && c.volume > 0f) add(com.tonyvid.app.engine.SpeechSource(c.mediaUri, c.sourceStartUs, c.sourceEndUs, starts[i], c.speed))
            }
            project.audioTracks.filter { it.isVoice && !it.muted }.flatMap { it.clips }.forEach { c ->
                add(com.tonyvid.app.engine.SpeechSource(c.mediaUri, c.sourceStartUs, c.sourceEndUs, c.startUs, c.speed))
            }
        }
        if (sources.isEmpty()) {
            showMessage("There's no video sound or voiceover to caption.")
            return
        }
        captionJob = viewModelScope.launch {
            _captioning.value = 0f
            try {
                val words = transcriber.transcribe(sources) { _captioning.value = it }
                val captions = com.tonyvid.core.model.Captions.group(
                    words.map { com.tonyvid.core.model.CaptionWord(it.text, it.timelineUs) }, project.durationUs, ::newId,
                )
                if (captions.isEmpty()) showMessage("No speech was recognised.")
                else {
                    edit { p -> p.copy(texts = p.texts.filterNot { it.isCaption } + captions) }
                    showMessage("Added ${captions.size} captions. Tap one to edit it.")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(e.message ?: "Captions failed.")
            } finally {
                _captioning.value = null
            }
        }
    }

    fun cancelCaptions() {
        captionJob?.cancel()
        _captioning.value = null
    }

    fun removeCaptions() = edit("There are no captions.") { p -> if (p.texts.none { it.isCaption }) null else p.copy(texts = p.texts.filterNot { it.isCaption }) }

    /** Gives every caption the look (not the wording or timing) of [style]. */
    fun styleAllCaptions(style: TextItem) = edit { p ->
        p.copy(texts = p.texts.map { t ->
            if (!t.isCaption) t else style.copy(id = t.id, text = t.text, startUs = t.startUs, durationUs = t.durationUs, isCaption = true)
        })
    }

    /** Saves the captions as an .srt subtitle file in Downloads. */
    fun exportSrt() {
        val project = current ?: return
        val srt = com.tonyvid.core.model.Captions.toSrt(project.texts)
        if (srt.isBlank()) {
            showMessage("There are no captions to export.")
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "${project.name.replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "Captions" }}.srt")
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
                    }
                    val uri = app.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
                    app.contentResolver.openOutputStream(uri)!!.use { it.write(srt.toByteArray()) }
                }
            }.onSuccess { showMessage("Subtitles saved to Downloads.") }
                .onFailure { showMessage("Couldn't save subtitles: ${it.message}") }
        }
    }

    fun saveAsTemplate(name: String) {
        val project = current ?: return
        viewModelScope.launch {
            assets.saveTemplate(project, name.trim().ifBlank { project.name })
            showMessage("Saved as template. Start a new project from it in the project list.")
        }
    }

    // endregion

    // region Effects library

    private val prefs = app.getSharedPreferences("fx_library", android.content.Context.MODE_PRIVATE)
    private val _favourites = MutableStateFlow(prefs.getStringSet("favourites", emptySet()).orEmpty())
    /** Effect and transition names starred in the library. */
    val favourites: StateFlow<Set<String>> = _favourites.asStateFlow()

    fun toggleFavourite(name: String) {
        val next = _favourites.value.let { if (name in it) it - name else it + name }
        _favourites.value = next
        prefs.edit().putStringSet("favourites", next).apply()
    }

    /**
     * Applies a library effect: replaces the selected effect, or adds a new one at the playhead.
     * The preview then plays it from its start so it can be judged straight away.
     */
    fun applyEffect(fx: com.tonyvid.core.model.VideoFx) {
        val selected = _state.value.selectedEffect
        val item = if (selected != null) {
            edit { it.replaceEffect(selected.id, fx) }
            selected
        } else {
            val project = current ?: return
            val start = playheadUs.coerceIn(0, (project.durationUs - com.tonyvid.core.model.MIN_EFFECT_DURATION_US).coerceAtLeast(0))
            val length = minOf(2 * com.tonyvid.core.model.MICROS_PER_SECOND, (project.durationUs - start).coerceAtLeast(com.tonyvid.core.model.MIN_EFFECT_DURATION_US))
            com.tonyvid.core.model.EffectItem(newId(), fx, start, length).also { e ->
                edit { it.addEffect(e) }
                select(SelectionKind.EFFECT, e.id)
            }
        }
        playFrom(item.startUs)
    }

    fun setEffectIntensity(intensity: Float, commit: Boolean) {
        val id = selectedId(SelectionKind.EFFECT) ?: return
        if (commit) edit { it.setEffectIntensity(id, intensity) } else {
            updateTransient { it.setEffectIntensity(id, intensity) }
            previewSoon()
        }
    }

    fun moveEffectTransient(id: String, startUs: Micros) = updateTransient { it.moveEffect(id, startUs) }

    fun trimEffectTransient(id: String, startUs: Micros, endUs: Micros) = updateTransient { it.trimEffect(id, startUs, endUs) }

    /** Applies a transition to the selected clip's cut, then plays across that cut. */
    fun applyTransition(type: com.tonyvid.core.model.TransitionType, durationUs: Micros, applyToAll: Boolean) {
        val t = Transition(type, durationUs)
        setTransition(t, applyToAll)
        val project = current ?: return
        val id = selectedId(SelectionKind.MAIN) ?: return
        val index = project.mainTrack.clips.indexOfFirst { it.id == id }
        val cutAt = project.mainTrack.startTimesUs().getOrNull(index + 1) ?: return
        playFrom((cutAt - durationUs).coerceAtLeast(0))
    }

    /** Selects the clip before the cut nearest the playhead; false if there are no cuts. */
    fun selectNearestCut(): Boolean {
        val project = current ?: return false
        val cuts = project.cuts()
        if (cuts.isEmpty()) {
            showMessage("Add a second clip to put a transition between them.")
            return false
        }
        val starts = project.mainTrack.startTimesUs()
        val nearest = cuts.minByOrNull { kotlin.math.abs(it.first - playheadUs) }!!.first
        val index = starts.indexOf(nearest)
        select(SelectionKind.MAIN, project.mainTrack.clips[index - 1].id)
        return true
    }

    private val previewThread = java.util.concurrent.Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var fxRenderer: com.tonyvid.app.engine.FxPreviewRenderer? = null
    internal val _fxPreviews = MutableStateFlow<Map<com.tonyvid.core.model.VideoFx, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap())
    /** Still previews of each library effect on the frame under the playhead. Empty if they can't be made. */
    val fxPreviews: StateFlow<Map<com.tonyvid.core.model.VideoFx, androidx.compose.ui.graphics.ImageBitmap>> = _fxPreviews.asStateFlow()

    fun loadFxPreviews() {
        val project = current ?: return
        val clip = (project.clipAt(playheadUs)?.clip ?: project.mainTrack.clips.firstOrNull()) ?: return
        val offset = project.clipAt(playheadUs)?.let { (it.offsetUs * it.clip.speed).toLong() } ?: 0L
        viewModelScope.launch {
            val frame = thumbnails.load(clip.mediaUri, clip.mediaType, clip.sourceStartUs + offset, 144) ?: return@launch
            val result = withContext(previewThread) {
                runCatching {
                    val renderer = fxRenderer ?: com.tonyvid.app.engine.FxPreviewRenderer().also { fxRenderer = it }
                    renderer.renderAll(frame.copy(android.graphics.Bitmap.Config.ARGB_8888, false))
                }.getOrNull()
            }
            if (result != null) _fxPreviews.value = result.mapValues { (_, b) -> b.asImageBitmap() }
        }
    }

    /** Tries clip animations live; the preview replays the clip from its start. */
    fun setAnimations(animations: com.tonyvid.core.model.ClipAnimations) {
        val id = selectedId(SelectionKind.MAIN) ?: return
        edit { it.setAnimations(id, animations) }
        val project = current ?: return
        val index = project.mainTrack.clips.indexOfFirst { it.id == id }
        val start = project.mainTrack.startTimesUs().getOrNull(index) ?: return
        val clip = project.mainTrack.clips[index]
        // Show the ending when only an out animation is set.
        val from = if (animations.animIn == null && animations.animOut != null) (start + clip.durationUs - animations.outUs - 300_000).coerceAtLeast(start) else start
        playFrom(from)
    }

    fun applyTextPreset(preset: com.tonyvid.core.model.TextPreset) {
        val id = selectedId(SelectionKind.TEXT) ?: return
        edit { it.editText(id) { t -> preset.applyTo(t) } }
        current?.texts?.firstOrNull { it.id == id }?.let { playFrom(it.startUs) }
    }

    // Sound analysis: waveforms on audio tracks and beat times.
    private val analyzer = com.tonyvid.app.engine.AudioAnalyzer(app)
    private val _audioInfo = MutableStateFlow<Map<String, com.tonyvid.app.engine.AudioInfo>>(emptyMap())
    val audioInfo: StateFlow<Map<String, com.tonyvid.app.engine.AudioInfo>> = _audioInfo.asStateFlow()
    private val analysing = mutableSetOf<String>()

    /** Analyses any audio clips not yet analysed, one at a time in the background. */
    private fun analyseAudio(project: Project) {
        val uris = project.audioTracks.flatMap { t -> t.clips.map { it.mediaUri } }.distinct()
            .filter { it !in _audioInfo.value && it !in analysing }
        uris.forEach { uri ->
            analysing += uri
            viewModelScope.launch {
                analyzer.analyse(uri)?.let { info -> _audioInfo.update { it + (uri to info) } }
                analysing -= uri
            }
        }
    }

    /** Puts markers on the selected audio clip's beats (every beat, or every 2nd or 4th). */
    fun markBeats(every: Int) {
        val clip = _state.value.selectedAudio ?: return
        val info = _audioInfo.value[clip.mediaUri] ?: run {
            showMessage("Still listening for the beat. Try again in a moment.")
            return
        }
        if (info.beatsUs.isEmpty()) {
            showMessage("No clear beat found in this audio.")
            return
        }
        edit { it.addBeatMarkers(clip, info.beatsUs, every) }
        showMessage("Beat markers added. Tap Fit clips to make cuts land on them.")
    }

    fun fitClipsToBeats() = edit("Add beat markers first.") { it.fitClipsToMarkers() }

    fun clearMarkers() = edit("There are no markers.") { p -> if (p.markers.isEmpty()) null else p.copy(markers = emptyList()) }

    private val _missingMedia = MutableStateFlow<Set<String>>(emptySet())
    /** Media files the project uses that can't be opened (moved, deleted or access lost). */
    val missingMedia: StateFlow<Set<String>> = _missingMedia.asStateFlow()

    private fun checkMedia(project: Project) {
        viewModelScope.launch {
            val uris = project.tracks.flatMap { t -> t.clips.map { it.mediaUri } }.distinct()
            _missingMedia.value = withContext(Dispatchers.IO) { uris.filterNot(::canOpen).toSet() }
        }
    }

    private fun canOpen(uri: String): Boolean = runCatching {
        val u = Uri.parse(uri)
        if (u.scheme == "file") java.io.File(u.path!!).exists()
        else app.contentResolver.openFileDescriptor(u, "r")?.use { true } ?: false
    }.getOrDefault(false)

    /** Points every clip using the first missing file at [replacement]. */
    fun relink(replacement: Uri) {
        val missing = _missingMedia.value.firstOrNull() ?: return
        viewModelScope.launch {
            val probed = probe.toClips(listOf(replacement)).first.firstOrNull() ?: run {
                showMessage("That file couldn't be read. Try another.")
                return@launch
            }
            edit { it.relinkMedia(missing, probed.mediaUri, probed.sourceDurationUs, probed.mimeType) }
            current?.let(::checkMedia)
            showMessage("Relinked. ${(_missingMedia.value - missing).size.let { if (it == 0) "Everything is found." else "$it more to relink." }}")
        }
    }

    /** Saves straight away, e.g. when the app goes to the background. */
    fun saveNow() {
        val project = current ?: return
        saveJob?.cancel()
        CoroutineScope(Dispatchers.IO).launch { withContext(NonCancellable) { store.save(project) } }
    }

    private fun playFrom(timeUs: Micros) {
        viewModelScope.launch {
            delay(250) // Let the rebuilt preview load first.
            preview.seekTo(timeUs)
            preview.play()
        }
    }

    // endregion

    // region Export

    fun export(settings: ExportSettings) {
        val project = current ?: return
        if (project.mainTrack.clips.isEmpty()) {
            showMessage("Add a clip before exporting.")
            return
        }
        if (ExportManager.isRunning) {
            showMessage("Another export is still running.")
            return
        }
        val withSettings = project.copy(exportSettings = settings)
        _state.update { it.copy(project = withSettings, export = ExportState.Running(0)) }
        preview.pause()
        viewModelScope.launch {
            saveJob?.cancel()
            store.save(withSettings) // The service reads the saved project.
            ExportManager.start(app, projectId)
        }
    }

    fun cancelExport() = ExportManager.cancel(app)

    fun dismissExport() = ExportManager.acknowledge()

    // endregion

    override fun onCleared() {
        val renderer = fxRenderer
        CoroutineScope(previewThread).launch { renderer?.release(); previewThread.close() }
        if (recorder.isRecording) recorder.cancel()
        current?.let { project ->
            // Final save; must outlive the view model's scope.
            CoroutineScope(Dispatchers.IO).launch { withContext(NonCancellable) { store.save(project) } }
        }
        preview.release()
        thumbnails.release()
    }
}
