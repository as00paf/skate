package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.controls`: the game's actions and their bindings, for a menu where players rebind them. The project's bindings
 * are the defaults; what the player changes applies at once, to `{action:<id>}` texts too, and is kept for the next
 * run with the player's settings. Nothing here throws: an unknown action or binding returns false and is logged.
 *
 * A binding is named by its code, such as "key.space", "key.f", "mouse.left", "pad.a", "axis.rt" or
 * "axis.left_y.neg" (left stick up): [listen] gives it, [ScriptBinding.name] is its text for the player.
 */
interface ScriptControls {
    /** Every action, engine and project ones, with its current bindings. */
    val actions: List<ScriptControl>

    /** The action [id], or null when there is none. */
    fun action(id: String): ScriptControl?

    /** True while a script waits for a press ([listen]). */
    val listening: Boolean

    /**
     * Waits for the player's next key, mouse button, gamepad button, trigger or stick push and gives it to [onDone].
     * That press does nothing else: actions, menus and key reads see the devices at rest until it is let go. Escape
     * and gamepad Start always cancel: [onDone] then gets null, as after [cancel], after [timeout] seconds (0 or less:
     * no limit), or when another call to [listen] takes over. [device] is a [ScriptControlDevices] value; false for
     * another one.
     */
    fun listen(device: String = "any", timeout: Float = 0f, onDone: (ScriptBinding?) -> Unit): Boolean

    /** Stops waiting for a press. */
    fun cancel()

    /** The ids of the other actions of [action]'s context that use [binding]; empty when it is free. */
    fun conflicts(action: String, binding: String): List<String>

    /**
     * Binds [action] to [binding] (a code). It replaces the binding number [slot] (0 = the first), or by default the
     * action's first binding on the same device, keyboard and mouse or gamepad; an action without one gets it as one
     * more binding. [onConflict] ([ScriptControlConflicts]) says what to do when another action of the same context
     * uses it. False, with nothing changed, when it was refused.
     *
     * When [action] itself already has the input in another slot, "swap" makes the two slots trade their inputs and
     * every other [onConflict] refuses. The other bindings always keep their slots.
     */
    fun rebind(action: String, binding: String, onConflict: String = "reject", slot: Int = -1): Boolean

    /**
     * Gives [action] one more [binding] (a code), after its others. [scale] is what it gives the action: -1 for the
     * opposite direction ("move left" of a sideways action). [onConflict] is as for [rebind], except that "swap" has
     * nothing to give the other action and acts as "unbind". False, with nothing changed, when it was refused, as an
     * input the action already has always is.
     */
    fun add(action: String, binding: String, onConflict: String = "reject", scale: Float = 1f): Boolean

    /**
     * Takes the binding number [slot] (0 = the first) from [action]; the ones after it move up. The action may be
     * left without any. False when there is no such binding.
     */
    fun remove(action: String, slot: Int): Boolean

    /**
     * Gives [action] the project's bindings back; false for an unknown action. Another action may have taken one of
     * them since: see [conflicts].
     */
    fun reset(action: String): Boolean

    /** Gives every action the project's bindings back. */
    fun resetAll()
}

/** The devices [ScriptControls.listen] can wait on. */
object ScriptControlDevices {
    const val ANY = "any"

    /** The keyboard and the mouse. */
    const val KEYBOARD = "keyboard"
    const val GAMEPAD = "gamepad"
}

/** What [ScriptControls.rebind] and [ScriptControls.add] do when another action uses the binding. */
object ScriptControlConflicts {
    /** Changes nothing. */
    const val REJECT = "reject"

    /** The other action gets the binding this one gives up. */
    const val SWAP = "swap"

    /** The other action loses the binding. */
    const val UNBIND = "unbind"

    /** Both actions keep it. */
    const val SHARE = "share"
}

/** An action as it was when read; read it again after a change. */
@Suppress("LongParameterList")
class ScriptControl(
    val id: String,
    /** Its name for the player, in the current language when the game's string tables have it. */
    val name: String,
    val context: String,
    val category: String,
    /** True for an action of the project, false for one the engine defines. */
    val project: Boolean,
    /** True when the player changed its bindings. */
    val changed: Boolean,
    val bindings: List<ScriptBinding>,
)

class ScriptBinding(
    /** What [ScriptControls.rebind] takes, such as "key.space"; "axis.left_x.pos" for a whole left stick too. */
    val code: String,
    /** [ScriptControlDevices.KEYBOARD] (the mouse too) or [ScriptControlDevices.GAMEPAD]. */
    val device: String,
    /** Its text for the player, in its language: "Space", "Left Stick Up", or "Left Stick" for a whole stick. */
    val name: String,
    /** What it gives the action: 1, or -1 for the opposite direction ("move left" of a sideways action). */
    val scale: Float,
)

/** No controls (tests, tools). */
object NoScriptControls : ScriptControls {
    override val actions: List<ScriptControl> get() = emptyList()
    override val listening: Boolean get() = false
    override fun action(id: String): ScriptControl? = null
    override fun listen(device: String, timeout: Float, onDone: (ScriptBinding?) -> Unit): Boolean = false
    override fun cancel() = Unit
    override fun conflicts(action: String, binding: String): List<String> = emptyList()
    override fun rebind(action: String, binding: String, onConflict: String, slot: Int): Boolean = false
    override fun add(action: String, binding: String, onConflict: String, scale: Float): Boolean = false
    override fun remove(action: String, slot: Int): Boolean = false
    override fun reset(action: String): Boolean = false
    override fun resetAll() = Unit
}
