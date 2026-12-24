package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.weapons.AimDefinition
import com.pafoid.skate.engine.gameplay.weapons.AreaDefinition
import com.pafoid.skate.engine.gameplay.weapons.FlashDefinition
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind

object ThrowableSamples {
    private fun throwable(id: String, ammo: String, projectile: ProjectileDefinition) = WeaponDefinition(
        id = id, nameKey = "weapon.$id", weaponClass = WeaponClass.THROWN, dropPrefab = WeaponSamples.DROP_PREFAB,
        kind = WeaponKind.PROJECTILE, damage = 5f, roundsPerMinute = 90f, magazineSize = 1, ammoType = ammo,
        reloadSeconds = 0.7f, loudness = 6f, aim = AimDefinition(zoom = 1f, moveScale = 1f),
        projectile = projectile.copy(prefab = WeaponPrefabs.pathOf(id), gravityScale = 1f, liftDeg = 8f),
    )

    fun weapons(): List<WeaponDefinition> = listOf(
        throwable(
            WeaponSamples.FRAG, WeaponSamples.AMMO_FRAG,
            ProjectileDefinition(
                speed = 16f, contact = ProjectileContact.BOUNCE, fuseSeconds = 3f, splashRadius = 6f,
                splashDamage = 110f, splashImpulse = 200f,
            ),
        ),
        throwable(
            WeaponSamples.FLASH, WeaponSamples.AMMO_FLASH,
            ProjectileDefinition(
                speed = 16f, contact = ProjectileContact.BOUNCE, fuseSeconds = 1.8f,
                flash = FlashDefinition(radius = 18f, seconds = 4f),
            ),
        ),
        throwable(
            WeaponSamples.SMOKE, WeaponSamples.AMMO_SMOKE,
            ProjectileDefinition(
                speed = 14f, contact = ProjectileContact.BOUNCE, bounciness = 0.2f, fuseSeconds = 2f,
                area = AreaDefinition(radius = 4f, seconds = 14f, growSeconds = 1.5f, blocksSight = true),
            ),
        ),
        throwable(
            WeaponSamples.MOLOTOV, WeaponSamples.AMMO_MOLOTOV,
            ProjectileDefinition(
                speed = 14f, lifetime = 10f,
                area = AreaDefinition(radius = 3f, seconds = 7f, growSeconds = 0.3f, damagePerSecond = 20f),
            ),
        ),
        throwable(
            WeaponSamples.C4, WeaponSamples.AMMO_C4,
            ProjectileDefinition(
                speed = 8f, lifetime = 10f, contact = ProjectileContact.STICK, remote = true, splashRadius = 5f,
                splashDamage = 140f, splashImpulse = 300f,
            ),
        ),
    )
}
