package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputSchemeMode
import com.pafoid.skate.engine.input.Keys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

/** One device at a time, input the way docs/controls.md documents it. */
class MainSceneControlSchemesTest {

    private fun MainSceneInputRig.mounted() = skater.mounted
    private fun MainSceneInputRig.state() = skater.skate.state

    /** Back to the spawn on the board, at rest. */
    private fun MainSceneInputRig.rollFromSpawn(g: SchemeGestures, n: Int = 40) {
        idle(60)
        placeAt(0f, 0f)
        idle(10)
        frames(n, g.push)
        idle(5)
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("cases")
    fun Riding_EveryActionWorks(schemeId: String, device: InputScheme) {
        val scheme = ControlSchemes.byId(schemeId)!!
        val g = SchemeGestures(device, scheme)
        MainSceneInputRig(device, scheme).use { r ->
            val name = "$schemeId $device"
            r.frames(1, g.mount); r.idle(5)
            assertTrue(r.mounted(), "$name: get on the board")

            r.frames(60, g.push)
            assertEquals(SkateState.PUSH, r.state(), "$name: push button")
            assertTrue(r.speed > 2f, "$name: pushing rolls: ${r.speed}")

            g.stickForwardWithoutPush?.let { stick ->
                r.rollFromSpawn(g, n = 0)
                r.frames(30, stick)
                assertTrue(r.speed < 0.5f, "$name: the left stick does not push: ${r.speed}")
            }

            r.rollFromSpawn(g)
            var yaw = r.yaw
            r.frames(20, g.steer(1f))
            assertTrue(r.yaw - yaw < -0.3f, "$name: steer right: ${r.yaw - yaw}")
            yaw = r.yaw
            r.frames(20, g.steer(-1f))
            assertTrue(r.yaw - yaw > 0.3f, "$name: steer left: ${r.yaw - yaw}")

            r.rollFromSpawn(g)
            val rolling = r.speed
            r.frames(40, g.brake)
            assertTrue(r.speed < rolling * 0.5f, "$name: brake: $rolling -> ${r.speed}")

            r.rollFromSpawn(g)
            r.frames(20, g.manual)
            assertEquals(SkateState.MANUAL, r.state(), "$name: manual")

            g.quickOllie?.let { ollie ->
                r.rollFromSpawn(g)
                ollie.forEach { r.frames(1, it) }
                assertEquals(SkateState.AIR, r.state(), "$name: the ollie button pops on release")
            }

            for (trick in TrickType.entries) {
                r.rollFromSpawn(g)
                val before = r.skater.landedTricks
                g.trick(trick).forEach { r.frames(1, it) }
                r.idle(90)
                assertEquals(before + 1, r.skater.landedTricks, "$name: $trick lands")
                assertEquals(trick, r.skater.lastLandedTrick, "$name: $trick")
            }

            r.idle(30)
            r.frames(1, g.mount); r.idle(5)
            assertFalse(r.mounted(), "$name: get off the board")
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("devices")
    fun OnFoot_WalkRunJump(device: InputScheme) {
        val g = SchemeGestures(device, ControlSchemes.DEFAULT)
        MainSceneInputRig(device, ControlSchemes.DEFAULT).use { r ->
            val locomotion = r.go.getComponent<LocomotionComponent>()!!
            val start = r.position
            r.frames(20, g.walk)
            assertEquals(LocomotionState.WALK, locomotion.state, "$device: W / stick part way walks")
            assertTrue(r.position.distance(start) > 0.2f, "$device: walking moves")
            r.frames(20, g.sprint)
            assertEquals(LocomotionState.RUN, locomotion.state, "$device: Shift / LT / full stick runs")
            r.idle(30)
            r.frames(1, g.jump); r.frames(3)
            assertTrue(locomotion.state == LocomotionState.TAKEOFF || locomotion.state == LocomotionState.AIR, "$device: jump: ${locomotion.state}")
        }
    }

    @Test
    fun OneDeviceAtATime_TheOtherDeviceDoesNotRide() {
        MainSceneInputRig(InputScheme.KEYBOARD_MOUSE, ControlSchemes.DEFAULT).use { r ->
            r.frames(1) { keys += Keys.E }; r.idle(5)
            r.frames(40) { leftTrigger = 1f; buttons += Pad.BUTTON_A }
            assertNotEquals(SkateState.PUSH, r.state(), "keyboard pinned: A does not push")
            assertNotEquals(SkateState.AIR, r.state(), "keyboard pinned: A does not ollie")
        }
        MainSceneInputRig(InputScheme.GAMEPAD, ControlSchemes.DEFAULT).use { r ->
            r.frames(1) { buttons += Pad.BUTTON_Y }; r.idle(5)
            r.frames(40) { keys += Keys.W }
            assertNotEquals(SkateState.PUSH, r.state(), "gamepad pinned: W does not push")
        }
    }

    @Test
    fun AutoDevice_FollowsTheLastUsedDevice() {
        MainSceneInputRig(InputScheme.KEYBOARD_MOUSE, ControlSchemes.DEFAULT).use { r ->
            r.schemes.mode = InputSchemeMode.AUTO
            r.idle(2)
            r.frames(1) { keys += Keys.E }; r.idle(5)
            assertTrue(r.mounted())
            r.frames(60) { buttons += Pad.BUTTON_A }
            assertEquals(InputScheme.GAMEPAD, r.schemes.active, "the pad was used last")
            assertEquals(SkateState.PUSH, r.state(), "A pushes once the pad is active")
            r.idle(30)
            r.frames(30) { keys += Keys.W }
            assertEquals(InputScheme.KEYBOARD_MOUSE, r.schemes.active, "back to the keyboard")
            assertEquals(SkateState.PUSH, r.state(), "W pushes")
        }
    }

    @Test
    fun AutoDevice_TheFirstPressOnTheOtherDeviceCounts() {
        MainSceneInputRig(InputScheme.KEYBOARD_MOUSE, ControlSchemes.DEFAULT).use { r ->
            r.schemes.mode = InputSchemeMode.AUTO
            r.idle(2)
            r.frames(1) { buttons += Pad.BUTTON_Y }; r.idle(5)
            assertEquals(InputScheme.GAMEPAD, r.schemes.active)
            assertTrue(r.mounted(), "Y, the first pad input, gets on the board")
            r.frames(30) { buttons += Pad.BUTTON_A }
            r.idle(5)
            r.frames(1) { keys += Keys.SPACE }; r.frames(3)
            assertEquals(InputScheme.KEYBOARD_MOUSE, r.schemes.active)
            assertEquals(SkateState.AIR, r.state(), "Space, the first key after the pad, ollies")
        }
    }

    companion object {
        @JvmStatic
        fun cases(): List<Arguments> = ControlSchemes.all.flatMap { s -> InputScheme.entries.map { d -> Arguments.of(s.id, d) } }

        @JvmStatic
        fun devices(): List<InputScheme> = InputScheme.entries
    }
}
