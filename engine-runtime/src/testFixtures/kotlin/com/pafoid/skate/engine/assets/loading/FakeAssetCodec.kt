package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.decode.DecodedImage
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.testing.orFail
import java.nio.ByteBuffer
import java.util.Collections

/** Records which thread made each call; paths ending in one of [fail] throw on decode. */
class FakeAssetCodec(private val fail: Set<String> = emptySet()) : AssetCodec {
    private class FakeModel(override val path: String) : DecodedModel

    val calls: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())

    private fun record(op: String, path: String) { calls += "$op $path" to Thread.currentThread().name }
    private fun check(path: String) { if (fail.any { path.endsWith(it) }) throw IllegalStateException("bad $path") }

    override fun decodeTexture(path: String): TextureData {
        record("decodeTexture", path); check(path)
        return TextureData(DecodedImage(1, 1, 4, ByteBuffer.allocateDirect(4)), false, path)
    }
    override fun uploadTexture(data: TextureData) = Texture(1, 1, 1, 4, false, data.filePath).also { record("uploadTexture", data.filePath.orFail()) }
    override fun discardTexture(data: TextureData) = record("discardTexture", data.filePath.orFail())
    override fun decodeModel(path: String): DecodedModel { record("decodeModel", path); check(path); return FakeModel(path) }
    override fun buildModel(decoded: DecodedModel, path: String) = `3dModel`(path = path).also { record("buildModel", path) }
    override fun discardModel(decoded: DecodedModel) = record("discardModel", decoded.path)
    override fun decodeAnimations(path: String): List<Animation> {
        record("decodeAnimation", path)
        check(path)
        return listOf(Animation("clip", emptyList(), 1f, path))
    }

    fun decodeThreads(): Set<String> = synchronized(calls) { calls.filter { it.first.startsWith("decode") }.map { it.second }.toSet() }
    fun ops(op: String): List<Pair<String, String>> = synchronized(calls) { calls.filter { it.first.startsWith("$op ") } }
}
