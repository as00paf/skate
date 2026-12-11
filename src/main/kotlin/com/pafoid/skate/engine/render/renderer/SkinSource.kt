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
 * Its own [SkeletonComponent], else, when its model carries joint weights, the nearest ancestor's. A skinned jacket is
 * a child of the skater with only a `RenderComponent`: it reuses the skater's palette and world matrix, since clothes
 * are exported in the body's bind space. Rigid children (a hat on a socket) have no joints and keep their own
 * transform. Every pass that draws meshes goes through here.
 */
object SkinSource {
    /** Null when not skinned. */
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

    fun skeletonOf(go: GameObject, model: `3dModel`?): SkeletonComponent? = owner(go, model)?.getComponent<SkeletonComponent>()

    /** The skinning ancestor's when an ancestor skins it, else [own]. */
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

object PartOverrides {
    fun isVisible(rc: RenderComponent, part: MeshPart): Boolean =
        rc.hiddenParts.isEmpty() || part.name.isEmpty() || part.name !in rc.hiddenParts

    /** An override by material name, else the component's material, else its own. */
    fun materialOf(rc: RenderComponent, part: MeshPart): Material {
        val own = part.material
        if (rc.materialOverrides.isNotEmpty() && own.name.isNotEmpty()) rc.materialOverrides[own.name]?.let { return it }
        return rc.material ?: own
    }
}
