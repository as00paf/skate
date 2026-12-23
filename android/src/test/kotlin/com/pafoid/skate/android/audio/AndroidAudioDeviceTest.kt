package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.ReverbParams
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.util.ServiceLoader

class AndroidAudioDeviceTest {
    private val al = mockk<OpenAlNatives>(relaxed = true)
    private val device = OpenAlDevice(al)

    @Test
    fun serviceLoader_findsTheAndroidDevice_silentWithoutTheNativeLibrary() {
        val found = ServiceLoader.load(AudioDevice::class.java, javaClass.classLoader).toList()
        assertEquals(1, found.size)
        assertTrue(found.single() is AndroidAudioDevice)
        assertEquals(0L, found.single().openDevice())
        assertFalse(found.single().isSupported())
    }

    @Test
    fun androidDevice_withNatives_forwardsToOpenAl() {
        every { al.alcOpenDevice() } returns 42L
        assertEquals(42L, AndroidAudioDevice(al).openDevice())
    }

    @Test
    fun loopback_opensRendersAndChecksTheBuffer() {
        every { al.loopbackPresent() } returns true
        every { al.loopbackOpenDevice() } returns 7L
        every { al.loopbackCreateContext(7L, 48_000) } returns 9L
        val out = FloatArray(8)

        assertTrue(device.isLoopbackSupported())
        assertEquals(7L, device.openLoopbackDevice())
        assertEquals(9L, device.createLoopbackContext(7L, 48_000))
        device.renderSamples(7L, out, 4)
        verify { al.loopbackRender(7L, out, 4) }
        assertThrows(IllegalArgumentException::class.java) { device.renderSamples(7L, out, 5) }
    }

    @Test
    fun loopback_withoutTheExtension_opensNothing() {
        every { al.loopbackPresent() } returns false
        assertEquals(0L, device.openLoopbackDevice())
        assertEquals(0L, device.createLoopbackContext(0L, 48_000))
        verify(exactly = 0) { al.loopbackOpenDevice() }
        verify(exactly = 0) { al.loopbackCreateContext(any(), any()) }
    }

