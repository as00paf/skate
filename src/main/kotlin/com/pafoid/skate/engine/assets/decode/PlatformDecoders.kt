package com.pafoid.skate.engine.assets.decode

import java.util.ServiceLoader

/**
 * The platform's [ImageDecoder], [AudioDecoder] and [FontSource] (TLG-12 §6 slice 4). Each is the first one registered
 * as a `java.util.ServiceLoader` service; the desktop registers STB, `javax.sound` and Java2D ones. Tests may set
 * their own and [reset].
 */
object PlatformDecoders {
    private val services by lazy { Services() }

    private class Services {
        val image: ImageDecoder by lazy { find(ImageDecoder::class.java) }
        val audio: AudioDecoder by lazy { find(AudioDecoder::class.java) }
        val fonts: FontSource by lazy { find(FontSource::class.java) }
    }

    @Volatile private var imageOverride: ImageDecoder? = null
    @Volatile private var audioOverride: AudioDecoder? = null
    @Volatile private var fontsOverride: FontSource? = null

    var image: ImageDecoder
        get() = imageOverride ?: services.image
        set(value) { imageOverride = value }

    var audio: AudioDecoder
        get() = audioOverride ?: services.audio
        set(value) { audioOverride = value }

    var fonts: FontSource
        get() = fontsOverride ?: services.fonts
        set(value) { fontsOverride = value }

    /** Back to the registered services. */
    fun reset() {
        imageOverride = null
        audioOverride = null
        fontsOverride = null
    }

    internal fun <T> find(type: Class<T>, loader: ClassLoader? = PlatformDecoders::class.java.classLoader): T =
        ServiceLoader.load(type, loader).firstOrNull()
            ?: error("no ${type.simpleName} registered for this platform (META-INF/services/${type.name})")
}
