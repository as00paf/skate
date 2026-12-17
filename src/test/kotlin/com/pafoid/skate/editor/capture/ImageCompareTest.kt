package com.pafoid.skate.editor.capture

import java.awt.image.BufferedImage
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CLI-19: a shot held against its baseline: tolerance, perceptual distance, masks, the share allowed, the diff. */
class ImageCompareTest {
    private fun image(w: Int = 8, h: Int = 4, rgb: (Int, Int) -> Int): BufferedImage =
        BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { img ->
            for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, rgb(x, y))
        }

    private val grey = image { _, _ -> 0x808080 }

    @Test
    fun SameImage_Matches_WithNoDifferingPixel() {
        val r = ImageCompare.compare(grey, image { _, _ -> 0x808080 })
        assertEquals(32, r.compared)
        assertEquals(0, r.different)
        assertEquals(0, r.maxDelta)
        assertTrue(r.matches)
    }

    @Test
    fun ChannelTolerance_AbsorbsSmallNoise_ButNotAColourChange() {
        val noisy = image { x, _ -> if (x == 0) 0x828080 else 0x808080 }
        assertTrue(ImageCompare.compare(grey, noisy).matches, "2 levels is within the default tolerance")
        val strict = ImageCompare.compare(grey, noisy, ImageCompare.Options(tolerance = 1))
        assertEquals(4, strict.different, "one column of 4 rows")
        assertEquals(2, strict.maxDelta)
        assertFalse(strict.matches)

        val red = image { x, y -> if (x < 2 && y < 2) 0xFF0000 else 0x808080 }
        val r = ImageCompare.compare(grey, red)
        assertEquals(4, r.different)
        assertEquals(4.0 / 32, r.share)
        assertFalse(r.matches)
    }

    @Test
    fun MaxDiff_AllowsAShareOfDifferingPixels() {
        val red = image { x, y -> if (x == 0 && y == 0) 0xFF0000 else 0x808080 }
        assertFalse(ImageCompare.compare(grey, red, ImageCompare.Options(maxDiff = 0.01)).matches, "1/32 > 1%")
        assertTrue(ImageCompare.compare(grey, red, ImageCompare.Options(maxDiff = 0.05)).matches, "1/32 <= 5%")
    }

    @Test
    fun Perceptual_IgnoresChangesTheEyeBarelySees() {
        // 10 levels of blue: over the channel tolerance, but a small perceived distance.
        val bluer = image { _, _ -> 0x80808A }
        assertFalse(ImageCompare.compare(grey, bluer).matches)
        assertTrue(ImageCompare.compare(grey, bluer, ImageCompare.Options(perceptual = 0.05)).matches)
        val red = image { _, _ -> 0xFF0000 }
        assertFalse(ImageCompare.compare(grey, red, ImageCompare.Options(perceptual = 0.05)).matches)
        assertTrue(ImageCompare.distance(0x000000, 0xFFFFFF) in 0.9..1.0)
        assertEquals(0.0, ImageCompare.distance(0x123456, 0x123456))
    }

    @Test
    fun Masks_LeaveRegionsOut_AndShowBlueInTheDiff() {
        val clock = image { x, y -> if (x >= 6 && y == 0) 0xFFFFFF else 0x808080 }
        val options = ImageCompare.Options(masks = listOf(ImageCompare.Mask(6, 0, 2, 1)))
        val masked = ImageCompare.compare(grey, clock, options)
        assertTrue(masked.matches)
        assertEquals(30, masked.compared)
        assertEquals(0xFF, masked.diff.getRGB(7, 0) and 0xFF, "masked pixels are tinted blue")
        assertTrue((masked.diff.getRGB(7, 0) shr 16 and 0xFF) < 0xFF)
    }

    @Test
    fun Diff_MarksDifferingPixelsRed_OnAFadedBaseline() {
        val red = image { x, y -> if (x == 3 && y == 2) 0x00FF00 else 0x808080 }
        val r = ImageCompare.compare(grey, red)
        assertEquals(ImageCompare.DIFF_RGB, r.diff.getRGB(3, 2) and 0xFFFFFF)
        val faded = r.diff.getRGB(0, 0) and 0xFF
        assertTrue(faded > 0xE0, "unchanged pixels are a light grey: $faded")
        assertEquals(128, r.maxDelta, "grey 0x80 against pure green")
    }

    @Test
    fun DifferentSizes_AreRefused() {
        assertFailsWith<IllegalArgumentException> { ImageCompare.compare(grey, image(w = 4) { _, _ -> 0 }) }
        assertFailsWith<IllegalArgumentException> { ImageCompare.Options(tolerance = 300) }
    }

    @Test
    fun CompareFiles_ReportsUnreadableAndResizedImages() {
        val dir = createTempDirectory("image-compare").toFile()
        try {
            val base = File(dir, "base.png").also { CaptureImages.write(grey, it) }
            val same = File(dir, "same.png").also { CaptureImages.write(grey, it) }
            val small = File(dir, "small.png").also { CaptureImages.write(image(w = 4) { _, _ -> 0 }, it) }
            val junk = File(dir, "junk.png").also { it.writeText("not a png") }
            val compared = ImageCompare.compareFiles(base, same)
            assertTrue(compared is ImageCompare.FileComparison.Compared && compared.result.matches)
            assertEquals(3, (compared as ImageCompare.FileComparison.Compared).cells("frame 0").size)
            assertEquals(ImageCompare.FileComparison.SizeChanged(8, 4, 4, 4), ImageCompare.compareFiles(base, small))
            assertEquals(ImageCompare.FileComparison.Unreadable(junk), ImageCompare.compareFiles(base, junk))
            val missing = File(dir, "missing.png")
            assertEquals(ImageCompare.FileComparison.Unreadable(missing), ImageCompare.compareFiles(missing, base))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Frame_RoundTripsAnImageThroughCapturedFrame() {
        val img = image { x, y -> (x * 30 shl 16) or (y * 60 shl 8) or 0x11 }
        val back = CaptureImages.image(CaptureImages.frame(img))
        for (y in 0 until img.height) for (x in 0 until img.width) assertEquals(img.getRGB(x, y), back.getRGB(x, y))
        assertEquals(3, CaptureImages.layout(3, 64, 32, columns = 3).columns)
        assertEquals(2, CaptureImages.layout(6, 64, 32, columns = 3).rows, "two rows of three")
    }
}
