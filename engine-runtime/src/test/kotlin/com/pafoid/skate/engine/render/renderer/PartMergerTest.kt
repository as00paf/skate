package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PartMergerTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }
    private val merger = PartMerger { loader }

    @BeforeEach fun setUp() { RhiContext.device = device }

    @AfterEach fun tearDown() { RhiContext.device = null }

    /** A triangle at [x] with joints, so every vertex array of a skinned part is present. */
    private fun part(x: Float, material: Material = Material(), name: String = ""): MeshPart {
        val positions = floatArrayOf(x, 0f, 0f, x + 1f, 0f, 0f, x, 1f, 0f)
        return loader.loadToVAO(
            positions, FloatArray(6) { x }, FloatArray(9), intArrayOf(0, 1, 2), rawVertices = positions,
            joints = IntArray(12) { x.toInt() }, weights = FloatArray(12) { 0.25f }, material = material,
        ).also { it.name = name }
    }

    private fun buffers(part: MeshPart) = (part.input as FakeRhiDevice.Input)

    @Test
    fun PartsWithEqualMaterialValues_DrawAsOnePart_WithRebasedIndices() {
        val skin = Material(baseColor = Vector4f(0.8f, 0.6f, 0.5f, 1f), name = "body")
        val cloth = Material(baseColor = Vector4f(0f, 0f, 1f, 1f), name = "cloth")
        val a = part(0f, skin.copy(), "head"); val b = part(2f, cloth, "shirt"); val c = part(4f, skin.copy(), "hand")
        val model = `3dModel`(mesh = listOf(a, b, c))

        val parts = merger.partsOf(RenderComponent(model = model), model)

        assertEquals(2, parts.size)
        assertSame(b, parts[1], "a part with its own material stays as it is, after the run it follows")
        val merged = parts[0]
        assertEquals(6, merged.vertexCount)
        val input = buffers(merged)
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 5), (input.indices as FakeRhiDevice.Buffer).ints)
        val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 4f, 0f, 0f, 5f, 0f, 0f, 4f, 1f, 0f)
        assertArrayEquals(positions, (input.buffers[0] as FakeRhiDevice.Buffer).floats)
        val joints = input.buffers.firstNotNullOf { (it as FakeRhiDevice.Buffer).ints }
        assertArrayEquals(IntArray(12) { 0 } + IntArray(12) { 4 }, joints)
        assertEquals(a.enabledAttributes, merged.enabledAttributes)
        assertTrue(merged.vertices.isEmpty() && merged.joints.isEmpty(), "the merged part keeps no CPU copy")
        assertSame(parts, merger.partsOf(RenderComponent(model = model), model), "built once")
    }

    @Test
    fun HiddenOrOverriddenParts_AndBlendedParts_KeepTheModelsOwnParts() {
        val model = `3dModel`(mesh = listOf(part(0f, name = "a"), part(2f, name = "b")))
        assertSame(model.mesh, merger.partsOf(RenderComponent(model = model).also { it.hiddenParts += "a" }, model))
        val overridden = RenderComponent(model = model).also { it.materialOverrides[""] = Material() }
        assertSame(model.mesh, merger.partsOf(overridden, model))
        merger.enabled = false
        assertSame(model.mesh, merger.partsOf(RenderComponent(model = model), model))
        merger.enabled = true

        val glass = `3dModel`(mesh = List(2) { part(it * 2f, Material(alphaMode = AlphaMode.BLEND)) })
        assertSame(glass.mesh, merger.partsOf(RenderComponent(model = glass), glass), "blended parts keep their draws")
    }

    @Test
    fun ANewMeshList_Rebuilds_AndUnusedModels_ReleaseTheirMergedParts() {
        val model = `3dModel`(mesh = listOf(part(0f), part(2f)))
        val rc = RenderComponent(model = model)
        val first = merger.partsOf(rc, model).single()
        model.mesh = listOf(part(0f), part(2f), part(4f))
        val second = merger.partsOf(rc, model).single()
        assertEquals(9, second.vertexCount)
        assertTrue(buffers(first).closed, "the stale merged part is released")

        repeat(1000) { merger.beginFrame() }
        assertTrue(buffers(second).closed, "unused for a while")
        assertFalse(buffers(model.mesh[0]).closed, "the model's own parts stay")
    }

    @Test
    fun AttributeMask_RejectsPartsWithoutCpuData_OrWithInconsistentArrays() {
        val ok = part(0f)
        assertTrue(mergeAttributeMask(ok) >= 0)
        assertEquals(-1, mergeAttributeMask(ok.copy(vertices = floatArrayOf())))
        assertEquals(-1, mergeAttributeMask(ok.copy(indices = intArrayOf(0, 1, 7), vertexCount = 3)))
        assertEquals(-1, mergeAttributeMask(ok.copy(normals = FloatArray(4))))
        assertEquals(mergeAttributeMask(ok) and 0b100000.inv(), mergeAttributeMask(ok.copy(joints = intArrayOf())))
    }
}
