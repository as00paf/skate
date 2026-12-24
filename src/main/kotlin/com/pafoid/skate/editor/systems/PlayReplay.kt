package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.ui.actions.ReplayControls
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.ui.replay.ReplayClipRequest
import com.pafoid.skate.engine.ui.replay.ReplayRefusal
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import com.pafoid.skate.engine.ui.replay.ReplayVideoFailure
import com.pafoid.skate.engine.ui.replay.ReplayVideoStage
import com.pafoid.skate.engine.ui.replay.ReplayVideoState
import java.io.File

class PlayReplay(
    private val requests: () -> ReplayRequestSystem?,
    private val options: () -> ReplayOptions,
    private val isPlaying: () -> Boolean,
    private val notify: (Notice) -> Unit,
) : ReplayControls {
    class Notice(val key: String, val args: List<Any> = emptyList(), val error: Boolean = false)

    private var shownPercent = -1

    override val canOpen: Boolean
        get() = isPlaying() && requests()?.let { it.isAvailable && !it.isOpen && !it.isExporting } == true

    override val canExport: Boolean get() = canOpen && requests()?.canExport == true

    override val isExporting: Boolean get() = requests()?.isExporting == true

    override val exportSeconds: Float get() = options().exportSeconds

    override fun open() {
        if (canOpen) requests()?.open()
    }

    override fun toggleExport() {
        val replay = requests() ?: return
        if (replay.isExporting) replay.cancel() else if (isPlaying()) exportFrom(replay)
    }

    private fun exportFrom(replay: ReplayRequestSystem) {
        val end = replay.seconds
        val request = ReplayClipRequest(
            start = (end - exportSeconds).coerceAtLeast(0.0),
            end = end,
            preset = options().preset,
            hud = options().hud,
            onProgress = ::progressed,
            onDone = ::finished,
        )
        shownPercent = -1
        replay.export(request)?.let { notify(Notice(refusalKey(it), error = true)) }
    }

    private fun progressed(state: ReplayVideoState.Running) {
        val percent = (state.progress * PERCENT).toInt()
        if (percent == shownPercent) return
        shownPercent = percent
        val saving = state.stage == ReplayVideoStage.SAVING
        notify(if (saving) Notice("toast.replay.saving") else Notice("toast.replay.exporting", listOf(percent)))
    }

    private fun finished(state: ReplayVideoState) = notify(
        when (state) {
            is ReplayVideoState.Saved -> Notice("toast.replay.saved", listOf(File(state.video.uri).path))
            is ReplayVideoState.Failed -> failure(state.reason)
            else -> Notice("toast.replay.cancelled")
        },
    )

    private fun failure(reason: ReplayVideoFailure) = when (reason) {
        is ReplayVideoFailure.NotEnoughSpace -> Notice(
            "toast.replay.no_space",
            listOf(megabytes(reason.neededBytes), megabytes(reason.freeBytes)),
            error = true,
        )
        ReplayVideoFailure.DiskFull -> Notice("toast.replay.disk_full", error = true)
        ReplayVideoFailure.Other -> Notice("toast.replay.failed", error = true)
    }

    private fun refusalKey(refusal: ReplayRefusal) = when (refusal) {
        ReplayRefusal.NO_REPLAY, ReplayRefusal.EMPTY_CLIP -> "toast.replay.nothing"
        ReplayRefusal.UNSUPPORTED -> "toast.replay.unsupported"
        ReplayRefusal.BUSY -> "toast.replay.busy"
    }

    private fun megabytes(bytes: Long) = bytes / BYTES_PER_MEGABYTE

    private companion object {
        const val PERCENT = 100
        const val BYTES_PER_MEGABYTE = 1024L * 1024L
    }
}
