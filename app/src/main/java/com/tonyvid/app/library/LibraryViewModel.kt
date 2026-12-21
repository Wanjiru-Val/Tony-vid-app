package com.tonyvid.app.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tonyvid.app.data.ProjectStore
import com.tonyvid.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ProjectStore(app.filesDir)

    private val _projects = MutableStateFlow<List<Project>?>(null)

    /** Null while loading. */
    val projects: StateFlow<List<Project>?> = _projects.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch { _projects.value = store.list() }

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
