package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.standalone
import com.pafoid.skate.engine.gameplay.skate.player.update
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The real input path with a scripted keyboard: on the board the skate context takes Shift/Ctrl/Space over. */
class SkateInputContextTest {

    private class FakeRaw : RawInput {
        val keys = mutableSetOf<Int>()
        val buttons = mutableSetOf<Int>()
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = true
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in buttons
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    private val dt = 1f / 60f
    private val config = SkateControllerConfig()

    private inner class Rig {
        val raw = FakeRaw()
        val map = SkateActions.register(CharacterActions.register(UiNavigationActions.register(ActionMap())))
        val reader = ActionInputReader(raw, map)
        val sampler = InputSampleSystem(reader, contexts = reader.contexts, actionMap = map)
        val state = InputStateComponent()
        val scene = Scene("Level").also { it.children.add(GameObject("Skater").addComponent(state)); it.isRunning = true }
        val actions = sampler.actionsFor(state)
        val behavior = SkateCharacter.standalone(config)
        var speed = 0f

        // A first query is never a press (a key held at Play start), so read the actions once before the first frame.
        init { sampler.init(scene); reader.update(); sampler.update(dt) }

        fun frame(vararg keys: Int): String {
            raw.keys.clear(); raw.keys += keys.toList()
            reader.update()
            sampler.update(dt)
            val motion = behavior.update(characterInput(state, actions, speed), dt)
            speed = motion.horizontalVelocity?.length() ?: speed
            return motion.state
        }

        val skateActive get() = reader.isContextActive(SkateActions.CONTEXT)
    }

    private fun characterInput(state: InputStateComponent, actions: ActionQuery, speed: Float) = CharacterInput(
        move = Vector2f(state.moveDirection), sprint = state.sprintPressed, crouch = state.crouchPressed,
        jumpPressed = state.jumpPressed, jumpHeld = state.jumpHeld, mountPressed = state.mountPressed,
        mountDistance = 0.5f, horizontalSpeed = speed, actions = actions, digitalMove = true,
    )

    @Test
    fun onFoot_TheKeysAreSprintCrouchJump_AndNoSkateContextIsHeld() {
        val rig = Rig()

        rig.frame(Keys.LEFT_SHIFT, Keys.LEFT_CONTROL)

        assertFalse(rig.skateActive)
        assertTrue(rig.state.sprintPressed)
        assertTrue(rig.state.crouchPressed)
        assertFalse(rig.reader.isActionDown(SkateActions.PUSH))
    }

    @Test
    fun mounting_HoldsSkateAboveGameplay_AndTheSameKeysBecomeSkateActions() {
        val rig = Rig()
        rig.frame(Keys.E)
        assertTrue(rig.behavior.mounted)

        val skate = rig.reader.contexts.entries().first { it.context == SkateActions.CONTEXT }
        assertEquals(SkateInputContext.PRIORITY, skate.priority)
        assertEquals(ContextBlocking.CONSUME_BOUND, skate.blocking)
        assertEquals(listOf(InputContext.UI, SkateActions.CONTEXT, InputContext.GAMEPLAY), rig.reader.contexts.entries().map { it.context })

        assertEquals("PUSH", rig.frame(Keys.W))
        assertEquals(0f, rig.state.moveDirection.y, "walking forward is consumed by skate.push")
        assertTrue(rig.reader.isActionDown(SkateActions.PUSH))
        // Sources skate does not bind pass through.
        rig.frame(Keys.LEFT_SHIFT)
        assertTrue(rig.state.sprintPressed)
        assertTrue(rig.reader.isContextActive(InputContext.GAMEPLAY))
    }

    @Test
    fun riding_DoesNotTakeMenuInputAway() {
        val rig = Rig()
        rig.frame(Keys.E)
        assertTrue(rig.skateActive)

        // skate.push and ui.confirm share gamepad A; skate sits under ui, so the pause menu still gets it.
        val top = rig.reader.contexts.entries().first()
        assertEquals(InputContext.UI, top.context)
        assertTrue(rig.reader.isContextActive(InputContext.UI))
        rig.raw.buttons += GamepadConstants.BUTTON_A
        assertTrue(rig.reader.isActionDown(UiNavigationActions.CONFIRM), "A still confirms in menus")
        assertTrue(rig.reader.isActionDown(SkateActions.PUSH), "and still pushes")
    }

