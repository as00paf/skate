package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-72 (PHY-29 29n): runtime meshes (fracture pieces) upload as MeshParts, draw, and go back to a pool. */
class RuntimeMeshPoolTest {
    private val device = FakeRhiDevice()
    private val pool = RuntimeMeshPool({ device })

    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    /** A box of [n] triangles' worth of indices over 8 corners. */
    private class Mesh(val positions: FloatArray, val normals: FloatArray, val uvs: FloatArray, val indices: IntArray)

    private fun mesh(vertices: Int = 8, triangles: Int = 12) = Mesh(
        FloatArray(vertices * 3) { (it % 7) * 0.1f }, FloatArray(vertices * 3) { if (it % 3 == 1) 1f else 0f },
        FloatArray(vertices * 2), IntArray(triangles * 3) { it % vertices },
    )

    private fun upload(m: Mesh = mesh()) = pool.upload(m.positions, m.normals, m.uvs, m.indices, Material(name = "wood"))

    @Test
    fun Upload_DrawsAsAModel_ThenReleasesIntoThePool_AndClearFreesEverything() {
        val part = upload()
        assertEquals(36, part.vertexCount)
        assertNotNull(part.input)
        assertTrue(part.vaoId >= RuntimeMeshPool.FIRST_ID)
        assertEquals(6, pool.buffersCreated, "positions, uvs, normals, tangents, colours, indices")

        // Drawn by a RenderComponent like an imported model
        val model = pool.model(listOf(part))
        assertEquals("", model.path, "never saved")
        device.events.clear()
        ModelRenderer(mockk(relaxed = true), { device }).render(Transform(), RenderComponent(model), mockk<Shader>(relaxed = true))
        assertEquals(listOf("drawIndexed 36 from 0 x1"), device.events.filter { it.startsWith("draw") })

        // Released: pooled, not freed; the next mesh of the same size class reuses the buffers and the vertex input
        pool.release(model)
        assertEquals(0, pool.liveCount)
        assertTrue(pool.pooledBytes > 0)
        val input = part.input
        val again = upload(mesh(vertices = 20, triangles = 30))
        assertSame(input, again.input)
        assertEquals(6, pool.buffersCreated, "no new buffers")
        assertEquals(0L, pool.pooledBytes)
        pool.release(again)
        pool.release(again) // twice: ignored

        // A bigger piece needs a bigger class
        val big = upload(mesh(vertices = 300, triangles = 500))
        assertEquals(12, pool.buffersCreated)

        pool.clear()
        assertEquals(0, pool.liveCount)
        assertEquals(0L, pool.pooledBytes)
        assertTrue(device.inputs.all { it.closed }, "no vertex input leaks")
        assertTrue(device.events.count { it.startsWith("close buf") } == 12, "every buffer freed, live (${big.vaoId}) or pooled")
    }

    @Test
    fun FrameBudget_DefersUploadsPastIt_UntilTheNextFrame() {
        pool.frameBudgetTriangles = 20
        val m = mesh(triangles = 12)
        assertNotNull(pool.tryUpload(m.positions, m.normals, m.uvs, m.indices))
        assertNull(pool.tryUpload(m.positions, m.normals, m.uvs, m.indices), "12 + 12 > 20: next frame")
        assertEquals(8, pool.remainingTriangles)
        pool.beginFrame()
        assertNotNull(pool.tryUpload(m.positions, m.normals, m.uvs, m.indices))

        // One mesh bigger than the budget still goes through as the frame's first upload
        pool.beginFrame()
        val huge = mesh(triangles = 40)
        assertNotNull(pool.tryUpload(huge.positions, huge.normals, huge.uvs, huge.indices))
    }

    @Test
    fun Pool_IsCapped_AndSizeClassesArePowersOfTwo() {
        pool.maxPooledBytes = 1
        val part = upload()
        pool.release(part)
        assertEquals(0L, pool.pooledBytes, "over the cap: freed, not pooled")
        assertTrue((part.input as FakeRhiDevice.Input).closed)

        assertEquals(64, RuntimeMeshPool.classOf(8, 64))
        assertEquals(64, RuntimeMeshPool.classOf(64, 64))
        assertEquals(128, RuntimeMeshPool.classOf(65, 64))
        assertEquals(1024, RuntimeMeshPool.classOf(1000, 64))
    }

    @Test
    fun Upload_RejectsMismatchedArrays() {
        val m = mesh()
        assertThrows(IllegalArgumentException::class.java) { pool.upload(m.positions, FloatArray(3), m.uvs, m.indices) }
        assertThrows(IllegalArgumentException::class.java) { pool.upload(m.positions, m.normals, m.uvs, intArrayOf(0, 1)) }
    }
}
