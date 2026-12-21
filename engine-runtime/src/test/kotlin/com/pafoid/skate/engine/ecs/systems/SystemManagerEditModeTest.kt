package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SystemManagerEditModeTest {

    private open class Counting(
        override val phase: SystemPhase,
        private val tool: Boolean,
        private val log: MutableList<String>? = null,
    ) : System() {
        override val runsInEditMode get() = tool
        var calls = 0
        private fun hit() {
            calls++
            log?.add(displayName)
        }
        override fun update(dt: Float) = hit()
        override fun fixedUpdate(fixedDt: Float) = hit()
        override fun render(alpha: Float) = hit()
    }

    private val phases = listOf(
        SystemPhase.PRE_UPDATE,
        SystemPhase.FIXED_UPDATE,
        SystemPhase.UPDATE,
        SystemPhase.LATE_UPDATE,
        SystemPhase.RENDER,
    )
    private val playOnly = phases.map { Counting(it, tool = false) }
    private val editor = phases.map { Counting(it, tool = true) }
    private val scene = Scene("S")
    private val manager = SystemManager().apply {
        (playOnly + editor).forEach { addSystem(it) }
        start()
        loadScene(scene)
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f); manager.render() }

    @Test
    fun RunsInEditMode_DefaultsToFalse() {
        assertFalse(object : System() {}.runsInEditMode)
    }

    @Test
    fun EditMode_RunsOnlyOptedInSystems_InEveryPhase() {
        assertTrue(manager.isEditMode)
        frames(3)
        playOnly.forEach { assertEquals(0, it.calls, "${it.phase} play-only system ran in edit mode") }
        editor.forEach { assertTrue(it.calls >= 2, "${it.phase} opted-in system ran ${it.calls} times in edit mode") }
    }

    @Test
    fun Play_RunsEverySystem_AndStopReturnsToEditMode() {
        scene.isRunning = true
        assertFalse(manager.isEditMode)
        frames(3)
        (playOnly + editor).forEach { assertTrue(it.calls >= 2, "${it.phase} ran ${it.calls} times in Play") }

        scene.isRunning = false
        val stopped = playOnly.map { it.calls }
        frames(3)
        assertEquals(stopped, playOnly.map { it.calls }, "play-only systems stop with Play")
        assertTrue(editor.all { it.calls >= 4 })
    }

    @Test
    fun NoSceneLoaded_EverySystemRuns() {
        val system = Counting(SystemPhase.UPDATE, tool = false)
        val empty = SystemManager().apply { addSystem(system) }
        assertFalse(empty.isEditMode)
        empty.update(1f / 60f)
        assertEquals(1, system.calls)
    }

    @Test
    fun EditMode_KeepsTheExecutionOrderOfOptedInSystems() {
        val log = mutableListOf<String>()
        class A : Counting(SystemPhase.UPDATE, tool = true, log)
        class B : Counting(SystemPhase.UPDATE, tool = false, log)
        class C : Counting(SystemPhase.UPDATE, tool = true, log) {
            override val runsAfter get() = listOf(A::class, B::class)
        }
        val m = SystemManager().apply {
            listOf(C(), B(), A()).forEach { addSystem(it) }
            loadScene(Scene("Edit"))
        }
        m.update(0f)
        assertEquals(listOf("A", "C"), log)
        val expected = m.executionOrder.filter { it.runsInEditMode }.map { it.displayName }
        assertEquals(expected, log)
    }

    @Test
    fun EngineSystems_EditModeClassification() {
        val events = EventSystem()
        val editor = listOf(
            TransformSystem(),
            AnimationSystem(),
            IkSetupSystem(),
            PhysicsSystem(mockk(relaxed = true), null, mockk(relaxed = true)),
            ParticleSystem(),
            EnvironmentSystem(),
            EnvironmentClockSystem(),
            DayNightCycleSystem(),
            CameraManager(events),
            CameraControlSystem { mockk(relaxed = true) },
            FlickRestoreSystem(),
            UiLayoutSystem({ mockk(relaxed = true) }),
            UiInputSystem { mockk(relaxed = true) },
            ScriptingSystem(),
        )
        val play = listOf(
            GameObjectManager(),
            CharacterMotionSystem(),
            CharacterAnimationSystem(),
            FlickSystem(),
            MountFollowSystem(),
            RagdollSystem(),
            RespawnSystem(),
        )
        editor.forEach { assertTrue(it.runsInEditMode, "${it.displayName} must run in the editor") }
        play.forEach { assertFalse(it.runsInEditMode, "${it.displayName} is play-only") }
    }
}
