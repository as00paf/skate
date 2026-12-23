package com.pafoid.skate.android.video

internal class SoundClock(delaySamples: Int, sampleRate: Int) {
    private val delayUs = delaySamples * MICROS_PER_SECOND / sampleRate
    private val halfPacketUs = PACKET_SAMPLES * MICROS_PER_SECOND / sampleRate / 2
    private var shiftUs: Long? = null

    fun videoTimeUs(packetTimeUs: Long): Long? {
        val shift = shiftUs ?: (if (packetTimeUs < 0) 0L else delayUs).also { shiftUs = it }
        val time = packetTimeUs - shift
        return if (time < -halfPacketUs) null else time.coerceAtLeast(0L)
    }

    companion object {
        const val USUAL_DELAY_SAMPLES = 2048
        private const val PACKET_SAMPLES = 1024L
        private const val MICROS_PER_SECOND = 1_000_000L
    }
}
