package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.BAR_WIDTH
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.BUTTON_HEIGHT
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.FONT
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.PADDING
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.SMALL_FONT
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.button
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.panel
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.row
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.sized
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.text
import com.pafoid.skate.engine.ui.replay.ReplayWidgets.title
import org.joml.Vector4f

internal object ReplayScreenPages {
    private const val PANEL_WIDTH = 1100f
    private val CLIP_COLOR = Vector4f(1f, 0.8f, 0.2f, 1f)

    fun watch(): GameObject {
        val rows = listOf(
            row("Times", 40f, listOf(text(ReplayScreen.TIME, FONT, 0f), text(ReplayScreen.CLIP, FONT, 1f))),
            timeline(),
            row(
                "Playback", BUTTON_HEIGHT,
                listOf(
                    ReplayScreen.PLAY, ReplayScreen.SPEED, ReplayScreen.CAMERA, ReplayScreen.HUD,
                    ReplayScreen.HIDE_CONTROLS,
                ).map(::button),
            ),
            row(
                "ClipRow", BUTTON_HEIGHT,
                listOf(
                    ReplayScreen.MARK_START, ReplayScreen.MARK_END, ReplayScreen.CLEAR_MARKS, ReplayScreen.EXPORT,
                    ReplayScreen.BACK,
                ).map(::button),
            ),
            text(ReplayScreen.HINT, SMALL_FONT, 0.5f).sized(height = 32f),
        )
        return panel(ReplayPage.WATCH, BAR_WIDTH, rows, bottom = true)
    }

    fun clear(): GameObject = GameObject(ReplayPage.CLEAR.root).apply {
        addComponent(UIElementComponent().stretched())
        val show = button(ReplayScreen.SHOW_CONTROLS)
        show.getComponent<UIElementComponent>()?.apply {
            placed(1f, 1f, -PADDING, -PADDING, 420f, 48f)
            opacity = 0.6f
        }
        show.getComponent<UIButtonComponent>()?.fontSize = SMALL_FONT
        addChild(show)
    }

    fun presets(): GameObject {
        val presets = VideoPreset.entries.map { button(ReplayScreen.presetButton(it)) }
        val top = listOf(
            title("PresetsTitle", "replay.export.title"),
            text(ReplayScreen.SUMMARY, SMALL_FONT, 0.5f).sized(height = 36f),
        )
        return panel(ReplayPage.PRESETS, PANEL_WIDTH, top + presets + button(ReplayScreen.PRESETS_BACK))
    }

    fun progress(): GameObject {
        val bar = GameObject(ReplayScreen.PROGRESS_BAR).apply {
            addComponent(UIElementComponent(height = 36f))
            addComponent(UIProgressBarComponent())
        }
        val rows = listOf(
            title("ProgressTitle", "replay.progress.title"),
            text(ReplayScreen.STAGE, FONT, 0.5f).sized(height = 40f),
            bar,
            button(ReplayScreen.CANCEL),
        )
        return panel(ReplayPage.PROGRESS, PANEL_WIDTH, rows)
    }

    fun result(): GameObject = panel(
        ReplayPage.RESULT, PANEL_WIDTH,
        listOf(
            title(ReplayScreen.RESULT_TITLE, ""),
            text(ReplayScreen.RESULT_TEXT, FONT, 0.5f).sized(height = 40f),
            text(ReplayScreen.RESULT_DETAIL, SMALL_FONT, 0.5f).sized(height = 36f),
            button(ReplayScreen.SHOW_IN_FOLDER),
            button(ReplayScreen.DONE),
        ),
    )

    private fun timeline(): GameObject = GameObject("TimelineRow").apply {
        addComponent(UIElementComponent(height = 44f))
        addChild(GameObject(ReplayScreen.CLIP_RANGE).apply {
            addComponent(UIElementComponent(width = 0f, height = 10f))
            addComponent(UIImageComponent(tint = Vector4f(CLIP_COLOR)))
        })
        addChild(GameObject(ReplayScreen.TIMELINE).apply {
            addComponent(UIElementComponent().stretched(top = 14f))
            addComponent(UISliderComponent(step = TIMELINE_STEP))
        })
    }
}

private const val TIMELINE_STEP = 0.25f
