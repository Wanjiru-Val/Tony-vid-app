package com.tonyvid.app.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tonyvid.app.data.ProjectStore
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.applyTemplate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ProjectStore(app.filesDir)
    private val assets = com.tonyvid.app.data.AssetStore(app)
    private val probe = com.tonyvid.app.engine.MediaProbe(app)

    private val _templates = MutableStateFlow<List<Project>>(emptyList())
    val templates: StateFlow<List<Project>> = _templates.asStateFlow()

    private val _projects = MutableStateFlow<List<Project>?>(null)

    /** Null while loading. */
    val projects: StateFlow<List<Project>?> = _projects.asStateFlow()

    init {
        refresh()
    }

    private val _damaged = MutableStateFlow<List<String>>(emptyList())
    /** Project files that couldn't be read, even from their backup. They are kept on disk. */
    val damaged: StateFlow<List<String>> = _damaged.asStateFlow()

    fun damagedText(id: String): String? = runCatching { store.damagedFile(id).readText() }.getOrNull()

    fun refresh() = viewModelScope.launch {
        _projects.value = store.list()
        _damaged.value = store.unreadable()
        _templates.value = assets.templates()
    }

    /** Creates a project from [template], filling its clip slots with the picked media in order. */
    fun createFromTemplate(template: Project, uris: List<android.net.Uri>, onCreated: (Project) -> Unit) = viewModelScope.launch {
        val (clips, _) = probe.toClips(uris)
        if (clips.isEmpty()) return@launch
        val now = System.currentTimeMillis()
        val project = template.applyTemplate(clips, java.util.UUID.randomUUID().toString(), template.name.removeSuffix(" template"), now)
        store.save(project)
        refresh().join()
        onCreated(project)
    }

    fun deleteTemplate(id: String) = viewModelScope.launch {
        assets.deleteTemplate(id)
        refresh()
    }

    fun create(onCreated: (Project) -> Unit) = viewModelScope.launch {
        val count = _projects.value.orEmpty().size
        val project = store.create("Project ${count + 1}")
        refresh().join()
        onCreated(project)
    }

    fun rename(id: String, name: String) = viewModelScope.launch {
        store.rename(id, name.trim().ifEmpty { return@launch })
        refresh()
    }

    fun duplicate(id: String) = viewModelScope.launch {
        store.duplicate(id)
        refresh()
    }

    fun delete(id: String) = viewModelScope.launch {
        store.delete(id)
        refresh()
    }
}
