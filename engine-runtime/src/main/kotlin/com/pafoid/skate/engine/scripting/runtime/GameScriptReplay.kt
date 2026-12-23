package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.scripting.api.ScriptReplay
import com.pafoid.skate.engine.scripting.api.ScriptReplayCodes
import com.pafoid.skate.engine.scripting.api.ScriptReplayStages
import com.pafoid.skate.engine.scripting.api.ScriptReplayVideo
import com.pafoid.skate.engine.ui.replay.ReplayClipRequest
import com.pafoid.skate.engine.ui.replay.ReplayRefusal
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import com.pafoid.skate.engine.ui.replay.ReplayVideoFailure
import com.pafoid.skate.engine.ui.replay.ReplayVideoStage
import com.pafoid.skate.engine.ui.replay.ReplayVideoState
import java.util.Locale

/**
 * [ScriptReplay] over the engine's [ReplayRequestSystem] ([source], read at each call; null without one). Each
 * callback runs through [deliver], which queues it for the scripts' next frame.
 */
class GameScriptReplay(
    private val source: () -> ReplayRequestSystem?,
    private val deliver: (() -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptReplay {
    override val isAvailable: Boolean get() = source()?.isAvailable == true
    override val canExport: Boolean get() = source()?.canExport == true
    override val seconds: Float get() = source()?.seconds?.toFloat() ?: 0f
    override val isOpen: Boolean get() = source()?.isOpen == true
    override val isExporting: Boolean get() = source()?.isExporting == true
    override val presets: List<String> get() = PRESETS.keys.toList()

    override fun open(): Boolean = source()?.open() == true

    override fun export(
        preset: String,
        start: Float,
        end: Float,
        hud: Boolean,
        onProgress: (progress: Float, stage: String) -> Unit,
        onDone: (ScriptReplayVideo) -> Unit,
    ) {
        val quality = PRESETS[preset]
        val refused = when {
            quality == null -> {
                warn("Replay preset '$preset' is unknown: use one of ${presets.joinToString()}")
                ScriptReplayCodes.INVALID_PRESET
            }
            start.isNaN() || end.isNaN() -> ScriptReplayCodes.INVALID_CLIP
            else -> request(
                ReplayClipRequest(
                    start.toDouble(), end.toDouble(), quality, hud,
                    onProgress = { deliver { onProgress(it.progress, stageOf(it.stage)) } },
                    onDone = { deliver { onDone(videoOf(it)) } },
                ),
            )
        }
        if (refused != null) deliver { onDone(ScriptReplayVideo(ok = false, refused)) }
    }

    private fun request(clip: ReplayClipRequest): String? {
        val replay = source() ?: return ScriptReplayCodes.NO_REPLAY
        return replay.export(clip)?.let(::codeOf)
    }

    override fun cancel(): Boolean = source()?.cancel() == true
}

private val PRESETS = VideoPreset.entries.associateBy { it.name.lowercase(Locale.ROOT) }

private const val BYTES_PER_MEGABYTE = 1_000_000L

private fun codeOf(refusal: ReplayRefusal): String = when (refusal) {
    ReplayRefusal.NO_REPLAY -> ScriptReplayCodes.NO_REPLAY
    ReplayRefusal.UNSUPPORTED -> ScriptReplayCodes.UNSUPPORTED
    ReplayRefusal.BUSY -> ScriptReplayCodes.BUSY
    ReplayRefusal.EMPTY_CLIP -> ScriptReplayCodes.INVALID_CLIP
}

private fun stageOf(stage: ReplayVideoStage): String = when (stage) {
    ReplayVideoStage.PREPARING -> ScriptReplayStages.PREPARING
    ReplayVideoStage.SOUND -> ScriptReplayStages.SOUND
    ReplayVideoStage.PICTURE -> ScriptReplayStages.PICTURE
    ReplayVideoStage.SAVING -> ScriptReplayStages.SAVING
}

private fun videoOf(state: ReplayVideoState): ScriptReplayVideo = when (state) {
    is ReplayVideoState.Saved ->
        ScriptReplayVideo(ok = true, ScriptReplayCodes.SAVED, state.video.name, state.video.uri.toString())
    is ReplayVideoState.Failed -> failureOf(state.reason)
    else -> ScriptReplayVideo(ok = false, ScriptReplayCodes.CANCELLED)
}

private fun failureOf(reason: ReplayVideoFailure): ScriptReplayVideo = when (reason) {
    is ReplayVideoFailure.NotEnoughSpace -> ScriptReplayVideo(
        ok = false, ScriptReplayCodes.NOT_ENOUGH_SPACE,
        neededMegabytes = ((reason.neededBytes + BYTES_PER_MEGABYTE - 1) / BYTES_PER_MEGABYTE).toInt(),
        freeMegabytes = (reason.freeBytes / BYTES_PER_MEGABYTE).toInt(),
    )
    ReplayVideoFailure.DiskFull -> ScriptReplayVideo(ok = false, ScriptReplayCodes.DISK_FULL)
    ReplayVideoFailure.Other -> ScriptReplayVideo(ok = false, ScriptReplayCodes.FAILED)
}
