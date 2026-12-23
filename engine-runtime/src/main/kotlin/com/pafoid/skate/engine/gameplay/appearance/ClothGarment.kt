package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.cloth.ClothRig
import com.pafoid.skate.engine.animation.cloth.SkinnedClothDriver
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile

/**
 * What makes a worn garment move as cloth: [model] is the garment reweighted onto [rig]'s cloth bones, [skeleton] its
 * own palette and [cloth] the simulation that writes it. All three belong to one garment object and go with it.
 */
class ClothGarment(
    rig: ClothRig,
    parts: List<MeshPart>,
    source: `3dModel`,
    wearer: GameObject,
    body: SkeletonComponent,
    profile: ClothProfile,
) {
    val model = `3dModel`(source.path, parts, rig.skeleton).also { it.importSettings = source.importSettings }
    val skeleton = SkeletonComponent(SkeletonPose(rig.skeleton))
    val cloth = ClothComponent(profile.copy()).also {
        it.driver = SkinnedClothDriver(rig, body, skeleton, it.profile, wearer.worldMatrix())
    }

    fun attachTo(garment: GameObject): GameObject = garment.addComponent(skeleton).addComponent(cloth)
}
