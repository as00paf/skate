package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent

/**
 * Its own [SkeletonComponent], else the nearest ancestor's when its model has joint weights: a skinned jacket reuses
 * the skater's palette, since clothes are exported in the body's bind space.
 */
object SkinSource {
    /** Null when not skinned. */
    fun owner(go: GameObject, model: `3dModel`?): GameObject? {
        if (go.getComponent<SkeletonComponent>() != null) return go.takeUnless { isJointless(model) }
        if (model == null || !isSkinned(model)) return null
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

    /** A mesh made at runtime (a cloth sheet) on a skinned object: importers write joints even for rigid parts. */
    private fun isJointless(model: `3dModel`?): Boolean =
        model != null && model.mesh.isNotEmpty() && model.mesh.all { it.input != null && it.joints.isEmpty() }

    private fun isSkinned(model: `3dModel`): Boolean {
        for (part in model.mesh) if (part.isSkinned) return true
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
