package com.pafoid.skate.android.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class VideoFitTest {
    private val fullHd = PixelSize(1920, 1080)

    @Test
    fun aSupportedSize_isKept() = assertEquals(fullHd, fitVideo(fullHd, PixelSize(2, 2)) { true })

    @Test
    fun aLimitedEncoder_getsTheLargestSmallerSizeInTheSameShape() {
        assertEquals(PixelSize(1280, 720), fitVideo(fullHd, PixelSize(2, 2)) { it.width <= 1280 })
        assertEquals(PixelSize(960, 540), fitVideo(fullHd, PixelSize(2, 2)) { it.height < 720 })
    }

    @Test
    fun theSize_followsTheEncodersAlignment_andIsAlwaysEven() {
        assertEquals(PixelSize(1920, 1072), fitVideo(fullHd, PixelSize(16, 16)) { true })
        assertEquals(PixelSize(1920, 1080), fitVideo(fullHd, PixelSize(1, 1)) { true })
        assertEquals(PixelSize(480, 270), fitVideo(fullHd, PixelSize(1, 1)) { it.width < 640 })
    }

    @Test
    fun anEncoderThatTakesNothing_fails() {
        assertThrows(IOException::class.java) { fitVideo(fullHd, PixelSize(2, 2)) { false } }
        assertThrows(IOException::class.java) { fitVideo(PixelSize(2, 2), PixelSize(16, 16)) { true } }
    }
}
