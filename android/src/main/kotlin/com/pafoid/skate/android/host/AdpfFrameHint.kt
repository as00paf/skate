package com.pafoid.skate.android.host

import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log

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
        const val TARGET_NANOS = 33_333_333L

        @Volatile
        var active = false
            private set
        private const val TAG = "SkateGles"
    }
}
