package com.tonyvid.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tonyvid.app.library.LibraryScreen
import com.tonyvid.app.library.LibraryViewModel
import com.tonyvid.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme { AppRoot() }
        }
    }
}

@Composable
private fun AppRoot(libraryViewModel: LibraryViewModel = viewModel()) {
    val projects by libraryViewModel.projects.collectAsStateWithLifecycle()
    var openProjectId by rememberSaveable { mutableStateOf<String?>(null) }

    val openProject = openProjectId?.let { id -> projects?.firstOrNull { it.id == id } }
    if (openProject != null) {
        BackHandler { openProjectId = null }
        EditorPlaceholder(projectName = openProject.name, onBack = { openProjectId = null })
    } else {
        LibraryScreen(
            projects = projects,
            onCreate = { libraryViewModel.create { openProjectId = it.id } },
            onOpen = { openProjectId = it.id },
            onRename = { project, name -> libraryViewModel.rename(project.id, name) },
            onDuplicate = { libraryViewModel.duplicate(it.id) },
            onDelete = { libraryViewModel.delete(it.id) },
        )
    }
}

/** Stand-in until the editor arrives in milestone M1. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorPlaceholder(projectName: String, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(projectName) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Editor coming next", style = MaterialTheme.typography.titleLarge)
            Text(
                "Importing clips, trimming, preview and export arrive in milestone M1.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
