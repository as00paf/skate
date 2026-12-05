package com.pafoid.skate.game.input

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputSchemeMode
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad
import com.pafoid.skate.game.player.SkateState
import com.pafoid.skate.game.player.TrickType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

/**
 * GPL-47 acceptance: every action of every skateboarding control scheme, on the keyboard and on the gamepad (INP-20:
 * one device at a time), works in a new project's MainScene through the engine's real input path, input the way
 * docs/controls.md documents it.
 */
class MainSceneControlSchemesTest {

    private fun MainSceneInputRig.mounted() = skater.mounted
    private fun MainSceneInputRig.state() = skater.skate.state

    /** Back to the spawn on the board, at rest, then [n] frames of [push]. */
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

            r.rollFromSpawn(g, n = 0)
            r.frames(30, g.stickPush)
            assertTrue(r.speed > 1f, "$name: stick / W forward pushes: ${r.speed}")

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
                r.frames(1, ollie); r.frames(3)
                assertEquals(SkateState.AIR, r.state(), "$name: quick ollie")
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
            assertNotEquals(SkateState.PUSH, r.state(), "keyboard pinned: LT does not push")
            assertNotEquals(SkateState.AIR, r.state(), "keyboard pinned: A does not ollie")
        }
        MainSceneInputRig(InputScheme.GAMEPAD, ControlSchemes.DEFAULT).use { r ->
            r.frames(1) { buttons += Pad.BUTTON_Y }; r.idle(5)
            r.frames(40) { keys += Keys.LEFT_SHIFT }
            assertNotEquals(SkateState.PUSH, r.state(), "gamepad pinned: Shift does not push")
        }
    }

    @Test
    fun AutoDevice_FollowsTheLastUsedDevice() {
        MainSceneInputRig(InputScheme.KEYBOARD_MOUSE, ControlSchemes.DEFAULT).use { r ->
            r.schemes.mode = InputSchemeMode.AUTO
            r.idle(2)
            r.frames(1) { keys += Keys.E }; r.idle(5)
            assertTrue(r.mounted())
            r.frames(60) { leftTrigger = 1f }
            assertEquals(InputScheme.GAMEPAD, r.schemes.active, "the pad was used last")
            assertEquals(SkateState.PUSH, r.state(), "LT pushes once the pad is active")
            r.idle(30)
            r.frames(30) { keys += Keys.LEFT_SHIFT }
            assertEquals(InputScheme.KEYBOARD_MOUSE, r.schemes.active, "back to the keyboard")
            assertEquals(SkateState.PUSH, r.state(), "Shift pushes")
        }
    }

    @Disabled("GPL-47 NEEDS INP: ActionInputReader.update() takes a device switch for a binding change and eats the press that switched")
    @Test
    fun AutoDevice_TheFirstPressOnTheOtherDeviceCounts() {
        MainSceneInputRig(InputScheme.KEYBOARD_MOUSE, ControlSchemes.DEFAULT).use { r ->
            r.schemes.mode = InputSchemeMode.AUTO
            r.idle(2)
            r.frames(1) { buttons += Pad.BUTTON_Y }; r.idle(5)
            assertEquals(InputScheme.GAMEPAD, r.schemes.active)
            assertTrue(r.mounted(), "Y, the first pad input, gets on the board")
            r.frames(30) { leftTrigger = 1f }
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
