package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.data.RenderMode
import com.pafoid.skate.engine.render.instancing.InstanceBatch
import com.pafoid.skate.engine.render.material.MaterialGroupKey
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.DrawQueue
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MeshInstancingTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }
    private val renderer = ModelRenderer(mockk(relaxed = true), { device }, loader)
    private val program = mockk<Shader>(relaxed = true)
    private val batches = ArrayList<InstanceBatch>()
    private val instancing = MeshInstancing { part -> InstanceBatch(part) { device }.also { batches += it } }

    /** Objects left of x = 0 get light 7, the others none. */
    private val frame = object : InstanceFrame {
        override val cameraPosition = Vector3f()
        val selected = ArrayList<List<Int>>()

        override fun objectLights(model: `3dModel`, transform: Transform, out: IntArray): Int =
            if (transform.worldMatrix.m30() < 0f) { out[0] = 7; 1 } else 0

        override fun setObjectLights(program: Shader, lights: IntArray, count: Int) { selected += lights.take(count) }
    }

    @BeforeEach fun setUp() { RhiContext.device = device; EngineStats.resetDrawCalls() }

    @AfterEach fun tearDown() { RhiContext.device = null }

    private fun part() = loader.loadToVAO(
        positions = FloatArray(24), textureCoords = FloatArray(16), normals = FloatArray(24),
        indices = IntArray(36) { it % 8 },
    )

    private fun model(parts: Int = 1) = `3dModel`(mesh = List(parts) { part() })

    private fun item(
        model: `3dModel`, x: Float = 0f, material: Material? = null, scale: Float = 1f,
    ): SceneFrame.DrawItem {
        val transform = Transform().also { it.worldMatrix.translation(x, 0f, 0f) }
        val rc = RenderComponent(model = model, material = material, textureScale = scale)
        return SceneFrame.DrawItem(GameObject("o"), rc, transform, program)
    }

    private fun draws() = device.events.filter { it.startsWith("draw") }

    @Test
    fun Accepts_OnlyWholeUnskinnedMeshesOfTheDefaultProgram() {
        val m = model()
        val rc = RenderComponent(model = m)
        assertTrue(instancing.accepts(rc, m, skinned = false, customProgram = false))
        assertFalse(instancing.accepts(rc, m, skinned = true, customProgram = false))
        assertFalse(instancing.accepts(rc, m, skinned = false, customProgram = true))
        assertFalse(instancing.accepts(rc, `3dModel`(), skinned = false, customProgram = false))
        assertFalse(instancing.accepts(RenderComponent(model = m, renderMode = RenderMode.BOTH), m, false, false))
        assertFalse(instancing.accepts(RenderComponent(model = m).also { it.hiddenParts += "a" }, m, false, false))
        val overridden = RenderComponent(model = m).also { it.materialOverrides["a"] = Material() }
        assertFalse(instancing.accepts(overridden, m, false, false))
    }

    @Test
    fun Add_GroupsByModelMaterialValuesAndTextureScale_InSubmissionOrder() {
        val a = model(); val b = model()
        instancing.begin()
        val red = Material(baseColor = Vector4f(1f, 0f, 0f, 1f))
        listOf(
            item(a), item(b), item(a, x = 1f), item(a, material = red), item(a, material = red.copy()),
            item(a, material = Material(baseColor = Vector4f(0f, 1f, 0f, 1f))), item(a, scale = 2f),
        ).forEach(instancing::add)

        assertEquals(listOf(2, 1, 2, 1, 1), instancing.active.map { it.items.size })
        instancing.begin()
        assertTrue(instancing.active.isEmpty(), "a new frame starts with no members")
    }

    @Test
    fun QueueGroups_KeepsTheDrawOrder_WithAndWithoutBatching() {
        val a = model(); val b = model(); val c = model()
        val members = listOf(item(a), item(b), item(c), item(a, x = 1f), item(c, x = 1f), item(a, x = 2f))
        instancing.begin()
        members.forEach(instancing::add)

        fun queued(program: Shader?) = DrawQueue<SceneFrame.DrawItem>().also {
            GeometryPass.queueGroups(it, instancing.active, program)
            it.sort()
        }.let { q -> List(q.size) { q.itemAt(it) } }

        val instancedProgram = mockk<Shader>(relaxed = true)
        val batched = queued(instancedProgram)
        val single = queued(null)

        assertEquals(3, batched.size)
        assertEquals(members[1], batched[0], "a mesh on its own draws before the groups")
        assertEquals(batched.flatMap { it.group?.items ?: listOf(it) }, single)
        assertTrue(single.none { it.group != null || it.program === instancedProgram })
    }

    @Test
    fun Draw_IsOneInstancedCallPerPartForEveryMember() {
        val m = model(parts = 2)
        instancing.begin()
        repeat(3) { instancing.add(item(m, x = it.toFloat())) }
        device.events.clear()

        instancing.draw(instancing.active.single(), program, frame, renderer)

        assertEquals(listOf("drawIndexed 36 from 0 x3", "drawIndexed 36 from 0 x3"), draws())
        assertEquals(3, EngineStats.meshesInstanced.get())
        assertEquals(listOf(emptyList<Int>()), frame.selected)
    }

    @Test
    fun Draw_SplitsMembersWithDifferentLights() {
        val m = model()
        instancing.begin()
        listOf(-2f, 1f, -1f, 2f, 3f).forEach { instancing.add(item(m, x = it)) }
        device.events.clear()

        instancing.draw(instancing.active.single(), program, frame, renderer)

        assertEquals(listOf("drawIndexed 36 from 0 x2", "drawIndexed 36 from 0 x3"), draws())
        assertEquals(listOf(listOf(7), emptyList()), frame.selected)
    }

    @Test
    fun Draw_AStaticGroupUploadsItsInstancesOnce() {
        val m = model()
        val items = List(4) { item(m, x = it.toFloat()) }
        repeat(3) { n ->
            instancing.begin()
            items.forEach(instancing::add)
            if (n == 1) device.events.clear()
            instancing.draw(instancing.active.single(), program, frame, renderer)
        }
        assertTrue(device.events.none { it.startsWith("update") }, "unchanged instances uploaded: ${device.events}")
        items[2].transform.worldMatrix.translate(0f, 1f, 0f)
        instancing.begin()
        items.forEach(instancing::add)
        instancing.draw(instancing.active.single(), program, frame, renderer)
        assertTrue(device.events.any { it.startsWith("update") }, "a moved member is uploaded")
    }

    @Test
    fun Groups_UnusedForAWhile_ReleaseTheirBuffers() {
        val m = model()
        instancing.begin()
        repeat(2) { instancing.add(item(m, x = it.toFloat())) }
        instancing.draw(instancing.active.single(), program, frame, renderer)
        assertEquals(1, instancing.groupCount)
        repeat(1000) { instancing.begin() }
        assertEquals(0, instancing.groupCount)
        assertTrue(batches.all { it.buffer == null }, "evicted batches closed")
    }

    @Test
    fun GroupKey_ComparesMaterialValues_TexturesByIdentity_AndIgnoresLaterEdits() {
        val m = model()
        val texture = Texture(width = 4, height = 4)
        val a = MaterialGroupKey().set(m, Material(baseColorTexture = texture), 1f)
        assertEquals(a, MaterialGroupKey().set(m, Material(baseColorTexture = texture), 1f))
        assertEquals(a.hashCode(), MaterialGroupKey().set(m, Material(baseColorTexture = texture), 1f).hashCode())
        assertNotEquals(a, MaterialGroupKey().set(m, Material(baseColorTexture = Texture(width = 4, height = 4)), 1f))
        assertNotEquals(a, MaterialGroupKey().set(model(), Material(baseColorTexture = texture), 1f))
        assertNotEquals(a, MaterialGroupKey().set(m, Material(baseColorTexture = texture, roughnessFactor = 0.9f), 1f))
        assertNotEquals(a, MaterialGroupKey().set(m, Material(baseColorTexture = texture), 2f))
        assertNotEquals(MaterialGroupKey().set(m, null, 1f), MaterialGroupKey().set(m, Material(), 1f))

        val edited = Material()
        val probe = MaterialGroupKey().set(m, edited, 1f)
        val stored = probe.copy()
        edited.metallicFactor = 1f
        assertEquals(stored, MaterialGroupKey().set(m, Material(), 1f), "the key keeps the values it was made from")
        assertNotEquals(stored, probe.set(m, edited, 1f))
    }
}
