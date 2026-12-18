package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import java.nio.ByteBuffer

/** A [FakeRhiDevice] whose caps list [formats] (as GL ES does) and whose textures record [RhiTexture.uploadBlocks]. */
class BlockFormatRhiDevice(formats: Set<BlockFormat>, val fake: FakeRhiDevice = FakeRhiDevice()) : RhiDevice by fake {
    override val caps: RhiCaps = fake.caps.copy(blockFormats = formats)

    class BlockTexture(val inner: FakeRhiDevice.Texture) : RhiTexture by inner {
        /** Level and byte count of every block upload, in order. */
        val blockUploads = ArrayList<Pair<Int, Int>>()

        override fun uploadBlocks(level: Int, data: ByteBuffer) {
            check(desc.blocks != null) { "uploadBlocks on a texture created without blocks" }
            blockUploads += level to data.remaining()
        }
    }

    val textures = ArrayList<BlockTexture>()

    override fun createTexture(desc: TextureDesc): RhiTexture =
        BlockTexture(fake.createTexture(desc) as FakeRhiDevice.Texture).also { textures += it }
}
