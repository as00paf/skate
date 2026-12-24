package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

class RunCaptureTest {

    private data class Written(val name: String, val width: Int, val height: Int, val pixels: ByteBuffer, val jpeg: Boolean)

    private val written = ArrayList<Written>()
    private val logs = ArrayList<String>()
    private var reads = 0

    /** Reads bottom-up like GL: row y (from the bottom) holds the value y in every channel, alpha 0. */
    private val device = mockk<RhiDevice> {
        every { readPixels(null, 0, any(), PixelFormat.RGBA8, any()) } answers {
            reads++
            val rect = arg<IntRect>(2)
            val out = arg<ByteBuffer>(4)
            for (y in 0 until rect.height) for (x in 0 until rect.width) for (c in 0 until 4) {
                out.put((y * rect.width + x) * 4 + c, if (c == 3) 0 else y.toByte())
            }
        }
    }

    private fun capture(shots: List<Double> = emptyList(), fps: Double = 0.0) =
        RunCapture(RunCapture.Config(File("out"), shots, fps), { f, w, h, px, jpeg -> written += Written(f.path.replace('\\', '/'), w, h, px, jpeg) }, logs::add)

    @Test
    fun Parse_WithoutDir_IsOff() {
        assertNull(RunCapture.parse(emptyMap()))
        assertNull(RunCapture.parse(mapOf(RunCapture.ENV_DIR to "  ", RunCapture.ENV_SHOTS to "1")))
    }

    @Test
    fun Parse_ReadsShotsAndFps_SkippingBadEntries() {
        val bad = ArrayList<String>()
        val config = RunCapture.parse(
            mapOf(RunCapture.ENV_DIR to "C:\\job", RunCapture.ENV_SHOTS to " 5, 2.5,abc,,-1,5 ", RunCapture.ENV_FPS to "10"),
            bad::add,
        ).orFail()
        assertEquals(File("C:\\job"), config.dir)
        assertEquals(listOf(5.0, 2.5), config.shots)
        assertEquals(10.0, config.fps)
        assertEquals(2, bad.size, "abc and -1 are reported: $bad")
    }

    @Test
    fun Parse_FpsOutOfRange_TurnsVideoOff() {
        val bad = ArrayList<String>()
        fun fps(vararg env: Pair<String, String>) =
            RunCapture.parse(mapOf(RunCapture.ENV_DIR to "d", *env), bad::add).orFail().fps
        assertEquals(0.0, fps(RunCapture.ENV_FPS to "500"))
        assertEquals(0.0, fps(RunCapture.ENV_FPS to "x"))
        assertEquals(0.0, fps())
        assertEquals(2, bad.size)
    }

    @Test
    fun Label_MatchesTheBuildQueueFormat() {
        assertEquals("5", RunCapture.label(5.0))
        assertEquals("0", RunCapture.label(0.0))
        assertEquals("2.5", RunCapture.label(2.5))
        assertEquals("0.25", RunCapture.label(0.25))
    }

    @Test
    fun Shots_AreWrittenOnTheFirstFrameAtOrPastTheirTime_Once() {
        val c = capture(shots = listOf(2.0, 0.5))
        c.onFrame(device, 0.1, 4, 3, closing = false)
        assertEquals(0, reads, "nothing due, no readback")
        c.onFrame(device, 0.6, 4, 3, closing = false)
        c.onFrame(device, 0.7, 4, 3, closing = false)
        c.onFrame(device, 2.3, 4, 3, closing = false)
        assertEquals(listOf("out/shot-0.5s.png", "out/shot-2s.png"), written.map { it.name })
        assertTrue(written.none { it.jpeg })
        assertEquals(2, reads)
    }

    @Test
    fun Closing_TakesTheShotsNotReachedYet_FromTheLastFrame() {
        val c = capture(shots = listOf(1.0, 10.0))
        c.onFrame(device, 9.97, 4, 3, closing = true)
        assertEquals(listOf("out/shot-1s.png", "out/shot-10s.png"), written.map { it.name })
        assertEquals(1, reads, "both shots share one readback")
        assertTrue(logs.any { "last frame" in it })
    }

    @Test
    fun Minimized_KeepsTheShotForALaterFrame() {
        val c = capture(shots = listOf(1.0))
        c.onFrame(device, 1.0, 0, 0, closing = false)
        c.onFrame(device, 1.1, 0, 0, closing = false)
        assertTrue(written.isEmpty())
        assertEquals(0, reads)
        c.onFrame(device, 1.2, 4, 3, closing = false)
        assertEquals(listOf("out/shot-1s.png"), written.map { it.name })
    }

    @Test
    fun Frames_FollowTheFpsGrid_AndSkipMissedSlots() {
        val c = capture(fps = 10.0)
        for (t in listOf(0.0, 0.05, 0.1, 0.12, 0.35, 0.36, 0.4)) c.onFrame(device, t, 2, 2, closing = false)
        assertEquals(listOf("frame-0000000.jpg", "frame-0000100.jpg", "frame-0000350.jpg", "frame-0000400.jpg"),
            written.map { it.name.substringAfterLast('/') })
        assertTrue(written.all { it.jpeg && it.name.startsWith("out/frames/") })
    }

    @Test
    fun NoFps_WritesNoFrames() {
        val c = capture()
        c.onFrame(device, 0.0, 2, 2, closing = false)
        c.onFrame(device, 5.0, 2, 2, closing = true)
        assertTrue(written.isEmpty())
        assertEquals(0, reads)
    }

    @Test
    fun Readback_IsFlippedTopDown_AndOpaque() {
        val c = capture(shots = listOf(0.0))
        c.onFrame(device, 0.0, 3, 4, closing = false)
        val shot = written.single()
        assertEquals(3, shot.width)
        assertEquals(4, shot.height)
        for (y in 0 until 4) for (x in 0 until 3) {
            val p = (y * 3 + x) * 4
            assertEquals((3 - y).toByte(), shot.pixels.get(p), "top row first: row $y holds the GL row ${3 - y}")
            assertEquals((-1).toByte(), shot.pixels.get(p + 3), "alpha forced opaque")
        }
    }

    @Test
    fun ReadbackFailure_TurnsCaptureOff() {
        val failing = mockk<RhiDevice> {
            every { readPixels(null, any(), any(), any(), any()) } throws IllegalStateException("not readable")
        }
        val c = capture(shots = listOf(0.0, 1.0))
        c.onFrame(failing, 0.0, 2, 2, closing = false)
        c.onFrame(failing, 1.0, 2, 2, closing = false)
        assertTrue(written.isEmpty())
        assertEquals(1, logs.count { "capture off" in it })
    }

    @Test
    fun NamedShot_IsWrittenOnTheNextFrame_Once() {
        val c = capture()
        c.shootNext("wizard")
        c.onFrame(device, 0.1, 4, 3, closing = false)
        c.onFrame(device, 0.2, 4, 3, closing = false)
        assertEquals(listOf("out/shot-wizard.png"), written.map { it.name })
    }
}
