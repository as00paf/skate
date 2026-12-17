package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Topology
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GlEnumsTest {
    @Test
    fun CompareFunctions_FollowGlsOrderFromNever() {
        assertEquals((0..7).map { Gl.NEVER + it }, CompareFunc.entries.map(GlEnums::compare))
    }

    @Test
    fun IndexBuffers_UploadThroughCopyWrite_NotTheVaosElementBinding() {
        assertEquals(Gl.COPY_WRITE_BUFFER, GlEnums.uploadTarget(BufferUsage.INDEX))
        assertEquals(Gl.ARRAY_BUFFER, GlEnums.uploadTarget(BufferUsage.INSTANCE))
    }

    @Test
    fun BlendFactorsAndTopologies_MapToDistinctGlValues() {
        assertEquals(BlendFactor.entries.size, BlendFactor.entries.map(GlEnums::blend).toSet().size)
        assertEquals(listOf(Gl.TRIANGLES, Gl.TRIANGLE_STRIP, Gl.LINES), Topology.entries.map(GlEnums::topology))
    }
}
