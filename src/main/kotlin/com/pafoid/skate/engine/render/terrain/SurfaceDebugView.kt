package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector4f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Surface debug view (REN-44 §8, REN-60): tints the terrain by the surface of its dominant layer and meshes by their
 * material's surface, each in the surface's debug colour. The editor toggles it.
 */
object SurfaceDebugView {
    @Volatile
    var enabled = false

    /** How much of the surface colour replaces the albedo, as in the biome view. */
    const val MIX = 0.75f
}

/**
 * Per-draw mesh tint uploads of the surface debug view: the tint of each draw's material while the view is on, and one
 * reset to zero per shader that was tinted once it is off, so a normal frame uploads nothing extra. Main thread.
 */
class SurfaceTintUploads(private val isEnabled: () -> Boolean = { SurfaceDebugView.enabled }) {
    private val tinted: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())

    /**
     * The tint a draw of [material] with [shader] must upload, in [out] (r, g, b, mix); false when nothing needs
     * uploading (the view is off and [shader] holds no tint).
     */
    fun tint(shader: Any, material: Material, out: Vector4f): Boolean {
        if (isEnabled()) {
            val s: SurfaceType = SurfaceTypes[material.surface]
            out.set(s.debugRed, s.debugGreen, s.debugBlue, SurfaceDebugView.MIX)
            tinted += shader
            return true
        }
        if (!tinted.remove(shader)) return false
        out.set(0f)
        return true
    }
}
