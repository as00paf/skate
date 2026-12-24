package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.platform.PlatformRuntime

enum class PlayMode { EDIT, PLAYING, PAUSED }

class PlayModeController(private val host: Host, private val platform: PlatformRuntime? = null) {

    fun interface Snapshot {
        fun restore()
    }

    interface Host {
        val isPlaying: Boolean
        val isPaused: Boolean
        fun setRuntimePlaying(playing: Boolean)
        fun setRuntimePaused(paused: Boolean)

        fun capture(): Snapshot?
    }

    private var snapshot: Snapshot? = null

    val mode: PlayMode
        get() = when {
            !host.isPlaying -> PlayMode.EDIT
            host.isPaused -> PlayMode.PAUSED
            else -> PlayMode.PLAYING
        }

    val canReset: Boolean get() = mode != PlayMode.EDIT && snapshot != null

    fun play() {
        when (mode) {
            PlayMode.EDIT -> {
                snapshot = host.capture() ?: return
                host.setRuntimePlaying(true)
                platform?.start()
            }
            PlayMode.PAUSED -> host.setRuntimePaused(false)
            PlayMode.PLAYING -> Unit
        }
    }

    fun pause() {
        if (mode == PlayMode.PLAYING) host.setRuntimePaused(true)
    }

    fun togglePause() {
        when (mode) {
            PlayMode.PLAYING -> pause()
            PlayMode.PAUSED -> play()
            PlayMode.EDIT -> Unit
        }
    }

    fun stop(restore: Boolean = true) {
        val saved = snapshot
        snapshot = null
        platform?.stop()
        if (mode == PlayMode.EDIT && saved == null) return
        host.setRuntimePaused(false)
        host.setRuntimePlaying(false)
        if (restore) saved?.restore()
    }

    fun togglePlay() = if (mode == PlayMode.EDIT) play() else stop()

    fun reset() {
        if (!canReset) return
        val wasPaused = mode == PlayMode.PAUSED
        snapshot?.restore()
        host.setRuntimePlaying(true)
        host.setRuntimePaused(wasPaused)
    }
}
