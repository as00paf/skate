package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.utils.Ray
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlacementMathTest {
    private val down = Vector3f(0f, -1f, 0f)

    @Test
    fun PathSpread_PlacesByLength_NotByPoint() {
        val spots = PathSpread.positions(listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 9f)), 3)
        val expected = listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 4f), Vector3f(1f, 0f, 9f))
        assertEquals(expected, spots.map { it.position })
        assertEquals(Vector3f(0f, 0f, 1f), spots[1].direction)
    }

    @Test
    fun PathSpread_EdgeCases() {
        assertTrue(PathSpread.positions(listOf(Vector3f()), 3).isEmpty())
        assertTrue(PathSpread.positions(listOf(Vector3f(), Vector3f(1f)), 0).isEmpty())
        val single = PathSpread.positions(listOf(Vector3f(), Vector3f(4f, 0f, 0f)), 1)
        assertEquals(listOf(Vector3f()), single.map { it.position })
        val same = PathSpread.positions(listOf(Vector3f(2f), Vector3f(2f)), 2)
        assertEquals(listOf(Vector3f(2f), Vector3f(2f)), same.map { it.position })
        assertEquals(Vector3f(), same[0].direction)
    }

    @Test
    fun RayMesh_HitsIndexedAndUnindexedTriangles_FromEitherSide() {
        val quad = floatArrayOf(-1f, 0f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, -1f, 0f, 1f)
        val indexed = MeshPart(vertices = quad, indices = intArrayOf(0, 1, 2, 0, 2, 3))
        assertEquals(5f, SurfaceProbe.rayMesh(Vector3f(0.5f, 5f, 0.5f), down, indexed), 1e-5f)
        assertEquals(5f, SurfaceProbe.rayMesh(Vector3f(-0.5f, 5f, 0.5f), down, indexed), 1e-5f)
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayMesh(Vector3f(3f, 5f, 0f), down, indexed))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayMesh(Vector3f(0f, -1f, 0f), down, indexed), "below the face")

        val soup = MeshPart(vertices = floatArrayOf(-1f, 2f, -1f, -1f, 2f, 1f, 1f, 2f, 0f))
        assertEquals(1f, SurfaceProbe.rayMesh(Vector3f(0f, 3f, 0f), down, soup), 1e-5f)
    }

    private fun box(at: Vector3f) = GameObject("Box").addComponent(Transform(at))
        .addComponent(BoxCollider3D(Vector3f(1f, 1f, 1f)))

    @Test
    fun PointerPlace_IsTheFirstSurfaceSeen_ThenTheGround_ThenAPointAhead() {
        val scene = Scene("S").apply {
            addChild(box(Vector3f(0f, 3f, 0f)))
            addChild(box(Vector3f(0f, 20f, 0f)))
        }
        fun under(x: Float, direction: Vector3f = down) =
            PointerPlace.under(Ray(Vector3f(x, 10f, 0f), direction), scene, projectSeed = 0L)

        assertEquals(Vector3f(0f, 4f, 0f), under(0f), "the top of the box, not the ground below it")
        assertEquals(Vector3f(5f, 0f, 0f), under(5f), "the ground")
        assertEquals(Vector3f(5f, 20f, 0f), under(5f, Vector3f(0f, 1f, 0f)), "the sky: 10 m ahead")
        val inside = PointerPlace.under(Ray(Vector3f(0f, 3f, 0f), down), scene, projectSeed = 0L)
        assertEquals(Vector3f(), inside, "a box around the camera is not a surface")
        val flat = PointerPlace.under(Ray(Vector3f(2f, 3f, 500f), Vector3f(0f, 0f, -1f)), Scene("2D"), 0L, flat = true)
        assertEquals(Vector3f(2f, 3f, 0f), flat)
    }

    @Test
    fun PointerPlace_FollowsATerrain() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 16, recipe = TerrainPreset.ROLLING_HILLS.recipe())
        val scene = Scene("S").apply { addChild(GameObject("Ground").addComponent(Transform()).addComponent(terrain)) }
        val ray = Ray(Vector3f(3f, 60f, 4f), Vector3f(0.2f, -1f, 0.1f).normalize())
        val at = PointerPlace.under(ray, scene, projectSeed = 7L)
        val ground = SurfaceProbe(scene, projectSeed = 7L).below(at.x, 100f, at.z).orFail()
        assertEquals(ground, at.y, 0.01f)
        assertTrue(ray.distanceToPoint(at) < 0.01f)
    }

    @Test
    fun RayBox_EntersFromAbove_AndStartsInside() {
        val lo = Vector3f(-1f, -1f, -1f)
        val hi = Vector3f(1f, 1f, 1f)
        assertEquals(4f, SurfaceProbe.rayBox(Vector3f(0f, 5f, 0f), down, lo, hi), 1e-6f)
        assertEquals(0f, SurfaceProbe.rayBox(Vector3f(0f, 0f, 0f), down, lo, hi))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayBox(Vector3f(2f, 5f, 0f), down, lo, hi))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayBox(Vector3f(0f, -3f, 0f), down, lo, hi))
    }
}
