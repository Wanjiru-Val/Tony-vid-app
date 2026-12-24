package com.tonyvid.app.engine

import com.tonyvid.core.model.TextAnimation
import com.tonyvid.core.model.TextItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAnimationTest {
    private val item = TextItem(id = "t", text = "Hello world", startUs = 1_000_000, durationUs = 3_000_000)

    @Test
    fun hiddenOutsideItsTime() {
        assertFalse(textFrameAt(item, 999_999).visible)
        assertFalse(textFrameAt(item, 4_000_000).visible)
        assertTrue(textFrameAt(item, 1_000_000).visible)
    }

    @Test
    fun fadesInAndOut() {
        assertEquals(0f, textFrameAt(item, 1_000_000).alpha, 0.001f)
        assertEquals(1f, textFrameAt(item, 2_500_000).alpha, 0.001f)
        assertTrue(textFrameAt(item, 3_970_000).alpha < 0.5f)
    }

    @Test
    fun popScalesUp() {
        val pop = item.copy(animationIn = TextAnimation.POP)
        assertTrue(textFrameAt(pop, 1_050_000).scale < 1f)
        assertEquals(1f, textFrameAt(pop, 2_000_000).scale, 0.001f)
    }

    @Test
    fun typewriterRevealsCharacters() {
        val tw = item.copy(animationIn = TextAnimation.TYPEWRITER)
        assertEquals(0, textFrameAt(tw, 1_000_000).chars)
        assertTrue(textFrameAt(tw, 1_200_000).chars in 1 until tw.text.length)
        assertEquals(tw.text.length, textFrameAt(tw, 2_000_000).chars)
    }
}
