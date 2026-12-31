package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.AimDefinition
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.ReloadMode
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

object WeaponSamples {
    const val PISTOL = "pistol"
    const val RIFLE = "rifle"
    const val SHOTGUN = "shotgun"
    const val LAUNCHER = "launcher"
    const val SMG = "smg"
    const val SNIPER = "sniper"
    const val ROCKET = "rocket"
    const val FRAG = "frag"
    const val FLASH = "flash"
    const val SMOKE = "smoke"
    const val MOLOTOV = "molotov"
    const val C4 = "c4"

    const val AMMO_PISTOL = "ammo.pistol"
    const val AMMO_RIFLE = "ammo.rifle"
    const val AMMO_SHELLS = "ammo.shells"
    const val AMMO_GRENADES = "ammo.grenades"
    const val AMMO_ROCKETS = "ammo.rockets"
    const val AMMO_FRAG = "ammo.frag"
    const val AMMO_FLASH = "ammo.flash"
    const val AMMO_SMOKE = "ammo.smoke"
    const val AMMO_MOLOTOV = "ammo.molotov"
    const val AMMO_C4 = "ammo.c4"

    const val WEAPONS_FILE = "Assets/Data/game.${WeaponSet.EXTENSION}"
    const val GRENADE_PREFAB_ID = "weapons.grenade"
    const val GRENADE_PREFAB = "Assets/Prefabs/Grenade.prefab"
    const val DROP_PREFAB_ID = "weapons.dropped"
    const val DROP_PREFAB = "Assets/Prefabs/DroppedWeapon.prefab"

    val AMMO_ITEMS: List<ItemDef> = listOf(
        ammo(AMMO_PISTOL, 200),
        ammo(AMMO_RIFLE, 300),
        ammo(AMMO_SHELLS, 60),
        ammo(AMMO_GRENADES, 20),
        ammo(AMMO_ROCKETS, 10),
        ammo(AMMO_FRAG, 10),
        ammo(AMMO_FLASH, 10),
        ammo(AMMO_SMOKE, 10),
        ammo(AMMO_MOLOTOV, 10),
        ammo(AMMO_C4, 10),
    )

    val ITEM_FILES: List<String> =
        AMMO_ITEMS.map { "Assets/${AssetFolder.ITEMS.dirName}/${it.id}${ItemDatabase.EXTENSION}" }

    val OWNED_FILES: List<String> = listOf(WEAPONS_FILE, DROP_PREFAB) +
        WeaponPrefabs.SHOTS.map { it.path } + ITEM_FILES + WeaponModels.PATHS

    private val PICKUP_COLORS = mapOf(
        PISTOL to Vector4f(0.75f, 0.75f, 0.8f, 1f),
        RIFLE to Vector4f(0.2f, 0.45f, 0.9f, 1f),
        SHOTGUN to Vector4f(0.9f, 0.45f, 0.15f, 1f),
        LAUNCHER to Vector4f(0.25f, 0.75f, 0.3f, 1f),
        SMG to Vector4f(0.15f, 0.75f, 0.8f, 1f),
        SNIPER to Vector4f(0.5f, 0.25f, 0.8f, 1f),
        ROCKET to Vector4f(0.1f, 0.4f, 0.15f, 1f),
        FRAG to Vector4f(0.2f, 0.3f, 0.12f, 1f),
        FLASH to Vector4f(0.95f, 0.95f, 1f, 1f),
        SMOKE to Vector4f(0.45f, 0.5f, 0.55f, 1f),
        MOLOTOV to Vector4f(1f, 0.4f, 0.05f, 1f),
        C4 to Vector4f(0.8f, 0.1f, 0.1f, 1f),
    )

    private fun ammo(id: String, maxStack: Int) =
        ItemDef(id = id, nameKey = "item.$id", maxStack = maxStack, tags = setOf("ammo"))

    fun weaponSet() = WeaponSet(
        listOf(
            WeaponDefinition(
                id = PISTOL, nameKey = "weapon.$PISTOL", dropPrefab = DROP_PREFAB,
                damage = 20f, fireMode = FireMode.SEMI,
                roundsPerMinute = 300f, spreadDeg = 0.5f, range = 60f, magazineSize = 12, ammoType = AMMO_PISTOL,
                reloadSeconds = 1.2f, drawSeconds = 0.2f, recoil = 1f,
                aim = AimDefinition(zoom = 1.25f, seconds = 0.15f),
            ),
            WeaponDefinition(
                id = RIFLE, weaponClass = WeaponClass.RIFLE, nameKey = "weapon.$RIFLE", dropPrefab = DROP_PREFAB,
                damage = 25f, fireMode = FireMode.AUTO,
                roundsPerMinute = 600f, spreadDeg = 1.5f, range = 100f, falloffStart = 30f, falloffEnd = 80f,
                magazineSize = 30, ammoType = AMMO_RIFLE, reloadSeconds = 2f, recoil = 0.6f,
                aim = AimDefinition(zoom = 1.8f, seconds = 0.25f, spreadScale = 0.2f, moveScale = 0.5f),
            ),
            WeaponDefinition(
                id = SHOTGUN, weaponClass = WeaponClass.SHOTGUN, nameKey = "weapon.$SHOTGUN", dropPrefab = DROP_PREFAB,
                damage = 9f, fireMode = FireMode.SEMI,
                roundsPerMinute = 70f, pellets = 8, spreadDeg = 5f, range = 30f, falloffStart = 5f, falloffEnd = 25f,
                magazineSize = 6, ammoType = AMMO_SHELLS, reloadSeconds = 0.5f, reloadMode = ReloadMode.PER_ROUND,
                recoil = 2f, aim = AimDefinition(zoom = 1.15f, spreadScale = 0.75f),
            ),
            WeaponDefinition(
                id = LAUNCHER, weaponClass = WeaponClass.LAUNCHER, nameKey = "weapon.$LAUNCHER",
                dropPrefab = DROP_PREFAB,
                kind = WeaponKind.PROJECTILE, damage = 60f,
                fireMode = FireMode.SEMI, roundsPerMinute = 60f, magazineSize = 4, ammoType = AMMO_GRENADES,
                reloadSeconds = 2.5f, drawSeconds = 0.5f, recoil = 3f, loudness = 60f,
                aim = AimDefinition(zoom = 1.2f, seconds = 0.3f),
                projectile = ProjectileDefinition(
                    prefab = GRENADE_PREFAB, speed = 28f, gravityScale = 1f, lifetime = 4f, splashRadius = 4f,
                    splashDamage = 80f, splashImpulse = 150f,
                ),
            ),
        ) + moreGuns() + ThrowableSamples.weapons(),
    )

