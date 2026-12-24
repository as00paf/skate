package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.Blast
import com.pafoid.skate.engine.gameplay.combat.Blasts
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f

internal class ProjectileEnd(
    val point: Vector3f,
    val normal: Vector3f = Vector3f(WORLD_UP),
    val surface: String = "",
    val direct: GameObject? = null,
)

internal class ProjectileEffects(
    private val events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
    private val spawn: (String) -> GameObject?,
    private val addToScene: (GameObject) -> Unit,
) {
    private val blasts = Blasts(events, queries)

    fun goOff(go: GameObject, p: ProjectileComponent, end: ProjectileEnd) {
        val spec = p.spec
        go.destroy()
        if (p.splashRadius > 0f) explode(p, end)
        if (spec.flash.radius > 0f) {
            val point = Vector3f(end.normal).mul(OFF_SURFACE).add(end.point)
            events.publish(FlashWentOff(p.owner, point, spec.flash.radius, spec.flash.seconds))
        }
        if (spec.area.radius > 0f) addToScene(areaOf(p, spec.area, end))
    }

    private fun explode(p: ProjectileComponent, end: ProjectileEnd) {
        val blast = Blast(
            end.point, p.splashRadius, p.splashDamage, p.splashImpulse, p.damageType, p.owner,
            normal = end.normal, surface = end.surface, undamaged = end.direct,
            prefab = p.spec.blastPrefab, weaponId = p.weaponId,
        )
        val owner = p.owner
        blasts.explode(blast).forEach {
            if (owner != null && it.damage > 0f && it.target !== owner) {
                events.publish(WeaponHit(owner, p.weaponId, it.target, Vector3f(it.point), it.damage))
            }
        }
    }

    private fun areaOf(p: ProjectileComponent, area: AreaDefinition, end: ProjectileEnd): GameObject {
        val go = area.prefab.takeIf { it.isNotBlank() }?.let(spawn)
            ?: GameObject("Area ${p.weaponId}").addComponent(AreaLooks.of(area))
        val transform = go.getComponent<Transform>() ?: Transform().also { go.addComponent(it) }
        transform.translation.set(groundUnder(end))
        transform.worldMatrix.setTranslation(transform.translation)
        go.getComponent<AreaEffectComponent>()?.let(go::removeComponent)
        val effect = AreaEffectComponent(
            area.radius, area.seconds, area.growSeconds, area.damagePerSecond, area.damageType, area.blocksSight,
        )
        effect.owner = p.owner
        go.isRuntimeOnly = true
        return go.addComponent(effect)
    }

    private fun groundUnder(end: ProjectileEnd): Vector3f {
        val from = Vector3f(end.normal).mul(OFF_SURFACE).add(end.point)
        val to = Vector3f(from).sub(0f, FALL_REACH, 0f)
        return queries()?.raycastAll(from, to)?.firstOrNull { !Combat.isCharacter(it.gameObject) }?.point ?: end.point
    }

    fun hit(p: ProjectileComponent, target: GameObject, point: Vector3f, normal: Vector3f) {
        val owner = p.owner
        if (owner?.getComponent<AiComponent>() != null && Factions.allied(owner, target)) return
        events.publish(HitEvent(owner, target, p.damage, p.damageType, Vector3f(point), Vector3f(normal)))
        if (owner != null) events.publish(WeaponHit(owner, p.weaponId, target, Vector3f(point), p.damage))
    }

    private companion object {
        const val OFF_SURFACE = 0.15f
        const val FALL_REACH = 30f
    }
}
