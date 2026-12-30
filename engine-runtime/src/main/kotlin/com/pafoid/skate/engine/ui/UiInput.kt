package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.input.listeners.GamepadConstants

/** Screen pixels the UI keeps clear of on each edge: display cutouts, rounded corners, system bars. */
data class UiInsets(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    companion object {
        val NONE = UiInsets()
    }
}

/** The UI's render target in pixels, with the [safe] area a canvas with `useSafeArea` keeps its root inside. */
data class UiScreenSize(val width: Int, val height: Int, val safe: UiInsets = UiInsets.NONE)

/**
 * What the host knows about its display besides the size. Hosts write it (Android from its UI thread), the layout
 * reads it each frame.
 */
class UiDisplay {
    @Volatile var safeArea: UiInsets = UiInsets.NONE

    /** Monitor scale (1 on standard DPI, 2 on HiDPI), used by [UiScaleMode.CONSTANT_PHYSICAL]. */
    @Volatile var dpiScale: Float = 1f
}

/** Everything the UI needs from the input devices for one frame. Pointer is in screen pixels. */
class UiInputFrame(
    val pointerX: Float = 0f,
    val pointerY: Float = 0f,
    val pointerDown: Boolean = false,
    val pointerPressed: Boolean = false,
    val pointerReleased: Boolean = false,
    /** Directions that fired this frame (initial press or auto-repeat). */
    val navigate: Set<UiDirection> = emptySet(),
    val confirm: Boolean = false,
    /** Backs out of the top dialog or menu (Esc, gamepad B). */
    val cancel: Boolean = false,
    /** Opens or closes the pause menu (Esc, gamepad Start). */
    val pause: Boolean = false,
    val next: Boolean = false,
    val previous: Boolean = false,
    val scrollY: Float = 0f,
) {
    /** The part of [navigate] that a stick did not cause: all that moves the focus while no modal canvas is open. */
    var navigateWithoutStick: Set<UiDirection> = navigate
        private set

    /** Sets [navigateWithoutStick]; returns the frame. */
    fun withoutStick(directions: Set<UiDirection>) = apply { navigateWithoutStick = directions }

    /** Text typed this frame (Unicode, as the keyboard layout and IME produce it), for the focused text input. */
    var typed: String = ""
        private set

    /** Backspace pressed or auto-repeated this frame: erases the focused text input's last character. */
    var erase: Boolean = false
        private set

    /** True while the gamepad drives input: confirm on a text input then opens the on-screen keyboard. */
    var gamepad: Boolean = false
        private set

    /** True when the pointer is a finger, which is over a widget only while it is down. */
    var touch: Boolean = false
        private set

    /** Sets [touch]; returns the frame. */
    fun withTouch(touch: Boolean) = apply { this.touch = touch }

    /** Sets the text-input part of this frame; returns the frame. */
    fun withText(typed: String = this.typed, erase: Boolean = this.erase, gamepad: Boolean = this.gamepad) = apply {
        this.typed = typed
        this.erase = erase
        this.gamepad = gamepad
    }
}

fun interface UiInputSource {
    fun frame(dt: Float): UiInputFrame

    /** Called on frames the UI does not read (the scene stopped), so typed text does not pile up meanwhile. */
    fun idle() {}
}

/** GLFW key code of Backspace. */
const val UI_KEY_BACKSPACE = 259

private const val STICK_THRESHOLD = 0.5f

/** Pointer sample in UI render-target pixels (top-left origin), and the left button; [touch] when it is a finger. */
data class UiPointer(val x: Float, val y: Float, val down: Boolean, val touch: Boolean = false)

/** Fires a held direction once, then again every [repeatInterval] after [initialDelay]. */
class UiNavRepeater(private val initialDelay: Float = 0.4f, private val repeatInterval: Float = 0.12f) {
    private var heldFor = 0f
    private var nextFire = 0f
    private var active = false

    fun update(held: Boolean, dt: Float): Boolean {
        if (!held) {
            active = false
            return false
        }
        if (!active) {
            active = true
            heldFor = 0f
            nextFire = initialDelay
            return true
        }
        heldFor += dt
        if (heldFor >= nextFire) {
            nextFire += repeatInterval
            return true
        }
        return false
    }
}

object UiActions {
    const val UP = UiNavigationActions.UP
    const val DOWN = UiNavigationActions.DOWN
    const val LEFT = UiNavigationActions.LEFT
    const val RIGHT = UiNavigationActions.RIGHT
    const val CONFIRM = UiNavigationActions.CONFIRM
    const val CANCEL = UiNavigationActions.CANCEL
    const val NEXT = "ui.next"
    const val PREVIOUS = "ui.prev"

