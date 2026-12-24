package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.LevelCurve
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.testing.orFail

/** `feet` (3 ranks) leads to `dash` and `focus`, which exclude each other; `deep` needs level 2. */
val SKILL_UI_SET = SkillSet(
    trees = listOf(SkillTree("body", "tree.body"), SkillTree("mind", "tree.mind")),
    skills = listOf(
        SkillDefinition("feet", "body", "feet.name", "feet.text", column = 1, maxRank = 3),
        SkillDefinition(
            "dash", "body", "dash.name", "dash.text", column = 0, row = 1, requires = listOf(SkillRequirement("feet")),
            active = ActiveSkill(cooldown = 4f, costStat = "mana", costAmount = 40f), excludes = listOf("focus"),
        ),
        SkillDefinition(
            "focus", "body", "focus.name", "focus.text", icon = "Textures/focus.png", column = 2, row = 1,
            requires = listOf(SkillRequirement("feet", 2)), active = ActiveSkill(),
        ),
        SkillDefinition("deep", "mind", "deep.name", "deep.text", requiresLevel = 2),
    ),
    levels = LevelCurve(maxLevel = 5, startingPoints = 2),
)

fun GameObject.part(name: String): GameObject = PauseMenu.find(this, name).orFail()

fun GameObject.element(): UIElementComponent = getComponent<UIElementComponent>().orFail()

fun GameObject.textKey(): String = getComponent<UITextComponent>().orFail().key

fun GameObject.textArgs(): List<String> = getComponent<UITextComponent>().orFail().args
