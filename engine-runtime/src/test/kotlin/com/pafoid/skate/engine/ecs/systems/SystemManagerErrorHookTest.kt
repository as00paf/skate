package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SystemManagerErrorHookTest {

    private data class Report(val system: System, val stage: SystemStage, val message: String?)

    private class Throwing(private val failIn: SystemStage?) : System() {
        var updates = 0
        var destroyed = false
        override fun init(scene: Scene) {
            super.init(scene)
            if (failIn == SystemStage.INIT) error("init boom")
        }
        override fun update(dt: Float) {
            updates++
            if (failIn == SystemStage.UPDATE) error("update boom")
        }
        override fun destroy() {
            destroyed = true
            if (failIn == SystemStage.DESTROY) error("destroy boom")
        }
    }

    private val order = mutableListOf<String>()

    private class First(private val log: MutableList<String>) : System() {
        override val runsAfter get() = listOf(Second::class)
        override fun update(dt: Float) { log += "first" }
    }

    private class Second(private val log: MutableList<String>) : System() {
        override fun update(dt: Float) { log += "second" }
    }

    private val reports = mutableListOf<Report>()
    private val disable = SystemErrorHandler { system, stage, error ->
        reports += Report(system, stage, error.message)
        SystemErrorAction.DISABLE
    }

    private fun manager(vararg systems: System, handler: SystemErrorHandler? = disable) = SystemManager().apply {
        systems.forEach { addSystem(it, onError = handler) }
        start()
        loadScene(Scene("S").apply { isRunning = true })
    }

    @Test
    fun ThrowingUpdate_GoesToHandler_SystemDisabledAndSkipped() {
        val bad = Throwing(SystemStage.UPDATE)
        val manager = manager(bad)

        repeat(3) { manager.update(1f / 60f) }

        assertEquals(listOf(Report(bad, SystemStage.UPDATE, "update boom")), reports)
        assertEquals(1, bad.updates)
        assertFalse(bad.enabled)
        assertTrue(manager.isFailed(bad))
    }

    @Test
    fun ThrowingInit_Disabled_LaterStageNotCalled() {
        val bad = Throwing(SystemStage.INIT)
        val manager = manager(bad)

        manager.update(1f / 60f)

        assertEquals(listOf(SystemStage.INIT), reports.map { it.stage })
        assertEquals(0, bad.updates)
    }

    @Test
    fun ContinueAction_KeepsSystemRunning() {
        val bad = Throwing(SystemStage.UPDATE)
        val manager = manager(bad, handler = { _, _, _ -> SystemErrorAction.CONTINUE })

        repeat(3) { manager.update(1f / 60f) }

        assertEquals(3, bad.updates)
        assertTrue(bad.enabled)
        assertFalse(manager.isFailed(bad))
    }

    @Test
    fun FailedSystem_StillDestroyed_DestroyErrorReported() {
        val bad = Throwing(SystemStage.DESTROY)
        val manager = manager(bad)

        manager.destroy()

        assertTrue(bad.destroyed)
        assertEquals(listOf(SystemStage.DESTROY), reports.map { it.stage })
    }

    @Test
    fun WithoutHandler_ExceptionPropagates() {
        val bad = Throwing(SystemStage.UPDATE)
        val manager = manager(bad, handler = null)

        assertThrows<IllegalStateException> { manager.update(1f / 60f) }
        assertTrue(bad.enabled)
    }

    @Test
    fun OneFailing_OthersKeepRunning() {
        val bad = Throwing(SystemStage.UPDATE)
        val good = Second(order)
        val manager = manager(bad, good)

        repeat(2) { manager.update(1f / 60f) }

        assertEquals(listOf("second", "second"), order)
    }

    @Test
    fun HandledSystems_OrderBetweenThemselves_AndAreFoundByType() {
        val first = First(order)
        val second = Second(order)
        val manager = manager(first, second)

        manager.update(1f / 60f)

        assertEquals(listOf("second", "first"), order)
        assertSame(first, manager.getSystem<First>())
        assertSame(second, manager.getSystem<Second>())
    }

    @Test
    fun RemovedSystem_ForgetsHandlerAndFailure() {
        val bad = Throwing(SystemStage.UPDATE)
        val manager = manager(bad)
        manager.update(1f / 60f)
        assertTrue(manager.isFailed(bad))

        manager.removeSystem(bad)

        assertFalse(manager.isFailed(bad))
        bad.enabled = true
        manager.addSystem(bad)
        assertThrows<IllegalStateException> { manager.update(1f / 60f) }
    }
}
