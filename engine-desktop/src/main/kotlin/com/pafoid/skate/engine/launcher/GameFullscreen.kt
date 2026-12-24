package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.ui.FullscreenOption
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
import org.lwjgl.glfw.GLFW.GLFW_KEY_F11
import org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER
import org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT
import org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT

/**
 * The exported game's fullscreen switch: F11 or Alt+Enter toggles it through [apply] (the window's
 * `WindowController.setFullscreen`) and saves the choice in [GameSettings.options] under [OPTION_ID], so the next
 * launch starts the same way ([startFullscreen]). The pause menu's Display row ([FullscreenOption]) switches it
 * through [show]; the menu saves the choice under the same id. Editor Play never builds one: only the game launcher
 * does.
 */
class GameFullscreen(
    private val settings: GameSettingsStore,
    initial: Boolean,
    private val apply: (Boolean) -> Unit,
) {
    var enabled: Boolean = initial
        private set

    /**
     * Toggles when F11 or Alt+Enter went down this frame; call it before the engine's update ends the input frame.
     * [pressed] is held keys, [began] keys pressed this frame (GLFW key codes). True when it toggled.
     */
    fun update(pressed: (Int) -> Boolean, began: (Int) -> Boolean): Boolean {
        if (!isToggle(pressed, began)) return false
        toggle()
        return true
    }

    fun toggle() = set(!enabled)

    /** Applies [value] to the window without saving it: a scene load applies the option too, which is no choice. */
    fun show(value: Boolean) {
        enabled = value
        apply(value)
    }

    /** Applies [value] to the window and saves it. */
    fun set(value: Boolean) {
        show(value)
        settings.update { it.copy(options = it.options + (OPTION_ID to value.toString())) }
    }

    companion object {
        const val OPTION_ID = FullscreenOption.OPTION_ID

        /** The player's saved choice, else [projectDefault] (also when the saved value is not a boolean). */
        fun startFullscreen(settings: GameSettings, projectDefault: Boolean): Boolean =
            settings.options[OPTION_ID]?.toBooleanStrictOrNull() ?: projectDefault

        fun isToggle(pressed: (Int) -> Boolean, began: (Int) -> Boolean): Boolean {
            if (began(GLFW_KEY_F11)) return true
            val enter = began(GLFW_KEY_ENTER) || began(GLFW_KEY_KP_ENTER)
            return enter && (pressed(GLFW_KEY_LEFT_ALT) || pressed(GLFW_KEY_RIGHT_ALT))
        }
    }
}
