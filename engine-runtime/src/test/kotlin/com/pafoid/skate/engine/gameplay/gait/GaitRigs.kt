package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk

/** The engine's characters and clips, loaded without a window. */
internal object GaitRigs {
    fun rig(model: String): Skeleton {
        val vao = mockk<VAOLoader>()
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(AssetPaths().localPath(model)).skeleton.orFail()
    }

    fun clip(path: String): Animation = AnimationLoader().loadAnimations(AssetPaths().localPath(path)).first()
}
