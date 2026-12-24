package com.pafoid.skate.engine.render.data

import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.text.WorldTextVertices
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * A layout that does not match the shader's `layout(location = N) in` inputs reads garbage or the attribute default.
 */
class VertexLayoutShaderTest {

    private val glslTypes = mapOf(
        "float" to AttributeType.FLOAT, "vec2" to AttributeType.VEC2, "vec3" to AttributeType.VEC3,
        "vec4" to AttributeType.VEC4, "int" to AttributeType.INT, "ivec4" to AttributeType.IVEC4,
    )

    private fun inputsOf(file: String): Map<Int, AttributeType> {
        val src = javaClass.getResourceAsStream("/shaders/$file").orFail().readBytes().toString(Charsets.UTF_8)
        val vertex = src.substringAfter("#type vertex").substringBefore("#type fragment")
        return Regex("""layout\s*\(\s*location\s*=\s*(\d+)\s*\)\s*(?:flat\s+)?in\s+(\w+)\s+\w+""").findAll(vertex)
            .associate { it.groupValues[1].toInt() to (glslTypes[it.groupValues[2]] ?: error("${it.groupValues[2]} in $file")) }
    }

    private fun attributesOf(layout: VertexLayoutDesc): Map<Int, AttributeType> =
        layout.bindings.flatMap { it.attributes }.associate { it.location to it.type }

    private fun exact(layout: VertexLayoutDesc, vararg files: String) = files.map { file ->
        DynamicTest.dynamicTest(file) { assertEquals(inputsOf(file), attributesOf(layout)) }
    }

    @TestFactory
    fun batch2D_FeedsTheBatchAndPickingShaders() = exact(VertexLayouts.BATCH_2D, "shader_2d_batch.glsl", "picking.glsl")

    @TestFactory
    fun batch3D_FeedsTheTexture3DShader() = exact(VertexLayouts.BATCH_3D, "shader_3d_texture.glsl")

    @TestFactory
    fun debug_FeedsTheDebugLineShader() = exact(VertexLayouts.DEBUG, "debugLine2D.glsl")

    @TestFactory
    fun fullscreen2D_FeedsTheGridAndIblCaptureShaders() = exact(VertexLayouts.FULLSCREEN_2D, "editor_grid.glsl", "ibl_capture.glsl", "texture_composite.glsl")

    @TestFactory
    fun particles_FeedTheParticleShader() = exact(VertexLayouts.PARTICLES, "particles.glsl")

    @TestFactory
    fun worldText_FeedsTheWorldTextShader() = exact(WorldTextVertices.LAYOUT, "world_text.glsl")

    @TestFactory
    fun surfaceMarks_FeedTheSurfaceMarksShader() = exact(SurfaceMarkVertices.LAYOUT, "surface_marks.glsl")

    @TestFactory
    fun surfaceHoles_FeedTheSurfaceHolesShader() = exact(SurfaceHoleVertices.LAYOUT, "surface_holes.glsl")

    /** Location 9 of picking is a per-draw constant. */
    @TestFactory
    fun meshAttributes_CoverEveryMeshShaderInput() = listOf(
        "shader_3d_default.glsl", "shadow.glsl", "shader_3d_picking.glsl", "skydome.glsl", "splash.glsl",
        "post_bloom.glsl", "post_fxaa.glsl", "post_gamma.glsl", "post_ssao.glsl", "post_tonemap.glsl",
    ).map { file ->
        DynamicTest.dynamicTest(file) {
            val mesh = VertexLayouts.MeshAttribute.entries.associate { it.location to it.type }
            val inputs = inputsOf(file)
                .filterKeys { !(file == "shader_3d_picking.glsl" && it == PICKING_ENTITY_ID) }
                .filterKeys { it !in instanceLocations } // the INSTANCED stream, checked below
            assertTrue(inputs.isNotEmpty(), "$file has no vertex inputs")
            inputs.forEach { (location, type) -> assertEquals(mesh[location], type, "$file location $location") }
        }
    }

    @Test
    fun meshLayout_IsOneTightBindingPerAttribute() {
        val layout = VertexLayouts.mesh(listOf(0 to AttributeType.VEC3, 6 to AttributeType.IVEC4))
        assertEquals(listOf(12, 16), layout.bindings.map { it.stride })
        assertTrue(layout.bindings.all { b -> b.attributes.single().offset == 0 && !b.perInstance })
    }

    @TestFactory
    fun terrain_FeedsTheTerrainShader() = exact(VertexLayouts.TERRAIN, "terrain.glsl")

    @Test
    fun particleInstanceRecord_MatchesTheFloatsPerInstance() {
        val instance = VertexLayouts.PARTICLES.bindings[1]
        assertTrue(instance.perInstance)
        assertEquals(VertexLayouts.PARTICLE_FLOATS_PER_INSTANCE * Float.SIZE_BYTES, instance.stride)
        assertEquals(VertexLayouts.PARTICLE_FLOATS_PER_INSTANCE, instance.attributes.sumOf { it.type.components })
    }

    private val instanceLocations = VertexLayouts.INSTANCE_TRANSFORM.attributes.map { it.location }.toSet()

    @TestFactory
    fun instanceTransform_FeedsTheInstancedMeshShaders() = listOf("shader_3d_default.glsl", "shadow.glsl", "shader_3d_picking.glsl").map { file ->
        DynamicTest.dynamicTest(file) {
            val binding = VertexLayouts.INSTANCE_TRANSFORM
            assertEquals(binding.attributes.associate { it.location to it.type }, inputsOf(file).filterKeys { it in instanceLocations })
            assertTrue(binding.perInstance)
            assertEquals(VertexLayouts.INSTANCE_FLOATS * Float.SIZE_BYTES, binding.stride)
            assertEquals(VertexLayouts.INSTANCE_FLOATS, binding.attributes.sumOf { it.type.components })
            val mesh = VertexLayouts.MeshAttribute.entries.map { it.location }.toSet() + PICKING_ENTITY_ID
            assertTrue(instanceLocations.none { it in mesh })
        }
    }

    private companion object {
        const val PICKING_ENTITY_ID = 9
    }
}
