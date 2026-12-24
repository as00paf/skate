package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.skills.SkillNode
import com.pafoid.skate.engine.gameplay.skills.SkillNodeState
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiLayoutGroup
import com.pafoid.skate.engine.ui.UiLayoutKind
import com.pafoid.skate.engine.ui.UiModal
import com.pafoid.skate.engine.ui.UiModalStyle
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector4f

/** The skill tree screen: a tab for each tree, its skills with their links, and the selected skill's details. */
object SkillTreeWidget {
    const val NAME = "SkillTree"
    const val PANEL = "Panel"
    const val POINTS = "Points"
    const val LEVEL = "Level"
    const val TABS = "Tabs"
    const val AREA = "Tree"
    const val DETAILS = "Details"
    const val DESCRIPTION = "Description"
    const val STATUS = "Status"
    const val BUTTONS = "Buttons"
    const val UNLOCK = "Unlock"
    const val ASSIGN = "Assign"
    const val REFUND = "Refund"
    const val RESET = "Reset"
    const val CLOSE = "Close"

    /** Row of the slots to choose from, in place of the buttons while a skill is being assigned. */
    const val SLOTS = "Slots"

    /** Name prefixes of the slot buttons (`Slot:skill.slot1`), tree tabs (`Tab:body`) and skills (`Skill:dash`). */
    const val SLOT_PREFIX = "Slot:"
    const val TAB_PREFIX = "Tab:"
    const val SKILL_PREFIX = "Skill:"
    const val LINK_NAME = "Link"

    const val ICON = "Icon"
    const val LABEL = "Label"
    const val RANK = "Rank"
    const val SELECTED = "Selected"

    /** Gameplay action that opens the screen; defaults K and the left stick button (see [bindDefaults]). */
    const val ACTION = "skills"

    private const val PADDING_X = 40f
    const val PANEL_WIDTH = 1600f
    const val PANEL_HEIGHT = 1000f
    const val AREA_WIDTH = PANEL_WIDTH - 2 * PADDING_X
    const val AREA_HEIGHT = 520f

    private const val PADDING_Y = 28f
    private const val SPACING = 12f
    private const val TAB_HEIGHT = 56f
    private const val TAB_MAX_WIDTH = 320f
    private const val BUTTON_HEIGHT = 64f
    private const val BUTTON_COUNT = 5
    private const val LABEL_SIZE = 26f
    private const val RANK_SIZE = 22f

