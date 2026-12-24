package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiFillDirection
import com.pafoid.skate.engine.ui.UiLayoutGroup
import com.pafoid.skate.engine.ui.UiLayoutKind
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector4f
import kotlin.math.ceil

/** What a cell of the bar shows. [cooldownLeft] is in seconds, [cooldown] the share of it left, 1 right after use. */
data class SkillBarSlot(
    val nameKey: String,
    val icon: String,
    /** Whether a press would use the skill, leaving out a running cooldown. */
    val usable: Boolean,
    val cooldownLeft: Float,
    val cooldown: Float,
)

/**
 * The HUD skill bar: a cell for each slot, with the slot's key, the skill's icon (or its name) and the cooldown. A cell
 * is named after the input action of its slot (`Slot:skill.slot1`), so a game adds, removes and renames cells freely.
 */
object SkillBarWidget {
    const val NAME = "SkillBar"
    const val ROW = "Slots"
    const val SLOT_PREFIX = "Slot:"
    const val ICON = "Icon"
    const val LABEL = "Label"
    const val COOLDOWN = "Cooldown"
    const val SECONDS = "Seconds"
    const val KEY = "Key"

    const val CELL_SIZE = 120f
    const val SPACING = 12f
    private const val KEY_HEIGHT = 30f
    private const val MARGIN = 24f
    private const val UNUSABLE_OPACITY = 0.35f

    fun create(): GameObject = GameObject(NAME).apply {
        val actions = SkillSlots.ids
        addComponent(UICanvasComponent(sortOrder = 10).apply { screenMatch = UiScreenMatch.EXPAND })
        addComponent(UIElementComponent().stretched())
        addChild(GameObject(ROW).apply {
            val width = actions.size * (CELL_SIZE + SPACING) - SPACING
            val layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = SPACING, alignX = 0.5f)
            addComponent(
                UIElementComponent(layout = layout).placed(0.5f, 1f, 0f, -MARGIN, width, CELL_SIZE),
            )
            actions.forEach { addChild(cell(it)) }
        })
    }

    fun cell(action: String): GameObject = GameObject(SLOT_PREFIX + action).apply {
        addComponent(UIElementComponent(width = CELL_SIZE, height = CELL_SIZE))
        addChild(part("Frame").addComponent(UIImageComponent(tint = Vector4f(0.08f, 0.08f, 0.11f, 0.8f))))
        addChild(part(ICON, inset = 10f).addComponent(UIImageComponent()))
        addChild(part(LABEL, inset = 6f).addComponent(UITextComponent(fontSize = 22f, alignX = 0.5f)))
        addChild(
            part(COOLDOWN).addComponent(
                UIProgressBarComponent(
                    direction = UiFillDirection.TOP_TO_BOTTOM,
                    backgroundColor = Vector4f(0f, 0f, 0f, 0f),
                    fillColor = Vector4f(0f, 0f, 0f, 0.65f),
                ),
            ),
        )
        addChild(part(SECONDS).addComponent(UITextComponent(fontSize = 48f, alignX = 0.5f)))
        addChild(GameObject(KEY).apply {
            val placeholder = ActionPlaceholders.placeholder(action)
            addComponent(UIElementComponent().placed(0.5f, 0f, 0f, 0f, CELL_SIZE, KEY_HEIGHT))
            val args = listOf(placeholder)
            addComponent(UITextComponent(key = "skills.bar.key", args = args, fontSize = 20f, alignX = 0.5f))
        })
    }

    private fun part(name: String, inset: Float = 0f) = GameObject(name).apply {
        val size = CELL_SIZE - 2 * inset
        addComponent(UIElementComponent().placed(0.5f, 0f, 0f, inset, size, size))
    }

    /** Shows [slot] in [cell]; null: an empty slot. */
    fun show(cell: GameObject, slot: SkillBarSlot?) {
        val opacity = if (slot?.usable == true) 1f else UNUSABLE_OPACITY
        cell.child(ICON)?.apply {
            showImage(slot?.icon.orEmpty())
            getComponent<UIElementComponent>()?.opacity = opacity
        }
        val seconds = ceil(slot?.cooldownLeft ?: 0f).toInt()
        cell.child(LABEL)?.apply {
            showText(slot?.nameKey?.takeIf { slot.icon.isBlank() && seconds == 0 }.orEmpty())
            getComponent<UIElementComponent>()?.opacity = opacity
        }
        cell.child(COOLDOWN)?.getComponent<UIProgressBarComponent>()?.value = slot?.cooldown ?: 0f
        cell.child(SECONDS)?.showText(if (seconds > 0) "skills.bar.seconds" else "", listOf(seconds.toString()))
    }
}
