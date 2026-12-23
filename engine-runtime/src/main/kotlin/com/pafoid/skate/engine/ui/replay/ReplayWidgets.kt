package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiLayoutGroup
import com.pafoid.skate.engine.ui.UiLayoutKind
import org.joml.Vector4f

internal object ReplayWidgets {
    const val BAR_WIDTH = 1840f
    const val PADDING = 24f
    const val GAP = 16f
    const val BUTTON_HEIGHT = 64f
    const val FONT = 30f
    const val SMALL_FONT = 24f
    private val PANEL_COLOR = Vector4f(0.1f, 0.1f, 0.14f, 0.92f)
    private val QUIET_COLOR = Vector4f(0.8f, 0.8f, 0.85f, 1f)

    fun panel(page: ReplayPage, width: Float, rows: List<GameObject>, bottom: Boolean = false): GameObject {
        val heights = rows.map { it.getComponent<UIElementComponent>()?.height ?: 0f }
        val height = heights.sum() + GAP * (rows.size - 1) + 2 * PADDING
        val anchorY = if (bottom) 1f else 0.5f
        val layout = UiLayoutGroup(
            UiLayoutKind.VERTICAL,
            paddingLeft = PADDING, paddingTop = PADDING, paddingRight = PADDING, paddingBottom = PADDING,
            spacing = GAP, fillCross = true,
        )
        return GameObject(page.root).apply {
            val y = if (bottom) -PADDING else 0f
            addComponent(UIElementComponent(layout = layout).placed(0.5f, anchorY, 0f, y, width, height))
            addComponent(UIImageComponent(tint = Vector4f(PANEL_COLOR)))
            rows.forEach(::addChild)
        }
    }

    fun row(name: String, height: Float, cells: List<GameObject>): GameObject = GameObject(name).apply {
        val layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = GAP, fillCross = true)
        addComponent(UIElementComponent(height = height, layout = layout))
        val width = (BAR_WIDTH - 2 * PADDING - GAP * (cells.size - 1)) / cells.size
        cells.forEach { addChild(it.sized(width = width)) }
    }

    fun title(name: String, key: String) = text(name, 52f, 0.5f, key).sized(height = 72f)

    fun text(name: String, size: Float, alignX: Float, key: String = "") = GameObject(name).apply {
        addComponent(UIElementComponent())
        val color = if (size == SMALL_FONT) Vector4f(QUIET_COLOR) else Vector4f(1f, 1f, 1f, 1f)
        addComponent(UITextComponent(key = key, fontSize = size, alignX = alignX, color = color))
    }

    fun button(name: String) = GameObject(name).apply {
        addComponent(UIElementComponent(height = BUTTON_HEIGHT))
        addComponent(UIButtonComponent(labelKey = labelOf(name), fontSize = FONT))
    }

    private fun labelOf(name: String): String = when (name) {
        ReplayScreen.MARK_START -> "replay.mark_start"
        ReplayScreen.MARK_END -> "replay.mark_end"
        ReplayScreen.CLEAR_MARKS -> "replay.clear_marks"
        ReplayScreen.HIDE_CONTROLS -> "replay.hide_controls"
        ReplayScreen.SHOW_CONTROLS -> "replay.show_controls"
        ReplayScreen.BACK, ReplayScreen.PRESETS_BACK -> "pause.back"
        ReplayScreen.CANCEL -> "replay.cancel"
        ReplayScreen.SHOW_IN_FOLDER -> "replay.show_in_folder"
        ReplayScreen.DONE -> "replay.done"
        else -> VideoPreset.entries.firstOrNull { ReplayScreen.presetButton(it) == name }?.let(::presetKey).orEmpty()
    }

    private fun presetKey(preset: VideoPreset): String = "replay.preset.${preset.name.lowercase()}"

    fun GameObject.sized(width: Float? = null, height: Float? = null): GameObject = apply {
        getComponent<UIElementComponent>()?.let { element ->
            width?.let { element.width = it }
            height?.let { element.height = it }
        }
    }
}
