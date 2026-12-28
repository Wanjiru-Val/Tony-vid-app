package com.tonyvid.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import com.tonyvid.app.editor.EditorScreen
import com.tonyvid.app.editor.EditorViewModel
import com.tonyvid.app.library.LibraryScreen
import com.tonyvid.app.library.LibraryViewModel
import com.tonyvid.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        com.tonyvid.app.data.CrashReporter.install(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme { AppRoot() }
        }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun AppRoot(libraryViewModel: LibraryViewModel = viewModel()) {
    val projects by libraryViewModel.projects.collectAsStateWithLifecycle()
    val templates by libraryViewModel.templates.collectAsStateWithLifecycle()
    val damaged by libraryViewModel.damaged.collectAsStateWithLifecycle()
    var openProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    val app = LocalContext.current.applicationContext as Application

    val projectId = openProjectId
    if (projectId != null) {
        val close: () -> Unit = {
            openProjectId = null
            libraryViewModel.refresh()
        }
        BackHandler(onBack = close)
        val editorViewModel: EditorViewModel = viewModel(
            key = "editor-$projectId",
            factory = viewModelFactory { initializer { EditorViewModel(app, projectId) } },
        )
        EditorScreen(editorViewModel, onBack = close)
    } else {
        LibraryScreen(
            projects = projects,
            templates = templates,
            damaged = damaged,
            damagedText = libraryViewModel::damagedText,
            onCreate = { libraryViewModel.create { openProjectId = it.id } },
            onCreateFromTemplate = { t, uris -> libraryViewModel.createFromTemplate(t, uris) { openProjectId = it.id } },
            onDeleteTemplate = { libraryViewModel.deleteTemplate(it.id) },
            onOpen = { openProjectId = it.id },
            onRename = { project, name -> libraryViewModel.rename(project.id, name) },
            onDuplicate = { libraryViewModel.duplicate(it.id) },
            onDelete = { libraryViewModel.delete(it.id) },
        )
    }
}
