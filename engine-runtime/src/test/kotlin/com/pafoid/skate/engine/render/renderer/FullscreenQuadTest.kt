package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class FullscreenQuadTest {

    @Test
    fun `load uploads the clip-space quad with bottom-left UV origin and two triangles`() {
        val positions = slot<FloatArray>()
        val uvs = slot<FloatArray>()
        val normals = slot<FloatArray>()
        val indices = slot<IntArray>()
        val part = mockk<MeshPart>()
        val loader = mockk<VAOLoader>()
        every {
            loader.loadToVAO(capture(positions), capture(uvs), capture(normals), capture(indices))
        } returns part

        assertSame(part, FullscreenQuad.load(loader))

        assertArrayEquals(floatArrayOf(-1f, -1f, 0f, 1f, -1f, 0f, 1f, 1f, 0f, -1f, 1f, 0f), positions.captured)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), uvs.captured)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), normals.captured)
        assertArrayEquals(intArrayOf(0, 1, 2, 2, 3, 0), indices.captured)
    }
}