    private val TEXT_COLOR = Vector4f(1f, 1f, 1f, 1f)
    private val LOCKED_TEXT_COLOR = Vector4f(0.62f, 0.62f, 0.66f, 1f)
    private val LINK_COLOR = Vector4f(0.38f, 0.38f, 0.44f, 1f)
    private val OPEN_LINK_COLOR = Vector4f(0.95f, 0.75f, 0.2f, 1f)
    private val TAB_COLOR = UIButtonComponent().normalColor
    private val CURRENT_TAB_COLOR = Vector4f(0.16f, 0.36f, 0.62f, 1f)
    private val NODE_COLORS = mapOf(
        SkillNodeState.LOCKED to Vector4f(0.19f, 0.19f, 0.23f, 1f),
        SkillNodeState.AVAILABLE to Vector4f(0.16f, 0.36f, 0.62f, 1f),
        SkillNodeState.UNLOCKED to Vector4f(0.13f, 0.42f, 0.24f, 1f),
        SkillNodeState.MAXED to Vector4f(0.55f, 0.4f, 0.08f, 1f),
    )
    private const val FOCUS_LIGHTENING = 0.15f

    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        val defaults = listOf(
            ActionBinding.Key('K'.code),
            ActionBinding.GamepadButton(GamepadConstants.BUTTON_LS),
        )
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Skills", defaults = defaults))
    }

    fun create(): GameObject = UiModal.panel(
        NAME, 90, PANEL, UiModalStyle(PANEL_WIDTH, PANEL_HEIGHT, PADDING_X, PADDING_Y, SPACING, dimAlpha = 0.75f),
    ) {
        addChild(GameObject("Header").apply {
            addComponent(UIElementComponent(height = 64f))
            addChild(headerText("Title", "skills.title", 52f, 0f))
            addChild(headerText(LEVEL, "", 34f, 0.5f))
            addChild(headerText(POINTS, "", 34f, 1f))
        })
        addChild(row(TABS, TAB_HEIGHT))
        addChild(GameObject(AREA).apply { addComponent(UIElementComponent(height = AREA_HEIGHT)) })
        addChild(line(DETAILS, 36f, 44f))
        addChild(line(DESCRIPTION, 28f, 68f))
        addChild(line(STATUS, 28f, 36f))
        addChild(GameObject("Actions").apply {
            addComponent(UIElementComponent(height = BUTTON_HEIGHT))
            addChild(row(BUTTONS, BUTTON_HEIGHT).apply {
                getComponent<UIElementComponent>()?.stretched()
                addChild(button(UNLOCK, "skills.unlock"))
                addChild(button(ASSIGN, "skills.assign"))
                addChild(button(REFUND, "skills.refund"))
                addChild(button(RESET, "skills.reset"))
                addChild(button(CLOSE, "skills.close"))
            })
            addChild(row(SLOTS, BUTTON_HEIGHT).apply {
                getComponent<UIElementComponent>()?.stretched()?.visible = false
            })
        })
    }.apply { getComponent<UICanvasComponent>()?.screenMatch = UiScreenMatch.EXPAND }

    private fun row(name: String, height: Float) = GameObject(name).apply {
        val layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = SPACING, fillCross = true)
        addComponent(UIElementComponent(height = height, layout = layout))
    }

    private fun button(name: String, key: String) = GameObject(name).apply {
        addComponent(UIElementComponent(width = (AREA_WIDTH - (BUTTON_COUNT - 1) * SPACING) / BUTTON_COUNT))
        addComponent(UIButtonComponent(labelKey = key, fontSize = 28f))
    }

    /** [skillName] is the key of the skill the slot holds; null: it is empty. */
    internal fun showSlot(button: GameObject, action: String, skillName: String?, slots: Int) {
        button.getComponent<UIElementComponent>()?.width = (AREA_WIDTH - (slots - 1) * SPACING) / slots
        val key = ActionPlaceholders.placeholder(action)
        button.getComponent<UIButtonComponent>()?.apply {
            fontSize = LABEL_SIZE
            labelKey = if (skillName == null) "skills.slot.empty" else "skills.slot"
            labelArgs = listOfNotNull(key, skillName?.let { "@$it" })
        }
    }

    internal fun tab(name: String) = GameObject(name).apply {
        isRuntimeOnly = true
        addComponent(UIElementComponent())
        addComponent(UIButtonComponent(fontSize = 28f))
    }

    internal fun showTab(tab: GameObject, tree: SkillTree, trees: Int, rowWidth: Float, current: Boolean) {
        tab.getComponent<UIElementComponent>()?.width =
            ((rowWidth - (trees - 1) * SPACING) / trees).coerceAtMost(TAB_MAX_WIDTH)
        tab.getComponent<UIButtonComponent>()?.apply {
            labelKey = tree.nameKey
            normalColor = if (current) CURRENT_TAB_COLOR else TAB_COLOR
        }
    }

    internal fun skill(name: String) = GameObject(name).apply {
        isRuntimeOnly = true
        addComponent(UIElementComponent())
        addComponent(UIButtonComponent())
        addChild(GameObject(SELECTED).apply {
            addComponent(UIElementComponent())
            addComponent(UIImageComponent(tint = Vector4f(TEXT_COLOR)))
        })
        addChild(GameObject(ICON).apply {
            addComponent(UIElementComponent())
            addComponent(UIImageComponent())
        })
        addChild(GameObject(LABEL).apply {
            addComponent(UIElementComponent())
            addComponent(UITextComponent())
        })
        addChild(GameObject(RANK).apply {
            addComponent(UIElementComponent())
            addComponent(UITextComponent(key = "skills.rank", alignX = 1f, alignY = 1f))
        })
    }

    internal fun showSkill(button: GameObject, node: SkillNode, rect: UiRectF, scale: Float, selected: Boolean) {
        button.place(rect)
        val fill = NODE_COLORS.getValue(node.state)
        button.getComponent<UIButtonComponent>()?.apply {
            normalColor = Vector4f(fill)
            hoverColor = Vector4f(fill).add(FOCUS_LIGHTENING, FOCUS_LIGHTENING, FOCUS_LIGHTENING, 0f)
        }
        val inset = 10f * scale
        val iconSize = if (node.icon.isBlank()) 0f else rect.h - 2 * inset
        val labelX = if (iconSize > 0f) iconSize + 2 * inset + BAR * scale else inset + BAR * scale
        button.child(SELECTED)?.apply {
            place(UiRectF(0f, 0f, BAR * scale, rect.h))
            getComponent<UIElementComponent>()?.computedVisible = selected
        }
        button.child(ICON)?.apply {
            place(UiRectF(BAR * scale + inset, inset, iconSize, iconSize))
            showImage(node.icon)
        }
        val ink = if (node.state == SkillNodeState.LOCKED) LOCKED_TEXT_COLOR else TEXT_COLOR
        button.child(LABEL)?.apply {
            place(UiRectF(labelX, inset, rect.w - labelX - inset, rect.h * 0.5f))
            getComponent<UITextComponent>()?.apply {
                key = node.nameKey
                fontSize = LABEL_SIZE * scale
                color.set(ink)
            }
        }
        button.child(RANK)?.apply {
            place(UiRectF(labelX, inset, rect.w - labelX - inset, rect.h - 2 * inset))
            getComponent<UITextComponent>()?.apply {
                args = listOf(node.rank.toString(), node.maxRank.toString())
                fontSize = RANK_SIZE * scale
                color.set(ink)
            }
        }
    }

    /** Links are drawn under the skills; one from a skill the player has is lit. */
    internal fun link(piece: UiRectF, open: Boolean) = GameObject(LINK_NAME).apply {
        isRuntimeOnly = true
        addComponent(UIElementComponent(interactable = false, zOrder = if (open) -1 else -2))
        addComponent(UIImageComponent(tint = Vector4f(if (open) OPEN_LINK_COLOR else LINK_COLOR)))
        place(piece)
    }

    private const val BAR = 8f
}

private fun headerText(name: String, key: String, size: Float, align: Float) = GameObject(name).apply {
    addComponent(UIElementComponent().stretched())
    addComponent(UITextComponent(key = key, fontSize = size, alignX = align))
}

private fun line(name: String, size: Float, height: Float) = GameObject(name).apply {
    addComponent(UIElementComponent(height = height))
    addComponent(UITextComponent(fontSize = size))
}

internal fun GameObject.child(name: String): GameObject? = children.firstOrNull { it.name == name }

/** Puts the element at [rect] in its parent. */
internal fun GameObject.place(rect: UiRectF) {
    getComponent<UIElementComponent>()?.placed(0f, 0f, rect.x, rect.y, rect.w, rect.h)
}

/** Shows the texture at [path]; a blank path hides the image. */
internal fun GameObject.showImage(path: String) {
    getComponent<UIElementComponent>()?.computedVisible = path.isNotBlank()
    getComponent<UIImageComponent>()?.apply {
        if (texturePath != path) {
            texturePath = path
            texture = null
        }
    }
}

internal fun GameObject.showText(key: String, args: List<String> = emptyList()) {
    getComponent<UITextComponent>()?.let {
        it.key = key
        it.args = args
    }
}
