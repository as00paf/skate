package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/** GL drops a sub-image write into a level with no storage, so a region upload must allocate level 0 first. */
class GlesTextureRegionUploadTest {
    private val api = FakeGlesApi()
    private val device = GlesDevice.create(api)

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
    }

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    private fun mask(): GlesTexture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 2)) as GlesTexture

    private fun textureCalls(texture: GlesTexture) = api.calls.filter { it.startsWith("texImage2D ${texture.id} ") || it.startsWith("texSubImage2D ${texture.id} ") }

    @Test
    fun RegionUpload_IntoAFreshTexture_AllocatesLevel0BeforeTheWrite() {
        val mask = mask()
        api.getError()
        mask.uploadRegion(1, 0, 2, 2, direct(byteArrayOf(1, 2, 3, 4)))

        assertEquals(
            listOf("texImage2D ${mask.id} ${Gl.TEXTURE_2D} 0", "texSubImage2D ${mask.id} 0 1 0 2 2"),
            textureCalls(mask),
        )
        assertEquals(Gl.NO_ERROR, api.getError(), "the region write found storage")
        assertArrayEquals(byteArrayOf(0, 1, 2, 0, 0, 3, 4, 0), api.images[listOf(mask.id, Gl.TEXTURE_2D, 0, 0)])
    }

    @Test
    fun RegionUpload_AfterAFullUpload_WritesIntoTheUploadedLevelWithoutReallocating() {
        val mask = mask()
        mask.upload(0, 0, direct(byteArrayOf(9, 9, 9, 9, 9, 9, 9, 9)))
        api.getError()
        mask.uploadRegion(2, 1, 2, 1, direct(byteArrayOf(5, 6)))

        assertEquals(1, textureCalls(mask).count { it.startsWith("texImage2D") }, "only the full upload allocates: ${api.calls}")
        assertEquals(Gl.NO_ERROR, api.getError())
        assertArrayEquals(byteArrayOf(9, 9, 9, 9, 9, 9, 5, 6), api.images[listOf(mask.id, Gl.TEXTURE_2D, 0, 0)])
    }
}
