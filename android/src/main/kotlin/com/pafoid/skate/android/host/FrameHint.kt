package com.pafoid.skate.android.host

/**
 * Tells the system how long each frame's work takes, so it picks CPU clocks and cores for the frame thread
 * ([AdpfFrameHint]). All three calls come on the frame thread.
 */
interface FrameHint {
    /** Before the first frame. */
    fun begin()

    /** After each frame's work, before its present (the swap may wait for the display). */
    fun frameDone(workNanos: Long)

    /** After the last frame. */
    fun end()

    object None : FrameHint {
        override fun begin() = Unit
        override fun frameDone(workNanos: Long) = Unit
        override fun end() = Unit
    }
}
