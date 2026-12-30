package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalClimbOutTest {

    private val dt = 1f / 60f
    private val swim = SwimComponent()
    private val north = Vector3f(0f, 0f, 1f)

    /** Surface at y = 0, a bottom 3 m down, and a deck from z = 3 on whose top is [deckTop]. */
    private fun pool(deckTop: Float): Pair<BoxWorld, Any> {
        val world = BoxWorld()
        world.box("Bottom", Vector3f(-10f, -4f, -10f), Vector3f(10f, -3f, 3f))
        val deck = world.box("Deck", Vector3f(-10f, -4f, 3f), Vector3f(10f, deckTop, 12f))
        return world to deck
    }

    /** 0.4 m from the deck, the head [SwimComponent.surfaceHeadHeight] out of the water. */
    private fun treader() = SlidingBody(Vector3f(0f, swim.surfaceHeadHeight - swim.bodyHeight, 2.6f), Vector3f())

    private fun input() = TraversalInput(north, 0f, grounded = false, jumpPressed = true)

    @Test
    fun JumpAtAReachableEdge_ClimbsOut_OntoTheDeck() {
        val (world, deck) = pool(deckTop = 0.3f)
        val step = TraversalStep(world)
        val c = TraversalComponent()
        val b = treader()
        val event = step.climbOut(c, b, input(), swim.climbOutMinHeight, swim.climbOutMaxHeight)
        assertEquals(TraversalEvent.STARTED, event, "refusal ${c.lastLedgeRefusal}")
        assertEquals(TraversalState.CLIMB_UP, c.state, "straight into the mantle, no hang")
        assertEquals(deck, c.hold.orFail().obstacle)
        assertTrue(b.kinematic)
        var frames = 0
        while (c.active && frames++ < 600) {
            step.update(c, b, input().copy(jumpPressed = false), dt)
            b.integrate(dt)
        }
        assertFalse(c.active, "the climb ends")
        assertEquals(0.3f, b.position.y, 0.05f, "standing on the deck")
        assertTrue(b.position.z > 3f, "past the edge")
    }

    @Test
    fun AMovedBody_KeepsTheSpeedOfThePath_WhereverThePhysicsLeftIt() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 0.05f), Vector3f())
        c.placedFeet = Vector3f(0f, 0f, 0f)
        TraversalStep(BoxWorld()).moveTo(c, b, Vector3f(0f, 0f, 0.05f), dt)
        assertEquals(3f, b.velocity.z, 1e-3f, "it is there already, and must not stop")
    }

    @Test
    fun ASmallSwimmerTouchingTheEdge_ClimbsOut_ThoughTheDeckIsAtItsVaultHeight() {
        val small = SwimComponent(bodyHeight = 1f)
        val (world, _) = pool(deckTop = 0.3f)
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, small.surfaceHeadHeight - small.bodyHeight, 2.8f), Vector3f())
        val event = TraversalStep(world).climbOut(c, b, input(), small.climbOutMinHeight, small.climbOutMaxHeight)
        assertEquals(TraversalEvent.STARTED, event, "refusal ${c.lastLedgeRefusal}")
    }

    @Test
    fun JumpAtAnUnreachableEdge_DoesNotClimb() {
        val (world, _) = pool(deckTop = swim.climbOutHeight + 0.5f)
        val step = TraversalStep(world)
        val c = TraversalComponent()
        val b = treader()
        assertEquals(TraversalEvent.NONE, step.climbOut(c, b, input(), swim.climbOutMinHeight, swim.climbOutMaxHeight))
        assertFalse(c.active)
        assertFalse(b.kinematic)
    }

    @Test
    fun NoEdge_ClimbOutOff_OrAMoveAlreadyPlaying_DoesNotClimb() {
        val step = TraversalStep(BoxWorld().apply { box("Bottom", Vector3f(-10f, -4f, -10f), Vector3f(10f, -3f, 10f)) })
        assertEquals(TraversalEvent.NONE, step.climbOut(TraversalComponent(), treader(), input(), swim.climbOutMinHeight, swim.climbOutMaxHeight))
        val (world, _) = pool(deckTop = 0.3f)
        val deckStep = TraversalStep(world)
        assertEquals(TraversalEvent.NONE, deckStep.climbOut(TraversalComponent(climbOut = false), treader(), input(), swim.climbOutMinHeight, swim.climbOutMaxHeight))
        val busy = TraversalComponent().apply { state = TraversalState.HANG }
        assertEquals(TraversalEvent.NONE, deckStep.climbOut(busy, treader(), input(), swim.climbOutMinHeight, swim.climbOutMaxHeight))
    }

    @Test
    fun ClimbingOut_WorksWithLedgesOff() {
        val (world, _) = pool(deckTop = 0.3f)
        val c = TraversalComponent(vault = false, ledge = false, stepUp = false, wallRun = false, climb = false)
        assertEquals(TraversalEvent.STARTED, TraversalStep(world).climbOut(c, treader(), input(), swim.climbOutMinHeight, swim.climbOutMaxHeight))
    }

    @Test
    fun TheReach_IsAboutTheWaterline_UpToClimbOutHeightAboveIt() {
        val waterline = swim.bodyHeight - swim.surfaceHeadHeight
        assertEquals(waterline - SwimComponent.CLIMB_OUT_BELOW_WATER, swim.climbOutMinHeight, 1e-5f)
        assertEquals(waterline + swim.climbOutHeight, swim.climbOutMaxHeight, 1e-5f)
    }
}
