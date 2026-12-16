package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

private const val DT = 1f / 60f

/**
 * The showcase's game code, as a new project gets it: `Code/Spinner.kt` and `Code/ShowcaseGame.kt` (a component, its
 * system and a pause menu option) and the Lua project script `Code/Coins.lua` (a data component and a system),
 * compiled and loaded by the engine's module host over the saved scene, then played on an engine.
 */
class FeatureShowcaseGameCodeTest {

    // Not @TempDir: the module jar can stay locked on Windows and fail JUnit's cleanup.
    private val project: File = kotlin.io.path.createTempDirectory("showcase-code").toFile()
        .also(FeatureShowcase::writeCode)

    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager })
        .apply { projectAssetsDir = "P\\Assets\\" }
    private val serializer = Serializer()

    /** As the editor opens it: saved by the template, then loaded before the code is compiled. */
    private val scene: Scene = ScenePlaySnapshot
        .capture(FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs), serializer)
        .decode(serializer)

    private val errors = mutableListOf<ScriptError>()
    private val host = ProjectModuleHost(project, serializer, { errors += it }, ledger = HookLedger())
    private val engine = Engine()

    @AfterEach
    fun tearDown() {
        host.close()
        project.deleteRecursively()
    }

    private fun coin(i: Int) = scene.findFirstByName(FeatureShowcase.coinName(i)) ?: error("coin $i missing")
    private fun position(name: String) = scene.findFirstByName(name)!!.getComponent<Transform>()!!.translation

    private fun spinnerOf(i: Int) = coin(i).components.single { it.javaClass.name == FeatureShowcase.SPINNER_TYPE }

    private fun moduleSystem(): System = engine.systemManager.systems.single { it.javaClass.name == "showcase.SpinnerSystem" }

    private fun coinSystem(): System = engine.systemManager.systems.single { it.displayName == "Script: showcase.coins" }

    private fun play(): List<System> {
        val loaded = host.load(listOf(scene))
        assertTrue(loaded is ProjectModuleHost.LoadResult.Loaded, "$loaded $errors")
        host.startPlay(engine)
        scene.isRunning = true
        return listOf(moduleSystem(), coinSystem()).onEach { it.init(scene) }
    }

    @Test
    fun `the template writes the Code folder and lists it as its own files`() {
        FeatureShowcase.CODE_FILES.forEach { assertTrue(File(project, "$CODE_DIR/$it").isFile, it) }
        FeatureShowcase.CODE_FILES.forEach { assertTrue("$CODE_DIR/$it" in FeatureShowcaseTemplate.ownFiles, it) }
    }

    @Test
    fun `before the code compiles the coins keep their Spinner as a missing component, then it is restored`() {
        repeat(FeatureShowcase.COIN_COUNT) { i ->
            val missing = coin(i).getComponent<MissingComponent>()
            assertEquals(FeatureShowcase.SPINNER_TYPE, missing?.typeName)
            assertEquals(FeatureShowcase.COIN_TYPE, coin(i).getComponent<ScriptDataComponent>()?.let { ScriptDataTypes.nameOf(it.typeId) })
        }

        val loaded = host.load(listOf(scene))

        assertEquals(ProjectModuleHost.LoadResult.Loaded("showcase.ShowcaseGame", host.key!!, FeatureShowcase.COIN_COUNT), loaded)
        assertEquals(emptyList<ScriptError>(), errors)
        assertTrue(ScriptDataTypes.isRegistered(FeatureShowcase.COIN_TYPE))
        repeat(FeatureShowcase.COIN_COUNT) { i ->
            assertTrue(coin(i).getComponent<MissingComponent>() == null, "coin $i restored")
            spinnerOf(i)
        }
    }

    @Test
    fun `in Play the Spinner system turns the coins, faster with the pause menu's spin option`() {
        val (spinners, _) = play()
        val option = engine.gameOptions.all.single { it.id == FeatureShowcase.SPIN_OPTION }
        assertEquals(listOf("slow", "normal", "fast"), option.values)
        assertEquals("normal", option.default)
        assertEquals("${FeatureShowcase.SPIN_OPTION}.fast", option.labelKey("fast"))

        val yaw = coin(0).getComponent<Transform>()!!.rotation
        yaw.y = 0f
        spinners.update(0.25f)
        assertEquals(FeatureShowcase.COIN_DEGREES_PER_SECOND * 0.25f, yaw.y, 1e-3f)

        option.apply("fast")
        yaw.y = 0f
        spinners.update(0.25f)
        assertEquals(FeatureShowcase.COIN_DEGREES_PER_SECOND * 0.25f * 4f, yaw.y, 1e-3f)
        assertEquals(emptyList<ScriptError>(), errors)

        host.stopPlay()
        assertFalse(FeatureShowcase.SPIN_OPTION in engine.gameOptions, "released when Play stops")
        assertTrue(engine.systemManager.systems.none { it.javaClass.name == "showcase.SpinnerSystem" })
    }

    @Test
    fun `the coins lie on the skater's line, and the Lua system collects each one it reaches once`() {
        val (_, coins) = play()
        val skater = position(FeatureShowcase.SURFACES_SKATER)
        repeat(FeatureShowcase.COIN_COUNT) { i ->
            val p = coin(i).getComponent<Transform>()!!.translation
            assertEquals(skater.x, p.x, 1e-3f, "coin $i on the skater's line")
            assertTrue(p.z < skater.z, "coin $i ahead of the skater (it rides towards -Z)")
        }

        coins.update(DT)
        repeat(FeatureShowcase.COIN_COUNT) { i -> assertEquals(FeatureShowcase.COIN_HEIGHT, position(FeatureShowcase.coinName(i)).y, 1e-3f) }

        val first = position(FeatureShowcase.coinName(0))
        skater.set(first.x + 0.5f, skater.y, first.z)
        coins.update(DT)
        coins.update(DT)

        assertEquals(FeatureShowcase.COIN_HEIGHT + FeatureShowcase.COIN_JUMP, first.y, 1e-3f, "jumped once, not twice")
        assertEquals(true, coin(0).getComponent<ScriptDataComponent>()!!.values["collected"])
        assertEquals(FeatureShowcase.COIN_HEIGHT, position(FeatureShowcase.coinName(1)).y, 1e-3f, "out of reach")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    @Test
    fun `the spin option labels exist in English and French`() {
        listOf("showcase.properties", "showcase_fr.properties").forEach { file ->
            val table = Properties().apply { File("assets/Data/strings/game/$file").reader(Charsets.UTF_8).use { load(it) } }
            listOf("slow", "normal", "fast").forEach { value ->
                assertTrue(table.getProperty("${FeatureShowcase.SPIN_OPTION}.$value")?.isNotBlank() == true, "$file: $value")
            }
        }
    }
}
