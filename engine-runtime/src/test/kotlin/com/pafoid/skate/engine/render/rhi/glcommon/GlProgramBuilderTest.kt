package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderStage
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GlProgramBuilderTest {
    private val api = mockk<GlApi>(relaxed = true) {
        every { createShader(Gl.VERTEX_SHADER) } returns VERTEX
        every { createShader(Gl.FRAGMENT_SHADER) } returns FRAGMENT
        every { createProgram() } returns PROGRAM
        every { getShaderi(any(), Gl.COMPILE_STATUS) } returns 1
        every { getProgrami(PROGRAM, Gl.LINK_STATUS) } returns 1
    }

    @Test
    fun Build_LinksBothStages_AndFlagsTheShadersForDeletion() {
        assertEquals(PROGRAM, GlProgramBuilder.build(api, "vs", "fs"))
        verify { api.shaderSource(VERTEX, "vs") }
        verify { api.shaderSource(FRAGMENT, "fs") }
        verify { api.attachShader(PROGRAM, VERTEX) }
        verify { api.attachShader(PROGRAM, FRAGMENT) }
        verify { api.deleteShader(VERTEX) }
        verify { api.deleteShader(FRAGMENT) }
        verify(exactly = 0) { api.deleteProgram(any()) }
    }

    @Test
    fun FragmentError_DeletesBothShaders_AndReportsTheStageAndLog() {
        every { api.getShaderi(FRAGMENT, Gl.COMPILE_STATUS) } returns Gl.FALSE
        every { api.getShaderInfoLog(FRAGMENT) } returns "0:1: error"
        val error = assertThrows<ShaderCompileError> { GlProgramBuilder.build(api, "vs", "fs") }
        assertEquals(ShaderStage.FRAGMENT, error.stage)
        assertEquals("0:1: error", error.log)
        verify { api.deleteShader(VERTEX) }
        verify { api.deleteShader(FRAGMENT) }
        verify(exactly = 0) { api.createProgram() }
    }

    @Test
    fun LinkError_DeletesTheProgram_AndReportsTheLinkLog() {
        every { api.getProgrami(PROGRAM, Gl.LINK_STATUS) } returns Gl.FALSE
        every { api.getProgramInfoLog(PROGRAM) } returns "varying mismatch"
        val error = assertThrows<ShaderCompileError> { GlProgramBuilder.build(api, "vs", "fs") }
        assertEquals(ShaderStage.LINK, error.stage)
        assertEquals("varying mismatch", error.log)
        verify { api.deleteProgram(PROGRAM) }
        verify { api.deleteShader(VERTEX) }
        verify { api.deleteShader(FRAGMENT) }
    }

    private companion object {
        const val VERTEX = 1
        const val FRAGMENT = 2
        const val PROGRAM = 3
    }
}
