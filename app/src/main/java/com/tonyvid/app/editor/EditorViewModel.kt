package com.tonyvid.app.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.tonyvid.app.data.ProjectStore
import com.tonyvid.app.engine.MediaProbe
import com.tonyvid.app.engine.PreviewController
import com.tonyvid.app.engine.ThumbnailLoader
import com.tonyvid.app.engine.VideoExporter
import com.tonyvid.core.model.AspectRatio
import com.tonyvid.core.model.CanvasBackground
import com.tonyvid.core.model.EditHistory
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.FitMode
import com.tonyvid.core.model.Micros
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.addClips
import com.tonyvid.core.model.clipAt
import com.tonyvid.core.model.duplicateClip
import com.tonyvid.core.model.moveClip
import com.tonyvid.core.model.removeClip
import com.tonyvid.core.model.setClipDuration
import com.tonyvid.core.model.setClipFit
import com.tonyvid.core.model.setClipSpeed
import com.tonyvid.core.model.setClipVolume
import com.tonyvid.core.model.splitAt
import com.tonyvid.core.model.trimClip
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
import java.util.UUID

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val message: String) : ExportState
}

data class EditorUiState(
    val project: Project? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val selectedClipId: String? = null,
    val message: String? = null,
    val export: ExportState = ExportState.Idle,
    val importing: Boolean = false,
)

@UnstableApi
class EditorViewModel(app: Application, private val projectId: String) : AndroidViewModel(app) {

    private val store = ProjectStore(app.filesDir)
    private val probe = MediaProbe(app)
    private val exporter = VideoExporter(app)
    val thumbnails = ThumbnailLoader(app)
    val preview = PreviewController(app, viewModelScope)

    private var history: EditHistory<Project>? = null

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private var saveJob: Job? = null
    private var previewJob: Job? = null
    private var exportJob: Job? = null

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
        }
    }

    // region Edit plumbing

    private val current: Project? get() = _state.value.project

    /** Applies an edit as one undo step. [failure] is shown if the edit isn't possible. */
    private fun edit(failure: String? = null, transform: (Project) -> Project?) {
        val project = current ?: return
        val updated = transform(project)
        if (updated == null) {
            failure?.let { showMessage(it) }
            return
        }
        commit(updated)
    }

    private fun commit(project: Project) {
        val h = history ?: return
        history = h.push(project)
        publish(project)
        scheduleSaveAndPreview(project)
    }

    /** Shows a change while a gesture is in progress, without adding an undo step. */
    fun updateTransient(transform: (Project) -> Project?) {
        val project = current ?: return
        val updated = transform(project) ?: return
        _state.update { it.copy(project = updated) }
    }

    /** Ends a gesture: the shown project becomes one undo step. */
    fun commitTransient() {
        current?.let { commit(it) }
    }

    private fun publish(project: Project) {
        val h = history
        _state.update { s ->
            s.copy(
                project = project,
                canUndo = h?.canUndo == true,
                canRedo = h?.canRedo == true,
                selectedClipId = s.selectedClipId?.takeIf { id -> project.mainTrack.clips.any { it.id == id } },
            )
        }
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

    // endregion

    // region Clip operations

    fun select(clipId: String?) = _state.update { it.copy(selectedClipId = clipId) }

    private val selectedId: String? get() = _state.value.selectedClipId

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            val (clips, failed) = probe.toClips(uris)
            _state.update { it.copy(importing = false) }
            if (failed > 0) showMessage("$failed file(s) could not be added.")
            if (clips.isEmpty()) return@launch
            edit { project -> project.addClips(clips, insertIndex(project)) }
            select(clips.first().id)
        }
    }

    /** New clips go after the selected clip, or at the clip edge nearest the playhead. */
    private fun insertIndex(project: Project): Int {
        val clips = project.mainTrack.clips
        selectedId?.let { id -> clips.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { return it + 1 } }
        val pos = project.clipAt(preview.positionUs.value) ?: return clips.size
        return if (pos.offsetUs > pos.clip.durationUs / 2) pos.index + 1 else pos.index
    }

    fun split() {
        val newId = UUID.randomUUID().toString()
        edit("Move the playhead inside a clip, away from its edges, to split.") { it.splitAt(preview.positionUs.value, newId) }
    }

    fun deleteSelected() {
        val id = selectedId ?: return
        edit { it.removeClip(id) }
        select(null)
    }

    fun duplicateSelected() {
        val id = selectedId ?: return
        val newId = UUID.randomUUID().toString()
        edit { it.duplicateClip(id, newId) }
        select(newId)
    }

    fun moveSelected(offset: Int) {
        val id = selectedId ?: return
        edit { project ->
            val from = project.mainTrack.clips.indexOfFirst { it.id == id }
            project.moveClip(from, from + offset)
        }
    }

    fun setSpeed(speed: Float) {
        val id = selectedId ?: return
        edit("That speed would make the clip too short.") { it.setClipSpeed(id, speed) }
    }

    fun setVolume(volume: Float) {
        val id = selectedId ?: return
        edit { it.setClipVolume(id, volume) }
    }

    fun setFit(fit: FitMode) {
        val id = selectedId ?: return
        edit { it.setClipFit(id, fit) }
    }

    fun setPhotoDuration(durationUs: Micros) {
        val id = selectedId ?: return
        edit { it.setClipDuration(id, durationUs) }
    }

    fun trimTransient(clipId: String, sourceStartUs: Micros, sourceEndUs: Micros) =
        updateTransient { it.trimClip(clipId, sourceStartUs, sourceEndUs) }

    fun setAspectRatio(aspectRatio: AspectRatio) = edit { it.copy(canvas = it.canvas.copy(aspectRatio = aspectRatio)) }

    fun setBackground(background: CanvasBackground) = edit { it.copy(canvas = it.canvas.copy(background = background)) }

    // endregion

    // region Export

    fun export(settings: ExportSettings) {
        val project = current ?: return
        if (project.mainTrack.clips.isEmpty()) {
            showMessage("Add a clip before exporting.")
            return
        }
        // Remember the chosen settings in the project; not an undo step.
        val withSettings = project.copy(exportSettings = settings)
        _state.update { it.copy(project = withSettings, export = ExportState.Running(0)) }
        viewModelScope.launch { store.save(withSettings) }
        preview.pause()
        exportJob = viewModelScope.launch {
            val result = runCatching {
                exporter.export(withSettings, settings) { p -> _state.update { it.copy(export = ExportState.Running(p)) } }
            }
            _state.update { s ->
                s.copy(
                    export = result.fold(
                        onSuccess = { ExportState.Done(it) },
                        onFailure = { e ->
                            if (e is kotlinx.coroutines.CancellationException) ExportState.Idle
                            else ExportState.Failed(e.message ?: e.javaClass.simpleName)
                        },
                    ),
                )
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _state.update { it.copy(export = ExportState.Idle) }
    }

    fun dismissExport() = _state.update { it.copy(export = ExportState.Idle) }

    // endregion

    override fun onCleared() {
        current?.let { project ->
            // Final save; must outlive the view model's scope.
            CoroutineScope(Dispatchers.IO).launch { withContext(NonCancellable) { store.save(project) } }
        }
        preview.release()
        thumbnails.release()

    }
}
