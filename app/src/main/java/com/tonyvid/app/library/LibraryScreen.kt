package com.tonyvid.app.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tonyvid.app.R
import com.tonyvid.core.model.MICROS_PER_SECOND
import com.tonyvid.core.model.Project
import com.tonyvid.app.engine.ThumbnailLoader
import com.tonyvid.app.ui.theme.Palette
import com.tonyvid.app.ui.theme.Radius
import com.tonyvid.app.ui.theme.Space
import com.tonyvid.app.ui.theme.TextStyles
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    projects: List<Project>?,
    templates: List<Project>,
    damaged: List<String> = emptyList(),
    damagedText: (String) -> String? = { null },
    onCreate: () -> Unit,
    onCreateFromTemplate: (Project, List<android.net.Uri>) -> Unit,
    onDeleteTemplate: (Project) -> Unit,
    onOpen: (Project) -> Unit,
    onRename: (Project, String) -> Unit,
    onDuplicate: (Project) -> Unit,
    onDelete: (Project) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = androidx.compose.ui.platform.LocalContext.current
    val thumbnails = remember { ThumbnailLoader(context.applicationContext) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { thumbnails.release() } }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    var choosingTemplate by remember { mutableStateOf(false) }
    var pendingTemplate by remember { mutableStateOf<Project?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris -> pendingTemplate?.let { t -> if (uris.isNotEmpty()) onCreateFromTemplate(t, uris) }; pendingTemplate = null }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Projects") },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.bg, scrolledContainerColor = Palette.surface1),
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (templates.isNotEmpty()) {
                    androidx.compose.material3.SmallFloatingActionButton(
                        onClick = { choosingTemplate = true },
                        containerColor = Palette.surface3,
                        contentColor = Palette.ink,
                    ) {
                        Icon(Icons.Outlined.Dashboard, contentDescription = "New from template")
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = onCreate,
                    containerColor = Palette.amber,
                    contentColor = Palette.onAmber,
                    shape = RoundedCornerShape(Radius.card),
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("New project") },
                )
            }
        },
    ) { padding ->
        when {
            projects == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }

            projects.isEmpty() -> Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = Space.l), verticalArrangement = Arrangement.spacedBy(Space.l)) {
                CrashCard()
                if (damaged.isNotEmpty()) DamagedCard(damaged, damagedText)
                EmptyLibrary(Modifier.fillMaxSize())
            }

            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                item { CrashCard() }
                if (damaged.isNotEmpty()) item { DamagedCard(damaged, damagedText) }
                items(projects, key = { it.id }) { project ->
                    ProjectCard(
                        project = project,
                        thumbnails = thumbnails,
                        onOpen = { onOpen(project) },
                        onRename = { renaming = project },
                        onDuplicate = { onDuplicate(project) },
                        onDelete = { deleting = project },
                    )
                }
            }
        }
    }

    renaming?.let { project ->
        RenameDialog(
            initial = project.name,
            onDismiss = { renaming = null },
            onConfirm = { onRename(project, it); renaming = null },
        )
    }

    if (choosingTemplate) {
        AlertDialog(
            onDismissRequest = { choosingTemplate = false },
            title = { Text("New from template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    templates.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                choosingTemplate = false
                                pendingTemplate = t
                                picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }, modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(t.name, style = MaterialTheme.typography.bodyLarge)
                                    Text("${t.mainTrack.clips.size} clip slots", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                                }
                            }
                            TextButton(onClick = { onDeleteTemplate(t) }) { Text("Delete") }
                        }
                    }
                    Text("Pick your clips in order; they fill the template's slots.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { choosingTemplate = false }) { Text("Close") } },
        )
    }

    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${project.name}”?") },
            text = { Text("The project is removed. Your original videos and photos are not affected.") },
            confirmButton = { TextButton(onClick = { onDelete(project); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun EmptyLibrary(modifier: Modifier) {
    Column(modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.Center) {
        Text("Your edits will live here.", style = MaterialTheme.typography.headlineSmall, color = Palette.ink)
        Spacer(Modifier.height(Space.s))
        Text(
            "Tap New project, then add clips from your gallery.",
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.ink2,
        )
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    thumbnails: ThumbnailLoader,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val first = project.mainTrack.clips.firstOrNull()
    val density = LocalDensity.current
    val heightPx = with(density) { 200.dp.roundToPx() }
    val cover by produceState<ImageBitmap?>(null, first?.mediaUri, first?.sourceStartUs) {
        value = first?.let { thumbnails.load(it.mediaUri, it.mediaType, it.sourceStartUs, heightPx)?.asImageBitmap() }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(Palette.surface1)
            .clickable(onClick = onOpen),
    ) {
        // Only projects with footage get a cover; an empty project stays a compact card.
        if (first != null) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Palette.preview)) {
                cover?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        }
        Row(Modifier.padding(start = Space.l, top = Space.m, bottom = Space.l), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.titleLarge, color = Palette.ink, maxLines = 1)
                Spacer(Modifier.height(Space.m))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
                    Meta("Length", if (first == null) "Empty" else formatDuration(project.durationUs), mono = first != null)
                    Meta("Shape", project.canvas.aspectRatio.label, mono = true)
                    Meta("Edited", formatDate(project.updatedAtMs))
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Project options", tint = Palette.ink2)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = Palette.surface2) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuOpen = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Delete", color = Palette.danger) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun Meta(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.muted)
        Spacer(Modifier.height(Space.xxs))
        Text(value, style = if (mono) TextStyles.timecode else MaterialTheme.typography.bodySmall, color = Palette.ink2)
    }
}

@Composable
private fun RenameDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename project") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

internal fun formatDuration(us: Long): String {
    val totalSeconds = us / MICROS_PER_SECOND
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun formatDate(ms: Long): String {
    val days = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "$days days ago"
        else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(Date(ms))
    }
}

/** Shown after the app closed unexpectedly: lets the user share what went wrong. */
@Composable
private fun CrashCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var report by remember { mutableStateOf(com.tonyvid.app.data.CrashReporter.lastReport(context)) }
    val text = report ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.surface2, RoundedCornerShape(Radius.card))
            .padding(Space.l),
    ) {
        Text("The app closed unexpectedly last time.", style = MaterialTheme.typography.titleMedium, color = Palette.ink)
        Spacer(Modifier.height(Space.xs))
        Text("Sharing the report helps get it fixed. It only holds technical details, no videos.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
        Spacer(Modifier.height(Space.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            TextButton(onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
                context.startActivity(android.content.Intent.createChooser(send, "Share crash report"))
            }) { Text("Share report", color = Palette.ink) }
            TextButton(onClick = { com.tonyvid.app.data.CrashReporter.clear(context); report = null }) { Text("Dismiss", color = Palette.ink2) }
        }
    }
}

/** Tells the user a project file is damaged, keeps it, and lets them share it for repair. */
@Composable
private fun DamagedCard(ids: List<String>, textOf: (String) -> String?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        Modifier.fillMaxWidth().background(Palette.surface2, RoundedCornerShape(Radius.card)).padding(Space.l),
    ) {
        Text(
            if (ids.size == 1) "One project couldn't be opened." else "${ids.size} projects couldn't be opened.",
            style = MaterialTheme.typography.titleMedium,
            color = Palette.ink,
        )
        Spacer(Modifier.height(Space.xs))
        Text("Its file is damaged and its backup too. It's been kept, not deleted. Share it so it can be repaired.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
        TextButton(onClick = {
            val text = ids.joinToString("\n\n") { id -> "Project $id\n" + (textOf(id) ?: "(unreadable)") }
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
            context.startActivity(android.content.Intent.createChooser(send, "Share damaged project"))
        }) { Text("Share file", color = Palette.ink) }
    }
}
