package com.pafoid.skate.editor.systems

import com.pafoid.skate.templates.createDefaultScenes
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.game.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.ComponentQuery
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabCatalog
import com.pafoid.skate.game.prefabs.PrefabType
import com.pafoid.skate.game.player.SkateControllerConfig
import org.joml.Vector3f
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent

class PrefabsGeneratorTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true)
    private val sceneManager = mockk<SceneManager>(relaxed = true)
    private val engine = mockk<Engine>().also {
        every { it.assetsManager } returns assetsManager
        every { it.sceneManager } returns sceneManager
        every { it.logger } returns LoggerService()
    }

    init {
        val model = `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { assetsManager.loadModel(any()) } returns model
        every { assetsManager.getModel(any()) } returns model
        every { assetsManager.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1.0f, "anim/idle")
        every { assetsManager.getTexture(any()) } returns Texture()
        every { assetsManager.getBundledTexture(any()) } returns Texture()
        every { sceneManager.createNewScene(any(), any()) } answers { Scene(firstArg()) }
    }

    private fun GameObject.descendants(): List<GameObject> = listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun `spawnDefaultsSync returns the skate scene objects without touching the scene`() {
        val spawned = PrefabsGenerator(engine).spawnDefaultsSync()

        assertEquals(
            listOf("Camera", "FirstPersonCamera", "SpotCamera", "Skateboard", "Skater") +
                PrefabsGenerator(engine).spawnSkatepark().map { it.name } +
                PrefabsGenerator(engine).spawnTrailPatches().map { it.name } +
                PrefabsGenerator(engine).spawnSwimBasin().map { it.name } +
                PrefabsGenerator(engine).spawnCameraSpots().map { it.name } + "HUD",
            spawned.map { it.name },
        )
        assertNotNull(spawned[0].getComponent<CameraComponent>())
        // GPL-05: the default camera follows the skater with spring-arm collision.
        val follow = spawned[0].getComponent<FollowCameraComponent>()!!
        assertEquals("Skater", follow.targetName)
        assertTrue(follow.collision)
        assertTrue(spawned.all { it.parent == null })
    }

    @Test
    fun `default skater uses the skater animation controller`() {
        val skater = PrefabsGenerator(engine).spawnDefaultsSync().single { it.name == "Skater" }

        assertEquals(Skater.CONTROLLER_PATH, skater.getComponent<Animator>()!!.controllerPath)
    }

    @Test
    fun `default objects carry no 2D sprite test content`() {
        val all = PrefabsGenerator(engine).spawnDefaultsSync().flatMap { it.descendants() }

        assertTrue(all.none { it.getComponent<SpriteRenderer>() != null }, "SpriteRenderer found on ${all.filter { it.getComponent<SpriteRenderer>() != null }.map { it.name }}")
        assertTrue(all.none { it.name == "Sprite" })
    }

    @Test
    fun `ledge is a static physics body with a box collider`() {
        val ledge = PrefabsGenerator(engine).spawnDefaultsSync().single { it.name == "Concrete_Ledge" }

        assertNotNull(ledge.getComponent<RigidBody3D>())
        assertNotNull(ledge.getComponent<BoxCollider3D>())
    }

    @Test
    fun `MainScene camera cycle action cycles third person, first person and fixed cameras, also after a save and load`() {
        val generated = Scene("MainScene").apply { PrefabsGenerator(engine).spawnDefaultsSync().forEach { addChild(it) } }
        val serializer = Serializer()
        val text = serializer.encodeFile(FileKind.SCENE, generated)
        val loaded = serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!

        listOf(generated, loaded).forEach { scene ->
            val cameras = scene.children.filter { it.getComponent<CameraComponent>() != null }
            assertEquals(listOf(PrefabsGenerator.CAMERA_THIRD_PERSON), cameras.filter { it.getComponent<CameraComponent>()!!.isDefault }.map { it.name })
            val cycle = scene.children.single { it.name == PrefabsGenerator.CAMERA_THIRD_PERSON }
                .getComponent<CameraCycleComponent>()!!
            // GPL-30: no HUD button, only the camera.cycle action.
            assertEquals("", cycle.buttonName)
            assertEquals(CameraCycle.ACTION, cycle.actionId)
            assertNotNull(scene.children.single { it.name == PrefabsGenerator.CAMERA_FIRST_PERSON }
                .getComponent<FirstPersonCameraComponent>())

            var pressed = false
            val reader = io.mockk.mockk<InputReader>().also {
                io.mockk.every { it.wasActionPressed(any()) } answers {
                    pressed && firstArg<String>() == CameraCycle.ACTION
                }
            }
            var active = cameras.single { it.name == PrefabsGenerator.CAMERA_THIRD_PERSON }.getComponent<CameraComponent>()
            val seen = ArrayList<String>()
            val system = CameraCycleSystem(reader, { active }) { camera, transform ->
                active = camera
                seen += cameras.single { it.getComponent<Transform>() === transform && it.getComponent<CameraComponent>() === camera }.name
            }
            system.init(scene)
            scene.isRunning = true
            system.update(1f / 60f)
            repeat(3) {
                pressed = true
                system.update(1f / 60f)
                pressed = false
            }

            assertEquals(listOf(PrefabsGenerator.CAMERA_FIRST_PERSON, PrefabsGenerator.CAMERA_SPOT, PrefabsGenerator.CAMERA_THIRD_PERSON), seen)
        }
    }

    @Test
    fun `MainScene spot camera starts at the plaza spot looking at the spawn, with one tagged spot per zone`() {
        val spawned = PrefabsGenerator(engine).spawnDefaultsSync()
        val t = spawned.single { it.name == PrefabsGenerator.CAMERA_SPOT }.getComponent<Transform>()!!
        val expected = Transform(Vector3f(t.translation)).apply { lookAt(Vector3f(0f, 0.8f, 0f)) }

        assertTrue(t.translation.y > 2f)
        assertEquals(expected.rotation, t.rotation)
        // GPL-23 D7: no static camera; spots for the plaza and the four zones, all inside the 40 m park.
        val spots = spawned.filter { it.tag == PrefabsGenerator.CAMERA_SPOT_TAG }
        assertEquals(5, spots.size)
        val half = PrefabsGenerator.PARK_SIZE / 2f
        assertTrue(spots.all { s -> s.getComponent<Transform>()!!.translation.let { kotlin.math.abs(it.x) <= half && kotlin.math.abs(it.z) <= half } })
        assertEquals(SkateControllerConfig().spotCamera.spotTag, PrefabsGenerator.CAMERA_SPOT_TAG)
        assertEquals(SkateControllerConfig().spotCamera.cameraName, PrefabsGenerator.CAMERA_SPOT)
    }

    @Test
    fun `HUD canvas holds the combo, trick, hint, balance and prompt widgets and no score or camera button`() {
        val hud = PrefabsGenerator(engine).spawnHud()

        assertNotNull(hud.getComponent<UICanvasComponent>())
        // GPL-23: no points or score yet.
        assertTrue(hud.children.none { it.name == "ScoreText" })
        // GPL-30: the Camera button was removed at the human's request; cameras cycle with the camera.cycle action.
        assertTrue(hud.children.none { it.getComponent<UIButtonComponent>() != null })
        assertTrue(hud.children.none { it.name == "CameraButton" })
        // GPL-22: restart moved to the Esc pause menu.
        assertTrue(hud.children.none { it.name == "RestartButton" })
        // GPL-21 / GPL-23 / GPL-24d: texts filled by the skate HUD while riding; hidden (no key) until then.
        listOf(PrefabsGenerator.TRICK_TEXT, PrefabsGenerator.COMBO_TEXT, PrefabsGenerator.HINT_TEXT, PrefabsGenerator.PROMPT_TEXT).forEach { name ->
            assertEquals("", hud.children.single { it.name == name }.getComponent<UITextComponent>()!!.key, name)
        }
        // The balance meter shows only during a manual.
        val meter = hud.children.single { it.name == PrefabsGenerator.BALANCE_METER }
        assertNotNull(meter.getComponent<UIProgressBarComponent>())
        assertEquals(false, meter.getComponent<UIElementComponent>()!!.visible)
    }

    @Test
    fun `ledge texture is loaded from the project assets folder`() {
        val generator = PrefabsGenerator(engine).apply { projectAssetsDir = "C:\\proj\\Assets\\" }

        generator.spawnLedge(material = MaterialType.CONCRETE)

        verify { assetsManager.getTexture(EngineDefaults.Textures.CONCRETE_SIMPLE) }
    }

    @Test
    fun PrefabSpawn_EveryCatalogPrefabSpawnsDetachedWithATransform() {
        val generator = PrefabsGenerator(engine)

        PrefabType.entries.forEach { type ->
            val go = generator.spawn(type, Vector3f(2f, 0f, -1f))
            val transform = go.getComponent<Transform>()
            assertNotNull(transform, "$type has no transform")
            assertEquals(2f, transform!!.translation.x, 1e-6f, "$type ignored the spawn point")
            assertEquals(-1f, transform.translation.z, 1e-6f, "$type ignored the spawn point")
            assertTrue(go.parent == null)
        }
    }

    @Test
    fun PrefabSpawn_GeneratedObstaclesAreStaticWithOneCompoundHullCollider() {
        val generator = PrefabsGenerator(engine)

        PrefabType.entries.mapNotNull { type -> PrefabCatalog.shape(type)?.let { type to it } }.forEach { (type, shape) ->
            val go = generator.spawn(type)
            assertEquals(BodyType.Static, go.getComponent<RigidBody3D>()?.bodyType, "$type not static")
            val colliders = go.components.filterIsInstance<Collider3D>()
            assertEquals(1, colliders.size, "$type collider count")
            assertEquals(shape.hulls, (colliders.single() as CompoundHullCollider3D).hulls, "$type hulls")
        }
        assertEquals(PrefabsGenerator.GRINDABLE_TAG, generator.spawn(PrefabType.HANDRAIL).tag)
    }

    @Test
    fun PrefabSpawn_HullCollidersSurviveASceneRoundTrip() {
        val scene = Scene("Park")
        scene.addChild(PrefabsGenerator(engine).spawn(PrefabType.HALF_PIPE))
        val serializer = Serializer()

        val reloaded = serializer.decode<Scene>(serializer.encode(scene))

        val pipe = reloaded.children.single()
        val collider = pipe.components.filterIsInstance<Collider3D>().single() as CompoundHullCollider3D
        assertEquals(PrefabCatalog.shape(PrefabType.HALF_PIPE)!!.hulls, collider.hulls)
        assertEquals(BodyType.Static, pipe.getComponent<RigidBody3D>()!!.bodyType)
    }

    @Test
    fun PrefabSpawn_ObstaclesUseTheRequestedSurfaceTextureFromTheProject() {
        val generator = PrefabsGenerator(engine).apply { projectAssetsDir = "C:\\proj\\Assets\\" }

        generator.spawn(PrefabType.HALF_PIPE, material = MaterialType.WOOD_DARK)
        generator.spawn(PrefabType.KINKED_RAIL, material = MaterialType.WOOD_DARK)

        verify { assetsManager.loadModel(EngineDefaults.Models.HALF_PIPE) }
        verify { assetsManager.getTexture(EngineDefaults.Textures.WOOD_DARK) }
        // Rails only come in metal.
        verify { assetsManager.getTexture(EngineDefaults.Textures.METAL) }
    }

    @Test
    fun PrefabSpawn_GenericPrefabsCarryTheirComponents() {
        val generator = PrefabsGenerator(engine)

        val light = generator.spawn(PrefabType.POINT_LIGHT, Vector3f(1f, 0f, 1f))
        assertNotNull(light.getComponent<PointLightComponent>())
        assertEquals(3f, light.getComponent<Transform>()!!.translation.y, 1e-6f)
        assertNotNull(generator.spawn(PrefabType.SPOT_LIGHT).getComponent<SpotLightComponent>())
        val trigger = generator.spawn(PrefabType.TRIGGER_VOLUME)
        assertTrue(trigger.getComponent<RigidBody3D>()!!.isTrigger)
        assertNull(trigger.getComponent<RenderComponent>())
        assertEquals(PrefabsGenerator.SPAWN_POINT_TAG, generator.spawn(PrefabType.SPAWN_POINT).tag)
        assertEquals(BodyType.Dynamic, generator.spawn(PrefabType.CRATE).getComponent<RigidBody3D>()!!.bodyType)
    }

    @Test
    fun PrefabSpawn_LedgeColliderSitsUnderItsMesh() {
        val ledge = PrefabsGenerator(engine).spawnDefaultsSync().single { it.name == "Concrete_Ledge" }

        // ledge.obj spans y 0..0.5 from its origin, so the box is lifted by its half height and the ledge sits on y = 0.
        assertEquals(0f, ledge.getComponent<Transform>()!!.translation.y, 1e-6f)
        assertEquals(0.25f, ledge.getComponent<BoxCollider3D>()!!.offset.y, 1e-6f)
    }

    @Test
    fun `default scenes are the lit MainScene and the feature showcase, built without opening them`() {
        val dir = kotlin.io.path.createTempDirectory("prefabs-default").toFile()
        val scenes = try {
            PrefabsGenerator(engine).apply { projectAssetsDir = dir.path + File.separator }.createDefaultScenes(Serializer(), File(dir, "Scenes"))
        } finally {
            dir.deleteRecursively()
        }

        assertEquals(listOf("MainScene", "FeatureShowcase"), scenes.map { it.name })
        val scene = scenes.first()
        assertNotNull(scene.getComponent<ScenePhysicsComponent>())
        assertNotNull(scene.getComponent<EnvironmentComponent>())
        assertNotNull(SceneSun.of(scene), "a Sun entity")
        assertEquals(SceneSun.NAME, SceneSun.of(scene)!!.gameObject!!.name)
        assertNotNull(scene.getComponent<DayNightCycleComponent>(), "the sun follows the day/night cycle")
        assertTrue(scene.children.flatMap { it.descendants() }.none { it.getComponent<SpriteRenderer>() != null })
        // ProjectManager reopens the saved files; opening here too loaded every scene twice (PHY-12).
        verify(exactly = 0) { sceneManager.openScenes(any()) }
    }

    @Test
    fun `createDefaultScenes attaches objects through the scene API so cached queries see them`() {
        lateinit var currentScene: Scene
        val canvases = ComponentQuery(root = { currentScene }, required = listOf(UICanvasComponent::class))
        val before = EcsChanges.version

        val dir = kotlin.io.path.createTempDirectory("prefabs-query").toFile()
        val scenes = try {
            PrefabsGenerator(engine).apply { projectAssetsDir = dir.path + File.separator }.createDefaultScenes(Serializer(), File(dir, "Scenes"))
        } finally {
            dir.deleteRecursively()
        }
        currentScene = scenes[0]

        assertTrue(EcsChanges.version > before)
        scenes.forEach { scene -> scene.children.forEach { assertSame(scene, it.parent) } }
        val names = mutableListOf<String>()
        canvases.forEach { names += it.name }
        assertEquals(listOf("HUD"), names)
    }

    @Test
    fun `path-only mode spawns prefabs and the animated character without loading assets`() {
        val generator = PrefabsGenerator(engine, loadAssets = false).apply { projectAssetsDir = "P\\" }

        val bank = generator.spawn(PrefabType.BANK, material = MaterialType.CONCRETE)
        val character = generator.spawnAnimatedCharacter("Walker", Vector3f(), EngineDefaults.Animations.WALKING)

        verify(exactly = 0) { assetsManager.loadModel(any()) }
        verify(exactly = 0) { assetsManager.getTexture(any()) }
        verify(exactly = 0) { assetsManager.loadAnimationSync(any()) }
        val render = bank.getComponent<RenderComponent>()!!
        assertEquals(PrefabCatalog.entry(PrefabType.BANK).bundledModelPath, render.model!!.path)
        assertEquals(MaterialType.CONCRETE.texturePath, render.material!!.baseColorTexture!!.filePath)
        val animator = character.getComponent<Animator>()!!
        assertEquals(listOf(EngineDefaults.Animations.WALKING), animator.animations.map { it.path })
    }
}
