package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineEditsTest {
    private val s = MICROS_PER_SECOND
    private fun video(id: String, seconds: Long) =
        Clip(id = id, mediaUri = "content://v/$id", mediaType = MediaType.VIDEO, sourceDurationUs = seconds * s)

    private val base = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0)
        .addClips(listOf(video("a", 4), video("b", 6)))

    @Test
    fun interpolationEasesBetweenKeyframes() {
        val kf = listOf(Keyframe(0, scale = 1f, easing = Easing.LINEAR), Keyframe(2 * s, scale = 2f))
        assertEquals(1.5f, interpolate(kf, 1 * s).scale, 0.001f)
        assertEquals(1f, interpolate(kf, -5).scale, 0.001f)
        assertEquals(2f, interpolate(kf, 9 * s).scale, 0.001f)
        assertEquals(0.5f, ease(Easing.EASE_IN_OUT, 0.5f), 0.001f)
    }

    @Test
    fun zoomPresetGrowsOverClip() {
        val m = Motion(MotionPreset.ZOOM_IN, strength = 1f)
        assertEquals(1f, m.transformAt(0, 4 * s).scale, 0.001f)
        assertEquals(1.4f, m.transformAt(4 * s, 4 * s).scale, 0.001f)
        assertTrue(Motion().transformAt(2 * s, 4 * s).isIdentity)
    }

    @Test
    fun lastClipCannotHaveTransition() {
        assertNull(base.setTransition("b", Transition(TransitionType.DIP_BLACK)))
        val p = base.setTransitionForAll(Transition(TransitionType.FLASH))
        assertEquals(TransitionType.FLASH, p.mainTrack.clips[0].transitionOut?.type)
        assertNull(p.mainTrack.clips[1].transitionOut)
        assertEquals(listOf(4 * s to Transition(TransitionType.FLASH)), p.cuts())
    }

    @Test
    fun slipKeepsLength() {
        val trimmed = base.trimClip("b", 1 * s, 3 * s)!!
        val slipped = trimmed.slipClip("b", 10 * s)!!.mainTrack.clips[1]
        assertEquals(4 * s, slipped.sourceStartUs)
        assertEquals(6 * s, slipped.sourceEndUs)
    }

    @Test
    fun voiceRangesMerge() {
        fun voice(id: String, start: Long, len: Long) =
            Clip(id = id, mediaUri = "file://$id", mediaType = MediaType.AUDIO, sourceDurationUs = len * s, startUs = start * s)
        val p = base.addVoiceClip(voice("v1", 1, 2), "t1").addVoiceClip(voice("v2", 3, 2), "t1").addVoiceClip(voice("v3", 7, 1), "t1")
        assertEquals(1, p.audioTracks.size)
        assertTrue(p.audioTracks.single().isVoice)
        assertEquals(listOf(1 * s..5 * s - 1, 7 * s until 8 * s), p.voiceRanges())
    }

    @Test
    fun markersToggle() {
        val p = base.toggleMarker(2 * s).toggleMarker(1 * s)
        assertEquals(listOf(1 * s, 2 * s), p.markers)
        assertEquals(listOf(1 * s), p.toggleMarker(2 * s + 50_000).markers)
    }
}

class OverlayEditsTest {
    private val s = MICROS_PER_SECOND

    @Test
    fun overlaysUseTheirOwnTracks() {
        val base = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0)
            .addClips(listOf(Clip(id = "v", mediaUri = "m", mediaType = MediaType.VIDEO, sourceDurationUs = 10 * s)))
        val pip = Clip(id = "o", mediaUri = "o", mediaType = MediaType.VIDEO, sourceDurationUs = 3 * s, startUs = 2 * s)
        val music = Clip(id = "a", mediaUri = "a", mediaType = MediaType.AUDIO, sourceDurationUs = 3 * s, startUs = 2 * s)
        val p = base.addOverlayClip(pip, "t1").addAudioClip(music, "t2")
        assertEquals(1, p.overlayTracks.size)
        assertEquals(1, p.audioTracks.size)
        assertEquals("o", p.findOverlayClip("o")!!.id)
        val moved = p.moveAudioClip("o", 5 * s)!!
        assertEquals(5 * s, moved.findOverlayClip("o")!!.startUs)
        val styled = p.setOverlay("o", OverlayStyle(scale = 0.3f))!!
        assertEquals(0.3f, styled.findOverlayClip("o")!!.overlay.scale)
        assertTrue(p.removeAudioClip("o")!!.overlayTracks.isEmpty())
    }
}

