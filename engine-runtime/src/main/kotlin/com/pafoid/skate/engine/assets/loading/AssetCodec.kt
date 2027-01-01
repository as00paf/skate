package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.DecodedModelData
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.loaders.TextureLoader

/** `decode*` is CPU only and safe on a worker; `upload`/`build` run on the main thread. Each decoded value goes to exactly one of `upload`/`build` or `discard*`. */
interface AssetCodec {
    fun decodeTexture(path: String): TextureData
    fun uploadTexture(data: TextureData): Texture
    fun discardTexture(data: TextureData)

    /** [uploadTexture] in steps. */
    fun textureUpload(data: TextureData): AssetUpload<Texture> = AssetUpload { uploadTexture(data) }

    fun decodeModel(path: String): DecodedModel
    fun buildModel(decoded: DecodedModel, path: String): `3dModel`
    fun discardModel(decoded: DecodedModel)

    /** [buildModel] in steps. */
    fun modelBuild(decoded: DecodedModel, path: String): AssetUpload<`3dModel`> =
        AssetUpload { buildModel(decoded, path) }

    /** Every clip of the file, at least one. */
    fun decodeAnimations(path: String): List<Animation>
}

internal class LoaderAssetCodec(
    private val textures: TextureLoader,
    private val models: AssimpLoader,
    private val animations: AnimationLoader,
    private val builder: ModelBuilder,
    private val cooked: CachedModelReader = CachedModelReader.SIBLING_ONLY,
) : AssetCodec {
    override fun decodeTexture(path: String): TextureData = textures.decodeFromFile(path, forUpload = true)
    override fun uploadTexture(data: TextureData): Texture = textures.upload(data)
    override fun discardTexture(data: TextureData) = textures.discard(data)
    override fun textureUpload(data: TextureData): AssetUpload<Texture> =
        AssetUpload { with(textures) { uploadInSteps(data) } }

    /** A cooked `.skmodel` (beside the file or in the project's import cache) is read without Assimp. */
    override fun decodeModel(path: String): DecodedModel =
        cooked.read(path)?.let { builder.decode(CookedModels.model(it, path), path) } ?: models.decodeModel(path)
    override fun buildModel(decoded: DecodedModel, path: String): `3dModel` = builder.build(decoded as DecodedModelData, path)
    override fun discardModel(decoded: DecodedModel) = builder.discard(decoded as DecodedModelData)
    override fun modelBuild(decoded: DecodedModel, path: String): AssetUpload<`3dModel`> =
        builder.buildInSteps(decoded as DecodedModelData, path)

    override fun decodeAnimations(path: String): List<Animation> =
        cooked.read(path)?.clips?.takeIf { it.isNotEmpty() } ?: animations.loadAnimations(path)
}
