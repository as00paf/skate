package com.pafoid.skate.android.host

import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log

/**
 * Android's dynamic performance framework: a hint session for the frame thread with the frame budget as its target.
 * Without it the scheduler sizes the thread from its recent load, and the Showcase's frame rate on a Pixel 8 Pro moved
 * between 15 and 28 fps from run to run on the same build. Null [manager] or a device without sessions: no hints.
 */
class AdpfFrameHint(
    private val manager: PerformanceHintManager?,
    private val targetNanos: Long = TARGET_NANOS,
) : FrameHint {
    private var session: PerformanceHintManager.Session? = null

    override fun begin() {
        session = manager?.createHintSession(intArrayOf(Process.myTid()), targetNanos)
        active = session != null
        Log.i(TAG, if (session != null) "Frame hint session, target ${targetNanos / 1_000} us" else "No frame hint session")
    }

    override fun frameDone(workNanos: Long) {
        if (workNanos > 0) session?.reportActualWorkDuration(workNanos)
    }

    override fun end() {
        session?.close()
        session = null
        active = false
    }

    companion object {
        /** 30 fps, the mobile target. */
        const val TARGET_NANOS = 33_333_333L

        /** A session is open now (the device record logs it). */
        @Volatile
        var active = false
            private set
        private const val TAG = "SkateGles"
    }
}
