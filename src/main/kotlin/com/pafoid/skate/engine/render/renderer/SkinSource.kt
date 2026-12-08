package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent

/**
 * Which skeleton skins a drawn object (GPL-24 §6.3, REN-32): its own [SkeletonComponent], else, when its model carries
 * joint weights, the nearest ancestor's. A skinned jacket is a child of the skater with only a `RenderComponent`; it
 * reuses the skater's palette and is drawn with the skater's world matrix, since clothes are exported in the body's
 * bind space (its own local offset is ignored). Rigid children (a hat on a socket) have no joints and keep their own
 * transform. Every pass that draws meshes (geometry, transparent, shadow, picking, selection outline) goes through here.
 */
object SkinSource {
    /** The object whose skeleton skins [go]'s [model]: [go] itself, a skinning ancestor, or null (not skinned). */
    fun owner(go: GameObject, model: `3dModel`?): GameObject? {
        if (go.getComponent<SkeletonComponent>() != null) return go
        if (model == null || !hasJoints(model)) return null
        var p = go.parent
        while (p != null) {
            if (p.getComponent<SkeletonComponent>() != null) return p
            p = p.parent
        }
        return null
    }

    /** The skeleton skinning [go]'s [model], or null. */
    fun skeletonOf(go: GameObject, model: `3dModel`?): SkeletonComponent? = owner(go, model)?.getComponent<SkeletonComponent>()

    /** The world matrix [go]'s [model] is drawn with: the skinning ancestor's when an ancestor skins it, else [own]. */
    fun transformOf(go: GameObject, model: `3dModel`?, own: Transform): Transform {
        val owner = owner(go, model)
        if (owner == null || owner === go) return own
        return owner.getComponent<Transform>() ?: own
    }

    private fun hasJoints(model: `3dModel`): Boolean {
        for (part in model.mesh) if (part.joints.isNotEmpty()) return true
        return false
    }
}

/** Per-part visibility and material overrides of a [RenderComponent] (GPL-24 §6.3–6.4, REN-32). */
object PartOverrides {
    /** False for a part named in [RenderComponent.hiddenParts]. */
    fun isVisible(rc: RenderComponent, part: MeshPart): Boolean =
        rc.hiddenParts.isEmpty() || part.name.isEmpty() || part.name !in rc.hiddenParts

    /** The material [part] draws with: an override by material name, else the component's material, else its own. */
    fun materialOf(rc: RenderComponent, part: MeshPart): Material {
        val own = part.material
        if (rc.materialOverrides.isNotEmpty() && own.name.isNotEmpty()) rc.materialOverrides[own.name]?.let { return it }
        return rc.material ?: own
    }
}
