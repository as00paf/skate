package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.physics3d.cloth.ClothDriver
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.PlaneClothDriver
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Cloth simulated by the cloth system. Without a [driver] it is a [width] × [height] flag or banner pinned to the
 * object's top edge ([PlaneClothDriver]); equipment sets a driver that pins it to bones and writes cloth bones.
 */
@Serializable
data class ClothComponent(
    var profile: ClothProfile = flagProfile(),
    @field:Range(min = 0.01, step = 0.05) var width: Float = 1.5f,
    @field:Range(min = 0.01, step = 0.05) var height: Float = 1f,
    /** Runs the cloth in edit mode as well; otherwise the editor shows the animated (rest) pose. */
    var simulateInEditor: Boolean = false,
) : Component() {
    @Transient
    var driver: ClothDriver? = null

    /** World-space render positions, three floats per particle; refreshed every frame by the cloth system. */
    @Transient
    var positions: FloatArray = FloatArray(0)
        internal set

    /** False in edit mode, out of LOD, or once blended back to the animated pose. */
    @Transient
    var simulating: Boolean = false
        internal set

    /** What draws a cloth without a [driver]; kept by the cloth sheet system. Null for a garment or without a GPU. */
    @Transient
    var sheet: RenderComponent? = null
        internal set

    companion object {
        /** Pinned along one edge, free to swing far from the flat plane, feeling all of the object's motion. */
        fun flagProfile(): ClothProfile = ClothPreset.FLAG.profile()
    }
}
