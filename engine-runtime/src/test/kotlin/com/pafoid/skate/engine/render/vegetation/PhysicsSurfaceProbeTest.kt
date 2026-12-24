package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhysicsSurfaceProbeTest {
    private fun body(mass: Float, type: BodyType = BodyType.Dynamic) =
        GameObject("b").addComponent(RigidBody3D(mass, type)).addComponent(BoxCollider3D())

    private val roof = body(0f)
    private val crate = body(5f)
    private val lift = body(1f, BodyType.Kinematic)
    private val player = GameObject("p").addComponent(CharacterBody3D())
    private val floor = body(0f, BodyType.Static)

    private fun hit(go: GameObject?, y: Float, ny: Float = 1f) = PhysicsHit(go, Vector3f(0f, y, 0f), Vector3f(0f, ny, 0f).normalize(), 0f)

    private val queries = mockk<ScenePhysicsQueries> {
        every { raycastAll(any(), any(), any(), any()) } returns listOf(
            hit(GameObject("ragdoll"), 9.5f).copy(part = mockk()),
            hit(crate, 9f), hit(player, 8f), hit(lift, 7f), hit(roof, 6f, ny = -1f), hit(roof, 5f), hit(floor, 0f),
        )
    }

    private fun cast(mode: SurfaceHitMode) = SurfaceHits().also { PhysicsSurfaceProbe(queries).castDown(0f, 0f, 10f, -1f, -1, mode, it) }

    @Test
    fun skipsDynamicKinematicCharactersAndDownwardHits_TopKeepsTheFirstStaticOne() {
        val top = cast(SurfaceHitMode.TOP)
        assertEquals(1, top.count)
        assertEquals(5f, top.y(0))
        val all = cast(SurfaceHitMode.ALL)
        assertEquals(listOf(5f, 0f), (0 until all.count).map { all.y(it) })
    }

    @Test
    fun staticSurfaces() {
        assertTrue(PhysicsSurfaceProbe.isStaticSurface(floor))
        assertTrue(PhysicsSurfaceProbe.isStaticSurface(roof), "mass 0 is static")
        assertTrue(PhysicsSurfaceProbe.isStaticSurface(body(5f).addComponent(MeshCollider3D())), "triangle meshes are always static")
        assertFalse(PhysicsSurfaceProbe.isStaticSurface(crate))
        assertFalse(PhysicsSurfaceProbe.isStaticSurface(lift))
        assertFalse(PhysicsSurfaceProbe.isStaticSurface(player))
        assertFalse(PhysicsSurfaceProbe.isStaticSurface(GameObject("r").addComponent(RagdollComponent())))
    }

    @Test
    fun placementCache_RoundTrips_AndRejectsAnotherKey() {
        val spec = FoliagePlacer.Spec(
            sizeX = 40f, sizeZ = 20f, origin = Vector3f(1f, 2f, 3f), yaw = 0.3f,
            layers = listOf(com.pafoid.skate.engine.ecs.components.FoliageLayer(densityPer100m2 = 30f, minSpacing = 1f), com.pafoid.skate.engine.ecs.components.FoliageLayer(densityPer100m2 = 2f, minSpacing = 3f)),
            projectSeed = 7L, seedName = "p", seedOffset = 0, maxSlope = 45f, top = 10f, bottom = -10f, layerMask = -1, mode = SurfaceHitMode.TOP,
        )
        val cells = FoliagePlacer.placeAll(spec, FlatSurfaceProbe(2f))
        assertTrue(cells.size > 1)
        val bytes = FoliagePlacementCache.encode(cells, 42L)
        val back = FoliagePlacementCache.decode(bytes, 42L).orFail()
        assertEquals(cells.size, back.size)
        for ((a, b) in cells.zip(back)) {
            assertEquals(a.cx to a.cz, b.cx to b.cz)
            assertArrayEquals(floatArrayOf(a.minX, a.minY, a.minZ, a.maxX, a.maxY, a.maxZ), floatArrayOf(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ))
            assertEquals(a.layers.size, b.layers.size)
            for ((la, lb) in a.layers.zip(b.layers)) {
                assertEquals(la.count, lb.count)
                assertArrayEquals(la.scales.copyOf(la.count), lb.scales.copyOf(lb.count))
                assertArrayEquals(la.data.copyOf(la.count * 16), lb.data.copyOf(lb.count * 16))
            }
        }
        assertNull(FoliagePlacementCache.decode(bytes, 43L), "stale")
        assertNull(FoliagePlacementCache.decode(null, 42L), "missing")
        assertNull(FoliagePlacementCache.decode(bytes.copyOf(bytes.size / 2), 42L), "truncated")
        assertEquals(0xe71fa2190541574bUL.toLong(), FoliagePlacementCache.hash("abc"), "FNV-1a 64 of \"abc\": the same on every run")
    }
}
