package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.scripting.api.ScriptGame
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PlayerSettings

/**
 * The engine side of `ctx.game`, as the pause menu uses it. A null [player], [setLanguage] or [quit] means the host
 * cannot do it (tests, tools): the script call is ignored with a warning, or returns false.
 */
class ScriptGameControls(
    /** The saved volume, frame rate and display mode: the pause menu's own instance. */
    val player: PlayerSettings? = null,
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
        get() = controls.player?.masterVolume ?: 1f
        set(value) {
            val player = controls.player ?: return warn("The master volume cannot be changed here")
            if (!value.isFinite()) return warn("Master volume $value ignored: use a number from 0 to 1")
            player.masterVolume = value
        }

    override var musicVolume: Float
        get() = busVolume(BusId.MUSIC)
        set(value) = setBusVolume(BusId.MUSIC, "music", value)

    override var effectsVolume: Float
        get() = busVolume(BusId.SFX)
        set(value) = setBusVolume(BusId.SFX, "effects", value)

    override var uiVolume: Float
        get() = busVolume(BusId.UI)
        set(value) = setBusVolume(BusId.UI, "UI", value)

    private fun busVolume(bus: BusId) = controls.player?.busVolume(bus) ?: 1f

    private fun setBusVolume(bus: BusId, name: String, value: Float) {
        val player = controls.player ?: return warn("The $name volume cannot be changed here")
        if (!value.isFinite()) return warn("The $name volume $value ignored: use a number from 0 to 1")
        player.setBusVolume(bus, value)
    }

    override val frameRates: List<String> get() = controls.player?.frameRates ?: FrameRateOption.VALUES

    override var frameRate: String
        get() = controls.player?.frameRate ?: FrameRateOption.PROJECT
        set(value) {
            val player = controls.player ?: return warn("The frame rate cannot be changed here")
            val choices = player.frameRates
            if (value !in choices) return warn("Frame rate '$value' ignored: use one of ${choices.joinToString()}")
            player.frameRate = value
        }

    override var fullscreen: Boolean
        get() = controls.player?.fullscreen ?: false
        set(value) {
            val player = controls.player ?: return warn("The display mode cannot be changed here")
            player.fullscreen = value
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
