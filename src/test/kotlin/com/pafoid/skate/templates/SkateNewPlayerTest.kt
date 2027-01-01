package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.ActionPlaceholders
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
import java.io.File
import java.util.Properties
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
    fun ANewPlayer_LandsAKickflipAndAnOllie_DoingOnlyWhatThePanelSays() {
        val panel = panel(listOf("""{"t": 0.1, "code": "pad.back", "tap": true}"""))
        fun input(line: String) = panel.getValue(line).substringBefore("   ")
        fun button(name: String) = "pad.${name.trim().lowercase()}"
        fun ride(move: String): List<String> {
            val words = Regex("""Right Stick (\S+), then (\S+)""").matchEntire(move)
            val (from, to) = requireNotNull(words) { "the panel says '$move'" }.destructured
            return listOf(
                """{"t": 0.5, "code": "${button(input("board"))}", "tap": true}""",
                """{"t": 1.5, "code": "${button(input("push").substringBefore("/"))}", "press": true}""",
                """{"t": 3, "code": "${button(input("push").substringBefore("/"))}", "press": false}""",
            ) + stick(3.2f, from) + stick(3.4f, from, held = false) + stick(3.4f, to) + stick(3.6f, to, held = false)
        }
        assertEquals(setOf("trick.kickflip"), trickLanded(ride(input("kickflip"))))
        assertEquals(setOf("trick.ollie"), trickLanded(ride(input("ollie"))))
    }

    private fun stick(t: Float, direction: String, held: Boolean = true): List<String> = direction.split("-").map {
        val axis = mapOf(
            "up" to "axis.right_y.neg", "down" to "axis.right_y.pos",
            "left" to "axis.right_x.neg", "right" to "axis.right_x.pos",
        ).getValue(it)
        """{"t": $t, "code": "$axis", "value": ${if (held) 1 else 0}}"""
    }

    private fun panel(input: List<String>): Map<String, String> {
        var lines = emptyMap<String, String>()
        val projectTexts = dir.walkTopDown().first { it.name == ProjectLayout.STRINGS_FILE }
        val texts = Properties()
        val gameTexts = listOf("bindings.properties", "hud.properties").map { File(Assets.Strings.GAME_STRINGS, it) }
        (gameTexts + projectTexts)
            .forEach { it.reader().use(texts::load) }
        play(1f, input) { frame, scene ->
            if (frame != 40) return@play
            val engine = session.playEngine().engine
            val placeholders = ActionPlaceholders(
                { engine.systemManager.getSystem<InputSystem>()?.actionMap }, { engine.inputSchemes.active },
                texts::getProperty,
            )
            lines = SkateGameTemplate.instructions.allLines.associate { line ->
                val key = scene.named(Instructions.lineName(line.id)).requireComponent<UITextComponent>().key
                line.id to placeholders.expand(texts.getValue(placeholders.keyFor(key)).toString())
            }
        }
        return lines
    }

    @Test
    fun OnTheBoard_ThePlayerIsToldToPlugInAGamepad_UnlessOneIs_EvenWhenTheKeyboardWasUsedLast() {
        fun told(input: List<String>): Set<Int> {
            val frames = mutableSetOf<Int>()
            play(3f, input) { frame, scene ->
                if (shown(scene, SkateHud.GAMEPAD_LABEL) == SkateHud.GAMEPAD_NEEDED) frames += frame
            }
            return frames
        }
        val onAndOff = listOf(
            """{"t": 0.5, "code": "key.e", "tap": true}""",
            """{"t": 2.5, "code": "key.e", "tap": true}""",
        )
        val shown = told(onAndOff)
        assertTrue(shown.containsAll((45..140).toList()), "while on the board: $shown")
        assertTrue(shown.none { it < 28 || it > 165 }, "not on foot: $shown")
        val keysLast = listOf(
            """{"t": 0.5, "code": "pad.y", "tap": true}""",
            """{"t": 1.5, "code": "key.w", "tap": true}""",
        )
        assertEquals(emptySet<Int>(), told(keysLast))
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
