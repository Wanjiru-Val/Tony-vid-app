package com.tonyvid.app.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tonyvid.app.data.ProjectStore
import com.tonyvid.app.editor.EditorScreen
import com.tonyvid.app.editor.EditorViewModel
import com.tonyvid.app.editor.SelectionKind
import com.tonyvid.app.library.LibraryScreen
import com.tonyvid.app.ui.theme.AppTheme
import com.tonyvid.core.model.AspectRatio
import com.tonyvid.core.model.Canvas as ProjectCanvas
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.Filter
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.TextAnimation
import com.tonyvid.core.model.TextItem
import com.tonyvid.core.model.Track
import com.tonyvid.core.model.TrackKind
import com.tonyvid.core.model.Transition
import com.tonyvid.core.model.TransitionType
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the app's screens off-device for a visual check. Output: build/screens/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-night-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    /** Colourful stand-in photos, since there's no camera roll here. */
    private fun samplePhoto(name: String, a: Int, b: Int): String {
        val file = File(app.filesDir, "$name.jpg")
        val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 1280f, 720f, a, b, Shader.TileMode.CLAMP) })
        c.drawCircle(900f, 260f, 140f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF })
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file).toString()
    }

    private fun sampleProject(): Project {
        val s = 1_000_000L
        val clips = listOf(
            Clip.image("c1", samplePhoto("beach", 0xFF0288D1.toInt(), 0xFFFFD54F.toInt()), "image/jpeg").copy(sourceEndUs = 4 * s, width = 1280, height = 720, transitionOut = Transition(TransitionType.DIP_BLACK)),
            Clip.image("c2", samplePhoto("forest", 0xFF1B5E20.toInt(), 0xFF8BC34A.toInt()), "image/jpeg").copy(sourceEndUs = 5 * s, width = 1280, height = 720, color = com.tonyvid.core.model.ColorGrade(filter = Filter.WARM)),
            Clip.image("c3", samplePhoto("city", 0xFF4A148C.toInt(), 0xFFFF7043.toInt()), "image/jpeg").copy(sourceEndUs = 6 * s, width = 1280, height = 720),
        )
        val music = Clip(id = "m1", mediaUri = "file:///music.m4a", mediaType = MediaType.AUDIO, sourceDurationUs = 12 * s, startUs = 1 * s, name = "Summer Breeze", fadeInUs = s)
        val voice = Clip(id = "v1", mediaUri = "file:///voice.m4a", mediaType = MediaType.AUDIO, sourceDurationUs = 4 * s, startUs = 6 * s, name = "Voiceover")
        return Project(
            id = "demo", name = "Coast trip", createdAtMs = 0, updatedAtMs = System.currentTimeMillis(),
            canvas = ProjectCanvas(AspectRatio.LANDSCAPE_16_9),
            tracks = listOf(
                Track(id = "main", kind = TrackKind.MAIN, clips = clips),
                Track(id = "a1", kind = TrackKind.AUDIO, clips = listOf(music)),
                Track(id = "a2", kind = TrackKind.AUDIO, clips = listOf(voice), isVoice = true),
            ),
            texts = listOf(
                TextItem(id = "t1", text = "Coast trip 2026", startUs = 0, durationUs = 3 * s, y = 0.5f, size = 0.1f, animationIn = TextAnimation.POP),
                TextItem(id = "t2", text = "Day one", startUs = 5 * s, durationUs = 2 * s),
            ),
        )
    }

    /** The test machine has no GPU, so the preview reports an error; on the phone it shows the video. */
    private fun shot(vm: EditorViewModel?, file: File) {
        vm?.let { compose.runOnUiThread { it.preview.clearError() } }
        compose.waitForIdle()
        captureScreenRoboImage(file.path)
    }

    @Test
    fun library() {
        val now = System.currentTimeMillis()
        val projects = listOf(
            sampleProject().copy(updatedAtMs = now),
            Project(id = "2", name = "Birthday reel", createdAtMs = 0, updatedAtMs = now - 86_400_000, canvas = ProjectCanvas(AspectRatio.PORTRAIT_9_16)),
            Project(id = "3", name = "Product demo", createdAtMs = 0, updatedAtMs = now - 3 * 86_400_000, canvas = ProjectCanvas(AspectRatio.SQUARE_1_1)),
        )
        compose.setContent {
            AppTheme {
                LibraryScreen(
                    projects = projects, templates = emptyList(), onCreate = {}, onCreateFromTemplate = { _, _ -> },
                    onDeleteTemplate = {}, onOpen = {}, onRename = { _, _ -> }, onDuplicate = {}, onDelete = {},
                )
            }
        }
        shot(null, File(out, "1-project-list.png"))
    }

    @Test
    fun editor() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot(vm, File(out, "2-editor.png"))

        compose.runOnUiThread { vm.select(SelectionKind.MAIN, "c2") }
        compose.waitForIdle()
        shot(vm, File(out, "3-clip-selected.png"))

        compose.onNodeWithText("Look").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Filters").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot(vm, File(out, "4-filters.png"))
    }

    @Test
    fun textEditor() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.runOnUiThread { vm.select(SelectionKind.TEXT, "t1") }
        compose.waitForIdle()
        compose.onNodeWithText("Edit").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot(vm, File(out, "5-text-editor.png"))
    }

    @Test
    fun exportSheet() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.onNodeWithText("Export").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot(vm, File(out, "6-export.png"))
    }

    @Test
    fun effectsLibrary() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject().copy(effects = listOf(com.tonyvid.core.model.EffectItem("e1", com.tonyvid.core.model.VideoFx.VHS, 2_000_000)))) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.onNodeWithText("Effects").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Effects")[1].performClick()
        compose.mainClock.advanceTimeBy(1_000)
        shot(vm, File(out, "8-effects-library.png"))
    }

    @Test
    fun transitionsLibrary() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.onNodeWithText("Effects").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Transitions").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        shot(vm, File(out, "9-transitions-library.png"))
    }

    @Test
    fun mixer() {
        runBlocking { ProjectStore(app.filesDir).save(sampleProject()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.onNodeWithText("Audio").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mixer").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot(vm, File(out, "7-mixer.png"))
    }
}
