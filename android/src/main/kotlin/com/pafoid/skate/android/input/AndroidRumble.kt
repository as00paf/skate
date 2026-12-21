package com.pafoid.skate.android.input

import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import com.pafoid.skate.engine.input.RumbleBackend
import kotlin.math.roundToInt

class AndroidRumble(private val vibrators: (jid: Int) -> VibratorManager?) : RumbleBackend {
    override val supported: Boolean = true

    override fun setRumble(pad: Int, strong: Float, weak: Float) {
        val manager = vibrators(pad) ?: return
        try {
            val ids = manager.vibratorIds
            val amplitudes = RumbleMotors.amplitudes(ids.size, strong, weak)
            if (amplitudes.all { it == 0 }) {
                manager.cancel()
                return
            }
            val combined = CombinedVibration.startParallel()
            for (i in ids.indices) {
                if (amplitudes[i] > 0) combined.addVibrator(ids[i], VibrationEffect.createOneShot(HOLD_MILLIS, amplitudes[i]))
            }
            manager.vibrate(combined.combine())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Rumble on pad $pad failed: ${e.message}")
        }
    }

    companion object {
        const val HOLD_MILLIS = 10_000L
        private const val TAG = "SkateInput"
    }
}

object RumbleMotors {
    const val MAX_AMPLITUDE = 255

    fun amplitudes(count: Int, strong: Float, weak: Float): IntArray {
        val out = IntArray(count.coerceAtLeast(0))
        when (count) {
            0 -> Unit
            1 -> out[0] = amplitude(maxOf(strong, weak))
            else -> {
                out[0] = amplitude(strong)
                out[1] = amplitude(weak)
            }
        }
        return out
    }

    fun amplitude(speed: Float): Int =
        if (!(speed > 0f)) 0 else (speed.coerceAtMost(1f) * MAX_AMPLITUDE).roundToInt().coerceIn(1, MAX_AMPLITUDE)
}
