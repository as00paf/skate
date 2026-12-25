package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.input.listeners.GamepadListener
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import com.pafoid.skate.engine.utils.Ray
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * The engine's device input: keys, text, mouse and gamepads, fed by the platform [backend] ([InputBackends]; GLFW on desktop).
 */
class InputProvider(
    val logger: LoggerService,
    val backend: InputBackend = InputBackends.create(),
) {
    val gamepadListener: GamepadListener = GamepadListener(logger, backend)
    val keyListener: KeyListener = KeyListener()
    val mouseListener: MouseListener = MouseListener()

    /** What an input timeline holds, read by the game ([ProviderRawInput]) but not by the editor's own shortcuts. */
    val scripted = ScriptedDevices()

    /** Starts the [backend]'s key, text and pointer events (the host calls it once its window exists). */
    fun attach() = backend.attach(keyListener, mouseListener)

    /** True once [detach] ran. */
    var isDetached: Boolean = false
        private set

    /** Detaches the [backend] when the engine shuts down; later calls do nothing. */
    fun detach() {
        if (isDetached) return
        isDetached = true
        backend.detach()
    }

    fun initializeGamepad() {
        gamepadListener.init()
    }

    /** Once per frame, before input is read: the backend's queued events, then the pads. */
    fun refreshGamepadState() {
        backend.pollEvents()
        gamepadListener.update()
    }

    fun endFrame() {
        keyListener.endFrame()
        mouseListener.endFrame()
    }

    fun isKeyPressed(key: Int): Boolean = keyListener.isKeyPressed(key)
    fun keyBeginPress(key: Int): Boolean = keyListener.keyBeginPress(key)
    /** Text typed since the last call (Unicode, respects layout/IME); for text fields. */
    fun consumeTypedText(): String = keyListener.text.consumeText()

    /** Queues [text] as if the player typed it; the next [consumeTypedText] returns it. */
    fun typeText(text: String) = text.codePoints().forEach(keyListener.text::appendCodePoint)

    fun isKeyRepeated(key: Int): Boolean = keyListener.text.wasRepeated(key)
    fun isControlKeyDown(): Boolean =
        isKeyPressed(Keys.LEFT_CONTROL) || isKeyPressed(Keys.RIGHT_CONTROL)

    /** Cursor motion this frame in window (screen) units; for look/drag sensitivity, not for positions. */
    fun getMouseDx() = mouseListener.dx
    fun getMouseDy() = mouseListener.dy

    /** Pointer offset from the game view's top-left, in pointer units, clamped to the view. */
    fun getMouseViewPos() = mouseListener.viewLocal().let { (x, y) -> Vector2f(x, y) }

    /** Pointer as a fraction of the game view in [0, 1]. Picking reads the target pixel at this position. */
    fun getNormalizedMousePos() = mouseListener.viewNormalized().let { (x, y) -> Vector2f(x, y) }

    /** Pointer in game render-target pixels (top-left origin); what runtime UI and game scripts see. */
    fun getMouseTargetPos() = mouseListener.viewTarget().let { (x, y) -> Vector2f(x, y) }

    fun isLeftMouseButtonDown(ignoreImGui: Boolean = false) =
        mouseListener.isMouseButtonDown(MouseButtons.LEFT, ignoreImGui)

    fun isMiddleMouseButtonDown(ignoreImGui: Boolean = false) =
        mouseListener.isMouseButtonDown(MouseButtons.MIDDLE, ignoreImGui)

    fun isMouseButtonDown(button: Int, ignoreImGui: Boolean = false) =
        mouseListener.isMouseButtonDown(button, ignoreImGui)

    /** Down, and pressed inside the game view: a drag that comes in from an editor panel does not count. */
    fun isViewButtonDown(button: Int) = mouseListener.isViewButtonDown(button)

    fun mouseButtonBeginPress(button: Int) = mouseListener.mouseButtonBeginPress(button)
    fun leftMouseButtonBeginPress() = mouseListener.mouseButtonBeginPress(MouseButtons.LEFT)
    fun middleMouseButtonBeginPress() = mouseListener.mouseButtonBeginPress(MouseButtons.MIDDLE)

    fun isInsideViewport(): Boolean {
        return mouseListener.isInsideView()
    }

    fun isOverViewport(): Boolean = mouseListener.isOverView()

    fun getMouseScrollY() = mouseListener.getScrollY()

    /** Joystick id of logical pad [pad] (0 = primary), or -1 when no such pad is connected. */
    fun joystickForPad(pad: Int = 0): Int = gamepadListener.joystickForPad(pad)

    /** Local players' pads (one pad per player; keyboard and mouse belong to no player). */
    val players: PlayerSlots get() = gamepadListener.players

    fun isJoystickPresent(jid: Int): Boolean = gamepadListener.isGamepadPresent(jid)
    fun getAxes(jid: Int): FloatArray? = gamepadListener.getAxes(jid)
    fun getAxis(jid: Int, axis: Int): Float = gamepadListener.getAxis(jid, axis)
    fun getButtons(jid: Int): BooleanArray? = gamepadListener.getButtons(jid)
    fun buttonPressed(jid: Int, button: Int): Boolean = gamepadListener.buttonPressed(jid, button)
    fun buttonBeginPress(jid: Int, button: Int): Boolean = gamepadListener.buttonBeginPress(jid, button)
    fun getCursorMode(): CursorMode = backend.cursorMode()

    /** Sets the cursor mode; the first mouse move afterwards is not reported as a delta, so the camera doesn't jump. */
    fun setCursorMode(mode: CursorMode) {
        if (getCursorMode() == mode) return
        if (!backend.setCursorMode(mode)) return
        mouseListener.discardNextDelta()
        mouseListener.pointerLocked = mode == CursorMode.CAPTURED
    }

    fun isCursorDisabled(): Boolean = getCursorMode() == CursorMode.CAPTURED

    /** Built from NDC, so it does not depend on the camera's pixel size or DPI. */
    fun screenToRay(camera: CameraComponent): Ray {
        val (x, y) = mouseListener.viewNdc()

        val invProjView = Matrix4f(camera.projection).mul(camera.view).invert()

        val near = Vector4f(x, y, -1f, 1f).mul(invProjView)
        val far = Vector4f(x, y, 1f, 1f).mul(invProjView)

        near.div(near.w)
        far.div(far.w)

        val rayOrigin = Vector3f(near.x, near.y, near.z)
        val rayDirection = Vector3f(far.x - near.x, far.y - near.y, far.z - near.z).normalize()

        return Ray(rayOrigin, rayDirection)
    }
}
