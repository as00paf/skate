package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.DecodedModelData
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.loaders.TextureLoader

/**
 * How [AssetsManager] turns files into textures, models and animations (AST-47). `decode*` is CPU only and safe on a
 * worker (STB, Assimp); `upload`/`build` must run on the main thread (GPU). Every decoded value is handed to exactly
 * one of `upload`/`build` or `discard*`. Tests swap in a fake to see which thread decodes.
 */
interface AssetCodec {
    fun decodeTexture(path: String): TextureData
    fun uploadTexture(data: TextureData): Texture
    fun discardTexture(data: TextureData)

    fun decodeModel(path: String): DecodedModel
    fun buildModel(decoded: DecodedModel, path: String): `3dModel`
    fun discardModel(decoded: DecodedModel)

    /** Animations hold no GPU data: the decoded clip is final. */
    fun decodeAnimation(path: String): Animation
}

/** The real codec: images through [TextureLoader]; models and clips from a cooked `.skmodel`, else Assimp ([AssimpLoader], [AnimationLoader]). */
internal class LoaderAssetCodec(
    private val textures: TextureLoader,
    private val models: AssimpLoader,
    private val animations: AnimationLoader,
    private val builder: ModelBuilder,
) : AssetCodec {
    override fun decodeTexture(path: String): TextureData = textures.decodeFromFile(path)
    override fun uploadTexture(data: TextureData): Texture = textures.upload(data)
    override fun discardTexture(data: TextureData) = textures.discard(data)

    /** A cooked `.skmodel` beside the file (an exported game, AST-72) is read without Assimp. */
    override fun decodeModel(path: String): DecodedModel =
        CookedModels.readFile(path)?.let { builder.decode(CookedModels.model(it, path), path) } ?: models.decodeModel(path)
    override fun buildModel(decoded: DecodedModel, path: String): `3dModel` = builder.build(decoded as DecodedModelData, path)
    override fun discardModel(decoded: DecodedModel) = builder.discard(decoded as DecodedModelData)

    override fun decodeAnimation(path: String): Animation =
        (CookedModels.readFile(path)?.clips?.takeIf { it.isNotEmpty() } ?: animations.loadAnimations(path))[0]
}
