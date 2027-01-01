package com.pafoid.skate.engine.render.state

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BlendState
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PolygonOffset
import com.pafoid.skate.engine.render.rhi.Topology

object PipelineStates {
    fun mesh(blended: Boolean, doubleSided: Boolean): PipelineState = when {
        blended && doubleSided -> MESH_BLENDED_DOUBLE_SIDED
        blended -> MESH_BLENDED
        doubleSided -> MESH_OPAQUE_DOUBLE_SIDED
        else -> MESH_OPAQUE
    }

    val MESH_OPAQUE = PipelineState()
    val MESH_OPAQUE_DOUBLE_SIDED = PipelineState(cull = CullMode.NONE)

    /**
     * Every face, without depth test, added together so the sub-meshes merge into one silhouette (the channels saturate
     * at 1).
     */
    val SELECTION_MASK = PipelineState(
        depth = DepthState.DISABLED,
        blend = BlendState(true, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE),
        cull = CullMode.NONE,
    )

    val SELECTION_OUTLINE = PipelineState(depth = DepthState.DISABLED, blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE, cull = CullMode.NONE)

    val MESH_BLENDED = PipelineState(
        depth = DepthState(write = false),
        blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE,
    )
    val MESH_BLENDED_DOUBLE_SIDED = MESH_BLENDED.copy(cull = CullMode.NONE)

    /**
     * Depth written, so transparent meshes and particles test against the surface; both faces, so skirts and the
     * surface from below never vanish; opaque output (the shader blends the scene copy).
     */
    val WATER = PipelineState(cull = CullMode.NONE)

    /** Both faces so skirts show from either side. */
    val TERRAIN = PipelineState(cull = CullMode.NONE)

    val SPRITES = PipelineState(cull = CullMode.NONE)

    val SKY = PipelineState(
        depth = DepthState(write = false, func = CompareFunc.LESS_EQUAL),
        cull = CullMode.NONE,
    )

    /** LEQUAL so lines on a surface win ties. */
    val DEBUG_TRIANGLES = PipelineState(depth = DepthState(func = CompareFunc.LESS_EQUAL), cull = CullMode.NONE)
    val DEBUG_LINES = DEBUG_TRIANGLES.copy(topology = Topology.LINES, lineWidth = 4f)

    /** Editor gizmo handles: drawn over the scene whatever is in front. */
    val DEBUG_TRIANGLES_OVERLAY = DEBUG_TRIANGLES.copy(depth = DepthState(test = false, write = false))
    val DEBUG_LINES_OVERLAY = DEBUG_TRIANGLES_OVERLAY.copy(topology = Topology.LINES, lineWidth = 4f)

    /**
     * A full-screen quad writing its own fragment depth on the grid plane; depth not written, so debug lines drawn
     * after it are not hidden.
     */
    val GRID = PipelineState(
        depth = DepthState(write = false, func = CompareFunc.LESS_EQUAL),
        blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE,
        cull = CullMode.NONE,
    )

    val PARTICLES = PipelineState(
        topology = Topology.TRIANGLE_STRIP,
        depth = DepthState(write = false),
        blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE,
        cull = CullMode.NONE,
    )
    val PARTICLES_ADDITIVE = PARTICLES.copy(blend = BlendState.ADDITIVE)

    /**
     * A full-screen quad at the far plane: LEQUAL keeps it to the sky. Premultiplied (`dst * (1 - a) + src`), so the
     * scene behind keeps the clouds' transmittance and the target stays opaque.
     */
    val CLOUDS = PipelineState(
        depth = DepthState(write = false, func = CompareFunc.LESS_EQUAL),
        blend = BlendState(
            true, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA,
        ),
        cull = CullMode.NONE,
    )

    /** The samples [CLOUDS] leaves out: the shader compares their depth itself. */
    val CLOUDS_OVER_SCENE = CLOUDS.copy(depth = DepthState(write = false, func = CompareFunc.GREATER))

    /**
     * Pulled toward the camera, so text on a floor or a wall does not flicker; only the side it is read from. LEQUAL so
     * the glyphs of one text blend where their outlines meet.
     */
    val WORLD_TEXT = PipelineState(
        depth = DepthState(func = CompareFunc.LESS_EQUAL),
        blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE,
        polygonOffset = PolygonOffset(TEXT_OFFSET_FACTOR, TEXT_OFFSET_UNITS),
    )
    val WORLD_TEXT_PICKING = WORLD_TEXT.copy(blend = BlendState.OPAQUE)

    /** Pulled toward the camera like [WORLD_TEXT]; only seen from above the surface. Depth is not written. */
    val SURFACE_MARKS = PipelineState(
        depth = DepthState(write = false, func = CompareFunc.LESS_EQUAL),
        blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE,
        polygonOffset = PolygonOffset(TEXT_OFFSET_FACTOR, TEXT_OFFSET_UNITS),
    )

    val FULLSCREEN = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)

    val UI = PipelineState(depth = DepthState.DISABLED, blend = BlendState.ALPHA_KEEP_TARGET_OPAQUE, cull = CullMode.NONE)

    val SPLASH = PipelineState(depth = DepthState.DISABLED, blend = BlendState.ALPHA, cull = CullMode.NONE)

    /**
     * Both faces (open meshes still cast), slope-scaled offset against acne, and depth clamping so casters between the
     * light and the near plane are flattened onto it instead of clipped.
     */
    val SHADOW = PipelineState(
        depth = DepthState(clamp = true),
        cull = CullMode.NONE,
        polygonOffset = PolygonOffset(SHADOW_OFFSET_FACTOR, SHADOW_OFFSET_UNITS),
    )

    private const val TEXT_OFFSET_FACTOR = -1f
    private const val TEXT_OFFSET_UNITS = -16f

    const val SHADOW_OFFSET_FACTOR = 1.5f
    const val SHADOW_OFFSET_UNITS = 2f
}
