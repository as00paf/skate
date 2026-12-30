package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.audio.WeaponSoundKind
import com.pafoid.skate.engine.gameplay.weapons.AimDefinition
import com.pafoid.skate.engine.gameplay.weapons.AreaDefinition
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.FlashDefinition
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.ReloadMode
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind

internal class WeaponFields(val plain: DefinitionFields, val items: IdChoices, val prefabs: IdChoices)

internal fun interface WeaponInput<T> {
    fun draw(fields: WeaponFields, path: String, value: T, commit: (T) -> Unit)
}

internal class WeaponRow<T>(
    val path: String,
    private val input: WeaponInput<T>,
    val get: (WeaponDefinition) -> T,
    val set: WeaponDefinition.(T) -> WeaponDefinition,
    val shown: (WeaponDefinition) -> Boolean = { true },
) {
    fun draw(fields: WeaponFields, w: WeaponDefinition, commit: (WeaponDefinition) -> Unit) =
        input.draw(fields, path, get(w)) { commit(w.set(it)) }
}

internal class WeaponSection(
    val titleKey: String?,
    val rows: List<WeaponRow<*>>,
    private val shown: (WeaponDefinition) -> Boolean = { true },
) {
    fun rowsFor(w: WeaponDefinition): List<WeaponRow<*>> = if (shown(w)) rows.filter { it.shown(w) } else emptyList()
}

internal object WeaponRows {
    const val DEFAULT_FUSE = 3f

    private val text = WeaponInput<String> { fields, path, value, commit -> fields.plain.text(path, value, commit) }
    private val textKey = WeaponInput<String> { fields, path, value, commit ->
        fields.plain.textKey(path, value, commit)
    }
    private val decimal = WeaponInput<Float> { fields, path, value, commit ->
        fields.plain.decimal(path, value, commit)
    }
    private val whole = WeaponInput<Int> { fields, path, value, commit ->
        fields.plain.whole(path, value, commit = commit)
    }
    private val item = WeaponInput<String> { fields, path, value, commit ->
        fields.plain.reference(path, value, fields.items, commit = commit)
    }
    private val prefab = WeaponInput<String> { fields, path, value, commit ->
        fields.plain.reference(path, value, fields.prefabs, commit = commit)
    }
    private val toggle = WeaponInput<Boolean> { fields, path, value, commit -> fields.plain.flag(path, value, commit) }

    private fun <T : Enum<T>> choice(options: List<T>) =
        WeaponInput<T> { fields, path, value, commit -> fields.plain.choice(path, value, options, commit) }

    private val hitscan = { w: WeaponDefinition -> w.kind == WeaponKind.HITSCAN }
    private val projectile = { w: WeaponDefinition -> w.kind == WeaponKind.PROJECTILE }

    private fun WeaponDefinition.aim(change: AimDefinition.() -> AimDefinition) = copy(aim = aim.change())

    private fun WeaponDefinition.projectile(change: ProjectileDefinition.() -> ProjectileDefinition) =
        copy(projectile = projectile.change())

    private fun WeaponDefinition.flash(change: FlashDefinition.() -> FlashDefinition) =
        projectile { copy(flash = flash.change()) }

    private fun WeaponDefinition.area(change: AreaDefinition.() -> AreaDefinition) =
        projectile { copy(area = area.change()) }

    private fun ProjectileDefinition.ableToGoOff(): ProjectileDefinition {
        val waits = contact != ProjectileContact.DETONATE && fuseSeconds <= 0f && !remote
        return if (waits) copy(fuseSeconds = DEFAULT_FUSE) else this
    }

    private val general = WeaponSection(
        null,
        listOf(
            WeaponRow("nameKey", textKey, { it.nameKey }, { copy(nameKey = it) }),
            WeaponRow("weaponClass", choice(WeaponClass.entries), { it.weaponClass }, { copy(weaponClass = it) }),
            WeaponRow("kind", choice(WeaponKind.entries), { it.kind }, { copy(kind = it) }),
            WeaponRow("drawSeconds", decimal, { it.drawSeconds }, { copy(drawSeconds = it) }),
            WeaponRow("dropPrefab", prefab, { it.dropPrefab }, { copy(dropPrefab = it) }),
        ),
    )

