package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiVertexInput

/** A VAO: every layout attribute enabled and pointed at its buffer, plus the index buffer. Closing it keeps the buffers. */
internal class GlesVertexInput(
    private val device: GlesDevice,
    override val layout: GlesVertexLayout,
    private val vertexBuffers: List<GlesBuffer>,
    private val indexBuffer: GlesBuffer?,
) : RhiVertexInput, GlesObject {
    private val api get() = device.api
    var vao: Int = 0
        private set
    private var closed = false

    init {
        require(vertexBuffers.size == layout.desc.bindings.size) {
            "Layout has ${layout.desc.bindings.size} bindings but got ${vertexBuffers.size} vertex buffers"
        }
        build()
    }

    override fun lose() {
        vao = 0
    }

    /** Needs the buffers restored first: the device restores in creation order, and they were created before. */
    override fun restore() = build()

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (!device.isContextLost) api.deleteVertexArray(vao)
    }

    private fun build() {
        vao = api.genVertexArray()
        api.bindVertexArray(vao)
        var bound = -1
        for (p in layout.pointers) {
            if (p.binding != bound) {
                api.bindBuffer(Gles.ARRAY_BUFFER, vertexBuffers[p.binding].id)
                bound = p.binding
            }
            if (p.integer) api.vertexAttribIPointer(p.location, p.components, p.glType, p.stride, p.offset)
            else api.vertexAttribPointer(p.location, p.components, p.glType, false, p.stride, p.offset)
            api.enableVertexAttribArray(p.location)
            if (p.divisor != 0) api.vertexAttribDivisor(p.location, p.divisor)
        }
        indexBuffer?.let { api.bindBuffer(Gles.ELEMENT_ARRAY_BUFFER, it.id) }
        api.bindVertexArray(0)
        // VAO binds above bypassed the binding cache
        device.bindings.invalidate()
    }
}
