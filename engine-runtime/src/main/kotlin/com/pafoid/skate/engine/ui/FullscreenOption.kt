package com.pafoid.skate.engine.ui

/**
 * The pause menu's Display row: a [GameOption] that switches the exported game between fullscreen and a
 * window. It is saved in [GameSettings.options] under [OPTION_ID], the same value the game launcher's F11 and
 * Alt+Enter keys save, so the row and the keys always agree. A project hides it with the [PauseMenu.DISPLAY]
 * entry (or the option id in `hiddenOptions`). Only the game launcher registers it: editor Play has no Display row.
 */
object FullscreenOption {
    const val OPTION_ID = "engine.fullscreen"
    const val FULLSCREEN = "true"
    const val WINDOWED = "false"
    val VALUES = listOf(FULLSCREEN, WINDOWED)

    fun labelKey(value: String): String = if (value == WINDOWED) "display.windowed" else "display.fullscreen"

    /** The player's saved choice, else [projectDefault] (also when the saved value is not a boolean). */
    fun saved(settings: GameSettings, projectDefault: Boolean): Boolean =
        settings.options[OPTION_ID]?.toBooleanStrictOrNull() ?: projectDefault

    /**
     * The pause menu option. [isFullscreen] is the window's current state and [setFullscreen] switches it; the
     * option calls it only on a change, so the value applied at each scene load does not touch the window.
     * [projectDefault] is the project's `fullscreen`, shown until the player chooses.
     */
    fun option(projectDefault: Boolean, isFullscreen: () -> Boolean, setFullscreen: (Boolean) -> Unit): GameOption =
        GameOption(
            id = OPTION_ID,
            values = VALUES,
            default = projectDefault.toString(),
            labelKey = ::labelKey,
            apply = { value ->
                val enabled = value == FULLSCREEN
                if (enabled != isFullscreen()) setFullscreen(enabled)
            },
        )
}
