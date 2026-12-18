package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.scripting.api.ScriptGame

/**
 * The engine side of `ctx.game`, as the pause menu uses it. A null setter or [quit] means the host cannot do it
 * (tests, tools): the script call returns false.
 */
class ScriptGameControls(
    val masterVolume: () -> Float = { 1f },
    val setMasterVolume: ((Float) -> Unit)? = null,
    val language: () -> String = { "en" },
    /** Switches the game's UI language and keeps the choice for the next run. */
    val setLanguage: ((String) -> Unit)? = null,
    /** Quits once the frame is done (the exported game closes, editor Play stops). */
    val quit: (() -> Unit)? = null,
    /** The pause menu's freeze; null when the game cannot be paused here. */
    val pause: ScriptPauseControl? = null,
)

/** The game's freeze, as the pause menu's: [paused] reads it, [setPaused] sets it (ignored outside Play). */
class ScriptPauseControl(val paused: () -> Boolean, val setPaused: (Boolean) -> Unit)

/** [ScriptGame] over [controls]; bad values are turned into false (or ignored) plus a [warn], never an exception. */
class GameScriptGame(private val controls: ScriptGameControls, private val warn: (String) -> Unit) : ScriptGame {
    override var masterVolume: Float
        get() = controls.masterVolume()
        set(value) {
            val set = controls.setMasterVolume ?: return warn("The master volume cannot be changed here")
            if (!value.isFinite()) return warn("Master volume $value ignored: use a number from 0 to 1")
            set(value.coerceIn(0f, 1f))
        }

    override val language: String get() = controls.language()

    override fun setLanguage(language: String): Boolean {
        val set = controls.setLanguage
        val valid = LANGUAGE_CODE.matches(language)
        when {
            set == null -> warn("The language cannot be changed here")
            !valid -> warn("'$language' is not a language code such as en, fr or pt-BR")
            else -> set.invoke(language)
        }
        return set != null && valid
    }

    override fun quit(): Boolean {
        val quit = controls.quit ?: return false.also { warn("Quitting is unavailable here") }
        quit()
        return true
    }

    override var paused: Boolean
        get() = controls.pause?.paused?.invoke() ?: false
        set(value) {
            val pause = controls.pause ?: return warn("The game cannot be paused here")
            pause.setPaused(value)
        }

    private companion object {
        val LANGUAGE_CODE = Regex("[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8})*")
    }
}
