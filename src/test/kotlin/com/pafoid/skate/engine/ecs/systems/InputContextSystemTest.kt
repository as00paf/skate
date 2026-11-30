package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.ProjectContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** INP-15: an [InputContextComponent] holds its context while its object is enabled and the scene plays. */
class InputContextSystemTest {
    private val stack = InputContextStack()
    private val project = ProjectContext("menu", priority = 250, blocking = ContextBlocking.ALL)
    private val system = InputContextSystem(stack) { if (it == "menu") project else null }
    private val scene = Scene("Level").also { it.isRunning = true }

    private fun spawn(id: String): Pair<GameObject, InputContextComponent> {
        val c = InputContextComponent(id)
        val go = GameObject("Ctx").addComponent(c)
        scene.children.add(go)
        return go to c
    }

    private fun held(id: String) = stack.entries().firstOrNull { it.context == InputContext(id) }

    private fun start() { system.init(scene); system.update(0.016f) }

    @Test
    fun InputContext_HeldWhileObjectEnabled() {
        val (go, _) = spawn("menu")
        start()
        val e = held("menu")!!
        assertEquals(250, e.priority)
        go.isEnabled = false
        system.update(0.016f)
        assertFalse(held("menu") != null)
        go.isEnabled = true
        system.update(0.016f)
        assertTrue(held("menu") != null)
    }

    @Test
    fun InputContext_ComponentDisabledOrRemovedPops() {
        val (go, c) = spawn("hud")
        start()
        assertTrue(held("hud") != null)
        c.enabled = false
        system.update(0.016f)
        assertFalse(held("hud") != null)
        c.enabled = true
        system.update(0.016f)
        scene.removeChild(go)
        system.update(0.016f)
        assertFalse(held("hud") != null)
    }

    @Test
    fun InputContext_ReleasedWhenPlayStopsAndChangedIdSwaps() {
        val (_, c) = spawn("hud")
        start()
        c.contextId = "other"
        system.update(0.016f)
        assertFalse(held("hud") != null)
        assertTrue(held("other") != null)
        scene.isRunning = false
        system.update(0.016f)
        assertFalse(held("other") != null)
    }
}
