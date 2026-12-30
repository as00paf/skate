package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.joml.Vector4f

object WeaponPrefabs {
    data class WeaponPrefab(val id: String, val path: String, val build: () -> GameObject)

    val SHOTS = listOf(
        WeaponPrefab(WeaponSamples.GRENADE_PREFAB_ID, WeaponSamples.GRENADE_PREFAB, ::grenade),
        WeaponPrefab("weapons.rocket", "Assets/Prefabs/Rocket.prefab", ::rocket),
        WeaponPrefab("weapons.frag", "Assets/Prefabs/Frag.prefab") { thrown("Frag", Vector4f(0.2f, 0.3f, 0.12f, 1f)) },
        WeaponPrefab("weapons.flash", "Assets/Prefabs/Flash.prefab") {
            thrown("Flash", Vector4f(0.9f, 0.9f, 0.95f, 1f))
        },
        WeaponPrefab("weapons.smoke", "Assets/Prefabs/Smoke.prefab") {
            thrown("Smoke", Vector4f(0.45f, 0.5f, 0.55f, 1f))
        },
        WeaponPrefab("weapons.molotov", "Assets/Prefabs/Molotov.prefab") {
            thrown("Molotov", Vector4f(0.75f, 0.35f, 0.08f, 1f))
        },
        WeaponPrefab("weapons.c4", "Assets/Prefabs/C4.prefab", ::charge),
    )

    val ALL = SHOTS + WeaponPrefab(WeaponSamples.DROP_PREFAB_ID, WeaponSamples.DROP_PREFAB, ::dropped)

    fun pathOf(weaponId: String): String = SHOTS.single { it.id == "weapons.$weaponId" }.path

    private fun grenade(): GameObject = GameObject("Grenade")
        .addComponent(Transform(Vector3f(), Vector3f(0.12f)))
        .addComponent(
            RenderComponent(
                `3dModel`(EngineDefaults.Models.SPHERE),
                Material(baseColor = Vector4f(0.15f, 0.2f, 0.15f, 1f), roughnessFactor = 0.5f),
            ),
        )

    private fun solid(name: String, model: String, scale: Vector3f, color: Vector4f): GameObject = GameObject(name)
        .addComponent(Transform(Vector3f(), scale))
        .addComponent(RenderComponent(`3dModel`(model), Material(baseColor = color, roughnessFactor = 0.5f)))

    private fun thrown(name: String, color: Vector4f): GameObject =
        solid(name, EngineDefaults.Models.SPHERE, Vector3f(0.07f), color)

    private fun charge(): GameObject =
        solid("C4", EngineDefaults.Models.CUBE, Vector3f(0.12f, 0.03f, 0.08f), Vector4f(0.75f, 0.68f, 0.5f, 1f))

    private fun rocket(): GameObject =
        solid("Rocket", EngineDefaults.Models.CUBE, Vector3f(0.05f, 0.05f, 0.25f), Vector4f(0.2f, 0.3f, 0.2f, 1f))
            .addComponent(
                ParticleEmitter(
                    maxParticles = 200, emissionRate = 120f, shape = EmissionShape.SPHERE, shapeRadius = 0.05f,
                    lifetimeMin = 0.5f, lifetimeMax = 1f, speedMin = 0.1f, speedMax = 0.4f,
                    startSize = 0.2f, endSize = 0.6f, lit = true,
                    startColor = Vector4f(0.85f, 0.8f, 0.75f, 0.8f), endColor = Vector4f(0.6f, 0.6f, 0.6f, 0f),
                ),
            )

    private fun dropped(): GameObject = GameObject("DroppedWeapon")
        .addComponent(Transform(Vector3f(), Vector3f(WeaponSamples.WEAPON_BOX)))
        .addComponent(
            RenderComponent(
                `3dModel`(EngineDefaults.Models.CUBE),
                Material(baseColor = Vector4f(0.12f, 0.12f, 0.14f, 1f), roughnessFactor = 0.5f),
            ),
        )
}
