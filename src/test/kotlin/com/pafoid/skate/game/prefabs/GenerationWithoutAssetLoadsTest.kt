package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.templates.createDefaultScenes
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * GPL-37 (QA-19 audit, rule 10): scene generation keeps path references only, so it never loads a model, texture,
 * clip or controller and can run on a worker. The engine's [AssetsManager] here is a strict mock: any call throws.
 */
class GenerationWithoutAssetLoadsTest {

    private val throwingAssets = mockk<AssetsManager>()
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns throwingAssets
        every { it.logger } returns LoggerService()
    }
    /** The engine's own generator: it loads for live spawns, so generation must switch to references by itself. */
    private val generator = PrefabsGenerator(engine)
    private val dir = kotlin.io.path.createTempDirectory("gpl37").toFile()

    @AfterEach
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun GameObject.descendants(): List<GameObject> = listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun `spawnDefaultsSync builds the skate park from path references only`() {
        val spawned = generator.spawnDefaultsSync()

        val skater = spawned.single { it.name == "Skater" }
        assertEquals(EngineDefaults.Models.JAMES, skater.getComponent<RenderComponent>()!!.model!!.path)
        assertEquals(Skater.DEFAULT_ANIMATIONS, skater.getComponent<Animator>()!!.animations.map { it.path })
        assertEquals(Skater.CONTROLLER_PATH, skater.getComponent<Animator>()!!.controllerPath)
        assertNotNull(skater.getComponent<PlayerController>())
        // No skeleton without the model: the scene builds it when it loads the model on open.
        assertNull(skater.getComponent<SkeletonComponent>())
        val floor = spawned.single { it.name == "Floor" }.getComponent<RenderComponent>()!!
        assertEquals(EngineDefaults.Models.CUBE, floor.model!!.path)
        assertEquals(EngineDefaults.Textures.ASPHALT, floor.material!!.baseColorTexture!!.filePath)
        val board = spawned.single { it.name == "Skateboard" }.descendants().firstNotNullOf { it.getComponent<RenderComponent>() }
        assertEquals(EngineDefaults.Models.SKATEBOARD, board.model!!.path)
    }

    @Test
    fun `MainScene surfaces sound like what they are made of (GPL-52)`() {
        val spawned = generator.spawnDefaultsSync()
        fun surface(name: String) = spawned.single { it.name == name }.getComponent<RenderComponent>()!!.material!!.surface

        assertEquals("asphalt", surface("Floor"))
        assertEquals("plywood", surface("QuarterPipe"))
        assertEquals("metal", surface("Street_Rail"))
        assertEquals("park_concrete", surface("Street_Stairs5"))
    }

    @Test
    fun `FeatureShowcase populate loads no asset`() {
        generator.projectAssetsDir = dir.path + File.separator

        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), generator)

        val models = scene.children.flatMap { it.descendants() }.mapNotNull { it.getComponent<RenderComponent>()?.model }
        assertTrue(models.isNotEmpty())
        assertTrue(models.all { it.path.isNotEmpty() && it.mesh.isEmpty() }, "every model is a path reference")
    }

    @Test
    fun `default scenes generate, save and reload with references only`() {
        generator.projectAssetsDir = dir.path + File.separator

        val scenes = generator.createDefaultScenes(Serializer(), File(dir, "Scenes"))

        assertEquals(listOf("MainScene", "FeatureShowcase"), scenes.map { it.name })
        val reloaded = Serializer().decodeFile<Scene>(FileKind.SCENE, File(dir, "Scenes/MainScene.scene").readText())
        val skater = reloaded.children.single { it.name == "Skater" }
        assertEquals(EngineDefaults.Models.JAMES, skater.getComponent<RenderComponent>()!!.model!!.path)
        assertEquals(Skater.DEFAULT_ANIMATIONS, skater.getComponent<Animator>()!!.animations.map { it.path })
    }

    @Test
    fun `referencesOnly keeps the project folder and is itself when already path-only`() {
        generator.projectAssetsDir = "P/"

        val refs = generator.referencesOnly()

        assertEquals("P/", refs.projectAssetsDir)
        assertSame(refs, refs.referencesOnly())
    }
}
