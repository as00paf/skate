package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-70: what the follow camera learns of a swimming target. */
class FollowTargetSwimTest {

    private val go = GameObject("Skater").addComponent(Transform()).addComponent(SwimComponent())
    private fun state(s: SwimState) = go.getComponent<SwimComponent>()!!.also { it.state = s }

    @Test
    fun NotSwimming_IsAWalker() {
        val t = followTarget(go)
        assertFalse(t.swimming)
        assertFalse(t.underwater)
        assertNull(t.headOut)
    }

    @Test
    fun AtTheSurface_HeadOut_UnderwaterAndDivingIn_HeadUnder() {
        for (s in listOf(SwimState.TREAD, SwimState.SURFACE_SWIM, SwimState.SURFACING)) {
            state(s)
            val t = followTarget(go)
            assertTrue(t.swimming)
            assertFalse(t.underwater, "$s")
            assertEquals(true, t.headOut, "$s")
        }
        for (s in listOf(SwimState.DIVE, SwimState.UNDER_IDLE, SwimState.UNDER_SWIM, SwimState.DIVE_IN)) {
            state(s)
            val t = followTarget(go)
            assertTrue(t.underwater, "$s")
            assertEquals(false, t.headOut, "$s")
        }
    }

    @Test
    fun ADisabledSwimComponent_IsIgnored() {
        state(SwimState.UNDER_SWIM).enabled = false
        assertFalse(followTarget(go).swimming)
    }
}
