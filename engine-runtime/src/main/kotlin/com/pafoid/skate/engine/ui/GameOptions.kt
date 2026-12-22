package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.Scene

/**
 * A game-defined setting shown in the pause menu as a button that steps through [values] (e.g. a control
 * scheme): a click or Right takes the next one, Left the previous one. The choice is saved in
 * [GameSettings.options] under [id], so it survives restarts in the editor (project settings file) and in the
 * exported game.
 *
 * @param labelKey runtime UI string key of the button for a value, e.g. `"controls.$value"`
 * @param apply makes a value take effect; called on every scene load with the saved value and after each click
 */
class GameOption(
    val id: String,
    val values: List<String>,
    val default: String,
    val labelKey: (String) -> String,
    val apply: (String) -> Unit,
) {
    /**
     * Whether the pause menu shows the option over a scene (e.g. the skate controls only with a skater); an option
     * not shown is still applied. Set after construction, so `apply` stays the trailing lambda.
     */
    var shownIn: (Scene) -> Boolean = { true }

    /**
     * Options of one group (e.g. `"camera"`) share a single pause-menu row that opens their own page (labelled
     * `pause.group.<group>`), so a game with many options still fits the panel; null: a row of its own.
     */
    var group: String? = null

    init {
        require(default in values) { "default '$default' of option '$id' is not one of its values" }
    }

    /** The value after [value] (wrapping); unknown values go to the first. */
    fun next(value: String): String = values[(values.indexOf(value) + 1).mod(values.size)]

    /** The value before [value] (wrapping); unknown values go to the last. */
    fun previous(value: String): String = values[(values.indexOf(value).coerceAtLeast(0) - 1).mod(values.size)]

    fun valid(saved: String?): String = saved?.takeIf { it in values } ?: default
}

/** The options one engine's pause menu shows, in registration order. Hosts install the game's options at startup. */
class GameOptions {
    private val options = LinkedHashMap<String, GameOption>()

    /** Incremented on every change, so the pause menu rebuilds its rows. */
    var revision: Int = 0
        private set

    /** Adds [option], or replaces the option with the same id. */
    fun register(option: GameOption) {
        options[option.id] = option
        revision++
    }

    /** Removes the option [id]; returns whether there was one. Its saved value stays in the settings. */
    fun unregister(id: String): Boolean {
        if (options.remove(id) == null) return false
        revision++
        return true
    }

    operator fun contains(id: String): Boolean = id in options

    operator fun get(id: String): GameOption? = options[id]

    val all: List<GameOption> get() = options.values.toList()

    /**
     * The options the pause menu shows: [all] but those whose id is in [hidden] and, with a [scene], those not
     * [GameOption.shownIn] it; in registration order.
     */
    fun shown(hidden: Set<String>, scene: Scene? = null): List<GameOption> =
        options.values.filter { it.id !in hidden && (scene == null || it.shownIn(scene)) }
}
