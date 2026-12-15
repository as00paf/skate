package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.LightingUniformsLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.shadow.CascadeSplits
import com.pafoid.skate.engine.render.shadow.LocalShadowSlot
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ShadowMatrixUboTest {
    private val device = FakeRhiDevice()
    private fun program() = mockk<Shader>(relaxed = true) {
        every { bindUniformBlock(ShadowMatrixUbo.BLOCK_NAME, ShadowMatrixUbo.BINDING) } returns true
    }

    @BeforeEach fun setUp() {
        ShadowMatrixUbo.destroy()
        RhiContext.device = device
    }

    @AfterEach fun tearDown() {
        ShadowMatrixUbo.destroy()
        RhiContext.device = null
    }

    private fun uploads() = device.events.count { it.startsWith("update ") }

    private fun frame(cascades: Int = 2): ShadowFrame = ShadowFrame().apply {
        cascadeCount = cascades
        for (i in 0 until cascades) this.cascades[i].matrix.translation(i + 1f, 0f, 0f)
        cascadeTexture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.DEPTH32F, 1024, 1024, layers = 4))
        cascadeResolution = 1024
        splits.fill(10f)
        localSlots += LocalShadowSlot(lightIndex = 3, type = LightType.SPOT, baseLayer = 0, tanHalfFov = 1f, near = 0.1f, far = 10f)
        localMatrices[0].translation(0f, 7f, 0f)
        localTexture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.DEPTH32F, 512, 512, layers = 18))
        localResolution = 512
    }

    @Test
    fun Pack_PutsCascadesFirst_ThenLocalLayers_ColumnMajor() {
        val out = FloatArray(ShadowMatrixUbo.FLOATS)
        ShadowMatrixUbo.pack(frame(), cascades = 2, localLayers = 1, out)
        assertEquals(1f, out[12], "cascade 0 translation x (column 3)")
        assertEquals(2f, out[16 + 12], "cascade 1 translation x")
        assertEquals(7f, out[CascadeSplits.MAX_CASCADES * 16 + 13], "local layer 0 translation y")
        assertEquals(ShadowMatrixUbo.MATRIX_COUNT * 64L, ShadowMatrixUbo.BYTES)
    }

    @Test
    fun ManyProgramsInOneFrame_ShareOneUpload_AndEachBindsTheBlock() {
        val loader = LightingUniformsLoader()
        val shadows = frame()
        val programs = List(5) { program() }
        val before = EngineStats.shadowMatrixUploads.get()

        programs.forEach { loader.loadShadowUniforms(it, shadows) }

        assertEquals(1, uploads(), "one upload for five programs with the same matrices")
        assertEquals(1, EngineStats.shadowMatrixUploads.get() - before)
        programs.forEach { verify { it.bindUniformBlock(ShadowMatrixUbo.BLOCK_NAME, ShadowMatrixUbo.BINDING) } }
        assertEquals(5, device.uniformBindings.count { it.first == ShadowMatrixUbo.BINDING })
        assertEquals(1, device.uniformBindings.map { it.second }.toSet().size, "one shared buffer")
        programs.forEach { p -> verify(exactly = 0) { p.uploadMat4f(any(), any()) } }
    }

    @Test
    fun MovedMatrices_UploadAgain_UnchangedOnesDoNot() {
        val loader = LightingUniformsLoader()
        val shadows = frame()
        loader.loadShadowUniforms(program(), shadows)
        loader.loadShadowUniforms(program(), shadows)
        assertEquals(1, uploads())

        shadows.localMatrices[0].translation(0f, 8f, 0f)
        loader.loadShadowUniforms(program(), shadows)
        assertEquals(2, uploads())
    }

    @Test
    fun ShadowsOff_StillBacksTheBlock_WithoutUploading() {
        val shader = program()
        LightingUniformsLoader().loadShadowUniforms(shader, null)
        LightingUniformsLoader.disableShadows(shader)
        assertEquals(0, uploads())
        assertEquals(2, device.uniformBindings.count { it.first == ShadowMatrixUbo.BINDING })
        verify { shader.uploadInt(Uniforms.CASCADE_COUNT, 0) }
    }

    @Test
    fun ShaderWithoutTheBlock_BindsNoBuffer() {
        val shader = mockk<Shader>(relaxed = true) { every { bindUniformBlock(any(), any()) } returns false }
        LightingUniformsLoader().loadShadowUniforms(shader, frame())
        assertTrue(device.uniformBindings.none { it.first == ShadowMatrixUbo.BINDING })
        assertEquals(0, uploads())
    }

    @Test
    fun NoDevice_DoesNothing() {
        RhiContext.device = null
        val shader = program()
        ShadowMatrixUbo.bind(shader, null)
        verify(exactly = 0) { shader.bindUniformBlock(any(), any()) }
    }

    @Test
    fun Destroy_ClosesTheBuffer_AndTheNextBindUploadsIntoANewOne() {
        val loader = LightingUniformsLoader()
        val shadows = frame()
        loader.loadShadowUniforms(program(), shadows)
        ShadowMatrixUbo.destroy()
        assertTrue(device.events.any { it.startsWith("close buf") })
        loader.loadShadowUniforms(program(), shadows)
        assertEquals(2, uploads(), "a new buffer needs the matrices even if they did not change")
    }
}
