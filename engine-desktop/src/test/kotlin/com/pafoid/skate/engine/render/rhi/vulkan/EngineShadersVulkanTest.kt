package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.system.MemoryUtil
import java.io.File

class EngineShadersVulkanTest {

    private fun shaderc(): Boolean = runCatching { ShadercCompiler.compile("#version 450\nvoid main() {}", vertex = false, "probe") }.isSuccess

    @Test
    fun EveryEngineShader_CompilesForVulkan_AndReflectsItsParams() {
        assumeTrue(shaderc(), "shaderc native library unavailable")
        val device = FakeRhiDevice()
        val loader = ShaderLoader(device = { device })
        val files = File("assets/Shaders")
            .listFiles { f -> f.extension == "glsl" && f.readText().contains("#type") }
            .orFail()
        assertTrue(files.size >= 15, "found ${files.size} shaders")
        for (f in files.sortedBy { it.name }) loader.loadShader("/shaders/${f.name}")
        loader.loadShader("/shaders/shadow.glsl", setOf(ShaderFeature.ALPHA_TEST.name))
        val wind = setOf(ShaderFeature.WIND.name)
        loader.loadShader("/shaders/shader_3d_default.glsl", wind)
        loader.loadShader("/shaders/shader_3d_default.glsl", wind + ShaderFeature.SKINNED.name)
        loader.loadShader("/shaders/shadow.glsl", wind)
        loader.loadShader("/shaders/shadow.glsl", wind + ShaderFeature.ALPHA_TEST.name)
        loader.loadShader("/shaders/shader_3d_picking.glsl", wind)
        loader.loadShader("/shaders/water.glsl", setOf(ShaderFeature.PICKING.name))
        val instanced = setOf(ShaderFeature.INSTANCED.name)
        loader.loadShader("/shaders/shader_3d_default.glsl", instanced)
        loader.loadShader("/shaders/shader_3d_default.glsl", instanced + ShaderFeature.WIND.name)
        loader.loadShader("/shaders/shader_3d_default.glsl", setOf(ShaderFeature.TRAILS.name))
        loader.loadShader("/shaders/shadow.glsl", instanced)
        loader.loadShader("/shaders/shader_3d_picking.glsl", instanced)
        loader.loadShader("/shaders/terrain.glsl", setOf(ShaderFeature.PICKING.name))
        loader.loadShader("/shaders/world_text.glsl", setOf(ShaderFeature.PICKING.name))
        loader.loadShader("/shaders/terrain.glsl", setOf(ShaderFeature.DEPTH_ONLY.name))
        loader.loadShader("/shaders/particles.glsl", setOf(ShaderFeature.LIT.name))

        for (shader in device.shaders) {
            val name = shader.desc.name
            val converted = GlslToVulkan.convert(shader.desc.vertexSource, shader.desc.fragmentSource)
            val outputs = Regex("""layout\(location = (\d+)\) out """).findAll(converted.fragment).map { it.groupValues[1].toInt() }.toList()
            assertTrue(outputs.isEmpty() || 0 in outputs, "$name: fragment outputs at $outputs, none at location 0")
            val vertex = SpirvReflection.of(ShadercCompiler.compile(converted.vertex, vertex = true, name))
            val fragment = SpirvReflection.of(ShadercCompiler.compile(converted.fragment, vertex = false, name))
            val params = (vertex.descriptors + fragment.descriptors).firstOrNull { it.binding == GlslToVulkan.PARAMS_BINDING }
            val declared = converted.params.map { it.substringAfter(' ').substringBefore('[').trim() }.toSet()
            val reflected = params?.members?.map { it.name }?.toSet().orEmpty()
            assertEquals(declared, declared intersect reflected, "$name: Params members missing from the reflection")
            val merged = DescriptorLayouts.merge(vertex.descriptors, fragment.descriptors)
                .firstOrNull { it.binding == GlslToVulkan.PARAMS_BINDING }?.descriptor?.members?.map { it.name }?.toSet().orEmpty()
            assertEquals(reflected, reflected intersect merged, "$name: Params members lost when merging the stages")
            for ((sampler, binding) in converted.samplers) {
                val d = (vertex.descriptors + fragment.descriptors).firstOrNull { it.binding == binding }
                assertTrue(d == null || d.name == sampler, "$name: binding $binding is ${d?.name}, expected $sampler")
            }
        }
    }

