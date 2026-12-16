package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The breath meter and the interaction prompt, driven by `ShowcaseHud.kts` from gameplay events. */
class FeatureShowcaseHudTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)

    private fun obj(name: String) = scene.findFirstByName(name) ?: error("'$name' missing")
    private fun text(name: String) = obj(name).getComponent<UITextComponent>()!!
    private fun shown(name: String) = obj(name).getComponent<UIElementComponent>()!!.visible

    private val errors = mutableListOf<ScriptError>()
    private val controller = obj(FeatureShowcase.HUD_CONTROLLER).getComponent<ScriptComponent>()!!
    private val runtime = ScriptRuntime(
        ScriptHostRegistry().apply { register(KotlinScriptHost()) },
        sceneRoot = { scene },
        onError = { errors += it },
        readSource = { resource(FeatureShowcase.HUD_SCRIPT) },
    )

    private fun resource(name: String) = FeatureShowcase::class.java.getResourceAsStream("/templates/showcase/$name")!!
        .bufferedReader().use { it.readText() }

    private fun frame() = runtime.update(listOf(controller), 1f / 60f)

    @Test
    fun `the HUD controller runs ShowcaseHud kts and both labels start hidden on the scene canvas`() {
        assertTrue(controller.path.endsWith("Scripts/" + FeatureShowcase.HUD_SCRIPT), controller.path)
        assertFalse(shown(FeatureShowcase.BREATH_LABEL))
        assertFalse(shown(FeatureShowcase.PROMPT_LABEL))
        assertEquals("[UI] Canvas", obj(FeatureShowcase.BREATH_LABEL).parent?.parent?.name)
        assertEquals("[UI] Canvas", obj(FeatureShowcase.PROMPT_LABEL).parent?.parent?.name)
    }

    @Test
    fun `the breath meter shows the swimmer's breath, turns red on the warning and hides when full`() {
        val swimmer = obj(FeatureShowcase.SURFACES_SKATER)
        frame()
        assertFalse(shown(FeatureShowcase.BREATH_LABEL))

        runtime.post(BreathChanged(swimmer, 0.73f, warning = false))
        frame()
        assertEquals(emptyList(), errors)
        assertTrue(shown(FeatureShowcase.BREATH_LABEL))
        assertEquals("showcase.breath", text(FeatureShowcase.BREATH_LABEL).key)
        assertEquals(listOf("73"), text(FeatureShowcase.BREATH_LABEL).args)
        val calm = text(FeatureShowcase.BREATH_LABEL).color.x to text(FeatureShowcase.BREATH_LABEL).color.y

        runtime.post(BreathChanged(swimmer, 0.2f, warning = true))
        frame()
        assertEquals("showcase.breath.warning", text(FeatureShowcase.BREATH_LABEL).key)
        assertEquals(listOf("20"), text(FeatureShowcase.BREATH_LABEL).args)
        val red = text(FeatureShowcase.BREATH_LABEL).color
        assertTrue(red.x > red.y && red.x > red.z && (red.x to red.y) != calm, "warning colour $red")

        runtime.post(BreathChanged(swimmer, 1f, warning = false))
        frame()
        assertFalse(shown(FeatureShowcase.BREATH_LABEL), "hidden once full")
        assertEquals(emptyList(), errors)
    }

    @Test
    fun `walking the Items player to the hat shows the pickup prompt, and walking away hides it`() {
        val events = EventSystem()
        events.subscribe<InteractionFocusChanged> { runtime.post(it) }
        val interaction = InteractionSystem(events, pressed = { false }).also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        scene.isRunning = true
        val player = obj(FeatureShowcase.ITEMS_PLAYER)
        player.getComponent<InputStateComponent>()!!.source = InputSource.LOCAL
        fun walkTo(z: Float) {
            player.getComponent<Transform>()!!.translation.z = z
            transforms.update(0f)
            interaction.update(1f / 60f)
            frame()
        }
        val start = player.getComponent<Transform>()!!.translation.z
        frame()

        walkTo(start)
        assertFalse(shown(FeatureShowcase.PROMPT_LABEL), "nothing in reach at the start")

        walkTo(obj(FeatureShowcase.ITEMS_HAT_PICKUP).getComponent<Transform>()!!.translation.z - 1f)
        assertTrue(shown(FeatureShowcase.PROMPT_LABEL))
        assertEquals("showcase." + FeatureShowcase.PICKUP_PROMPT, text(FeatureShowcase.PROMPT_LABEL).key)

        walkTo(start)
        assertFalse(shown(FeatureShowcase.PROMPT_LABEL), "hidden with nothing in reach")
        assertEquals(emptyList(), errors)
    }

    @Test
    fun `the chest's focus switches the prompt to Open`() {
        frame()
        runtime.post(InteractionFocusChanged(obj(FeatureShowcase.ITEMS_PLAYER), obj(FeatureShowcase.ITEMS_CHEST), FeatureShowcase.OPEN_PROMPT))
        frame()
        assertTrue(shown(FeatureShowcase.PROMPT_LABEL))
        assertEquals("showcase." + FeatureShowcase.OPEN_PROMPT, text(FeatureShowcase.PROMPT_LABEL).key)
        assertEquals(emptyList(), errors)
    }

    @Test
    fun `every key the script sets exists in English and French, and the prompts name the interact action`() {
        val keys = listOf("showcase.breath", "showcase.breath.warning",
            "showcase." + FeatureShowcase.PICKUP_PROMPT, "showcase." + FeatureShowcase.OPEN_PROMPT)
        listOf("showcase.properties", "showcase_fr.properties").forEach { file ->
            val table = Properties().apply { File("assets/Data/strings/game/$file").reader(Charsets.UTF_8).use { load(it) } }
            keys.forEach { assertTrue(table.getProperty(it)?.isNotBlank() == true, "$file: $it") }
            assertTrue(table.getProperty("showcase." + FeatureShowcase.PICKUP_PROMPT).startsWith("{action:interact}"), file)
            assertEquals("73", String.format(table.getProperty("showcase.breath"), "73").filter { it.isDigit() }, file)
        }
    }

    @Test
    fun `a landed trick shows its name for a few seconds, then hides`() {
        frame()
        assertFalse(shown(FeatureShowcase.TRICK_LABEL))
        assertEquals("[UI] Canvas", obj(FeatureShowcase.TRICK_LABEL).parent?.parent?.name)

        runtime.post(TrickCompleted("trick.kickflip", 0, 1f))
        frame()
        assertTrue(shown(FeatureShowcase.TRICK_LABEL))
        assertEquals("trick.kickflip", text(FeatureShowcase.TRICK_LABEL).key)

        repeat(60) { frame() }
        assertTrue(shown(FeatureShowcase.TRICK_LABEL), "still shown after 1 s")
        runtime.post(TrickCompleted("trick.heelflip", 0, 1f))
        frame()
        assertEquals("trick.heelflip", text(FeatureShowcase.TRICK_LABEL).key)
        repeat(140) { frame() }
        assertTrue(shown(FeatureShowcase.TRICK_LABEL), "the second trick restarts the time")
        repeat(20) { frame() }
        assertFalse(shown(FeatureShowcase.TRICK_LABEL), "hidden 2.5 s after the last trick")
        assertEquals(emptyList(), errors)
    }

    @Test
    fun `the trick names the skater sends have English and French text`() {
        listOf("hud.properties", "hud_fr.properties").forEach { file ->
            val table = Properties().apply { File("assets/Data/strings/game/$file").reader(Charsets.UTF_8).use { load(it) } }
            listOf("trick.kickflip", "trick.heelflip", "trick.ollie").forEach { assertTrue(table.getProperty(it)?.isNotBlank() == true, "$file: $it") }
        }
    }
}
