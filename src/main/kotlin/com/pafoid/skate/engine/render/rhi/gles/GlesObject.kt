package com.pafoid.skate.engine.render.rhi.gles

/** A GL ES resource the device rebuilds after a context loss. */
internal interface GlesObject {
    /** The context is gone: forget the GL names without deleting them. */
    fun lose()

    fun restore()
}
