package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootMotionTest
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class MoveClipTest {

    private fun near(expected: Vector3f, actual: Vector3f, message: String = "") =
        assertTrue(expected.distance(actual) < 1e-3f, "$message: expected $expected, was $actual")

    private val skeleton = RootMotionTest.skeleton()
    private val hips = RootBone.resolve(skeleton).orFail()

    /** 1 s: the hips go 0.3 m sideways, 1 m up and 2 m forward; a "top" window over the second half. */
    private fun climb(name: String = "parkour_climb", channels: Boolean = true) = Animation(
        name,
        if (channels) listOf(AnimationChannel(RootMotionTest.vec3(0f, 0f, 0f, 0.3f, 1f, 2f), "Hips", AnimationPath.TRANSLATION)) else emptyList(),
        1f, name, warpWindows = listOf(WarpWindow("top", 0.5f, 1f, horizontal = true, vertical = true)),
    )

    @Test
    fun `a clip's root movement is the move's path, forward and up only, with its windows`() {
        val clip = MoveClips.fromAnimation(climb(), hips).orFail()
        assertEquals(1f, clip.duration)
        near(Vector3f(0f, 0.5f, 1f), clip.at(0.5f), "halfway")
        near(Vector3f(0f, 1f, 2f), clip.travel, "the sideways sway is not the body's")
        assertEquals(listOf("top"), clip.windows.map { it.name })
        assertEquals(0.3f, MoveClips.fromAnimation(climb(), hips, planar = false).orFail().travel.x, 1e-4f)
        near(
            Vector3f(0f, 0.5f, 1f),
            MoveClips.fromAnimation(climb(), hips, scale = 0.5f).orFail().travel,
            "scaled to metres",
        )
        assertNull(MoveClips.fromAnimation(climb(channels = false), hips), "a clip that does not move the hips has no path")
    }

    @Test
    fun `a loop goes on past its end, a cycle at a time`() {
        val up = MoveClips.WALL_UP
        assertEquals(1.15f, up.travel.y, 1e-4f)
        assertEquals(0.575f, up.at(1f).y, 1e-3f)
        assertEquals(2.3f + 0.575f, up.at(5f).y, 1e-3f, "two cycles and a half")
        near(MoveClips.STEP_UP.travel, MoveClips.STEP_UP.at(10f), "a one-shot stops at its end")
    }

    @Test
    fun `placed at the feet, turned to the heading, and warped onto the window's target`() {
        val clip = MoveClips.STEP_UP
        val feet = Vector3f(1f, 0f, 0f)
        val east = (PI / 2).toFloat()
        val placed = clip.placed(feet, east)
        assertEquals(1f + clip.travel.z, placed.last().position.x, 1e-4f, "facing +X, forward is +X")
        assertEquals(clip.travel.y, placed.last().position.y, 1e-4f)
        assertEquals(0f, placed.last().position.z, 1e-4f)

        val top = clip.window(MoveClips.TOP).orFail()
        val target = Vector3f(1.7f, 0.4f, 0f)
        val warped = clip.warped(feet, east, mapOf(MoveClips.TOP to target), ClimbTuning().limits)
        assertTrue(ClipMove(warped, clip.duration, Vector3f()).at(top.end).distance(target) < 0.02f, "ends the window on the target")
        near(feet, warped.first().position, "starts where the feet are")
    }

    @Test
    fun `a clip without a move's windows takes the built-in ones, scaled to its length, and the height is held after them`() {
        val bare = MoveClips.keyed("bare", 2.8f, listOf(0f to Vector3f(), 1f to Vector3f(0f, 0.5f, 1f)))
        val filled = bare.withWindowsOf(MoveClips.STEP_UP)
        val top = filled.window(MoveClips.TOP).orFail()
        val builtIn = MoveClips.STEP_UP.window(MoveClips.TOP).orFail()
        assertEquals(builtIn.start * 2f, top.start, 1e-4f)
        assertEquals(builtIn.end * 2f, top.end, 1e-4f)
        assertTrue(filled.withWindowsOf(MoveClips.STEP_UP) === filled, "nothing missing: the same clip")

        val sinking = MoveClips.keyed("sink", 1f, listOf(0f to Vector3f(), 0.5f to Vector3f(0f, 2f, 1f), 1f to Vector3f(0f, 1.8f, 1.2f)),
            listOf(WarpWindow(MoveClips.TOP, 0f, 0.5f)))
        val pinned = ClimbPlanner.pinAfterWindows(sinking.path, sinking)
        assertEquals(2f, pinned.last().position.y, 1e-4f, "the hips settling does not sink the feet")
        assertEquals(1.2f, pinned.last().position.z, 1e-4f, "it still moves on")
    }

    @Test
    fun `the clip source finds the Animator's clip by name, once loaded`() {
        val clips = mutableListOf(climb("walking"), climb("parkour_step_up", channels = false))
        var root: RootBone? = hips
        val source = AnimationClipSource({ clips }, { root }, { 1f })
        assertNull(source.clip("step_up", false), "not loaded yet")
        clips[1] = climb("parkour_step_up")
        assertNotNull(source.clip("STEP_UP", false), "as Animator.play matches: case ignored")
        near(Vector3f(0f, 1f, 2f), source.clip("step_up", false).orFail().travel)
        assertTrue(source.clip("ladder", true) == null, "no such clip")
        root = null
        assertNull(source.clip("step_up", false), "no root bone")
    }

    @Test
    fun `the step stops asking once it has a clip, and keeps asking while it is missing`() {
        val c = com.pafoid.skate.engine.ecs.components.TraversalComponent()
        var asks = 0
        var ready = false
        c.clipSource = MoveClipSource { _, _ -> asks++; if (ready) MoveClips.STEP_UP else null }
        val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
        world.box("Wall", Vector3f(-1.5f, 0f, 1f), Vector3f(1.5f, 4f, 2f)).addComponent(com.pafoid.skate.engine.ecs.components.ClimbableComponent())
        val step = TraversalStep(world)
        val b = SlidingBody(Vector3f(0f, 0f, 0.5f), Vector3f())
        fun frame() = step.update(c, b, TraversalInput(Vector3f(0f, 0f, 1f), 0f, grounded = !b.kinematic, jumpPressed = true, move = Vector3f(0f, 0f, 1f)), 1f / 60f)
        frame()
        repeat(3) { frame() }
        val before = asks
        assertTrue(before >= 3, "missing: asked again each frame ($asks)")
        ready = true
        repeat(3) { frame() }
        val after = asks
        repeat(3) { frame() }
        assertEquals(after, asks, "found: cached")
    }
}
