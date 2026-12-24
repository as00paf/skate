package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.components.MAX_BONES
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderLimits
import java.util.IdentityHashMap
import java.util.logging.Logger

private val log: Logger = Logger.getLogger("skate.render.skinning")

/**
 * One uniform buffer per skeleton, re-uploaded only when its [SkeletonComponent.paletteVersion] changed. Main, every
 * shadow face and picking reuse it, so a skeleton costs at most one upload per frame however many passes draw it.
 * Buffers of skeletons not bound for [EVICT_AFTER_FRAMES] frames are released in [beginFrame]. GL thread only.
 */
object SkinningUbo {
    const val BLOCK_NAME = "SkinBlock"
    const val BINDING = 1

    /** About two seconds at 60 fps: a skeleton culled for a moment keeps its buffer. */
    const val EVICT_AFTER_FRAMES = 120

    private class Entry(val buffer: RhiBuffer) {
        var version = -1
        var lastUsedFrame = 0L
    }

    /** Identity: SkeletonComponent is a data class whose equality follows its pose. */
    private val entries = IdentityHashMap<SkeletonComponent, Entry>()
    private var frame = 0L

    /** Skeletons that currently own a buffer. */
    val residentCount: Int
        get() = entries.size

    /** Once per frame, before any pass binds a skeleton. */
    fun beginFrame() {
        frame++
        val it = entries.values.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (frame - entry.lastUsedFrame > EVICT_AFTER_FRAMES) {
                entry.buffer.close()
                it.remove()
            }
        }
    }

    /** False if the shader has no skin block. */
    fun bind(shader: Shader, skeleton: SkeletonComponent): Boolean {
        if (!shader.bindUniformBlock(BLOCK_NAME, BINDING)) return false
        val device = RhiContext.require()
        val entry = entries.getOrPut(skeleton) {
            warnIfOverLimit(skeleton.pose.skeleton.boneCount, device.caps.shaderLimit(ShaderLimits.MAX_BONES, MAX_BONES), device.caps.backend)
            Entry(device.createBuffer(BufferDesc(BufferUsage.UNIFORM, MAX_BONES * 64L, BufferUpdate.DYNAMIC)))
        }
        entry.lastUsedFrame = frame
        device.commandList().setUniformBuffer(BINDING, entry.buffer)
        if (entry.version == skeleton.paletteVersion) {
            EngineStats.skinUploadsSkipped.incrementAndGet()
            return true
        }
        entry.buffer.update(0L, skeleton.packedPalette())
        entry.version = skeleton.paletteVersion
        EngineStats.skinUploads.incrementAndGet()
        return true
    }

    /** The shader's joint array is smaller on this device (GL ES 3.0): joints past it read nothing. */
    internal fun warnIfOverLimit(boneCount: Int, limit: Int, backend: String): Boolean {
        if (limit >= MAX_BONES || boneCount <= limit) return false
        log.warning("A skeleton has $boneCount joints; $backend skins at most $limit, so joints past $limit do not move their vertices")
        return true
    }

    fun destroy() {
        entries.values.forEach { it.buffer.close() }
        entries.clear()
        frame = 0L
    }
}
