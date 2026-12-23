package com.pafoid.skate.android

import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaFormat
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.video.MediaCodecEncoder
import com.pafoid.skate.android.video.MediaStoreGallery
import com.pafoid.skate.engine.assets.video.PublishedVideo
import com.pafoid.skate.engine.assets.video.VideoRequest
import com.pafoid.skate.engine.audio.replay.WavWriter
import com.pafoid.skate.engine.render.video.VideoEncoders
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.render.video.VideoSpec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class VideoExportDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = PlayerFiles(context).videos(GAME)
    private val gallery = MediaStoreGallery(context.contentResolver, GAME, context.packageName)
    private val folder = File(Environment.getExternalStorageDirectory(), "Movies/$GAME")
    private var published: PublishedVideo? = null

    @Before
    fun theDeviceIsFree() {
        val reason = DeviceState.notFree()
        assumeTrue("the device is not free: $reason", reason == null)
    }

    @After
    fun deleteTheVideo() {
        published?.let { context.contentResolver.delete(Uri.parse(it.uri.toString()), null) }
        store.deleteLeftovers()
        folder.deleteRecursively()
        shell("rm -rf '$folder'")
        shell("ls -d '$folder'").let { Log.i(PlayerActivity.TAG, "[video-export] left on the device: '${it.trim()}'") }
    }

    @Test
    fun encodedVideo_isAPlayableMp4WithSound_inTheMoviesFolder() {
        assertTrue("the platform's encoder", VideoEncoders.create() is MediaCodecEncoder)
        val frames = 45
        val preset = VideoPreset.SMALL
        val video = store.begin(VideoRequest("Main Scene", "mp4", preset, frames)).use { output ->
            tone(output.audio, frames.toDouble() / preset.fps)
            encode(preset.spec(output.file, output.audio), frames)
            assertTrue("hidden until published", folder.list().orEmpty().all { it.startsWith(".") })
            output.publish().also { published = it }
        }
        assertTrue("${video.name} is in ${folder.list().orEmpty().toList()}", File(folder, video.name).isFile)

        val check = VideoFileCheck(video)
        assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, check.video.mime)
        assertEquals(preset.width, check.video.format.getInteger(MediaFormat.KEY_WIDTH))
        assertEquals(preset.height, check.video.format.getInteger(MediaFormat.KEY_HEIGHT))
        assertEquals(frames, check.video.timesUs.size)
        val sorted = check.video.timesUs.sorted()
        sorted.forEachIndexed { k, time ->
            assertEquals("time of frame $k", k * 1e6 / preset.fps, time.toDouble(), 200.0)
        }
        assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, check.audio?.mime)
        val sound = check.sound()
        Log.i(PlayerActivity.TAG, "[video-export] tone at ${sound.startsAt} s of ${sound.seconds} s")
        assertTrue("the tone is heard: peak ${sound.peak}", sound.peak > 8_000)
        assertEquals("sound length", frames.toDouble() / preset.fps, sound.seconds, 0.1)
        assertEquals("the tone's start", TONE_START, sound.startsAt, 0.5 / preset.fps)

        for (index in listOf(0, frames / 2, frames - 1)) assertPattern(check.frame(index), index)
    }

    @Test
    fun aCancelledVideo_andACrashedOne_leaveNothing() {
        val frame = pattern(WIDTH, HEIGHT, 0)
        repeat(CANCELS) { frames ->
            store.begin(VideoRequest("Cancelled", "mp4", VideoPreset.SMALL, CANCELS)).use { output ->
                val encoder = MediaCodecEncoder()
                encoder.open(VideoSpec(WIDTH, HEIGHT, 30, output.file))
                repeat(frames) { encoder.writeFrame(frame.duplicate()) }
                encoder.cancel()
                assertFalse(output.file.exists())
            }
        }
        assertEquals(emptyList<Long>(), gallery.unfinished())

        val crashed = gallery.reserve("crashed.mp4")
        crashed.file.writeText("half a video")
        assertEquals(listOf(crashed.id), gallery.unfinished())
        store.deleteLeftovers()
        assertEquals(emptyList<Long>(), gallery.unfinished())
        assertFalse(crashed.file.exists())
        assertEquals(crashed.id, ContentUris.parseId(Uri.parse(crashed.uri.toString())))
    }

    private fun shell(command: String): String {
        val streams = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommandRw("sh")
        ParcelFileDescriptor.AutoCloseOutputStream(streams[1]).use { it.write("$command\n".toByteArray()) }
        return ParcelFileDescriptor.AutoCloseInputStream(streams[0]).use { it.readBytes().decodeToString() }
    }

    private fun encode(spec: VideoSpec, frames: Int) {
        val encoder = MediaCodecEncoder()
        encoder.open(spec)
        try {
            repeat(frames) { encoder.writeFrame(pattern(spec.width, spec.height, it)) }
            encoder.finish()
        } finally {
            encoder.cancel()
        }
    }

    private fun pattern(width: Int, height: Int, frame: Int): ByteBuffer {
        val row = { left: IntArray, right: IntArray ->
            ByteArray(width * 4) { i ->
                if (i % 4 == 3) -1 else (if (i / 4 < width / 2) left else right)[i % 4].toByte()
            }
        }
        val top = row(GREEN, GREEN)
        val even = row(RED, BLUE)
        val odd = row(BLUE, RED)
        val rgba = ByteBuffer.allocateDirect(width * height * 4)
        for (y in 0 until height) rgba.put(if (y < height / 4) top else if (frame % 2 == 0) even else odd)
        rgba.flip()
        return rgba
    }

    private fun assertPattern(frame: Bitmap, index: Int) {
        val (left, right) = if (index % 2 == 0) RED to BLUE else BLUE to RED
        assertColour("frame $index, top", GREEN, frame.getPixel(frame.width / 2, frame.height / 8))
        assertColour("frame $index, left", left, frame.getPixel(frame.width / 4, frame.height * 3 / 4))
        assertColour("frame $index, right", right, frame.getPixel(frame.width * 3 / 4, frame.height * 3 / 4))
    }

    private fun assertColour(what: String, expected: IntArray, pixel: Int) {
        val actual = intArrayOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        val differs = expected.indices.any { abs(expected[it] - actual[it]) > COLOUR_TOLERANCE }
        if (differs) assertArrayEquals(what, expected, actual)
    }

    private fun tone(file: File, seconds: Double) = WavWriter(file, RATE).use { wav ->
        val count = (seconds * RATE).toInt()
        val start = (TONE_START * RATE).toInt() * 2
        wav.write(FloatArray(count * 2) { if (it < start) 0f else sin(it / 2 * 0.06f) * 0.5f }, count)
    }

    private companion object {
        const val GAME = "Skate Export Test"
        const val WIDTH = 640
        const val HEIGHT = 360
        const val CANCELS = 20
        const val TONE_START = 0.5
        const val RATE = 48_000
        const val COLOUR_TOLERANCE = 12
        val RED = intArrayOf(200, 40, 40)
        val GREEN = intArrayOf(40, 160, 60)
        val BLUE = intArrayOf(40, 90, 200)
    }
}