    @Test
    fun setOrientation_passesForwardThenUp() {
        device.setOrientation(floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 1f, 0f))
        verify { al.listenerOrientation(0f, 0f, -1f, 0f, 1f, 0f) }
    }

    @Test
    fun bufferData_shortArray_picksTheFormatFromStereo() {
        val pcm = ShortArray(8)
        device.bufferData(3, stereo = true, pcm = pcm, sampleRate = 44100)
        device.bufferData(4, stereo = false, pcm = pcm, sampleRate = 22050)
        verify { al.bufferShorts(3, Al.FORMAT_STEREO16, pcm, 0, 8, 44100) }
        verify { al.bufferShorts(4, Al.FORMAT_MONO16, pcm, 0, 8, 22050) }
    }

    @Test
    fun bufferData_directBytes_passesPositionAndRemaining() {
        val data = ByteBuffer.allocateDirect(16).apply { position(4); limit(12) }
        device.bufferData(1, Al.FORMAT_MONO8, data, 8000)
        verify { al.bufferDirect(1, Al.FORMAT_MONO8, data, 4, 8, 8000) }
        assertEquals("the caller's position is untouched", 4, data.position())
    }

    @Test
    fun bufferData_heapBytes_passesTheBackingArrayFromThePosition() {
        val array = ByteArray(16)
        val data = ByteBuffer.wrap(array, 2, 10).slice()
        data.position(3)
        device.bufferData(1, Al.FORMAT_MONO8, data, 8000)
        verify { al.bufferBytes(1, Al.FORMAT_MONO8, array, 5, 7, 8000) }
    }

    @Test
    fun bufferData_readOnlyBytes_copiesTheRemainingBytes() {
        val data = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4)).asReadOnlyBuffer().apply { position(1) }
        val copied = slot<ByteArray>()
        every { al.bufferBytes(any(), any(), capture(copied), any(), any(), any()) } returns Unit
        device.bufferData(1, Al.FORMAT_MONO8, data, 8000)
        assertArrayEquals(byteArrayOf(2, 3, 4), copied.captured)
        verify { al.bufferBytes(1, Al.FORMAT_MONO8, any(), 0, 3, 8000) }
        assertEquals(1, data.position())
    }

    @Test
    fun bufferData_directShorts_countsBytes() {
        val data = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asShortBuffer().apply { position(2) }
        device.bufferData(1, Al.FORMAT_STEREO16, data, 48000)
        verify { al.bufferDirect(1, Al.FORMAT_STEREO16, data, 4, 28, 48000) }
    }

    @Test
    fun bufferData_heapShorts_passesTheBackingArray() {
        val array = ShortArray(10)
        val data = ShortBuffer.wrap(array).apply { position(6) }
        device.bufferData(1, Al.FORMAT_MONO16, data, 48000)
        verify { al.bufferShorts(1, Al.FORMAT_MONO16, array, 6, 4, 48000) }
    }

    @Test
    fun bufferData_readOnlyShorts_copiesTheRemainingShorts() {
        val data = ShortBuffer.wrap(shortArrayOf(7, 8, 9)).asReadOnlyBuffer().apply { position(1) }
        val copied = slot<ShortArray>()
        every { al.bufferShorts(any(), any(), capture(copied), any(), any(), any()) } returns Unit
        device.bufferData(1, Al.FORMAT_MONO16, data, 48000)
        assertArrayEquals(shortArrayOf(8, 9), copied.captured)
    }

    @Test
    fun info_readsRateAndFrames() {
        every { al.bufferRate(5) } returns 44100
        every { al.bufferFrames(5) } returns 1000L
        assertEquals(BufferInfo(44100, 1000L), device.info(5))
    }

    @Test
    fun info_emptyBuffer_isNull() {
        every { al.bufferRate(5) } returns 44100
        every { al.bufferFrames(5) } returns -1L
        assertNull(device.info(5))
        every { al.bufferRate(6) } returns 0
        every { al.bufferFrames(6) } returns 10L
        assertNull(device.info(6))
    }

    @Test
    fun setLoopPoints_reportsWhatOpenAlAccepted() {
        every { al.setLoopPoints(2, 10, 500) } returns true
        assertTrue(device.setLoopPoints(2, 10L, 500L))
        assertFalse(device.setLoopPoints(3, 0L, 1L))
    }

    @Test
    fun setReverbParams_passesEveryParameterInOrder() {
        val params = ReverbParams(density = 0.1f, diffusion = 0.2f, gain = 0.3f, gainHF = 0.4f, decayTime = 0.5f,
            reflectionsGain = 0.6f, lateReverbGain = 0.7f)
        device.setReverbParams(9, params)
        verify { al.efxSetReverb(9, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f) }
    }

    @Test
    fun effects_mapToTheirNatives() {
        every { al.efxPresent() } returns true
        every { al.efxGenSlot() } returns 1
        every { al.efxGenReverb() } returns 2
        every { al.efxGenLowPass() } returns 3
        assertTrue(device.isSupported())
        assertEquals(1, device.createSlot())
        assertEquals(2, device.createReverbEffect())
        assertEquals(3, device.createFilter())
        device.attachEffect(1, 2)
        device.setLowPass(3, 1f, 0.5f)
        device.setDirectFilter(7, 3)
        device.setSend(7, 1, 3)
        verify { al.efxAttach(1, 2) }
        verify { al.efxSetLowPass(3, 1f, 0.5f) }
        verify { al.efxDirectFilter(7, 3) }
        verify { al.efxSend(7, 1, 3) }
    }

    @Test
    fun createCapabilities_callsNothing() {
        device.createCapabilities(42L)
        verify { al wasNot Called }
    }
}
