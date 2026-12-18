package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test

class PlacementToolStateTest {

    @Test
    fun ArrayStep_ClampsTheCount_AndCopiesTheVectors() {
        val state = PlacementToolState()
        state.count = 0
        assertEquals(1, state.arrayStep().count)
        state.count = 5000
        assertEquals(ArrayStep.MAX_COUNT, state.arrayStep().count)

        state.offset.set(0f, 0f, -8f)
        val step = state.arrayStep()
        state.offset.set(1f)
        assertEquals(Vector3f(0f, 0f, -8f), step.offset, "a published step does not follow later edits")
        assertNotSame(state.scale, step.scale)
    }

    @Test
    fun CapturePath_TakesWorldPositions_InSelectionOrder() {
        val scene = Scene("S")
        val parent = GameObject("Parent").also { it.addComponent(Transform(Vector3f(0f, 10f, 0f))); scene.addChild(it) }
        val a = GameObject("A").also { it.addComponent(Transform(Vector3f(1f, 0f, 0f))); parent.addChild(it) }
        val b = GameObject("B").also { it.addComponent(Transform(Vector3f(5f, 0f, 0f))); scene.addChild(it) }
        val state = PlacementToolState()

        state.capturePath(listOf(b, a))

        assertEquals(listOf(Vector3f(5f, 0f, 0f), Vector3f(1f, 10f, 0f)), state.path)
        state.clearPath()
        assertEquals(emptyList<Vector3f>(), state.path)
    }
}
