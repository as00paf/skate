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
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiButtonClicked
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenSize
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
    private val prefabEngine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(prefabEngine).apply { projectAssetsDir = "P\\Assets\\" }
    private val serializer = Serializer()

    /**
     * As the editor opens it: saved by the template, then loaded before the code is compiled. Parent and owner links
     * are not serialized; `SceneManager.prepareScene` sets them, as here.
     */
    private val scene: Scene = ScenePlaySnapshot
        .capture(FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs), serializer)
        .decode(serializer)
        .also { s ->
            s.linkChildren()
            s.getAllChildren().forEach { go -> go.components.forEach { it.gameObject = go } }
        }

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

    private fun moduleSystem(): System =
        engine.systemManager.systems.single { it.javaClass.name == "showcase.SpinnerSystem" }

    private fun coinSystem(): System =
        engine.systemManager.systems.single { it.displayName == "Script: showcase.coins" }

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
            val type = coin(i).getComponent<ScriptDataComponent>()?.let { ScriptDataTypes.nameOf(it.typeId) }
            assertEquals(FeatureShowcase.COIN_TYPE, type)
        }

        val loaded = host.load(listOf(scene))

        val expected =
            ProjectModuleHost.LoadResult.Loaded("showcase.ShowcaseGame", host.key!!, FeatureShowcase.COIN_COUNT)
        assertEquals(expected, loaded)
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
    fun `the coins lie on the skater's line, the Lua system removes each one it reaches and counts it`() {
        val (_, coins) = play()
        val skater = position(FeatureShowcase.SURFACES_SKATER)
        repeat(FeatureShowcase.COIN_COUNT) { i ->
            val p = coin(i).getComponent<Transform>()!!.translation
            assertEquals(skater.x, p.x, 1e-3f, "coin $i on the skater's line")
            assertTrue(p.z < skater.z, "coin $i ahead of the skater (it rides towards -Z)")
        }

        coins.update(DT)
        assertEquals(FeatureShowcase.COIN_COUNT, coinsLeft(), "none in reach at the start")
        assertFalse(label().visible, "the count shows from the first coin")

        reach(0)
        coins.update(DT)
        coins.update(DT)

        assertEquals(emptyList<ScriptError>(), errors)
        assertEquals(null, scene.findFirstByName(FeatureShowcase.coinName(0)), "collected, gone with its disc")
        assertEquals(null, scene.findFirstByName(FeatureShowcase.coinName(0) + " disc"))
        assertEquals(FeatureShowcase.COIN_COUNT - 1, coinsLeft())
        assertTrue(label().visible)
        assertEquals(listOf("1", "${FeatureShowcase.COIN_COUNT}"), labelText().args, "counted once")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    @Test
    fun `the coin count starts again with each Play`() {
        val (_, coins) = play()
        coins.update(DT)
        reach(0)
        coins.update(DT)
        host.stopPlay()

        host.startPlay(engine)
        val again = coinSystem().also { it.init(scene) }
        again.update(DT)
        reach(1)
        again.update(DT)

        assertEquals(emptyList<ScriptError>(), errors)
        assertEquals(listOf("1", "${FeatureShowcase.COIN_COUNT - 1}"), labelText().args, "this Play's coins, from 0")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    private fun legend(name: String) = requireNotNull(scene.findFirstByName(name)) { "$name missing" }

    private fun element(name: String): UIElementComponent =
        requireNotNull(legend(name).getComponent<UIElementComponent>()) { "$name has no element" }

    private fun header(zone: ShowcaseLayout.Zone): UIButtonComponent =
        requireNotNull(legend(ShowcaseLegend.headerName(zone)).getComponent<UIButtonComponent>()) { zone.key }

    private fun clickHeader(zone: ShowcaseLayout.Zone) =
        engine.eventSystem.publish(UiButtonClicked(legend(ShowcaseLegend.headerName(zone))))

    private fun openZones() =
        ShowcaseLayout.ZONES.filter { element(ShowcaseLegend.areasName(it)).visible }.map { it.key }

    private fun lay(screen: UiScreenSize) =
        UiLayoutSystem({ screen }).layoutCanvas(legend(FeatureShowcase.OVERLAY_CANVAS), screen)

    private fun inside(outer: UiRectF, r: UiRectF) =
        r.x >= outer.x && r.right <= outer.right && r.y >= outer.y && r.bottom <= outer.bottom

    private fun assertLegendStacks(screen: UiScreenSize, open: ShowcaseLayout.Zone?) {
        lay(screen)
        val label = "${screen.width}x${screen.height} open=${open?.key}"
        val panel = element(ShowcaseLegend.PANEL).rect
        assertTrue(panel.bottom <= element(FeatureShowcase.MINIMAP).rect.y, "$label: $panel meets the minimap")
        val focus = { key: String -> element(FeatureShowcase.focusButtonName(key)).rect }
        val rows = ShowcaseLayout.ZONES.flatMap { zone ->
            val header = element(ShowcaseLegend.headerName(zone)).rect
            val view = focus(FeatureShowcase.zoneFocusKey(zone))
            assertTrue(view.x >= header.right && view.y == header.y, "$label: ${zone.key} View beside its header")
            val areas = ShowcaseLayout.placements(zone).takeIf { zone === open }.orEmpty().map { focus(it.area) }
            listOf(header) + areas
        }
        (listOf(focus(FeatureShowcase.OVERVIEW)) + rows).zipWithNext().forEach { (above, below) ->
            assertEquals(ShowcaseLegend.GAP, below.y - above.bottom, 0.01f, "$label: $above then $below")
        }
        rows.forEach { assertTrue(inside(panel, it), "$label: $it leaves $panel") }
    }

    @Test
    fun `a legend header opens its zone and closes the others, and the open legend always clears the minimap`() {
        play()
        val screens = listOf(
            UiScreenSize(1920, 1080), UiScreenSize(2340, 1080), UiScreenSize(2400, 1080), UiScreenSize(2560, 1080),
        )
        val first = ShowcaseLegend.OPEN_ZONE
        assertEquals(listOf(first.key), openZones())
        screens.forEach { assertLegendStacks(it, first) }
        val closedHeights = (ShowcaseLayout.ZONES - first + first).map { zone ->
            clickHeader(zone)
            assertEquals(listOf(zone.key), openZones())
            ShowcaseLayout.ZONES.forEach {
                val key = if (it === zone) "showcase.legend.open" else "showcase.legend.closed"
                assertEquals(key, header(it).labelKey, it.key)
                val shown = listOf("@${ShowcaseLegend.zoneKey(it)}", "${ShowcaseLayout.placements(it).size}")
                assertEquals(shown, header(it).labelArgs, it.key)
            }
            screens.forEach { assertLegendStacks(it, zone) }
            clickHeader(zone)
            assertEquals(emptyList<String>(), openZones())
            screens.forEach { assertLegendStacks(it, null) }
            val height = element(ShowcaseLegend.PANEL).height
            clickHeader(zone)
            height
        }
        assertEquals(1, closedHeights.toSet().size, "the closed panel is always as tall: $closedHeights")
        engine.eventSystem.publish(UiButtonClicked(legend(FeatureShowcase.focusButtonName("lights"))))
        assertEquals(listOf(first.key), openZones(), "an area button leaves the legend as it is")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    private fun coinsLeft() =
        (0 until FeatureShowcase.COIN_COUNT).count { scene.findFirstByName(FeatureShowcase.coinName(it)) != null }

    private fun reach(i: Int) {
        val p = position(FeatureShowcase.coinName(i))
        position(FeatureShowcase.SURFACES_SKATER).set(p.x + 0.5f, p.y, p.z)
    }

    private fun labelText() = scene.findFirstByName(FeatureShowcase.COIN_LABEL)!!.getComponent<UITextComponent>()!!
    private fun label() = scene.findFirstByName(FeatureShowcase.COIN_LABEL)!!.getComponent<UIElementComponent>()!!

    @Test
    fun `the coin count label exists in English and French`() {
        listOf("showcase.properties", "showcase_fr.properties").forEach { file ->
            val table = Properties().apply {
                File("assets/Data/strings/game/$file").reader(Charsets.UTF_8).use { load(it) }
            }
            val text = table.getProperty("showcase.coins")
            assertTrue(text?.contains("%1\$s") == true && text.contains("%2\$s"), "$file: $text")
        }
    }

    @Test
    fun `the spin option labels exist in English and French`() {
        listOf("showcase.properties", "showcase_fr.properties").forEach { file ->
            val table = Properties().apply {
                File("assets/Data/strings/game/$file").reader(Charsets.UTF_8).use { load(it) }
            }
            listOf("slow", "normal", "fast").forEach { value ->
                val text = table.getProperty("${FeatureShowcase.SPIN_OPTION}.$value")
                assertTrue(text?.isNotBlank() == true, "$file: $value")
            }
        }
    }
}
