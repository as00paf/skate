package com.pafoid.skate.engine.assets.loading

/** One kind of asset file, decoded from its bytes. */
open class GuidAssetCache<T : Any>(
    private val extension: String,
    private val decode: (ByteArray) -> T,
) : VersionedCache<T>() {
    override fun read(source: CachedAssetSource): T =
        decode(source.paths.readBytes(source.path) ?: error("no .$extension at ${source.path}"))
}
