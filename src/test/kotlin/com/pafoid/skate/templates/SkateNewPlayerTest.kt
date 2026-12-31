package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkateNewPlayerTest {
    private val dir = createTempDirectory("skate-new-player").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "SkateGame")
            put("folder", dir.path)
            put("template", SkateGameTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun play(seconds: Float, input: List<String>, start: Vector3f? = null, eachFrame: (Int, Scene) -> Unit) {
        val serializer = session.engine.serializer
        val source = session.scene(SkateGameTemplate.SCENE_NAME)
        val scene = ScenePlaySnapshot.capture(source, serializer).decode(serializer)
        start?.let { scene.named(SkateGameTemplate.SKATER_NAME).requireComponent<Transform>().translation.set(it) }
        val host = session.playEngine()
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            val player = ScenePlayer(1f / FPS, InputTimeline.parse(input.joinToString("\n")))
            player.play(world, (seconds * FPS).toInt()) { frame ->
                if (frame > 0) eachFrame(frame, requireNotNull(host.engine.sceneManager.currentScene))
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    private fun shown(scene: Scene, label: String): String? = scene.named(label)
        .takeIf { it.requireComponent<UIElementComponent>().visible }?.requireComponent<UITextComponent>()?.key

    private fun trickLanded(input: List<String>): Set<String> {
        val names = mutableSetOf<String>()
        play(7f, input) { _, scene -> shown(scene, SkateHud.TRICK_LABEL)?.let(names::add) }
        return names
    }

    @Test
    fun GettingOnTheBoard_AndATrick_ShowsItsName_WithKeysAndWithAGamepad() {
        val keys = listOf(
            """{"t": 0.5, "code": "key.e", "tap": true}""",
            """{"t": 1.5, "code": "key.w", "press": true}""",
            """{"t": 3, "code": "key.w", "press": false}""",
            """{"t": 3.2, "code": "key.space", "press": true}""",
            """{"t": 3.6, "code": "key.space", "press": false}""",
            """{"t": 3.65, "code": "key.j", "tap": true}""",
        )
        assertEquals(setOf("trick.kickflip"), trickLanded(keys))
        val gamepad = listOf(
            """{"t": 0.5, "code": "pad.y", "tap": true}""",
            """{"t": 1.5, "code": "pad.a", "press": true}""",
            """{"t": 3, "code": "pad.a", "press": false}""",
            """{"t": 3.2, "code": "axis.right_y.pos", "value": 1}""",
            """{"t": 3.4, "code": "axis.right_y.pos", "value": 0}""",
            """{"t": 3.4, "code": "axis.right_y.neg", "value": 1}""",
            """{"t": 3.6, "code": "axis.right_y.neg", "value": 0}""",
        )
        assertEquals(setOf("trick.ollie"), trickLanded(gamepad))
    }

    @Test
    fun TheHat_HasAPrompt_IsPickedUp_AndIsWornOnceEquipped() {
        for (button in listOf("key.f", "pad.dpad_up")) {
            var prompt: String? = null
            var message: String? = null
            val press = listOf("""{"t": 1, "code": "$button", "tap": true}""")
            play(3f, press, Vector3f(3.2f, 0.15f, 1f)) { frame, scene ->
                val skater = scene.named(SkateGameTemplate.SKATER_NAME)
                val worn = skater.requireComponent<EquipmentComponent>().equipped
                when (frame) {
                    55 -> prompt = shown(scene, SkateHud.PROMPT_LABEL)
                    90 -> {
                        message = shown(scene, SkateHud.MESSAGE_LABEL)
                        assertEquals(null, shown(scene, SkateHud.PROMPT_LABEL), "$button: nothing left to pick up")
                        assertEquals(null, worn[HEAD], "$button: bareheaded until the player wears it")
                        val slots = skater.requireComponent<InventoryComponent>().inventory.slots
                        val hat = slots.indexOfFirst { it?.itemId == SkateItems.HAT }
                        session.playEngine().engine.eventSystem.publish(InventoryRequest.Equip(skater, hat))
                    }
                    100 -> {
                        assertEquals(SkateItems.HAT, worn[HEAD]?.itemId, button)
                        assertEquals(null, shown(scene, SkateHud.MESSAGE_LABEL), "$button: the message is done")
                    }
                }
            }
            assertEquals(SkateHud.HAT_PROMPT, prompt, button)
            assertEquals("skate.picked.hat", message, button)
        }
    }

    @Test
    fun TheGlasses_BesideTheHat_AreOfferedAndPickedUp() {
        var prompt: String? = null
        var message: String? = null
        play(2f, listOf("""{"t": 1, "code": "key.f", "tap": true}"""), Vector3f(1.7f, 0.15f, 1f)) { frame, scene ->
            if (frame == 55) prompt = shown(scene, SkateHud.PROMPT_LABEL)
            if (frame == 90) message = shown(scene, SkateHud.MESSAGE_LABEL)
        }
        assertEquals(SkateHud.GLASSES_PROMPT to "skate.picked.glasses", prompt to message)
    }

    @Test
    fun ABoardOutOfReach_IsExplained_UntilItIsCalled_AndThenRidden() {
        val shownAt = mutableMapOf<Int, String?>()
        val keys = listOf(
            """{"t": 0.2, "code": "key.w", "press": true}""",
            """{"t": 2.2, "code": "key.w", "press": false}""",
            """{"t": 3, "code": "key.e", "tap": true}""",
            """{"t": 4, "code": "key.r", "tap": true}""",
            """{"t": 5, "code": "key.e", "tap": true}""",
        )
        var riding = false
        play(6f, keys) { frame, scene ->
            if (frame in listOf(170, 220, 280, 340)) shownAt[frame] = shown(scene, SkateHud.MESSAGE_LABEL)
            riding = scene.named(SkateGameTemplate.SKATER_NAME).requireComponent<MountRiderComponent>().mounted
        }
        assertEquals(mapOf(170 to null, 220 to SkateHud.BOARD_FAR, 280 to null, 340 to null), shownAt)
        assertTrue(riding, "on the board after calling it")
    }

    @Test
    fun ABoardOutOfReach_IsCalledByTheGamepadsOneButton_WithoutTheHint() {
        val messages = mutableSetOf<String>()
        var carried = false
        val pad = listOf(
            """{"t": 0.2, "code": "axis.left_y.neg", "value": 1}""",
            """{"t": 2.2, "code": "axis.left_y.neg", "value": 0}""",
            """{"t": 3, "code": "pad.y", "tap": true}""",
        )
        play(4f, pad) { _, scene ->
            shown(scene, SkateHud.MESSAGE_LABEL)?.let(messages::add)
            carried = scene.named(SkateGameTemplate.SKATER_NAME).requireComponent<MountRiderComponent>().carried
        }
        assertTrue(carried, "the board is in the skater's hand")
        assertEquals(emptySet<String>(), messages)
    }

    private companion object {
        const val FPS = 60
        const val HEAD = "HEAD"

        fun Scene.named(name: String) = findFirstByName(name) ?: error("no $name")
    }
}
