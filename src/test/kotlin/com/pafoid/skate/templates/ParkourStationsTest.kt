package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ConflictResolution
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.ui.ActionPlaceholders
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.Properties
import kotlin.math.abs

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourStationsTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class SideFall(private val from: Int = 0) {
        private var frame = 0
        var fell = false
            private set

        fun press(at: ParkourCourse.Frame, input: ScriptedActions) {
            fell = fell || at.feet.y < -1f
            input.set(CharacterActions.MOVE_X, if (++frame > from && !fell) 1f else 0f)
        }
    }

    private fun assertStandsAt(z: Float, fall: SideFall, frames: List<ParkourCourse.Frame>) {
        assertTrue(fall.fell, "never fell: ${frames.last().feet}")
        val feet = frames.last().feet
        val onTheFloor = abs(feet.x) < 2f && abs(feet.y) < 0.1f
        assertTrue(onTheFloor && abs(feet.z - z) < 0.3f, "expected the station at z $z, stands at $feet")
    }

    @Test
    fun FallOffTheSide_EndsAtTheLastStationReached() {
        val fallsFrom = mapOf(
            ParkourTemplate.SHIMMY_WALL_Z + 2.5f to -75f,
            ParkourTemplate.POLE_Z + 3f to -174f,
        )
        fallsFrom.forEach { (from, station) ->
            val fall = SideFall()
            assertStandsAt(station, fall, course.play(Vector3f(0f, 0.05f, from), 600, emptyList(), fall::press))
        }
    }

    @Test
    fun SideWall_SprintingAndJumpingAlongIt_CrossesThePit() {
        listOf(56, 62, 66).forEach { press ->
            val input = listOf(
                """{"frame": 0, "action": "sprint", "press": true}""",
                """{"frame": 0, "action": "moveY", "value": 1}""",
                """{"frame": $press, "action": "jump", "press": true}""",
                """{"frame": 150, "action": "moveY", "value": 0}""",
            )
            val frames = course.play(Vector3f(0.7f, 0.05f, ParkourTemplate.SIDE_WALL_Z + 8f), 180, input)
            val from = "jumping at ${frames[press].feet}"
            assertTrue(frames.any { it.state == TraversalState.WALL_RUN_SIDE }, "$from: no wall run")
            assertTrue(frames.all { it.feet.y > -0.3f }, "$from: falls in, lowest ${frames.minOf { it.feet.y }}")
            val far = ParkourTemplate.SIDE_WALL_Z - ParkourTemplate.SIDE_WALL_PIT
            assertTrue(frames.last().feet.z < far, "$from: ends at ${frames.last().feet}")
        }
    }

    @Test
    fun FallAfterALoad_EndsAtTheStationOfTheSave() {
        val fall = SideFall(from = 260)
        var frame = 0
        val input = listOf(
            """{"frame": 0, "action": "moveY", "value": 1}""",
            """{"frame": 90, "action": "moveY", "value": 0}""",
            """{"frame": 120, "action": "${ParkourTemplate.RESTART_ACTION}", "tap": true}""",
            """{"frame": 200, "action": "moveY", "value": -1}""",
            """{"frame": 250, "action": "moveY", "value": 0}""",
        )
        val frames = course.play(Vector3f(0f, 0.05f, -74f), 900, input) { now, actions ->
            val saves = requireNotNull(course.engine.gameSaves)
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            when (++frame) {
                110 -> saves.save("course", scene)
                160 -> assertTrue(saves.load("course", scene))
            }
            fall.press(now, actions)
        }
        assertEquals(-74f, frames[140].feet.z, 0.1f, "restarted")
        assertEquals(-75f, frames[180].feet.z, 0.1f, "the load continues from the station")
        assertTrue(frames[255].feet.z > -74.5f, "back before the station: ${frames[255].feet}")
        assertStandsAt(-75f, fall, frames)
    }

    @Test
    fun Hints_NameTheButtonsOfTheDeviceInUse_AndAChangedKey() {
        val hints = Properties().apply { course.strings.reader().use(::load) }
            .filterKeys { "$it".startsWith("parkour.hint.") }.mapKeys { "${it.key}" }.mapValues { "${it.value}" }
        val map = CharacterActions.register(ActionMap())
        var scheme = InputScheme.GAMEPAD
        val placeholders = ActionPlaceholders({ map }, { scheme }, { null })
        val keys = Regex("""\b(Space|Ctrl|Control|Shift|[WSD])\b""")

        val onGamepad = hints.mapValues { placeholders.expand(it.value) }
        assertEquals(emptyMap<String, String>(), onGamepad.filterValues { keys.containsMatchIn(it) || "{action" in it })

        scheme = InputScheme.KEYBOARD_MOUSE
        val onKeyboard = hints.filterKeys { !it.endsWith(ActionPlaceholders.GAMEPAD_SUFFIX) }
            .mapValues { placeholders.expand(it.value) }
        assertEquals(14, onKeyboard.values.count { keys.containsMatchIn(it) }, "hints naming a key")
        map.rebind(CharacterActions.JUMP, 0, ActionBinding.Key('F'.code), ConflictResolution.REJECT)
        val ledge = placeholders.expand(hints.getValue("parkour.hint.ledge"))
        assertEquals("Ledge: walk to the wall, F to grab, then F again to climb up", ledge)
    }
}
