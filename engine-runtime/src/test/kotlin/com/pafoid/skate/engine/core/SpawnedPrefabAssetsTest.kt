package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** What the engine spawns from a project prefab while playing has its models loaded, or it is never drawn. */
class SpawnedPrefabAssetsTest {
    @TempDir
    lateinit var project: File

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }
    private val scene = Scene("Level")

    @BeforeEach
    fun createPrefab() {
        engine.serializer.assetPaths.projectRoot = project
        File(project, MODEL).apply { parentFile.mkdirs() }.writeText("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n")
        val root = GameObject(SPAWNED).addComponent(Transform())
        root.addChild(GameObject("Box").addComponent(Transform()).addComponent(RenderComponent(`3dModel`(MODEL))))
        val asset = PrefabService(engine.serializer).createAsset("crate", root)
        PrefabStore(engine.serializer).save(asset, File(project, PREFAB))
    }

    @AfterEach
    fun destroyEngine() = engine.destroy()

    private fun play() {
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
        scene.isRunning = true
        engine.stepSimulation(STEP)
    }

    private fun assertSpawnedWithItsModel(parent: GameObject) {
        var frames = 0
        while (parent.children.none { it.name == SPAWNED } && frames++ < FRAMES) engine.stepSimulation(STEP)
        val spawned = parent.children.firstOrNull { it.name == SPAWNED }
        assertNotNull(spawned, "nothing was spawned: ${engine.logger.logs.map { it.message }}")
        val loaded = engine.assetsManager.getModel(MODEL)
        assertNotNull(loaded, "the model was never loaded")
        assertSame(loaded, spawned.orFail().children.single().requireComponent<RenderComponent>().model)
    }

    @Test
    fun TerrainScatter_LoadsTheModelsOfItsPrefab() {
        val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply {
            applyPreset(TerrainPreset.FLAT)
            biomes.clear()
            val crates = ScatterRule(
                id = "crates", prefab = PREFAB, densityPer100m2 = 5f, minSpacing = 2f,
                maxEntities = 4, avoidStamps = false,
            )
            biomes.add(Biome(name = "Yard", scatter = listOf(crates)))
        }
        val ground = GameObject("Ground").addComponent(Transform()).addComponent(terrain)
        scene.addChild(ground)
        terrain.runtime.ensureBuilt(terrain.key(7L), parallel = false)

        play()

        assertSpawnedWithItsModel(ground)
    }

    @Test
    fun AFiredProjectile_LoadsTheModelsOfItsPrefab() {
        engine.weapons.define(WeaponSet(listOf(WeaponDefinition(
            "launcher", kind = WeaponKind.PROJECTILE, magazineSize = 2, drawSeconds = 0f,
            projectile = ProjectileDefinition(prefab = PREFAB, speed = 1f, lifetime = 60f),
        ))))
        val holder = WeaponHolderComponent(mutableListOf("launcher"))
        scene.addChild(GameObject("Shooter").addComponent(Transform()).addComponent(holder))
        play()

        holder.requestFire()

        assertSpawnedWithItsModel(scene)
    }

    @Test
    fun AnExplosion_LoadsTheModelsOfItsPrefab() {
        play()

        val up = Vector3f(0f, 1f, 0f)
        engine.eventSystem.publish(Exploded(null, null, Vector3f(), up, "", radius = 2f, prefab = PREFAB))

        assertSpawnedWithItsModel(scene)
    }

    @Test
    fun ABrokenProp_LoadsTheModelsOfTheBrokenPrefabItBecomes() {
        val prop = GameObject("Vase").addComponent(Transform())
            .addComponent(DestructibleComponent(mode = DestructionMode.SWAP, brokenPrefab = PREFAB))
        scene.addChild(prop)
        play()

        engine.systemManager.getSystem<DestructionSystem>().orFail().breakNow(prop, Vector3f())

        assertSpawnedWithItsModel(scene)
    }

    private companion object {
        const val SPAWNED = "Spawned"
        const val PREFAB = "Assets/Prefabs/crate.prefab"
        const val MODEL = "Assets/Models/box.obj"
        const val STEP = 1f / 60f
        const val FRAMES = 60
    }
}
