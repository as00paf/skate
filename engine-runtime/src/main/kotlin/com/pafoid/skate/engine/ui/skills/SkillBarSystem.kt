package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillUseRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.gameplay.skills.SkillsSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent

/**
 * Shows the slots and cooldowns of the controlled character on the scene's [SkillBarWidget]s (the objects with a
 * [SkillBarComponent]), and hides them while no controlled character has skills.
 */
class SkillBarSystem(
    private val skills: SkillService,
    private val users: () -> SkillsSystem?,
) : System() {
    override val phase = SystemPhase.PRE_UPDATE
    override val runsWhilePaused get() = true

    private val bars = query(SkillBarComponent::class)
    private val characters = query(SkillsComponent::class)

    override fun update(dt: Float) {
        if (bars.entities.isEmpty()) return
        val owner = characters.entities
            .firstOrNull { isControlledCharacter(it) && it.getComponent<SkillsComponent>()?.enabled == true }
        val component = owner?.getComponent<SkillsComponent>()
        val slots = component?.slotSkills(skills.progress(component.profileName)).orEmpty()
        bars.forEach { bar ->
            bar.getComponent<UICanvasComponent>()?.computedVisible = owner != null
            if (owner == null || component == null) return@forEach
            cells(bar).forEach { cell ->
                val skill = slots[cell.name.removePrefix(SkillBarWidget.SLOT_PREFIX)]
                SkillBarWidget.show(cell, skill?.let { slot(owner, component, it) })
            }
        }
    }

    private fun cells(root: GameObject): List<GameObject> = root.children.flatMap {
        if (it.name.startsWith(SkillBarWidget.SLOT_PREFIX)) listOf(it) else cells(it)
    }

    private fun slot(owner: GameObject, component: SkillsComponent, skill: String): SkillBarSlot? {
        val definition = skills.definition(skill) ?: return null
        val left = skills.progress(component.profileName).cooldown(skill)
        val total = definition.active?.cooldown ?: 0f
        val refusal = users()?.canActivate(owner, skill)
        return SkillBarSlot(
            definition.nameKey,
            definition.icon,
            usable = refusal == null || refusal == SkillUseRefusal.COOLDOWN,
            cooldownLeft = left,
            cooldown = if (total > 0f) (left / total).coerceIn(0f, 1f) else 0f,
        )
    }
}
