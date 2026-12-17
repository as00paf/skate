package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MaterialColorSpaceTest {
    private class Sink : UniformSink {
        val floats = HashMap<String, FloatArray>()
        val bools = HashMap<String, Boolean>()
        override fun setFloat(name: String, value: Float) { floats[name] = floatArrayOf(value) }
        override fun setInt(name: String, value: Int) = Unit
        override fun setBool(name: String, value: Boolean) { bools[name] = value }
        override fun setVec2(name: String, x: Float, y: Float) { floats[name] = floatArrayOf(x, y) }
        override fun setVec3(name: String, x: Float, y: Float, z: Float) { floats[name] = floatArrayOf(x, y, z) }
        override fun setVec4(name: String, x: Float, y: Float, z: Float, w: Float) {
            floats[name] = floatArrayOf(x, y, z, w)
        }
    }

    private fun binder() = MaterialBinder { _, _ -> }

    private fun gpuTexture(format: PixelFormat) =
        Texture().also { it.rhi = FakeRhiDevice().createTexture(TextureDesc(TextureType.TEXTURE_2D, format, 1, 1)) }

    @Test
    fun Srgb_MatchesTheStandardCurve() {
        assertEquals(0f, Srgb.toLinear(0f))
        assertEquals(1f, Srgb.toLinear(1f), 1e-6f)
        assertEquals(0.2140f, Srgb.toLinear(0.5f), 1e-4f)
        assertEquals(0.0331f, Srgb.toLinear(0.2f), 1e-4f)
        // Linear segment near black
        assertEquals(0.02f / 12.92f, Srgb.toLinear(0.02f), 1e-7f)
        for (c in floatArrayOf(0f, 0.001f, 0.04f, 0.2f, 0.5f, 0.9f, 1f)) assertEquals(c, Srgb.toSrgb(Srgb.toLinear(c)),
            1e-5f)
    }

    @Test
    fun Binder_UploadsColourParamsLinear_AndKeepsAlphaAndDataParams() {
        val sink = Sink()
        val m = Material(baseColor = Vector4f(0.5f, 0.2f, 1f, 0.5f), emissiveFactor = Vector3f(0.5f, 0f, 2f),
            roughnessFactor = 0.5f)
        binder().bind(m, sink)
        val base = sink.floats.getValue(Uniforms.BASE_COLOR)
        assertEquals(Srgb.toLinear(0.5f), base[0], 1e-6f)
        assertEquals(Srgb.toLinear(0.2f), base[1], 1e-6f)
        assertEquals(1f, base[2], 1e-6f)
        assertEquals(0.5f, base[3], "alpha is coverage, not a colour")
        val emissive = sink.floats.getValue(Uniforms.EMISSIVE_FACTOR)
        assertEquals(Srgb.toLinear(0.5f), emissive[0], 1e-6f)
        assertEquals(Srgb.toLinear(2f), emissive[2], 1e-5f, "an HDR emissive keeps its curve above 1")
        assertEquals(0.5f, sink.floats.getValue(Uniforms.ROUGHNESS_FACTOR)[0], "data params are not converted")
        assertEquals(0.5f, m.baseColor.x, "the material keeps its authored sRGB value")
    }

    @Test
    fun Binder_TellsTheShaderWhichColourTexturesTheGpuDecodes() {
        val unorm = Sink()
        binder().bind(Material(baseColorTexture = gpuTexture(PixelFormat.RGBA8),
            emissiveTexture = gpuTexture(PixelFormat.SRGBA8)), unorm)
        assertEquals(false, unorm.bools[Uniforms.BASE_COLOR_TEXTURE_SRGB], "UNORM: the shader decodes")
        assertEquals(true, unorm.bools[Uniforms.EMISSIVE_TEXTURE_SRGB], "sRGB format: the GPU decodes")

        val compressed = Sink()
        binder().bind(Material(baseColorTexture = gpuTexture(PixelFormat.COMPRESSED_SRGBA)), compressed)
        assertEquals(true, compressed.bools[Uniforms.BASE_COLOR_TEXTURE_SRGB])
        assertEquals(false, compressed.bools[Uniforms.EMISSIVE_TEXTURE_SRGB], "no texture: nothing to skip")
    }

    @Test
    fun Binder_ReuploadsWhenOnlyTheTextureFormatChanges() {
        val sink = Sink()
        val b = binder()
        val texture = gpuTexture(PixelFormat.RGBA8)
        val m = Material(baseColorTexture = texture)
        b.bind(m, sink)
        texture.rhi = FakeRhiDevice().createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.SRGBA8, 1, 1))
        b.bind(m, sink)
        assertEquals(true, sink.bools[Uniforms.BASE_COLOR_TEXTURE_SRGB])
    }

    @Test
    fun Schema_ColourSlotsAndParams_DataSlotsStayLinear() {
        val pbr = MaterialSchema.PBR
        val colourParams = pbr.params.filter { it.srgbColor }.map { it.name }
        assertEquals(listOf(MaterialSchema.Companion.Param.BASE_COLOR, MaterialSchema.Companion.Param.EMISSIVE_FACTOR),
            colourParams)
        val bySlot = pbr.textures.associate { it.name to it.srgbUniform }
        assertEquals(Uniforms.BASE_COLOR_TEXTURE_SRGB, bySlot[MaterialSchema.Companion.Tex.BASE_COLOR])
        assertEquals(Uniforms.EMISSIVE_TEXTURE_SRGB, bySlot[MaterialSchema.Companion.Tex.EMISSIVE])
        for (data in listOf(MaterialSchema.Companion.Tex.NORMAL, MaterialSchema.Companion.Tex.METALLIC_ROUGHNESS,
            MaterialSchema.Companion.Tex.AO)) {
            assertNull(bySlot[data], "$data is data, sampled linear")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MaterialParamDef("x", ParamType.FLOAT, "u", listOf(0f), srgbColor = true)
        }
    }

    @Test
    fun Shaders_DecodeColourInputs_WithTheSameCurve() {
        val srgb = File("assets/Shaders/srgb.glsl").readText()
        assertTrue("step(vec3(0.04045), c)" in srgb && "c / 12.92" in srgb && "vec3(2.4)" in srgb)
        val mesh = File("assets/Shaders/shader_3d_default.glsl").readText()
        assertTrue("if (!u_BaseColorTextureSrgb) baseColorSample.rgb = srgbToLinear(baseColorSample.rgb);" in mesh)
        assertTrue("u_EmissiveTextureSrgb ? emissiveSample : srgbToLinear(emissiveSample)" in mesh)
        assertTrue("albedo = srgbToLinear(albedo);" in File("assets/Shaders/terrain.glsl").readText())
        assertTrue("linearToSrgb(albedo.rgb)" in File("assets/Shaders/impostor_bake.glsl").readText())
    }
}
