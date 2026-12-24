package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.quests.QuestReward
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.LevelCurve
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillModifier
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillRewards
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutGroup
import com.pafoid.skate.engine.ui.UiLayoutKind
import com.pafoid.skate.engine.ui.UiScreenMatch
import com.pafoid.skate.engine.ui.skills.SkillBarComponent
import com.pafoid.skate.engine.ui.skills.SkillBarWidget
import com.pafoid.skate.engine.ui.skills.SkillTreeWidget
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseSkills {

    const val AREA = "skills"
    const val SCRIPT = "ShowcaseSkills.lua"

    const val RUNNER = "[Skills] Runner"
    const val TANK = "[Skills] Mana tank"
    const val CANVAS = "[Skills] Panel canvas"
    const val TREE_SCREEN = "[UI] Skill tree"

    const val TREE = "showcase.agility"
    const val QUICK_FEET = "showcase.quickfeet"
    const val DASH = "showcase.dash"
    const val FOCUS = "showcase.focus"
    const val MANA = "mana"

    const val XP_ACTION = "showcase.skills.xp"
    const val UNLOCK_ACTION = "showcase.skills.unlock"
    const val RESPEC_ACTION = "showcase.skills.respec"

    private const val KEY_9 = 57
    private const val KEY_0 = 48
    private const val KEY_MINUS = 45
    private const val KEY_EQUAL = 61

    private const val QUICK_FEET_RANKS = 3
    private const val QUICK_FEET_FACTOR = 1.25f
    private const val MAX_LEVEL = 8
    private const val LEVEL_XP = 100
    private const val DASH_MANA = 4f
    private const val DASH_COOLDOWN = 3f
    private const val FOCUS_MANA = 5f
    private const val FOCUS_COOLDOWN = 8f
    private const val FOCUS_SECONDS = 5f

    private const val LANE_Z = 0.7f
    private const val LANE_HALF = 2.4f
    private const val RUNNER_REACH = 2f
    private const val BACK_Z = -1.2f
    private const val PIP_Y = 0.05f
    private const val PIP_HALF = 0.25f
    private const val TANK_X = 2.2f
    private const val TANK_HALF_HEIGHT = 0.5f

    private const val PANEL_WIDTH = 700f
    private const val PADDING = 20f
    private const val INNER_WIDTH = PANEL_WIDTH - 2 * PADDING
    private const val ROW = 32f
    private const val FONT = 24f

    private val PIPS = listOf(
        "[Skills] Quick feet rank 1" to -2.2f, "[Skills] Quick feet rank 2" to -1.5f,
        "[Skills] Quick feet rank 3" to -0.8f, "[Skills] Dash" to 0.3f, "[Skills] Focus" to 1.1f,
    )

    private val TEXT_COLOR = Vector4f(0.85f, 0.9f, 1f, 1f)
    private val HINT_COLOR = Vector4f(1f, 0.85f, 0.35f, 1f)
    private val GREY = Vector4f(0.5f, 0.5f, 0.55f, 1f)
    private val LANE_COLOR = Vector4f(0.2f, 0.24f, 0.32f, 1f)
    private val RUNNER_COLOR = Vector4f(0.2f, 0.75f, 0.85f, 1f)
    private val MANA_COLOR = Vector4f(0.25f, 0.4f, 0.95f, 1f)

    val STRING_KEYS = listOf(
        "title", "close", "level", "points", "speed", "mana", "keys", "keys.use", "none", "levelup", "unlocked", "used",
        "respec", "nopoints", "tree", "quickfeet", "quickfeet.text", "dash", "dash.text", "focus", "focus.text",
    ).map { "showcase.skills.$it" }

    val QUEST_REWARD = QuestReward(SkillRewards.POINTS)

    fun skillSet() = SkillSet(
        trees = listOf(SkillTree(TREE, "showcase.skills.tree")),
        skills = listOf(
            SkillDefinition(
                id = QUICK_FEET, tree = TREE,
                nameKey = "showcase.skills.quickfeet", descriptionKey = "showcase.skills.quickfeet.text",
                column = 1, maxRank = QUICK_FEET_RANKS,
                modifiers = listOf(SkillModifier(BuiltInStats.MOVE_SPEED, StatOp.MULTIPLY, QUICK_FEET_FACTOR)),
            ),
            SkillDefinition(
                id = DASH, tree = TREE,
                nameKey = "showcase.skills.dash", descriptionKey = "showcase.skills.dash.text",
                row = 1, requires = listOf(SkillRequirement(QUICK_FEET)), excludes = listOf(FOCUS),
                active = ActiveSkill(cooldown = DASH_COOLDOWN, costStat = MANA, costAmount = DASH_MANA),
            ),
            SkillDefinition(
                id = FOCUS, tree = TREE,
                nameKey = "showcase.skills.focus", descriptionKey = "showcase.skills.focus.text",
                column = 2, row = 1, requires = listOf(SkillRequirement(QUICK_FEET)),
                active = ActiveSkill(
                    cooldown = FOCUS_COOLDOWN, costStat = MANA, costAmount = FOCUS_MANA, duration = FOCUS_SECONDS,
                    modifiers = listOf(SkillModifier(BuiltInStats.MOVE_SPEED, StatOp.PERCENT_ADD, 1f)),
                ),
            ),
        ),
        levels = LevelCurve(maxLevel = MAX_LEVEL, baseXp = LEVEL_XP, growth = 1.0),
    )

    fun inputActions(): List<ProjectAction> = listOf(
        action(XP_ACTION, "Skills: gain XP", ActionBinding.Key(KEY_9)),
        action(UNLOCK_ACTION, "Skills: unlock the next skill", ActionBinding.Key(KEY_0)),
        action(RESPEC_ACTION, "Skills: take every skill back", ActionBinding.Key(KEY_MINUS)),
        action(
            SkillTreeWidget.ACTION, "Skills: open the skill tree",
            ActionBinding.Key(KEY_EQUAL), ActionBinding.GamepadButton(GamepadConstants.BUTTON_LS),
        ),
    )

    private fun action(id: String, name: String, vararg defaults: ActionBinding) =
        ProjectAction(id = id, name = name, category = "Showcase", defaults = defaults.toList())

    fun station(center: Vector3f, assets: String): List<GameObject> {
        fun at(x: Float, y: Float, z: Float) = Vector3f(center).add(x, y, z)
        val runner = box(RUNNER, at(-RUNNER_REACH, 0.4f, LANE_Z), Vector3f(0.25f, 0.35f, 0.25f), RUNNER_COLOR)
            .addComponent(StatsComponent(mutableListOf("${BuiltInStats.MOVE_SPEED}=1:0:10", "$MANA=10:0:10")))
            .addComponent(
                SkillsComponent(slots = mutableListOf("${SkillSlots.SLOT_1}=$DASH", "${SkillSlots.SLOT_2}=$FOCUS")),
            )
            .addComponent(InputStateComponent(source = InputSource.LOCAL))
            .addComponent(PlayerController())
        if (assets.isNotBlank()) runner.addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT))
        val pips = PIPS.map { (name, x) ->
            box(name, at(x, PIP_Y, BACK_Z), Vector3f(PIP_HALF, PIP_HALF, PIP_HALF), GREY)
        }
        return listOf(
            box("[Skills] Lane", at(0f, 0.03f, LANE_Z), Vector3f(LANE_HALF, 0.01f, 0.4f), LANE_COLOR),
            runner,
            box(TANK, at(TANK_X, TANK_HALF_HEIGHT, BACK_Z), Vector3f(0.3f, TANK_HALF_HEIGHT, 0.3f), MANA_COLOR),
        ) + pips
    }

    private fun box(name: String, pos: Vector3f, half: Vector3f, color: Vector4f) = GameObject(name)
        .addComponent(Transform(pos, half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(color))))

    fun treeScreen(): GameObject = UiFactory.create(UiKind.SKILL_TREE).apply { name = TREE_SCREEN }

    fun panel(): GameObject {
        val canvas = GameObject(CANVAS)
            .addComponent(
                UICanvasComponent(sortOrder = 40, visible = false).apply { screenMatch = UiScreenMatch.EXPAND },
            )
        val panel = GameObject("SkillsPanel")
            .addComponent(UIElementComponent().placed(0.5f, 0f, 0f, 140f, PANEL_WIDTH, 324f))
            .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f)))
        panel.addChild(text("SkillsTitle", "title", 12f, 400f, 34f))
        panel.addChild(
            node("SkillsClose", 560f, 12f, 120f, 56f)
                .addComponent(UIButtonComponent("showcase.skills.close", fontSize = FONT)),
        )
        listOf("level", "points", "speed", "mana").forEachIndexed { i, row ->
            panel.addChild(text("Skills_$row", row, 80f + i * ROW, 380f))
        }
        panel.addChild(bar())
        panel.addChild(text("SkillsLast", "none", 214f, INNER_WIDTH, color = HINT_COLOR))
        panel.addChild(text("SkillsKeys", "keys", 246f, INNER_WIDTH))
        panel.addChild(text("SkillsKeysUse", "keys.use", 278f, INNER_WIDTH))
        return canvas.apply { addChild(panel) }
    }

    private fun bar(): GameObject {
        val slots = listOf(SkillSlots.SLOT_1, SkillSlots.SLOT_2)
        val width = slots.size * (SkillBarWidget.CELL_SIZE + SkillBarWidget.SPACING) - SkillBarWidget.SPACING
        val bar = node("SkillsBar", PANEL_WIDTH - PADDING - width, 80f, width, SkillBarWidget.CELL_SIZE)
            .addComponent(SkillBarComponent())
        bar.getComponent<UIElementComponent>()?.layout =
            UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = SkillBarWidget.SPACING)
        slots.forEach { bar.addChild(SkillBarWidget.cell(it)) }
        return bar
    }

    @Suppress("LongParameterList")
    private fun text(
        name: String, key: String, y: Float, width: Float, size: Float = FONT, color: Vector4f = TEXT_COLOR,
    ) = node(name, PADDING, y, width, size + 8f)
        .addComponent(UITextComponent("showcase.skills.$key", listOf("", ""), Vector4f(color), size))

    private fun node(name: String, x: Float, y: Float, width: Float, height: Float) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, y, width, height))
}
