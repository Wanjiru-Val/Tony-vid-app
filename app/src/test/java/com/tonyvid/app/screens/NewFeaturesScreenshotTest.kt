package com.tonyvid.app.screens

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.tonyvid.core.model.ClipAnim
import com.tonyvid.core.model.ClipAnimations
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.EffectItem
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.SpeedCurve
import com.tonyvid.core.model.TextAnimation
import com.tonyvid.core.model.TextItem
import com.tonyvid.core.model.TextPreset
import com.tonyvid.core.model.Track
import com.tonyvid.core.model.TrackKind
import com.tonyvid.core.model.Transition
import com.tonyvid.core.model.TransitionType
import com.tonyvid.core.model.VideoFx
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.exp
import kotlin.random.Random

/** Screens for the features added after the redesign. Output: build/screens/new/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-night-xxhdpi")
class NewFeaturesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val out = File(System.getProperty("user.dir"), "build/screens/new").apply { mkdirs() }
    private val s = 1_000_000L
    private val musicUri = "file:///music/summer-breeze.m4a"
    private val voiceUri = "file:///voice/voiceover.m4a"

    private fun scene(): String {
        val f = File(app.filesDir, "scene.jpg")
        if (!f.exists()) javaClass.classLoader!!.getResourceAsStream("screens/scene.jpg")!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f).toString()
    }

    /** Writes the analysis cache the app would make after listening to the file. */
    private fun analysis(uri: String, seconds: Int, beatEveryUs: Long?, seed: Int) {
        val dir = File(app.filesDir, "analysis").apply { mkdirs() }
        val key = MessageDigest.getInstance("SHA-1").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }
        val rnd = Random(seed)
        val n = seconds * 20
        val peaks = FloatArray(n) { i ->
            val t = i * 50_000L
            if (beatEveryUs != null) {
                val since = (t % beatEveryUs) / 1e6
                (0.18f + 0.65f * exp(-since * 9).toFloat() + rnd.nextFloat() * 0.12f).coerceAtMost(1f)
            } else {
                // Speech: bursts with pauses.
                val word = (i / 6) % 3 != 2
                if (word) 0.25f + rnd.nextFloat() * 0.5f else rnd.nextFloat() * 0.06f
            }
        }
        val beats = beatEveryUs?.let { e -> (0 until (seconds * s / e).toInt()).map { it * e } } ?: emptyList()
        DataOutputStream(File(dir, "$key.bin").outputStream()).use { o ->
            o.writeInt(1); o.writeInt(peaks.size); peaks.forEach { o.writeFloat(it) }
            o.writeInt(beats.size); beats.forEach { o.writeLong(it) }
        }
    }

    private fun project(): Project {
        val img = scene()
        val clips = listOf(
            Clip.image("c1", img, "image/jpeg").copy(sourceEndUs = 4 * s, width = 1280, height = 720, animations = ClipAnimations(animIn = ClipAnim.ZOOM_IN, combo = ClipAnim.BREATHE), transitionOut = Transition(TransitionType.WHIP_LEFT)),
            Clip(id = "c2", mediaUri = img, mediaType = MediaType.VIDEO, sourceDurationUs = 9 * s, mimeType = "video/mp4", width = 3840, height = 2160, speedCurve = SpeedCurve.BULLET, transitionOut = Transition(TransitionType.GLITCH)),
            Clip.image("c3", img, "image/jpeg").copy(sourceEndUs = 5 * s, width = 1280, height = 720),
        )
        val music = Clip(id = "m1", mediaUri = musicUri, mediaType = MediaType.AUDIO, sourceDurationUs = 30 * s, startUs = 0, name = "Summer Breeze", fadeInUs = s)
        val voice = Clip(id = "v1", mediaUri = voiceUri, mediaType = MediaType.AUDIO, sourceDurationUs = 5 * s, startUs = 5 * s, name = "Voiceover")
        return Project(
            id = "demo", name = "Coast trip", createdAtMs = 0, updatedAtMs = System.currentTimeMillis(),
            canvas = ProjectCanvas(AspectRatio.LANDSCAPE_16_9),
            tracks = listOf(
                Track(id = "main", kind = TrackKind.MAIN, clips = clips),
                Track(id = "a1", kind = TrackKind.AUDIO, clips = listOf(music)),
                Track(id = "a2", kind = TrackKind.AUDIO, clips = listOf(voice), isVoice = true),
            ),
            texts = listOf(TextPreset.HEADLINE.applyTo(TextItem(id = "t1", text = "Coast trip 2026", startUs = 0, durationUs = 3 * s, y = 0.5f)).copy(animationIn = TextAnimation.POP)),
            effects = listOf(EffectItem("e1", VideoFx.LIGHT_LEAK, startUs = 1 * s, durationUs = 3 * s), EffectItem("e2", VideoFx.VHS, startUs = 6 * s, durationUs = 2 * s)),
            markers = (0..20).map { it * 500_000L },
        )
    }

    private fun editor(seekUs: Long = 2 * s, select: Pair<SelectionKind, String>? = null): EditorViewModel {
        analysis(musicUri, 30, 500_000L, 3)
        analysis(voiceUri, 5, null, 5)
        runBlocking { ProjectStore(app.filesDir).save(project()) }
        val vm = EditorViewModel(app, "demo")
        compose.setContent { AppTheme { EditorScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { vm.state.value.project != null }
        compose.waitUntil(5_000) { vm.audioInfo.value.size == 2 }
        compose.runOnUiThread {
            vm.preview.seekTo(seekUs)
            select?.let { (k, id) -> vm.select(k, id) }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.waitForIdle()
        return vm
    }

    private fun shot(vm: EditorViewModel?, name: String) {
        compose.mainClock.advanceTimeBy(800)
        vm?.let { compose.runOnUiThread { it.preview.clearError() } }
        compose.waitForIdle()
        captureScreenRoboImage(File(out, name).path)
    }

    private fun open(vararg labels: String) = labels.forEach {
        compose.onNodeWithText(it).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    @Test fun a_projectListWithCrashCard() {
        File(app.filesDir, "last-crash.txt").writeText("Video Editor crash report\n(sample)")
        val now = System.currentTimeMillis()
        val projects = listOf(project(), Project(id = "2", name = "Birthday reel", createdAtMs = 0, updatedAtMs = now - 86_400_000, canvas = ProjectCanvas(AspectRatio.PORTRAIT_9_16)))
        compose.setContent {
            AppTheme {
                LibraryScreen(
                    projects = projects, templates = emptyList(), damaged = listOf("old-project"),
                    onCreate = {}, onCreateFromTemplate = { _, _ -> }, onDeleteTemplate = {}, onOpen = {},
                    onRename = { _, _ -> }, onDuplicate = {}, onDelete = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        shot(null, "a-crash-report.png")
    }

    @Test fun b_timelineWithEffectsWaveformsAndMarkers() = shot(editor(seekUs = 3 * s), "b-timeline.png")

    @Test fun c_effectsLibraryWithPreviews() {
        val vm = editor(select = SelectionKind.EFFECT to "e1")
        compose.runOnUiThread {
            vm._fxPreviews.value = VideoFx.entries.associateWith { fx ->
                javaClass.classLoader!!.getResourceAsStream("screens/fx/${fx.name}.png")!!.use { BitmapFactory.decodeStream(it).asImageBitmap() }
            }
        }
        open("Replace")
        shot(vm, "c-effects-library.png")
    }

    @Test fun d_clipAnimations() {
        val vm = editor(seekUs = 1 * s, select = SelectionKind.MAIN to "c1")
        open("Look", "Animation")
        shot(vm, "d-clip-animations.png")
    }

    @Test fun e_speedRamps() {
        val vm = editor(seekUs = 6 * s, select = SelectionKind.MAIN to "c2")
        open("Speed")
        shot(vm, "e-speed-ramps.png")
    }

    @Test fun f_textStyles() {
        val vm = editor(seekUs = 1 * s, select = SelectionKind.TEXT to "t1")
        open("Styles")
        shot(vm, "f-text-styles.png")
    }

    @Test fun g_voiceEffects() {
        val vm = editor(seekUs = 6 * s, select = SelectionKind.MAIN to "c2")
        open("Audio", "Sound fx")
        shot(vm, "g-voice-effects.png")
    }

    @Test fun h_exportPresets() {
        val vm = editor()
        open("Export", "TikTok, Reels, Shorts")
        shot(vm, "h-export-presets.png")
    }

    @Test fun i_beatSync() {
        val vm = editor(seekUs = 4 * s, select = SelectionKind.AUDIO to "m1")
        open("Beats")
        shot(vm, "i-beat-sync.png")
    }

    @Test fun j_transitions() {
        val vm = editor(seekUs = 4 * s)
        open("Effects", "Transitions")
        compose.onNodeWithText("Motion").performClick()
        shot(vm, "j-transitions.png")
    }
}
