package com.pafoid.skate.engine.scripting.api

/**
 * What a project script (a `.kts`, `.lua` or `.ts` file in the project's `Code/` folder) registers when the project
 * loads: Kotlin `onRegister { hooks -> ... }`, Lua a global `register(hooks)`, TypeScript an exported
 * `register(hooks)`. Everything a script registers is released when it reloads or fails, so scripts write no cleanup.
 *
 * Each call returns false (and the console says why) when it is refused: an id the engine or another script already
 * holds, or an invalid argument. Components, presets and item sets apply at once; systems, options and event handlers
 * apply when the game runs (editor Play, exported game) and are removed when it stops.
 */
interface ScriptHooks {
    /**
     * A data-only component type [type] (one word, e.g. `Coin`), with one field per entry of [fields], whose value is
     * the default and gives the field's type: number, bool, string or vector (`{x, y, z}`). Entities carry it as
     * `script:Coin`, and scripts read and write it with `entity.data("Coin")`. In an online game the fields named in
     * [replicated] go from the host to every player (from the owner, for an owner-authority entity), reliably and
     * only when they change, on entities with a NetworkIdentity.
     */
    fun component(type: String, fields: Map<String, Any?>, replicated: List<String> = emptyList()): Boolean

    /**
     * A system called [name] that runs [update] each frame with the entities that have every component in
     * [requires] (script component names such as `Coin`, or facade names such as `RigidBody`). [phase] is
     * `update` (default), `fixedUpdate` (constant step) or `lateUpdate`. A system that throws stops until the next run.
     */
    fun system(name: String, requires: List<String>, phase: String = "update", update: (ScriptSystemContext, Float) -> Unit): Boolean

    /** Input actions [actions] under preset [id]; an action the project already defines keeps its bindings. */
    fun actionPreset(id: String, actions: List<ScriptAction>): Boolean

    /** An action for [actionPreset]: GLFW key codes [keys], gamepad [buttons] and gamepad [axes]. */
    fun action(id: String, keys: List<Int> = emptyList(), buttons: List<Int> = emptyList(), axes: List<Int> = emptyList()): ScriptAction =
        ScriptAction(id, keys, buttons, axes)

    /** Item set [id]: the item definition files at [paths] (project-relative). */
    fun itemSet(id: String, paths: List<String>): Boolean

    /**
     * A pause menu option [id] that cycles through [values], starting at [default]. Its button shows the string key
     * `labelKey.value`; [onChange] receives the value on each scene load and after each click.
     */
    fun option(id: String, values: List<String>, default: String, labelKey: String, onChange: (String) -> Unit): Boolean

    /** Calls [handler] with the payload of each engine event called [event] (`trick.completed`, `inventory.added`, …). */
    fun on(event: String, handler: (Any?) -> Unit)
}

/** An input action of [ScriptHooks.actionPreset]: GLFW key codes, gamepad buttons and gamepad axes. */
class ScriptAction(
    val id: String,
    val keys: List<Int> = emptyList(),
    val buttons: List<Int> = emptyList(),
    val axes: List<Int> = emptyList(),
)

/** What a project script system ([ScriptHooks.system]) gets each frame. */
interface ScriptSystemContext {
    /** The entities that have every required component, in scene order. */
    val entities: List<ScriptEntity>
    val scene: ScriptScene
    val time: ScriptTime
    val input: ScriptInput
    val log: ScriptLog

    /** Custom events shared by the project scripts (`emit`, `on`), plus engine events (`on`). */
    val events: ScriptEvents
}
