package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpDecodedModel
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

/** The real codec: STB through [TextureLoader], Assimp through [AssimpLoader] and [AnimationLoader]. */
internal class LoaderAssetCodec(
    private val textures: TextureLoader,
    private val models: AssimpLoader,
    private val animations: AnimationLoader,
) : AssetCodec {
    override fun decodeTexture(path: String): TextureData = textures.decodeFromFile(path)
    override fun uploadTexture(data: TextureData): Texture = textures.upload(data)
    override fun discardTexture(data: TextureData) = textures.discard(data)

    override fun decodeModel(path: String): DecodedModel = models.decodeModel(path)
    override fun buildModel(decoded: DecodedModel, path: String): `3dModel` = models.buildModel(decoded as AssimpDecodedModel, path)
    override fun discardModel(decoded: DecodedModel) = models.releaseDecoded(decoded as AssimpDecodedModel)

    override fun decodeAnimation(path: String): Animation = animations.loadAnimations(path)[0]
}
