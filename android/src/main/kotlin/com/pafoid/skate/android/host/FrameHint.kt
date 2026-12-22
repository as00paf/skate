package com.pafoid.skate.android.host

interface FrameHint {
    fun begin()

    fun frameDone(workNanos: Long)

    fun end()

    object None : FrameHint {
        override fun begin() = Unit
        override fun frameDone(workNanos: Long) = Unit
        override fun end() = Unit
    }
}
