package com.pafoid.skate.engine.gameplay.skate.prefabs
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.prefab.Floor
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PrefabGeometryTest {

    @Test
    fun Prefab_SkateboardPhysicsIsUnscaledAndCentred() {
        val board = Skateboard(`3dModel`())
        val box = board.requireComponent<BoxCollider3D>()
        val visual = board.children.single { it.name == "Skateboard Model" }

        assertEquals(1f, board.requireComponent<Transform>().scale.x, 0f)
        assertEquals(0.1f, box.halfExtents.x, 1e-4f)
        assertEquals(0.38f, box.halfExtents.z, 1e-4f)
        assertEquals(0f, box.offset.length(), 0f)
        assertEquals(-box.halfExtents.y, visual.requireComponent<Transform>().translation.y, 1e-4f)
        assertEquals(1f, visual.requireComponent<Transform>().scale.x, 0f)
    }

    @Test
    fun Prefab_FloorTopSurfaceIsAtGroundLevel() {
        val floor = Floor("Floor", `3dModel`(), Material())
        val t = floor.requireComponent<Transform>()
        assertEquals(0f, t.translation.y + t.scale.y, 1e-4f)
    }

    @Test
    fun Prefab_SkaterFacesBoardNoseAndBoardIsAheadOnGround() {
        val model = `3dModel`(skeleton = com.pafoid.skate.engine.assets.data.models.animations.Skeleton(com.pafoid.skate.engine.assets.data.models.animations.Bone(0, "root"), 1))
        val skater = Skater("Skater", model)
        val board = Skateboard(`3dModel`())
        val yaw = Math.toRadians(skater.transform.rotation.y.toDouble()).toFloat()
        val forward = com.pafoid.skate.engine.gameplay.MotionMath.directionOfYaw(yaw)
        val toBoard = Vector3f(board.requireComponent<Transform>().translation)
            .sub(skater.transform.translation).apply { y = 0f }.normalize()

        assertEquals(1f, forward.dot(toBoard), 1e-4f)
        assertEquals(0f, board.requireComponent<Transform>().rotation.y, 0f)
        val box = board.requireComponent<BoxCollider3D>()
        assertEquals(board.requireComponent<Transform>().translation.y, box.halfExtents.y + 0.01f, 0.02f)
    }
}
