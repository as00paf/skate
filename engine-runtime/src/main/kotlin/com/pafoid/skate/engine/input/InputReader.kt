package com.pafoid.skate.engine.input

import kotlin.math.abs

/**
 * Raw device state as the running game sees it, identical in the editor's game view and a standalone build.
 * Implementations must not depend on the editor.
 */
interface RawInput {
    fun isKeyDown(key: Int): Boolean
    fun wasKeyPressed(key: Int): Boolean
    /** Held, for a press that started inside the game view (it stays held if the pointer then leaves the view). */
    fun isMouseButtonDown(button: Int): Boolean
    /** First frame of such a press. */
    fun wasMouseButtonPressed(button: Int): Boolean
    /** Pointer in game render-target pixels (top-left origin, not clamped), the same pixel picking and runtime UI use. */
    fun mouseX(): Float
    fun mouseY(): Float

    /** True when the pointer is a finger: once lifted, [mouseX] and [mouseY] only tell where it last was. */
    fun isPointerTouch(): Boolean = false

    /** Cursor motion this frame in window (screen) units, unscaled by view or target size; for look sensitivity. */
    fun mouseDeltaX(): Float
    fun mouseDeltaY(): Float
    fun scrollY(): Float
    fun isGamepadConnected(pad: Int = 0): Boolean
    fun gamepadAxis(axis: Int, pad: Int = 0): Float
    fun isGamepadButtonDown(button: Int, pad: Int = 0): Boolean
    fun wasGamepadButtonPressed(button: Int, pad: Int = 0): Boolean
    /** True while the cursor is captured (hidden and locked) for mouse look; then only deltas are meaningful. */
    fun isCursorCaptured(): Boolean = false
}

interface InputReader : RawInput {
    /** 0 when unknown or inactive. */
    fun actionValue(name: String): Float
    fun isActionDown(name: String): Boolean

    /** [isActionDown] without the sticks and triggers: held by a key, a button or a scripted value. */
    fun isActionDownWithoutAxes(name: String): Boolean = isActionDown(name)

    /**
     * True only on the first frame the action is down (see [ActionInputReader.update]). The first query of an action
     * is never a press, so a key held before the action was first read must be released and pressed again.
     */
    fun wasActionPressed(name: String): Boolean
    /** True when [context] is on the context stack and not silenced by a modal entry above it. */
    fun isContextActive(context: InputContext): Boolean
}

object Keys {
    const val SPACE = 32
    const val A = 65; const val D = 68; const val S = 83; const val W = 87
    const val E = 69; const val Q = 81; const val R = 82
    const val ESCAPE = 256; const val ENTER = 257; const val TAB = 258
    const val RIGHT = 262; const val LEFT = 263; const val DOWN = 264; const val UP = 265
    const val LEFT_SHIFT = 340; const val LEFT_CONTROL = 341; const val RIGHT_CONTROL = 345

    fun nameOf(key: Int): String = when (key) {
        SPACE -> "Space"; ESCAPE -> "Escape"; ENTER -> "Enter"; TAB -> "Tab"
        RIGHT -> "Right"; LEFT -> "Left"; DOWN -> "Down"; UP -> "Up"
        LEFT_SHIFT -> "Left Shift"; LEFT_CONTROL -> "Left Ctrl"
        in 48..57, in 65..90 -> key.toChar().toString()
        else -> "Key $key"
    }
}

object MouseButtons {
    const val LEFT = 0; const val RIGHT = 1; const val MIDDLE = 2
}

private const val PRESS_THRESHOLD = 0.5f