    /**
     * Opens and closes the pause menu, apart from [CANCEL] so gamepad B stays free for gameplay. Esc is bound to
     * both: in a dialog it backs out, in play it pauses.
     */
    const val PAUSE = "ui.pause"

    /**
     * Completes the UI context of [map]: registers the tab actions and adds left-stick navigation on top of the
     * keyboard/d-pad defaults of [UiNavigationActions]. Safe to call repeatedly; games may rebind afterwards.
     */
    fun bindDefaults(map: ActionMap) {
        UiNavigationActions.register(map)
        val ui = InputContext.UI
        map.define(ActionDefinition(NEXT, ui, "Navigation", defaults = listOf(
            ActionBinding.Key(Keys.TAB), ActionBinding.GamepadButton(GamepadConstants.BUTTON_RB))))
        map.define(ActionDefinition(PREVIOUS, ui, "Navigation", defaults = listOf(
            ActionBinding.GamepadButton(GamepadConstants.BUTTON_LB))))
        if (map.definition(PAUSE) == null) map.define(ActionDefinition(PAUSE, ui, "Navigation", displayName = "Pause", defaults = listOf(
            ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_START))))
        val stick = mapOf(
            UP to ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f),
            DOWN to ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, 1f),
            LEFT to ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X, -1f),
            RIGHT to ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X, 1f),
        )
        for ((id, binding) in stick) {
            val definition = map.definition(id) ?: continue
            val defaults = definition.defaults
            if (defaults.none { it.sourceId() == binding.sourceId() }) {
                map.define(definition.copy(defaults = defaults + binding))
            }
        }
    }
}

/**
 * [UiInputSource] over an [InputReader] using the `ui_*` actions of [UiActions].
 * [pointer] returns the pointer already in UI render-target pixels; by default the reader's mouse, unmapped.
 * [typed] returns (and consumes) the text typed since the last call; [erase] is true when Backspace fired this
 * frame (press or auto-repeat); [gamepad] is true while the gamepad is the active input scheme.
 */
class ReaderUiInputSource(
    private val reader: InputReader,
    private val typed: () -> String = { "" },
    private val erase: () -> Boolean = { reader.wasKeyPressed(UI_KEY_BACKSPACE) },
    private val gamepad: () -> Boolean = { false },
    private val pointer: () -> UiPointer = {
        UiPointer(reader.mouseX(), reader.mouseY(), reader.isMouseButtonDown(0), reader.isPointerTouch())
    },
) : UiInputSource {
    private val repeaters = UiDirection.values().associateWith { UiNavRepeater() }
    private val stickless = UiDirection.values().associateWith { UiNavRepeater() }
    private var wasDown = false

    override fun frame(dt: Float): UiInputFrame {
        val p = pointer()
        val down = p.down
        val px = p.x
        val py = p.y
        val fired = repeaters.fired(dt, ::isPushed)
        val frame = UiInputFrame(
            pointerX = px,
            pointerY = py,
            pointerDown = down,
            pointerPressed = down && !wasDown,
            pointerReleased = !down && wasDown,
            navigate = fired,
            confirm = reader.wasActionPressed(UiActions.CONFIRM),
            cancel = reader.wasActionPressed(UiActions.CANCEL),
            pause = reader.wasActionPressed(UiActions.PAUSE),
            next = reader.wasActionPressed(UiActions.NEXT),
            previous = reader.wasActionPressed(UiActions.PREVIOUS),
            scrollY = reader.scrollY(),
        ).withText(typed(), erase(), gamepad()).withTouch(p.touch)
            .withoutStick(stickless.fired(dt, reader::isActionDownWithoutAxes))
        wasDown = down
        return frame
    }

    override fun idle() {
        typed()
    }

    /**
     * [InputReader.isActionDown] ignores the sign of an axis, so a stick pushed up would hold down too: a direction
     * needs a positive value.
     */
    private fun isPushed(action: String) =
        reader.isActionDownWithoutAxes(action) || reader.actionValue(action) >= STICK_THRESHOLD

    private fun Map<UiDirection, UiNavRepeater>.fired(dt: Float, held: (String) -> Boolean): Set<UiDirection> =
        filter { (direction, repeater) -> repeater.update(held(actionOf(direction)), dt) }.keys

    private fun actionOf(d: UiDirection) = when (d) {
        UiDirection.UP -> UiActions.UP
        UiDirection.DOWN -> UiActions.DOWN
        UiDirection.LEFT -> UiActions.LEFT
        UiDirection.RIGHT -> UiActions.RIGHT
    }
}