    @Test
    fun TerrainTrailField_IsVisibleToBothStages() {
        assumeTrue(shaderc(), "shaderc native library unavailable")
        val device = FakeRhiDevice()
        ShaderLoader(device = { device }).loadShader("/shaders/terrain.glsl")
        val shader = device.shaders.single()
        val converted = GlslToVulkan.convert(shader.desc.vertexSource, shader.desc.fragmentSource)
        val vertex = SpirvReflection.of(ShadercCompiler.compile(converted.vertex, vertex = true, "terrain"))
        val fragment = SpirvReflection.of(ShadercCompiler.compile(converted.fragment, vertex = false, "terrain"))
        val binding = checkNotNull(converted.samplers["uTrailField"]) { "uTrailField has no binding: ${converted.samplers}" }
        val merged = DescriptorLayouts.merge(vertex.descriptors, fragment.descriptors).single { it.binding == binding }
        assertEquals("uTrailField", merged.descriptor.name)
        assertEquals(SpirvReflection.DescriptorKind.COMBINED_IMAGE_SAMPLER, merged.kind)
        assertEquals(STAGE_VERTEX or STAGE_FRAGMENT, merged.stages, "the trail field is sampled in both stages")
    }

    @Test
    fun OceanVariants_CutArraysAndMask_ReflectForBothStages() {
        assumeTrue(shaderc(), "shaderc native library unavailable")
        for (features in listOf(setOf(ShaderFeature.OCEAN.name), setOf(ShaderFeature.OCEAN.name, ShaderFeature.PICKING.name))) {
            val device = FakeRhiDevice()
            ShaderLoader(device = { device }).loadShader("/shaders/water.glsl", features)
            val shader = device.shaders.single()
            val converted = GlslToVulkan.convert(shader.desc.vertexSource, shader.desc.fragmentSource)
            val vertex = SpirvReflection.of(ShadercCompiler.compile(converted.vertex, vertex = true, "ocean"))
            val fragment = SpirvReflection.of(ShadercCompiler.compile(converted.fragment, vertex = false, "ocean"))
            val merged = DescriptorLayouts.merge(vertex.descriptors, fragment.descriptors)

            val mask = merged.single { it.binding == checkNotNull(converted.samplers["uOceanMask"]) { "$features: no uOceanMask binding" } }
            assertEquals("uOceanMask", mask.descriptor.name)
            assertEquals(STAGE_VERTEX or STAGE_FRAGMENT, mask.stages, "$features: the mask is sampled in both stages")

            val params = merged.single { it.binding == GlslToVulkan.PARAMS_BINDING }.descriptor.members.associateBy { it.name }
            for (name in listOf("uOceanCutA", "uOceanCutB")) {
                val m = checkNotNull(params[name]) { "$features: $name not in Params" }
                assertEquals(8, m.count, "$features: $name[8]")
                assertEquals(4, m.components, "$features: $name is vec4")
                assertEquals(16, m.arrayStride, "$features: $name std140 stride")
            }
            assertTrue("uOceanParams" in params, "$features: uOceanParams in Params")
            if (ShaderFeature.PICKING.name !in features) assertTrue("uFogMode" in params, "$features: fog (mode 4 under water) is compiled in")
        }
    }

    @Test
    fun SpirvCode_LargerThanTheMemoryStack_KeepsEveryWordLittleEndian() {
        val words = IntArray(40_000) { it * 31 + 0x07230203 }
        val code = spirvCode(words)
        try {
            assertEquals(words.size * 4, code.remaining())
            assertEquals(0x03, code.get(0).toInt() and 255, "little-endian: the magic's low byte first")
            for (i in words.indices) assertEquals(words[i], code.getInt(i * 4), "word $i")
        } finally {
            MemoryUtil.memFree(code)
        }
    }
}
