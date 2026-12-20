package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.ReloadMode
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

/**
 * The weapons the FPS Arena and the Feature Showcase's weapon range share: a pistol, an automatic rifle, a shotgun
 * and a grenade launcher, their ammo items and projectile prefab, and the objects that carry and offer them.
 */
object WeaponSamples {
    const val PISTOL = "pistol"
    const val RIFLE = "rifle"
    const val SHOTGUN = "shotgun"
    const val LAUNCHER = "launcher"

    const val AMMO_PISTOL = "ammo.pistol"
    const val AMMO_RIFLE = "ammo.rifle"
    const val AMMO_SHELLS = "ammo.shells"
    const val AMMO_GRENADES = "ammo.grenades"

    const val WEAPONS_FILE = "Assets/Data/game.${WeaponSet.EXTENSION}"
    const val GRENADE_PREFAB_ID = "weapons.grenade"
    const val GRENADE_PREFAB = "Assets/Prefabs/Grenade.prefab"

    val AMMO_ITEMS: List<ItemDef> = listOf(
        ammo(AMMO_PISTOL, 200),
        ammo(AMMO_RIFLE, 300),
        ammo(AMMO_SHELLS, 60),
        ammo(AMMO_GRENADES, 20),
    )

    val ITEM_FILES: List<String> =
        AMMO_ITEMS.map { "Assets/${AssetFolder.ITEMS.dirName}/${it.id}${ItemDatabase.EXTENSION}" }

    val OWNED_FILES: List<String> = listOf(WEAPONS_FILE, GRENADE_PREFAB) + ITEM_FILES

    private val PICKUP_COLORS = mapOf(
        PISTOL to Vector4f(0.75f, 0.75f, 0.8f, 1f),
        RIFLE to Vector4f(0.2f, 0.45f, 0.9f, 1f),
        SHOTGUN to Vector4f(0.9f, 0.45f, 0.15f, 1f),
        LAUNCHER to Vector4f(0.25f, 0.75f, 0.3f, 1f),
    )

    private fun ammo(id: String, maxStack: Int) =
        ItemDef(id = id, nameKey = "item.$id", maxStack = maxStack, tags = setOf("ammo"))

    fun weaponSet() = WeaponSet(
        listOf(
            WeaponDefinition(
                id = PISTOL, nameKey = "weapon.$PISTOL", damage = 20f, fireMode = FireMode.SEMI,
                roundsPerMinute = 300f, spreadDeg = 0.5f, range = 60f, magazineSize = 12, ammoType = AMMO_PISTOL,
                reloadSeconds = 1.2f, drawSeconds = 0.2f, recoil = 1f,
            ),
            WeaponDefinition(
                id = RIFLE, nameKey = "weapon.$RIFLE", damage = 25f, fireMode = FireMode.AUTO,
                roundsPerMinute = 600f, spreadDeg = 1.5f, range = 100f, falloffStart = 30f, falloffEnd = 80f,
                magazineSize = 30, ammoType = AMMO_RIFLE, reloadSeconds = 2f, recoil = 0.6f,
            ),
            WeaponDefinition(
                id = SHOTGUN, nameKey = "weapon.$SHOTGUN", damage = 9f, fireMode = FireMode.SEMI,
                roundsPerMinute = 70f, pellets = 8, spreadDeg = 5f, range = 30f, falloffStart = 5f, falloffEnd = 25f,
                magazineSize = 6, ammoType = AMMO_SHELLS, reloadSeconds = 0.5f, reloadMode = ReloadMode.PER_ROUND,
                recoil = 2f,
            ),
            WeaponDefinition(
                id = LAUNCHER, nameKey = "weapon.$LAUNCHER", kind = WeaponKind.PROJECTILE, damage = 60f,
                fireMode = FireMode.SEMI, roundsPerMinute = 60f, magazineSize = 4, ammoType = AMMO_GRENADES,
                reloadSeconds = 2.5f, drawSeconds = 0.5f, recoil = 3f, loudness = 60f,
                projectile = ProjectileDefinition(
                    prefab = GRENADE_PREFAB, speed = 28f, gravityScale = 1f, lifetime = 4f, splashRadius = 4f,
                    splashDamage = 80f,
                ),
            ),
        ),
    )

    fun grenade(): GameObject = GameObject("Grenade")
        .addComponent(Transform(Vector3f(), Vector3f(0.12f)))
        .addComponent(
            RenderComponent(
                `3dModel`(EngineDefaults.Models.SPHERE),
                Material(baseColor = Vector4f(0.15f, 0.2f, 0.15f, 1f), roughnessFactor = 0.5f),
            ),
        )

    /** The weapon set, the grenade prefab and the ammo items, written under [projectDir]. */
    fun writeFiles(projectDir: File) {
        File(projectDir, WEAPONS_FILE).also { it.parentFile.mkdirs() }.writeText(weaponSet().encode())
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        PrefabStore(serializer).save(
            PrefabService(serializer).createAsset(GRENADE_PREFAB_ID, grenade()),
            File(projectDir, GRENADE_PREFAB).also { it.parentFile.mkdirs() },
        )
        AMMO_ITEMS.zip(ITEM_FILES).forEach { (item, path) ->
            File(projectDir, path).also { it.parentFile.mkdirs() }
                .writeText(CharacterConfigs.json.encodeToString(ItemDef.serializer(), item))
        }
    }

    /** Gives [go] the [weapons] in hand order and [reserve] ammo items (item id to count) in its inventory. */
    fun arm(go: GameObject, weapons: List<String>, reserve: Map<String, Int>): GameObject {
        val inventory = InventoryComponent(capacity = INVENTORY_SLOTS)
        reserve.forEach { (item, count) -> inventory.inventory.put(ItemStack(item, count)) }
        return go.addComponent(inventory).addComponent(WeaponHolderComponent(weapons.toMutableList()))
    }

    /** What a pickup gives: [weaponId] and/or [ammoCount] of [ammoItem]. */
    data class Offer(val weaponId: String = "", val ammoItem: String = "", val ammoCount: Int = 0)

    /** A coloured box on the floor that gives [offer]. */
    fun pickup(
        name: String,
        at: Vector3f,
        offer: Offer,
        respawnSeconds: Float = RESPAWN_SECONDS,
        color: Vector4f = PICKUP_COLORS[offer.weaponId] ?: Vector4f(0.9f, 0.8f, 0.2f, 1f),
    ): GameObject = GameObject(name)
        .addComponent(Transform(Vector3f(at), Vector3f(if (offer.weaponId.isEmpty()) AMMO_BOX else WEAPON_BOX)))
        .addComponent(
            RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = color), castShadow = false),
        )
        .addComponent(
            WeaponPickupComponent(offer.weaponId, offer.ammoItem, offer.ammoCount, respawnSeconds = respawnSeconds),
        )

    private const val INVENTORY_SLOTS = 8
    private const val RESPAWN_SECONDS = 20f
    private val WEAPON_BOX = Vector3f(0.45f, 0.12f, 0.15f)
    private val AMMO_BOX = Vector3f(0.18f, 0.18f, 0.18f)
}
