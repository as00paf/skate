package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MeshTrailGroundTest {
    private val slope = MeshPart(
        vertices = floatArrayOf(-6f, 0f, -6f, 6f, 6f, -6f, 6f, 6f, 6f, -6f, 0f, 6f, -6f, -1f, -6f, 6f, -1f, 6f),
        indices = intArrayOf(0, 1, 2, 0, 2, 3, 4, 5, 3, 0, 4, 3),
    )
    private val ground = MeshTrailGround()

    private fun Scene.piece(at: Vector3f, asks: Boolean = true): Transform {
        val transform = Transform(at)
        transform.worldMatrix.identity().translate(at)
        val render = RenderComponent(`3dModel`(mesh = listOf(slope)), Material(surface = "snow"), receiveTrails = asks)
        addChild(GameObject("Piece").addComponent(transform).addComponent(render))
        return transform
    }

    @Test
    fun Height_IsTheTopOfTheMeshesThatAsk_AndNothingBeside() {
        val scene = Scene("Run")
        scene.piece(Vector3f(0f, 1f, 0f))
        scene.piece(Vector3f(0f, 50f, 0f), asks = false)
        ground.update(scene)
        for (x in listOf(-6f, -4f, 0f, 3.4f, 6f)) {
            assertEquals(1f + (x + 6f) / 2f, ground.heightAt(x, 1f) ?: Float.NaN, 1e-4f, "at $x")
        }
        assertNull(ground.heightAt(7f, 1f))
    }

    @Test
    fun Height_FollowsAPieceThatIsMoved() {
        val scene = Scene("Run")
        val piece = scene.piece(Vector3f())
        ground.update(scene)
        assertEquals(3f, ground.heightAt(0f, 0f) ?: Float.NaN, 1e-4f)

        piece.worldMatrix.identity().translate(0f, 10f, 0f)
        ground.update(scene)
        assertEquals(13f, ground.heightAt(0f, 0f) ?: Float.NaN, 1e-4f)
    }
}
