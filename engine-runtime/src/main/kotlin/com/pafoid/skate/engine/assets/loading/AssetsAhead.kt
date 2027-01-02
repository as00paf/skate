package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.TextureData
import java.util.concurrent.ConcurrentHashMap

internal enum class AheadKind { TEXTURE, MODEL, ANIMATION }

/** [path] is a file on disk, [key] what the caches know it by. */
internal data class AheadItem(val kind: AheadKind, val key: String, val path: String)

/** Textures, models and clips loaded before they are used. Decoding runs on any thread, the rest on the main thread. */
internal class AssetsAhead(
    private val codec: AssetCodec,
    private val textures: ResourceCache<Texture>,
    private val models: ResourceCache<`3dModel`>,
    private val animations: ResourceCache<List<Animation>>,
    private val isThere: (String) -> Boolean,
) {
    private val textureLoads = AheadLoads<TextureData, Texture>(
        textures, codec::decodeTexture, { data, _ -> codec.textureUpload(data) }, codec::discardTexture,
    )
    private val modelLoads = AheadLoads<DecodedModel, `3dModel`>(
        models, codec::decodeModel, codec::modelBuild, codec::discardModel,
    )
    private val failedAnimations = ConcurrentHashMap<String, Throwable>()

    val waiting: List<AheadItem>
        get() = textureLoads.waiting.map { AheadItem(AheadKind.TEXTURE, it, it) } +
            modelLoads.waiting.map { AheadItem(AheadKind.MODEL, it, it) }

    /** Nothing to do for it: a clip that could not be read counts, as it is not tried again. */
    fun isLoaded(item: AheadItem): Boolean = when (item.kind) {
        AheadKind.TEXTURE -> textures[item.key] != null
        AheadKind.MODEL -> models[item.key] != null
        AheadKind.ANIMATION -> animations[item.key] != null || failedAnimations.containsKey(item.key)
    }

    /** Returns the error when it failed; what loads the asset later reports it too. */
    fun decode(item: AheadItem): Throwable? = when (item.kind) {
        AheadKind.TEXTURE -> textureLoads.decode(item.key, item.path)
        AheadKind.MODEL -> modelLoads.decode(item.key, item.key)
        AheadKind.ANIMATION -> decodeClips(item)
    }

    private fun decodeClips(item: AheadItem): Throwable? {
        if (animations[item.key] != null || !isThere(item.path)) return null
        return runCatching { codec.decodeAnimations(item.path) }
            .onSuccess { if (animations[item.key] == null) animations[item.key] = it }
            .onFailure { failedAnimations[item.key] = it }
            .exceptionOrNull()
    }

    /** One short step; true when [item] needs no more. Throws when the upload fails. */
    fun step(item: AheadItem): Boolean = when (item.kind) {
        AheadKind.TEXTURE -> textureLoads.step(item.key)
        AheadKind.MODEL -> modelLoads.step(item.key)
        AheadKind.ANIMATION -> true
    }

    fun drop(item: AheadItem) = when (item.kind) {
        AheadKind.TEXTURE -> textureLoads.drop(item.key)
        AheadKind.MODEL -> modelLoads.drop(item.key)
        AheadKind.ANIMATION -> Unit
    }

    fun takeTexture(key: String): Texture? = textureLoads.take(key)

    fun takeModel(key: String): `3dModel`? = modelLoads.take(key)

    fun takeClipFailure(key: String): Throwable? = failedAnimations.remove(key)

    fun dropAll() {
        textureLoads.dropAll()
        modelLoads.dropAll()
        failedAnimations.clear()
    }
}
