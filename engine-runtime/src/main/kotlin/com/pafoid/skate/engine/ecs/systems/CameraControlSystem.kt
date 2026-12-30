package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.StickDeadZone
import com.pafoid.skate.engine.input.TriggerDeadZone
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import org.joml.Vector2f

data class FlyInput(
    val right: Float = 0f,
    val forward: Float = 0f,
    val up: Float = 0f,
    val fast: Boolean = false,
    val lookDx: Float = 0f,
    val lookDy: Float = 0f,
    /** Look stick, -1..1: right and down are positive. */
    val turnX: Float = 0f,
    val turnY: Float = 0f,
)

fun interface FlyInputSource {
    fun read(): FlyInput
}

/**
 * W A S D with E / Q and Shift, and the first gamepad: the left stick flies, RT / LT go up and down, LB is fast and the
 * right stick looks. Mouse look stays held for a press that started in the game view, also after the cursor leaves it
 * mid-drag. While [typing] the gamepad works the on-screen keyboard, not the camera.
 */
class ReaderFlyInputSource(
    private val reader: InputReader,
    private val lookHeld: () -> Boolean = { reader.isMouseButtonDown(1) },
    private val typing: () -> Boolean = { false },
    private val deadZones: () -> DeadZoneSettings = { DeadZoneSettings() },
) : FlyInputSource {
    private fun axis(plus: Int, minus: Int) = (if (reader.isKeyDown(plus)) 1f else 0f) - (if (reader.isKeyDown(minus)) 1f else 0f)

    override fun read(): FlyInput {
        val keyboard = readKeyboardAndMouse()
        return if (reader.isGamepadConnected() && !typing()) withGamepad(keyboard) else keyboard
    }

    private fun withGamepad(keyboard: FlyInput): FlyInput {
        val zones = deadZones()
        val move = stick(zones.leftStick, GamepadConstants.AXIS_LEFT_X, GamepadConstants.AXIS_LEFT_Y)
        val turn = stick(zones.rightStick, GamepadConstants.AXIS_RIGHT_X, GamepadConstants.AXIS_RIGHT_Y)
        val lift = trigger(zones.rightTrigger, GamepadConstants.AXIS_RIGHT_TRIGGER) -
            trigger(zones.leftTrigger, GamepadConstants.AXIS_LEFT_TRIGGER)
        return keyboard.copy(
            right = (keyboard.right + move.x).coerceIn(-1f, 1f),
            forward = (keyboard.forward - move.y).coerceIn(-1f, 1f),
            up = (keyboard.up + lift).coerceIn(-1f, 1f),
            fast = keyboard.fast || reader.isGamepadButtonDown(GamepadConstants.BUTTON_LB),
            turnX = turn.x,
            turnY = turn.y,
        )
    }

    private fun stick(zone: StickDeadZone, x: Int, y: Int): Vector2f =
        zone.apply(reader.gamepadAxis(x), reader.gamepadAxis(y), Vector2f())

    private fun trigger(zone: TriggerDeadZone, axis: Int): Float = zone.apply(reader.gamepadAxis(axis))

    private fun readKeyboardAndMouse(): FlyInput {
        val looking = lookHeld()
        return FlyInput(
            right = axis(Keys.D, Keys.A),
            forward = axis(Keys.W, Keys.S),
            up = axis(Keys.E, Keys.Q),
            fast = reader.isKeyDown(Keys.LEFT_SHIFT),
            lookDx = if (looking) reader.mouseDeltaX() else 0f,
            lookDy = if (looking) reader.mouseDeltaY() else 0f,
        )
    }
}

/**
 * Buttons need not share a canvas or ancestor with the camera. Any fly or look input cancels a focus move, so flying
 * resumes from wherever the camera is. While a modal canvas shows, the input is the menu's and flies no camera.
 */
class CameraControlSystem(private val input: FlyInputSource) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.UPDATE

    private val focusCameras = query(CameraFocusComponent::class, Transform::class)
    private val flyCameras = query(FreeFlyCameraComponent::class, Transform::class)
    private val buttons = query(UIButtonComponent::class)
    private val canvases = query(UICanvasComponent::class)

    override fun update(dt: Float) {
        bindButtons()
        if (!scene.isRunning) return
        val fly = if (flyCameras.entities.isNotEmpty() && !isMenuOpen()) input.read() else FlyInput()
        flyCameras.forEach { go ->
            val transform = go.getComponent<Transform>() ?: return@forEach
            val ff = go.getComponent<FreeFlyCameraComponent>() ?: return@forEach
            if (!ff.enabled) return@forEach
            val moved = ff.fly(transform, fly.right, fly.forward, fly.up, fly.fast, dt)
            val looked = ff.look(transform, fly.lookDx, fly.lookDy)
            val turned = ff.turn(transform, fly.turnX, fly.turnY, dt)
            if (moved || looked || turned) go.getComponent<CameraFocusComponent>()?.active = null
        }
        focusCameras.forEach { go ->
            val transform = go.getComponent<Transform>() ?: return@forEach
            go.getComponent<CameraFocusComponent>()?.advance(transform, dt)
        }
    }

    private fun isMenuOpen(): Boolean =
        canvases.entities.any { go -> go.getComponent<UICanvasComponent>()?.let { it.shown && it.modal } == true }

    private fun bindButtons() {
        val cameras = focusCameras.entities
        if (cameras.isEmpty()) return
        buttons.forEach { go ->
            val button = go.getComponent<UIButtonComponent>() ?: return@forEach
            if (button.onClick != null) return@forEach
            for (camera in cameras) {
                val focus = camera.getComponent<CameraFocusComponent>() ?: continue
                val target = focus.targets.firstOrNull { it.buttonName == go.name } ?: continue
                button.onClick = { focus.focus(target.name) }
                break
            }
        }
    }
}
