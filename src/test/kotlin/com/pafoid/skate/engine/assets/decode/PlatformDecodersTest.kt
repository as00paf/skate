package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.assets.decode.desktop.AwtFontSource
import com.pafoid.skate.engine.assets.decode.desktop.DesktopAudioDecoder
import com.pafoid.skate.engine.assets.decode.desktop.StbImageDecoder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** AST-71: the decoder seams find the desktop implementations as services, and tests can swap them. */
class PlatformDecodersTest {
    @AfterEach
    fun tearDown() = PlatformDecoders.reset()

    @Test
    fun Desktop_RegistersStbJavaSoundAndJava2D() {
        assertTrue(PlatformDecoders.image is StbImageDecoder)
        assertTrue(PlatformDecoders.audio is DesktopAudioDecoder)
        assertTrue(PlatformDecoders.fonts is AwtFontSource)
    }

    @Test
    fun Overrides_WinUntilReset() {
        val fake = FakeImageDecoder()
        val registered = PlatformDecoders.image
        PlatformDecoders.image = fake
        assertSame(fake, PlatformDecoders.image)
        PlatformDecoders.reset()
        assertSame(registered, PlatformDecoders.image)
    }

    @Test
    fun AMissingService_SaysWhatToRegister() {
        val e = assertThrows<IllegalStateException> { PlatformDecoders.find(UnregisteredDecoder::class.java) }
        assertTrue("META-INF/services" in e.message!!, e.message)
    }
}

/** A service nobody registers. */
interface UnregisteredDecoder
