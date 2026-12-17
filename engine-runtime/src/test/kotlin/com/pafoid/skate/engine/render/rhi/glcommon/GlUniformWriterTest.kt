package com.pafoid.skate.engine.render.rhi.glcommon

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test

class GlUniformWriterTest {
    private val api = mockk<GlApi>(relaxed = true) {
        every { getUniformLocation(any(), any()) } answers { firstArg<Int>() * 100 + secondArg<String>().length }
    }
    private val programs = GlProgramTracker(api)
    private val writer = GlUniformWriter(api, programs, 1)

    @Test
    fun Set_BindsItsProgramBeforeUploading_AndSkipsAnUnchangedValue() {
        programs.use(7)
        writer.set("uTint", 1f, 0.5f)
        writer.set("uTint", 1f, 0.5f)
        verifyOrder {
            api.useProgram(1)
            api.uniform2f(105, 1f, 0.5f)
        }
        verify(exactly = 1) { api.uniform2f(any(), any(), any()) }
    }

    @Test
    fun ChangedValue_IsUploadedWithoutRebindingTheCurrentProgram() {
        writer.set("uLevel", 2)
        writer.set("uLevel", 3)
        verify(exactly = 1) { api.useProgram(1) }
        verify { api.uniform1i(106, 3) }
    }

    @Test
    fun Relink_ReplaysEveryValue_OnTheNewProgram() {
        val matrix = FloatArray(16) { it.toFloat() }
        writer.set("uA", 0.25f)
        writer.set("uBb", 1f, 2f, 3f)
        writer.set("uCcc", 4)
        writer.set("uDddd", intArrayOf(5, 6))
        writer.setMatrix4("uEeeee", matrix)

        writer.relink(2)

        verify { api.useProgram(2) }
        verify { api.uniform1f(202, 0.25f) }
        verify { api.uniform3f(203, 1f, 2f, 3f) }
        verify { api.uniform1i(204, 4) }
        verify { api.uniform1iv(205, intArrayOf(5, 6)) }
        verify { api.uniformMatrix4fv(206, matrix) }
    }

    @Test
    fun AfterRelink_AnUnchangedValueStaysCached() {
        writer.set("uA", 0.25f)
        writer.relink(2)
        writer.set("uA", 0.25f)
        verify(exactly = 1) { api.uniform1f(102, 0.25f) }
        verify(exactly = 1) { api.uniform1f(202, 0.25f) }
    }
}
