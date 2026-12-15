package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import java.util.ServiceLoader

/**
 * The platform input seam: what the engine asks of the device layer. Each platform registers its own as a
 * `java.util.ServiceLoader` service ([InputBackends]); the desktop registers its GLFW backend. Nothing above it imports
 * a platform API.
 *
 * Key, text and pointer **events** go the other way: the backend pushes them into [KeyListener] and [MouseListener]
 * from [attach], in the engine's codes: GLFW key and mouse-button numbers ([Keys]) and [KeyAction] values. Gamepads
 * and the cursor are **polled** through the other members, once per frame by [InputProvider].
 */
interface InputBackend {

    /** The native window [attach] and the cursor calls target (desktop: the GLFW window); the host sets it first. */
    fun bindWindow(handle: Long) {}

    fun attach(keys: KeyListener, mouse: MouseListener)

    /** Joystick ids run 0 until this. */
    val joystickSlots: Int

    /** [callback] (joystick id, connected) is called when a pad is plugged in or out. */
    fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit)

    fun isJoystickPresent(jid: Int): Boolean

    fun joystickName(jid: Int): String?

    /**
     * Reads [jid] in the standard gamepad layout when the platform knows one for this device: [axes]
     * ([GamepadConstants] axis order, sticks -1..1, triggers -1..1) and [buttons] ([GamepadConstants] button order,
     * [GamepadConstants.BUTTON_COUNT] long). False, with nothing written, when the device has no standard layout.
     */
    fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray): Boolean

    /** Raw axes of a device without a standard layout, or null. */
    fun joystickAxes(jid: Int): FloatArray?

    /** Raw buttons of a device without a standard layout, or null. */
    fun joystickButtons(jid: Int): BooleanArray?

    /** The cursor's mode; [CursorMode.NORMAL] when there is no window or cursor. */
    fun cursorMode(): CursorMode

    /** False when there is no window to apply it to. */
    fun setCursorMode(mode: CursorMode): Boolean

    /**
     * Delivers the events gathered since the last call, on the frame thread, before the frame reads input. A backend
     * whose events arrive on another thread (Android's UI thread) queues them and pushes them here; GLFW's callbacks
     * already run on the frame thread, so the default does nothing.
     */
    fun pollEvents() {}

    /**
     * The engine is shutting down: drop the event and connection callbacks [attach] and [setConnectionCallback] set,
     * so nothing that outlives the engine (the native window, Android's shared input state) still reaches it. Called
     * once, from `Engine.destroy` through [InputProvider.detach]; a backend that holds no such callback keeps the
     * default, which does nothing.
     */
    fun detach() {}

    /** The pads' motors; [NoOpRumbleBackend] when the platform has no haptics API (GLFW has none). */
    val rumble: RumbleBackend get() = NoOpRumbleBackend
}

/**
 * The platform's [InputBackend]: a new instance of the first one registered as a `java.util.ServiceLoader` service
 * (the desktop registers its GLFW backend), else [NoInputBackend].
 */
object InputBackends {
    fun create(): InputBackend = select(InputBackends::class.java.classLoader)

    internal fun select(loader: ClassLoader?): InputBackend =
        ServiceLoader.load(InputBackend::class.java, loader).firstOrNull() ?: NoInputBackend
}

/** No input device: no events, no joysticks, no cursor. A platform without a registered backend runs without input. */
object NoInputBackend : InputBackend {
    override fun attach(keys: KeyListener, mouse: MouseListener) = Unit
    override val joystickSlots: Int = 0
    override fun setConnectionCallback(callback: (jid: Int, connected: Boolean) -> Unit) = Unit
    override fun isJoystickPresent(jid: Int) = false
    override fun joystickName(jid: Int): String? = null
    override fun readGamepad(jid: Int, axes: FloatArray, buttons: BooleanArray) = false
    override fun joystickAxes(jid: Int): FloatArray? = null
    override fun joystickButtons(jid: Int): BooleanArray? = null
    override fun cursorMode() = CursorMode.NORMAL
    override fun setCursorMode(mode: CursorMode) = false
}

/** Key event actions as [KeyListener] and [MouseListener] take them (the GLFW values). */
object KeyAction {
    const val RELEASE = 0
    const val PRESS = 1
    const val REPEAT = 2
}
