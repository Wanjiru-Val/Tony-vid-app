package com.tonyvid.app.engine

import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.EffectItem
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.Transition
import com.tonyvid.core.model.TransitionType
import com.tonyvid.core.model.VideoFx
import com.tonyvid.core.model.addClips
import com.tonyvid.core.model.setTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FxPlanTest {
    private val s = 1_000_000L
    private val base = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0).addClips(
        listOf(
            Clip(id = "a", mediaUri = "a", mediaType = MediaType.VIDEO, sourceDurationUs = 4 * s),
            Clip(id = "b", mediaUri = "b", mediaType = MediaType.VIDEO, sourceDurationUs = 4 * s),
        ),
    )

    @Test
    fun effectRunsOnlyInItsRangeWithSoftEdges() {
        val plan = FxPlan(base.copy(effects = listOf(EffectItem("e", VideoFx.GLITCH, startUs = 1 * s, durationUs = 2 * s, intensity = 0.8f))))
        assertTrue(plan.statesAt(500_000).isEmpty())
        assertEquals(0.8f, plan.statesAt(2 * s).single().amount, 0.001f)
        assertTrue(plan.statesAt(1 * s + 50_000).single().amount < 0.8f)
        assertEquals(VideoFx.GLITCH.ordinal, plan.statesAt(2 * s).single().program)
        assertTrue(plan.statesAt(3 * s).isEmpty())
    }

    @Test
    fun glitchTransitionPeaksAtTheCut() {
        val p = base.setTransition("a", Transition(TransitionType.COLOUR_SPLIT, 600_000))!!
        val plan = FxPlan(p)
        assertEquals(1f, plan.statesAt(4 * s).single().amount, 0.001f)
        assertTrue(plan.statesAt(4 * s - 400_000).isEmpty())
    }

    @Test
    fun atMostTwoAtOnce() {
        val effects = VideoFx.entries.take(4).mapIndexed { i, fx -> EffectItem("e$i", fx, 0, 3 * s, 0.2f + i * 0.2f) }
        val states = FxPlan(base.copy(effects = effects)).statesAt(1 * s)
        assertEquals(2, states.size)
        assertTrue(states[0].amount >= states[1].amount)
    }

    @Test
    fun dipTransitionsAreNotInTheEffectsPass() {
        val p = base.setTransition("a", Transition(TransitionType.DIP_BLACK))!!
        assertTrue(FxPlan(p).isEmpty)
    }
}