    private fun moreGuns() = listOf(
        WeaponDefinition(
            id = SMG, nameKey = "weapon.$SMG", weaponClass = WeaponClass.SMG, dropPrefab = DROP_PREFAB,
            damage = 14f, fireMode = FireMode.AUTO,
            roundsPerMinute = 900f, spreadDeg = 2.5f, range = 60f, falloffStart = 12f, falloffEnd = 40f,
            magazineSize = 32, ammoType = AMMO_PISTOL, reloadSeconds = 1.6f, drawSeconds = 0.2f, recoil = 0.4f,
            aim = AimDefinition(zoom = 1.3f, seconds = 0.15f, spreadScale = 0.4f, moveScale = 0.8f),
        ),
        WeaponDefinition(
            id = SNIPER, nameKey = "weapon.$SNIPER", weaponClass = WeaponClass.SNIPER, dropPrefab = DROP_PREFAB,
            damage = 95f, fireMode = FireMode.SEMI, roundsPerMinute = 45f, spreadDeg = 4f, range = 300f,
            magazineSize = 5, ammoType = AMMO_RIFLE, reloadSeconds = 2.8f, drawSeconds = 0.6f, recoil = 4f,
            loudness = 60f, aim = AimDefinition(zoom = 4f, seconds = 0.35f, spreadScale = 0f, moveScale = 0.4f),
        ),
        WeaponDefinition(
            id = ROCKET, nameKey = "weapon.$ROCKET", weaponClass = WeaponClass.LAUNCHER, dropPrefab = DROP_PREFAB,
            kind = WeaponKind.PROJECTILE, damage = 80f, roundsPerMinute = 60f, magazineSize = 1,
            ammoType = AMMO_ROCKETS, reloadSeconds = 2.2f, drawSeconds = 0.6f, recoil = 4f, loudness = 60f,
            aim = AimDefinition(zoom = 1.5f, seconds = 0.3f),
            projectile = ProjectileDefinition(
                prefab = WeaponPrefabs.pathOf(ROCKET), speed = 40f, lifetime = 6f, splashRadius = 5f,
                splashDamage = 120f, splashImpulse = 250f,
            ),
        ),
    )

    fun writeFiles(projectDir: File) {
        File(projectDir, WEAPONS_FILE).also { it.parentFile.mkdirs() }.writeText(weaponSet().encode())
        WeaponModels.write(projectDir)
        writePrefabs(projectDir, WeaponPrefabs.ALL)
        AMMO_ITEMS.zip(ITEM_FILES).forEach { (item, path) ->
            File(projectDir, path).also { it.parentFile.mkdirs() }
                .writeText(engineJson.encodeToString(ItemDef.serializer(), item))
        }
    }

    internal fun writePrefabs(projectDir: File, prefabs: List<WeaponPrefabs.WeaponPrefab>) {
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        prefabs.forEach { (id, path, build) ->
            PrefabStore(serializer).save(
                PrefabService(serializer).createAsset(id, build()),
                File(projectDir, path).also { it.parentFile.mkdirs() },
            )
        }
    }

    fun arm(go: GameObject, weapons: List<String>, reserve: Map<String, Int>): GameObject {
        val inventory = InventoryComponent(capacity = INVENTORY_SLOTS)
        reserve.forEach { (item, count) -> inventory.inventory.put(ItemStack(item, count)) }
        return go.addComponent(inventory).addComponent(WeaponHolderComponent(weapons.toMutableList()))
    }

    const val ARMS = "Arms"

    fun firstPersonArms(prefabs: PrefabsGenerator, assetsPrefix: String): GameObject =
        prefabs.spawnAnimatedCharacter(ARMS, Vector3f(), EngineDefaults.Animations.IDLE_0).apply {
            getComponent<RenderComponent>()?.castShadow = false
            getComponent<Animator>()?.lod = AnimationLodSettings(enabled = false)
            addComponent(WeaponPoseComponent(firstPerson = true))
            WeaponModels.held(assetsPrefix).forEach(::addChild)
            isVisible = false
        }

    fun giveWeapon(character: GameObject, assetsPrefix: String, weapon: String) {
        character.addComponent(WeaponPoseComponent())
        character.addChild(WeaponModels.carried(assetsPrefix, weapon))
    }

    data class Offer(val weaponId: String = "", val ammoItem: String = "", val ammoCount: Int = 0)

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

    private const val INVENTORY_SLOTS = 14
    private const val RESPAWN_SECONDS = 20f
    val WEAPON_BOX = Vector3f(0.45f, 0.12f, 0.15f)
    private val AMMO_BOX = Vector3f(0.18f, 0.18f, 0.18f)
}
