package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk

internal class JacketModels {
    private val loader = AssimpLoader(
        mockk(relaxed = true),
        mockk<VAOLoader> {
            every {
                loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } answers {
                MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
            }
        },
    )
    val jacket = loader.loadModel("assets/Models/skate_jacket.glb")
    val source = checkNotNull(jacket.skeleton) { "the jacket has no skeleton" }
    val james = checkNotNull(loader.loadModel("assets/Models/james.glb").skeleton) { "James has no skeleton" }

    fun build(profile: ClothProfile): ClothRig =
        when (val result = ClothRig.build(jacket.mesh, source, james, profile)) {
            is ClothRigResult.Built -> result.rig
            is ClothRigResult.Refused -> error(result.reason)
        }
}