    private val firing = WeaponSection(
        "weapons.section.firing",
        listOf(
            WeaponRow("damage", decimal, { it.damage }, { copy(damage = it) }),
            WeaponRow("damageType", text, { it.damageType }, { copy(damageType = it) }),
            WeaponRow("fireMode", choice(FireMode.entries), { it.fireMode }, { copy(fireMode = it) }),
            WeaponRow("burstCount", whole, { it.burstCount }, { copy(burstCount = it) }) {
                it.fireMode == FireMode.BURST
            },
            WeaponRow("roundsPerMinute", decimal, { it.roundsPerMinute }, { copy(roundsPerMinute = it) }),
            WeaponRow("pellets", whole, { it.pellets }, { copy(pellets = it) }),
            WeaponRow("spreadDeg", decimal, { it.spreadDeg }, { copy(spreadDeg = it) }),
            WeaponRow("recoil", decimal, { it.recoil }, { copy(recoil = it) }),
            WeaponRow("range", decimal, { it.range }, { copy(range = it) }, hitscan),
            WeaponRow("falloffStart", decimal, { it.falloffStart }, { copy(falloffStart = it) }, hitscan),
            WeaponRow("falloffEnd", decimal, { it.falloffEnd }, { copy(falloffEnd = it) }, hitscan),
            WeaponRow("falloffMinScale", decimal, { it.falloffMinScale }, { copy(falloffMinScale = it) }, hitscan),
            WeaponRow("muzzleOffset", decimal, { it.muzzleOffset }, { copy(muzzleOffset = it) }, projectile),
            WeaponRow("loudness", decimal, { it.loudness }, { copy(loudness = it) }),
        ),
    )

    private val aiming = WeaponSection(
        "weapons.section.aim",
        listOf(
            WeaponRow("aim.zoom", decimal, { it.aim.zoom }, { v -> aim { copy(zoom = v) } }),
            WeaponRow("aim.seconds", decimal, { it.aim.seconds }, { v -> aim { copy(seconds = v) } }),
            WeaponRow("aim.spreadScale", decimal, { it.aim.spreadScale }, { v -> aim { copy(spreadScale = v) } }),
            WeaponRow("aim.moveScale", decimal, { it.aim.moveScale }, { v -> aim { copy(moveScale = v) } }),
        ),
    ) { !it.isRemote }

    private val ammo = WeaponSection(
        "weapons.section.ammo",
        listOf(
            WeaponRow("magazineSize", whole, { it.magazineSize }, { copy(magazineSize = it) }),
            WeaponRow("ammoType", item, { it.ammoType }, { copy(ammoType = it) }),
            WeaponRow("reloadSeconds", decimal, { it.reloadSeconds }, { copy(reloadSeconds = it) }),
            WeaponRow("reloadMode", choice(ReloadMode.entries), { it.reloadMode }, { copy(reloadMode = it) }),
            WeaponRow("autoReload", toggle, { it.autoReload }, { copy(autoReload = it) }),
        ),
    )

    private val flight = WeaponSection(
        "weapons.projectile",
        listOf(
            WeaponRow("projectile.prefab", prefab, { it.projectile.prefab }, { v -> projectile { copy(prefab = v) } }),
            WeaponRow("projectile.speed", decimal, { it.projectile.speed }, { v -> projectile { copy(speed = v) } }),
            WeaponRow("projectile.liftDeg", decimal, { it.projectile.liftDeg }, { v ->
                projectile { copy(liftDeg = v) }
            }),
            WeaponRow("projectile.gravityScale", decimal, { it.projectile.gravityScale }, { v ->
                projectile { copy(gravityScale = v) }
            }),
            WeaponRow("projectile.contact", choice(ProjectileContact.entries), { it.projectile.contact }, { v ->
                projectile { copy(contact = v).ableToGoOff() }
            }),
            WeaponRow("projectile.bounciness", decimal, { it.projectile.bounciness }, { v ->
                projectile { copy(bounciness = v) }
            }) { it.projectile.contact == ProjectileContact.BOUNCE },
            WeaponRow("projectile.remote", toggle, { it.projectile.remote }, { v ->
                projectile { copy(remote = v).ableToGoOff() }
            }),
            WeaponRow("projectile.fuseSeconds", decimal, { it.projectile.fuseSeconds }, { v ->
                projectile { copy(fuseSeconds = v) }
            }),
            WeaponRow("projectile.lifetime", decimal, { it.projectile.lifetime }, { v ->
                projectile { copy(lifetime = v) }
            }) { it.projectile.fuseSeconds <= 0f },
        ),
        projectile,
    )

