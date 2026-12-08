package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.components.DestructibleInspectorModel.FractureStatus
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** PHY-29f: the Destructible inspector's fracture status and "Break now" preview clock. */
class DestructibleInspectorModelTest {
    private val hull = listOf(-0.1f, 0.1f).flatMap { x -> listOf(-0.1f, 0.1f).flatMap { y -> listOf(-0.1f, 0.1f).map { z -> Vector3f(x, y, z) } } }
    private val data = FractureData(
        pieces = listOf(
            FracturePiece("a", 0, hull, Vector3f(), 1f, anchored = true),
            FracturePiece("b", 1, hull, Vector3f(), 1f, persistent = true),
            FracturePiece("c", 2, hull, Vector3f(), 1f),
        ),
    )
    private val assets = mapOf("crate.skfracture" to data, "empty.skfracture" to FractureData())

    private fun status(c: DestructibleComponent) = DestructibleInspectorModel.status(c, { assets[it] }, { "unreadable $it" })

    @Test
    fun Status_SaysWhereThePiecesComeFrom() {
        assertEquals(FractureStatus.NotShatter, status(DestructibleComponent(mode = DestructionMode.REMOVE, fracture = "crate.skfracture")))
        assertEquals(FractureStatus.Runtime, status(DestructibleComponent()))
        assertEquals(FractureStatus.Runtime, status(DestructibleComponent(fracture = "crate.skfracture", fractureSource = FractureSource.RUNTIME)))
        assertEquals(FractureStatus.Missing("unreadable gone.skfracture"), status(DestructibleComponent(fracture = "gone.skfracture")))
        assertEquals(FractureStatus.Missing("unreadable empty.skfracture"), status(DestructibleComponent(fracture = "empty.skfracture")))
        val ready = status(DestructibleComponent(fracture = "crate.skfracture")) as FractureStatus.Ready
        assertEquals(Triple(3, 1, 1), Triple(ready.pieces, ready.anchored, ready.persistent))
    }

    @Test
    fun PreviewClock_RunsWhileHeld_StartsOverOnTheNextPress() {
        val clock = DestructibleInspectorModel.PreviewClock()
        val c = DestructibleComponent()
        val other = DestructibleComponent()

        assertNull(clock.update(c, held = false, now = 1.0))
        assertEquals(0f, clock.update(c, held = true, now = 2.0))
        assertEquals(0.5f, clock.update(c, held = true, now = 2.5)!!, 1e-6f)
        assertNull(clock.update(c, held = false, now = 3.0))
        assertEquals(0f, clock.update(c, held = true, now = 10.0), "a new press starts at 0")
        assertEquals(0f, clock.update(other, held = true, now = 10.2), "another prop's button starts its own preview")
    }

    @Test
    fun Preview_UsesThePropWorldPoseAndItsSceneGravity() {
        val scene = Scene().apply { addComponent(ScenePhysicsComponent().apply { gravity.set(0f, -2f, 0f) }) }
        val c = DestructibleComponent(fracture = "crate.skfracture", breakImpulse = 0f)
        val go = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(5f, 0f, 0f)))
            addComponent(c)
        }
        scene.addChild(go)

        val preview = DestructibleInspectorModel.preview(go, c, data)

        // No push: piece c only falls, ½·2·1² = 1 m in 1 s, from the prop's position
        assertEquals(Vector3f(5f, -1f, 0f), preview.center(2, 1f))
    }
}