    @Test
    fun dismounting_ReleasesSkate_AndShiftSprintsAgain() {
        val rig = Rig()
        rig.frame(Keys.E)
        rig.frame()
        rig.frame(Keys.E)
        assertFalse(rig.behavior.mounted)
        assertFalse(rig.skateActive)

        rig.frame(Keys.LEFT_SHIFT)

        assertTrue(rig.state.sprintPressed)
    }

    @Test
    fun spaceHeldWhileSteppingOn_IsNotAnOllie_ButTheNextPressIs() {
        val rig = Rig()
        rig.frame(Keys.SPACE)
        rig.frame(Keys.SPACE, Keys.E)
        assertTrue(rig.behavior.mounted)

        assertNotEquals("AIR", rig.frame(Keys.SPACE))
        assertNotEquals("AIR", rig.frame(Keys.SPACE))
        rig.frame()
        assertNotEquals("AIR", rig.frame(Keys.SPACE), "pressing crouches")
        assertEquals("AIR", rig.frame(), "the release pops")
    }

    @Test
    fun aRide_PlaysTheSameStatesAsTheKeysDidBeforeInp10() {
        val script = (0 until 320).map { f ->
            when (f) {
                in 0 until 60 -> setOf(Keys.W)
                120, 280 -> setOf(Keys.SPACE)
                in 181 until 261 -> setOf(Keys.LEFT_CONTROL)
                in 261 until 320 -> setOf(Keys.W)
                else -> emptySet()
            }
        }
        val rig = Rig().also { it.behavior.mounted = true }
        val now = script.map { keys -> rig.frame(*keys.toIntArray()) }

        // The same ride driven by the skate actions directly: W push, Ctrl manual, Space pressed then released.
        val legacy = SkateCharacter.standalone(config).also { it.mounted = true }
        var speed = 0f
        var spaceBefore = false
        val before = script.map { keys ->
            val space = Keys.SPACE in keys
            val actions = FakeActions(
                down = setOfNotNull(SkateActions.PUSH.takeIf { Keys.W in keys }, SkateActions.MANUAL.takeIf { Keys.LEFT_CONTROL in keys }),
                pressed = setOfNotNull(SkateActions.OLLIE.takeIf { space && !spaceBefore }),
            )
            spaceBefore = space
            val motion = legacy.update(CharacterInput(horizontalSpeed = speed, actions = actions, digitalMove = true), dt)
            speed = motion.horizontalVelocity?.length() ?: speed
            motion.state
        }

        assertEquals(before, now)
        assertTrue(now.toSet().containsAll(listOf("PUSH", "RIDE", "AIR", "MANUAL")), "script covers ${now.toSet()}")
    }

    @Test
    fun skateKeys_OllieAndManualOnTheJumpAndCrouchKeys_WAndSPushAndBrake() {
        val map = SkateActions.register(CharacterActions.register(ActionMap()))
        fun keys(id: String) = map.definition(id)!!.defaults.filterIsInstance<ActionBinding.Key>()
        assertEquals(keys(CharacterActions.JUMP), keys(SkateActions.OLLIE))
        assertEquals(keys(CharacterActions.CROUCH), keys(SkateActions.MANUAL))
        assertEquals(listOf(ActionBinding.Key(Keys.W)), keys(SkateActions.PUSH))
        assertEquals(listOf(ActionBinding.Key(Keys.S)), keys(SkateActions.BRAKE))
        SkateActions.ids.forEach { assertEquals(SkateActions.CONTEXT, map.definition(it)!!.context, it) }
    }

    @Test
    fun builtInSkate_AddsTheSkatePreset_AppliedOnceWithoutTouchingBindings() {
        val map = CharacterActions.register(ActionMap())

        ActionPresets.applyTo(map)
        val revision = map.revision
        ActionPresets.applyTo(map)

        assertTrue(SkateActions.ids.all { map.definition(it) != null })
        assertEquals(revision, map.revision)
    }

    @Test
    fun inputSampleSystem_ReleasesHeldContexts_OnSceneLoadAndWhenPlayStops() {
        val rig = Rig()
        rig.frame(Keys.E)
        assertTrue(rig.skateActive)

        rig.sampler.init(rig.scene)
        assertFalse(rig.skateActive, "a new scene starts with no character context")

        rig.frame()
        assertTrue(rig.skateActive)
        rig.scene.isRunning = false
        rig.sampler.update(dt)
        assertFalse(rig.skateActive, "Stop releases the rider's context")
    }
}