class ActionInputReader(
    private val raw: RawInput,
    val actions: ActionMap = ActionMap(),
    private val deadZones: () -> DeadZoneSettings = { DeadZoneSettings() },
    val contexts: InputContextStack = InputContextStack.withDefaults(),
    /**
     * When set, only bindings of its active scheme are read: keyboard/mouse or gamepad, never both. An action of one
     * device ([ActionDefinition.device]) is always read.
     */
    val schemes: InputSchemeTracker? = null,
    /** Values set from outside the devices ([InputTimelinePlayer]); read as one more binding of each action. */
    val scripted: ScriptedActions? = null,
) : InputReader, RawInput by raw {

    /** Hides keys while the player types into a text field; whoever calls [update] updates it first. */
    var typingGate: TypingGate? = null

    private val wasDown = HashMap<String, Boolean>()
    private val downNow = HashMap<String, Boolean>()
    /** Held state of each watched action last frame, per scheme (index = ordinal), so a device switch keeps edges. */
    private val downByScheme = HashMap<String, BooleanArray>()
    private val watched = HashSet<String>()
    private val stick = org.joml.Vector2f()

    private var resolved: Map<InputContext, Set<String>> = emptyMap()
    private var resolvedStack = -1
    private var resolvedMap = -1
    private var lastUpdateKey = 0L

    /**
     * Call once per frame, before readers run, to advance action edge detection.
     * Only actions already queried through [wasActionPressed] are sampled, so unused actions cost nothing.
     * When the context stack or the bindings changed since the last call, an action that is already held does not
     * report a press: a press that carries over stays held, but a new press is needed for [wasActionPressed].
     * A device switch is not a binding change: each action's held state is tracked per scheme, so the press that
     * switches device counts, and a key held through the other device's turn is not a new press.
     */
    fun update() {
        schemes?.update(raw)
        val key = (contexts.revision.toLong() shl 32) or (actions.revision.toLong() and 0xffffffffL)
        val changed = key != lastUpdateKey
        lastUpdateKey = key
        val active = schemes?.active
        wasDown.clear()
        downNow.clear()
        for (name in watched) {
            val byScheme = downByScheme.getOrPut(name) { BooleanArray(InputScheme.entries.size) }
            val down: Boolean
            if (active == null) {
                down = isActionDown(name)
                wasDown[name] = byScheme[0]
                byScheme[0] = down
            } else {
                for (s in InputScheme.entries) {
                    val sDown = isActionDown(name, s)
                    if (s == active) wasDown[name] = byScheme[s.ordinal]
                    byScheme[s.ordinal] = sDown
                }
                down = byScheme[active.ordinal]
            }
            downNow[name] = down
            if (changed && down) wasDown[name] = true
        }
    }

    override fun isKeyDown(key: Int): Boolean = typingGate?.hides(key) != true && raw.isKeyDown(key)

    override fun wasKeyPressed(key: Int): Boolean = typingGate?.hides(key) != true && raw.wasKeyPressed(key)

    override fun isContextActive(context: InputContext): Boolean = context in resolution()

    private fun resolution(): Map<InputContext, Set<String>> {
        if (resolvedStack != contexts.revision || resolvedMap != actions.revision) {
            resolved = contexts.resolve { ctx ->
                actions.definitions(ctx).flatMapTo(HashSet()) { d -> actions.bindings(d.id).map { it.physicalSourceId() } }
            }
            resolvedStack = contexts.revision
            resolvedMap = actions.revision
        }
        return resolved
    }

    private fun bindingsOf(name: String, scheme: InputScheme? = schemes?.active): List<ActionBinding> {
        val def = actions.definition(name) ?: return emptyList()
        val hidden = resolution()[def.context] ?: return emptyList()
        val anyDevice = scheme == null || def.device != null
        val all = actions.bindings(name).let { list -> if (anyDevice) list else list.filter { it.scheme() == scheme } }
        return if (hidden.isEmpty()) all else all.filter { it.physicalSourceId() !in hidden }
    }
    /** [scripted]'s value of [name] while its context is active, else 0. */
    private fun scriptedValue(name: String): Float {
        val value = scripted?.value(name) ?: return 0f
        if (value == 0f) return 0f
        val def = actions.definition(name) ?: return 0f
        return if (def.context in resolution()) value else 0f
    }

    private fun isScriptedDown(name: String): Boolean = scripted != null && abs(scriptedValue(name)) >= PRESS_THRESHOLD

    override fun actionValue(name: String): Float {
        var best = scriptedValue(name)
        for (b in bindingsOf(name)) {
            val v = valueOf(b, name)
            if (abs(v) > abs(best)) best = v
        }
        return best
    }

    override fun isActionDown(name: String): Boolean = isScriptedDown(name) || bindingsOf(name).any { isDown(it, name) }

    override fun isActionDownWithoutAxes(name: String): Boolean =
        isScriptedDown(name) || bindingsOf(name).any { it !is ActionBinding.GamepadAxis && isDown(it, name) }

    private fun isActionDown(name: String, scheme: InputScheme): Boolean =
        isScriptedDown(name) || bindingsOf(name, scheme).any { isDown(it, name) }

    override fun wasActionPressed(name: String): Boolean {
        if (watched.add(name)) {
            val down = isActionDown(name)
            downNow[name] = down
            wasDown[name] = down
            val active = schemes?.active
            downByScheme[name] = BooleanArray(InputScheme.entries.size).also { a ->
                if (active == null) a[0] = down else InputScheme.entries.forEach { s -> a[s.ordinal] = isActionDown(name, s) }
            }
        }
        return (downNow[name] ?: false) && wasDown[name] != true
    }

    private fun isKeyDownFor(action: String, key: Int): Boolean =
        raw.isKeyDown(key) && typingGate?.hides(key, actions.definition(action)?.context) != true

    private fun isDown(b: ActionBinding, action: String): Boolean = when (b) {
        is ActionBinding.Key -> isKeyDownFor(action, b.key)
        is ActionBinding.MouseButton -> raw.isMouseButtonDown(b.button)
        is ActionBinding.GamepadButton -> raw.isGamepadButtonDown(b.button)
        is ActionBinding.GamepadAxis -> when (b.axis) {
            4 -> deadZones().leftTrigger.isPressed(raw.gamepadAxis(4))
            5 -> deadZones().rightTrigger.isPressed(raw.gamepadAxis(5))
            else -> abs(valueOf(b, action)) >= PRESS_THRESHOLD
        }
    }

    private fun valueOf(b: ActionBinding, action: String): Float = when (b) {
        is ActionBinding.Key -> if (isKeyDownFor(action, b.key)) b.scale else 0f
        is ActionBinding.MouseButton -> if (raw.isMouseButtonDown(b.button)) b.scale else 0f
        is ActionBinding.GamepadButton -> if (raw.isGamepadButtonDown(b.button)) b.scale else 0f
        is ActionBinding.GamepadAxis -> processedAxis(b.axis) * b.scale
    }

    private fun processedAxis(axis: Int): Float {
        val zones = deadZones()
        return when (axis) {
            0, 1 -> {
                zones.leftStick.apply(raw.gamepadAxis(0), raw.gamepadAxis(1), stick)
                if (axis == 0) stick.x else stick.y
            }
            2, 3 -> {
                zones.rightStick.apply(raw.gamepadAxis(2), raw.gamepadAxis(3), stick)
                if (axis == 2) stick.x else stick.y
            }
            4 -> zones.leftTrigger.apply(raw.gamepadAxis(4))
            5 -> zones.rightTrigger.apply(raw.gamepadAxis(5))
            else -> raw.gamepadAxis(axis)
        }
    }
}
