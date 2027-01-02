package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk
import java.io.File

class RepoSkaterAssets {
    private val james by lazy {
        AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")
    }
    private val clips = HashMap<String, Animation>()

    private fun engineFile(path: String) = File(path.replace("engine:", "assets/"))

    fun manager(): AssetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers {
            val path: String = firstArg()
            if (path.endsWith("james.glb")) james else `3dModel`(path, skeleton = Skeleton(Bone(0, "root"), 1))
        }
        every { it.loadAnimationSync(any(), any()) } answers {
            val path: String = firstArg()
            clips.getOrPut(path) {
                val file = engineFile(path).takeIf { f -> f.isFile }
                file?.let { AnimationLoader().loadAnimations(it.path).firstOrNull() }
                    ?: Animation("clip", emptyList(), 1f, path)
            }
        }
        val paths = mockk<AssetPaths>(relaxed = true)
        every { paths.localPath(any()) } answers { engineFile(firstArg()).path }
        every { paths.isThere(any()) } answers { File(firstArg<String>()).isFile }
        every { it.paths } returns paths
        every { it.readText(any()) } answers { engineFile(firstArg()).takeIf { f -> f.isFile }?.readText().orEmpty() }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }

    companion object {
        fun keepingVao(): VAOLoader = mockk<VAOLoader> {
            every {
                loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } answers {
                MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
            }
        }
    }
}