    private val hasBlast = { w: WeaponDefinition -> w.projectile.splashRadius > 0f }

    private val blast = WeaponSection(
        "weapons.section.blast",
        listOf(
            WeaponRow("projectile.splashRadius", decimal, { it.projectile.splashRadius }, { v ->
                projectile { copy(splashRadius = v) }
            }),
            WeaponRow("projectile.splashDamage", decimal, { it.projectile.splashDamage }, { v ->
                projectile { copy(splashDamage = v) }
            }, hasBlast),
            WeaponRow("projectile.splashImpulse", decimal, { it.projectile.splashImpulse }, { v ->
                projectile { copy(splashImpulse = v) }
            }, hasBlast),
            WeaponRow("projectile.blastPrefab", prefab, { it.projectile.blastPrefab }, { v ->
                projectile { copy(blastPrefab = v) }
            }, hasBlast),
        ),
        projectile,
    )

    private val flashing = WeaponSection(
        "weapons.section.flash",
        listOf(
            WeaponRow("projectile.flash.radius", decimal, { it.projectile.flash.radius }, { v ->
                flash { copy(radius = v) }
            }),
            WeaponRow("projectile.flash.seconds", decimal, { it.projectile.flash.seconds }, { v ->
                flash { copy(seconds = v) }
            }) { it.projectile.flash.radius > 0f },
        ),
        projectile,
    )

    private val hasArea = { w: WeaponDefinition -> w.projectile.area.radius > 0f }

    private val smokeOrFire = WeaponSection(
        "weapons.section.area",
        listOf(
            WeaponRow("projectile.area.radius", decimal, { it.projectile.area.radius }, { v ->
                area { copy(radius = v) }
            }),
            WeaponRow("projectile.area.seconds", decimal, { it.projectile.area.seconds }, { v ->
                area { copy(seconds = v) }
            }, hasArea),
            WeaponRow("projectile.area.growSeconds", decimal, { it.projectile.area.growSeconds }, { v ->
                area { copy(growSeconds = v) }
            }, hasArea),
            WeaponRow("projectile.area.damagePerSecond", decimal, { it.projectile.area.damagePerSecond }, { v ->
                area { copy(damagePerSecond = v) }
            }, hasArea),
            WeaponRow("projectile.area.damageType", text, { it.projectile.area.damageType }, { v ->
                area { copy(damageType = v) }
            }) { hasArea(it) && it.projectile.area.damagePerSecond > 0f },
            WeaponRow("projectile.area.blocksSight", toggle, { it.projectile.area.blocksSight }, { v ->
                area { copy(blocksSight = v) }
            }, hasArea),
            WeaponRow("projectile.area.prefab", prefab, { it.projectile.area.prefab }, { v ->
                area { copy(prefab = v) }
            }, hasArea),
        ),
        projectile,
    )

    private val sounds = WeaponSection(
        "weapons.sounds",
        WeaponSoundKind.entries.filter { it.key.isNotEmpty() }.map { kind ->
            WeaponRow("sounds.${kind.key}", text, { it.sounds[kind.key].orEmpty() }, { clip ->
                copy(sounds = if (clip.isBlank()) sounds - kind.key else sounds + (kind.key to clip))
            }) { kind != WeaponSoundKind.EXPLOSION || (projectile(it) && hasBlast(it)) }
        },
    )

    val sections: List<WeaponSection> =
        listOf(general, firing, aiming, ammo, flight, blast, flashing, smokeOrFire, sounds)
}