class EffectEditsTest {
    @Test
    fun effectsTrack() {
        val s = MICROS_PER_SECOND
        var p = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0).addEffect(EffectItem("e", VideoFx.VHS, startUs = 1 * s))
        assertTrue(p.effects.single().isActiveAt(2 * s))
        p = p.trimEffect("e", 2 * s, 2 * s)!!
        assertEquals(MIN_EFFECT_DURATION_US, p.effects.single().durationUs)
        p = p.replaceEffect("e", VideoFx.GLITCH)!!.setEffectIntensity("e", 3f)!!
        assertEquals(VideoFx.GLITCH, p.effects.single().fx)
        assertEquals(1f, p.effects.single().intensity)
        p = p.duplicateEffect("e", "e2")!!
        assertEquals(p.effects[0].endUs, p.effects[1].startUs)
        assertEquals(31, VideoFx.entries.size)
        assertEquals(16, TransitionType.entries.size)
    }
}

class ClipAnimationTest {
    private val s = MICROS_PER_SECOND

    @Test
    fun inAndOutSettleAndLeave() {
        val a = ClipAnimations(animIn = ClipAnim.SLIDE_LEFT_IN, animOut = ClipAnim.FADE_OUT)
        assertEquals(1f, a.frameAt(0, 4 * s).transform.x, 0.001f)
        assertEquals(0f, a.frameAt(1 * s, 4 * s).transform.x, 0.001f)
        assertEquals(0f, a.frameAt(2 * s, 4 * s).toBlack, 0.001f)
        assertEquals(1f, a.frameAt(4 * s, 4 * s).toBlack, 0.001f)
    }

    @Test
    fun shortClipsSplitTheTime() {
        val a = ClipAnimations(animIn = ClipAnim.FADE_IN, inUs = 2 * s, animOut = ClipAnim.FADE_OUT, outUs = 2 * s)
        // 1 s clip: in and out get half each, so the middle is clear.
        assertEquals(0f, a.frameAt(500_000, 1 * s).toBlack, 0.001f)
    }

    @Test
    fun presetsKeepWordsAndTiming() {
        val t = TextItem(id = "t", text = "Hello", startUs = 3 * s, durationUs = 2 * s)
        TextPreset.entries.forEach { p ->
            val styled = p.applyTo(t)
            assertEquals("Hello", styled.text)
            assertEquals(3 * s, styled.startUs)
            assertEquals(2 * s, styled.durationUs)
        }
    }
}

class SpeedCurveTest {
    private val s = MICROS_PER_SECOND
    private val clip = Clip(id = "c", mediaUri = "c", mediaType = MediaType.VIDEO, sourceDurationUs = 12 * s)

    @Test
    fun curveChangesLengthAndMapsTime() {
        val bullet = clip.copy(speedCurve = SpeedCurve.BULLET)
        assertTrue(bullet.durationUs != clip.durationUs)
        assertEquals(0L, bullet.sourceOffsetFor(0))
        assertTrue(kotlin.math.abs(bullet.sourceOffsetFor(bullet.durationUs) - 12 * s) < 50_000)
        // Jump cut runs 4x in the middle, so the clip gets shorter.
        assertTrue(clip.copy(speedCurve = SpeedCurve.JUMP_CUT).durationUs < clip.durationUs)
        assertEquals(1f, SpeedCurve.MONTAGE.at(0f), 0.001f)
        assertEquals(0.5f, SpeedCurve.MONTAGE.at(0.5f), 0.001f)
    }

    @Test
    fun splitWithCurveKeepsTheSourceContinuous() {
        val p = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0).addClips(listOf(clip.copy(speedCurve = SpeedCurve.RAMP_UP)))
        val half = p.durationUs / 2
        val split = p.splitAt(half, "c2")!!
        val (a, b) = split.mainTrack.clips
        assertEquals(a.sourceEndUs, b.sourceStartUs)
        assertEquals(clip.copy(speedCurve = SpeedCurve.RAMP_UP).sourceOffsetFor(half), a.sourceEndUs)
    }
}
