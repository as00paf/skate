package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiScreenMatch

/** What the Replay screen shows. One page at a time; each is a child of the canvas with this [root] name. */
enum class ReplayPage(val root: String, val firstFocus: String) {
    /** The timeline and the controls under the replay. */
    WATCH("Watch", ReplayScreen.PLAY),

    /** The replay alone, to steer the camera with every stick and key. */
    CLEAR("Clear", ReplayScreen.SHOW_CONTROLS),
    PRESETS("Presets", ReplayScreen.presetButton(VideoPreset.SHARE)),
    PROGRESS("Progress", ReplayScreen.CANCEL),
    RESULT("Result", ReplayScreen.DONE),
}

/** The Replay screen's UI tree. [ReplayScreenSystem] fills and runs it. */
object ReplayScreen {
    const val NAME = "ReplayScreen"
    const val TIME = "Time"
    const val CLIP = "Clip"
    const val TIMELINE = "Timeline"
    const val CLIP_RANGE = "ClipRange"
    const val PLAY = "Play"
    const val SPEED = "Speed"
    const val CAMERA = "Camera"
    const val HUD = "Hud"
    const val MARK_START = "MarkStart"
    const val MARK_END = "MarkEnd"
    const val CLEAR_MARKS = "ClearMarks"
    const val EXPORT = "Export"
    const val HIDE_CONTROLS = "HideControls"
    const val SHOW_CONTROLS = "ShowControls"
    const val BACK = "BackToMenu"
    const val HINT = "Hint"
    const val SUMMARY = "Summary"
    const val PRESETS_BACK = "PresetsBack"
    const val STAGE = "Stage"
    const val PROGRESS_BAR = "ProgressBar"
    const val CANCEL = "Cancel"
    const val RESULT_TITLE = "ResultTitle"
    const val RESULT_TEXT = "ResultText"
    const val RESULT_DETAIL = "ResultDetail"
    const val SHOW_IN_FOLDER = "ShowInFolder"
    const val DONE = "Done"

    private const val SORT_ORDER = 110

    fun presetButton(preset: VideoPreset): String = "Preset:${preset.name}"

    fun find(root: GameObject, name: String): GameObject? = PauseMenu.find(root, name)

    fun create(): GameObject = GameObject(NAME).apply {
        val canvas = UICanvasComponent(sortOrder = SORT_ORDER, visible = true, modal = true)
        canvas.screenMatch = UiScreenMatch.EXPAND
        addComponent(canvas)
        addComponent(UIElementComponent().stretched())
        addComponent(ReplayIgnored())
        addChild(ReplayScreenPages.watch())
        addChild(ReplayScreenPages.clear())
        addChild(ReplayScreenPages.presets())
        addChild(ReplayScreenPages.progress())
        addChild(ReplayScreenPages.result())
    }
}
