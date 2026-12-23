package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import java.io.File
import java.util.Locale
import kotlin.math.floor

internal data class ReplayWatchView(
    val camera: ReplayCameraMode,
    val hud: Boolean,
    val canExport: Boolean,
    val scheme: InputScheme,
    val askedSeconds: Double?,
) {
    val hintKey: String
        get() {
            val device = if (scheme == InputScheme.GAMEPAD) "gamepad" else "keyboard"
            return when (camera) {
                ReplayCameraMode.ORBIT, ReplayCameraMode.FREE -> "replay.hint.${camera.name.lowercase()}.$device"
                else -> "replay.hint.camera"
            }
        }
}

internal class ReplayScreenView(val root: GameObject) {
    val timeline: UISliderComponent get() = component(ReplayScreen.TIMELINE)

    var page = ReplayPage.WATCH
        private set

    fun show(next: ReplayPage, focus: String = next.firstFocus) {
        page = next
        ReplayPage.entries.forEach { element(it.root).visible = it == next }
        element(focus).requestFocus()
    }

    fun button(name: String): UIButtonComponent = component(name)

    fun watch(transport: ReplayTransport, view: ReplayWatchView) {
        val asked = view.askedSeconds
        if (asked == null) {
            text(ReplayScreen.TIME, "replay.time", time(transport.position), time(transport.duration))
        } else {
            text(
                ReplayScreen.TIME, "replay.time.limited",
                time(transport.position), time(transport.duration), seconds(asked),
            )
        }
        text(
            ReplayScreen.CLIP, "replay.clip",
            time(transport.clipStart), time(transport.clipEnd), seconds(transport.clipSeconds),
        )
        timeline.max = transport.duration.toFloat()
        if (!timeline.dragging) timeline.value = transport.position.toFloat()
        val duration = transport.duration.coerceAtLeast(1e-6)
        element(ReplayScreen.CLIP_RANGE).anchors(
            (transport.clipStart / duration).toFloat(), 0f, (transport.clipEnd / duration).toFloat(), 0f,
        )
        button(ReplayScreen.PLAY).labelKey = if (transport.playback.playing) "replay.pause" else "replay.play"
        button(ReplayScreen.SPEED).setLabel("replay.speed", listOf(speed(transport.playback.speed)))
        button(ReplayScreen.CAMERA).labelKey = "replay.camera.${view.camera.name.lowercase()}"
        button(ReplayScreen.HUD).labelKey = if (view.hud) "replay.hud.on" else "replay.hud.off"
        button(ReplayScreen.EXPORT).labelKey = if (view.canExport) "replay.export" else "replay.export.unavailable"
        element(ReplayScreen.EXPORT).interactable = view.canExport
        text(ReplayScreen.HINT, view.hintKey)
    }

    fun presets(clipSeconds: Double, camera: ReplayCameraMode, hud: Boolean) = text(
        ReplayScreen.SUMMARY, "replay.export.summary", seconds(clipSeconds),
        "@replay.camera.${camera.name.lowercase()}", if (hud) "@replay.hud.on" else "@replay.hud.off",
    )

    fun progress(running: ReplayVideoState.Running) {
        val percent = (running.progress * PERCENT).toInt().toString()
        text(ReplayScreen.STAGE, "replay.progress.${running.stage.name.lowercase()}", percent)
        component<UIProgressBarComponent>(ReplayScreen.PROGRESS_BAR).value = running.progress
        element(ReplayScreen.CANCEL).interactable = running.stage != ReplayVideoStage.SAVING
    }

    fun saved(state: ReplayVideoState.Saved, canShowInFolder: Boolean) {
        val video = state.video
        val folder = if (video.uri.scheme == "file") File(video.uri).parent.orEmpty() else ""
        text(ReplayScreen.RESULT_TITLE, "replay.saved.title")
        text(ReplayScreen.RESULT_TEXT, "replay.saved.name", video.name)
        text(ReplayScreen.RESULT_DETAIL, "replay.saved.folder", folder)
        component<UITextComponent>(ReplayScreen.RESULT_TEXT).fontSize = fit(video.name.length, RESULT_FONT)
        component<UITextComponent>(ReplayScreen.RESULT_DETAIL).fontSize = fit(folder.length, DETAIL_FONT)
        element(ReplayScreen.SHOW_IN_FOLDER).visible = canShowInFolder
    }

    fun failed(state: ReplayVideoState.Failed) {
        text(ReplayScreen.RESULT_TITLE, "replay.failed.title")
        when (val reason = state.reason) {
            is ReplayVideoFailure.NotEnoughSpace -> {
                text(ReplayScreen.RESULT_TEXT, "replay.failed.no_space")
                text(
                    ReplayScreen.RESULT_DETAIL, "replay.failed.no_space.detail",
                    ((reason.neededBytes + MEGABYTE - 1) / MEGABYTE).toString(),
                    (reason.freeBytes / MEGABYTE).toString(),
                )
            }
            ReplayVideoFailure.DiskFull -> {
                text(ReplayScreen.RESULT_TEXT, "replay.failed.disk_full")
                text(ReplayScreen.RESULT_DETAIL, "replay.failed.disk_full.detail")
            }
            ReplayVideoFailure.Other -> {
                text(ReplayScreen.RESULT_TEXT, "replay.failed.other")
                text(ReplayScreen.RESULT_DETAIL, "replay.failed.other.detail")
            }
        }
        component<UITextComponent>(ReplayScreen.RESULT_TEXT).fontSize = fit(0, RESULT_FONT)
        component<UITextComponent>(ReplayScreen.RESULT_DETAIL).fontSize = fit(0, DETAIL_FONT)
        element(ReplayScreen.SHOW_IN_FOLDER).visible = false
    }

    private fun text(name: String, key: String, vararg args: String) {
        val text = component<UITextComponent>(name)
        text.key = key
        text.args = args.asList()
    }

    private fun element(name: String): UIElementComponent = component(name)

    private inline fun <reified T : Component> component(name: String): T =
        checkNotNull(ReplayScreen.find(root, name)?.getComponent<T>()) { "the Replay screen has no $name" }
}

private const val PERCENT = 100
private const val MEGABYTE = 1_000_000L
private const val RESULT_FONT = 30f
private const val DETAIL_FONT = 24f
private const val TEXT_WIDTH = 1040f
private const val GLYPH_ASPECT = 0.62f

private fun fit(characters: Int, size: Float): Float =
    if (characters * size * GLYPH_ASPECT > TEXT_WIDTH) TEXT_WIDTH / (characters * GLYPH_ASPECT) else size

private fun time(seconds: Double): String {
    val tenths = (seconds.coerceAtLeast(0.0) * 10).toLong()
    return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10)
}

private fun seconds(value: Double): String = String.format(Locale.ROOT, "%.1f", floor(value * 10) / 10)

private fun speed(value: Float): String = if (value % 1f == 0f) value.toInt().toString() else value.toString()
