package com.pafoid.skate.engine.assets.data

import com.pafoid.skate.engine.render.rhi.RhiTexture
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Saved as its [filePath] and [flip]; the size is known once the file is loaded. */
@Serializable
data class Texture(
    @Transient var width: Int = 0,
    @Transient var height: Int = 0,
    @Transient var depth: Int = 1,
    @Transient var channels: Int = 0,
    var flip: Boolean = false,
    var filePath: String? = null,
) {
    /** For ImGui images; -1 before upload. */
    @Transient var texId: Int = -1

    @Transient var rhi: RhiTexture? = null

    fun adopt(loaded: Texture) {
        texId = loaded.texId
        rhi = loaded.rhi
    }
}
