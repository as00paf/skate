package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.imgui.HamburgerMenuRenderer
import com.pafoid.skate.editor.imgui.MenuAction
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.utils.UnitSystem

/**
 * Settings: Language ▸ and Units ▸ as radio items (a combo would close the menu), the Show tooltips, Show gamepad
 * overlay, Show FPS and Show frame time toggles, then the three settings dialogs.
 */
class SettingsMenuBuilder(
    private val stringManager: StringManager,
    private val settingsManager: EditorSettingsManager,
) {
    fun render() = HamburgerMenuRenderer.menu(stringManager, HamburgerMenuModel.SETTINGS, ::action)

    internal fun action(id: String): MenuAction? {
        val settings = settingsManager.editorSettings
        if (id.startsWith(HamburgerMenuModel.LANGUAGE_PREFIX)) {
            val code = id.removePrefix(HamburgerMenuModel.LANGUAGE_PREFIX)
            return MenuAction(checked = settings.language == code) { settingsManager.setLocale(code) }
        }
        if (id.startsWith(HamburgerMenuModel.UNITS_PREFIX)) {
            val units = UnitSystem.valueOf(id.removePrefix(HamburgerMenuModel.UNITS_PREFIX).uppercase())
            return MenuAction(checked = settings.unitSystem == units) { settingsManager.updateEditorSettings(unitSystem = units) }
        }
        return when (id) {
            "show_tooltips" -> MenuAction(checked = settings.showTooltips) {
                settingsManager.update { it.copy(showTooltips = !it.showTooltips) }
            }
            "show_gamepad_overlay" -> MenuAction(checked = settings.showGamepadOverlay) {
                settingsManager.updateEditorSettings(showGamepadOverlay = !settings.showGamepadOverlay)
            }
            "show_fps_counter" -> MenuAction(checked = settings.showFpsCounter) {
                settingsManager.update { it.copy(showFpsCounter = !it.showFpsCounter) }
            }
            "show_frame_time" -> MenuAction(checked = settings.showFrameTime) {
                settingsManager.update { it.copy(showFrameTime = !it.showFrameTime) }
            }
            "editor_settings" -> MenuAction { EditorViews.windows.show("window.editor_settings") }
            "project_settings" -> MenuAction { EditorViews.windows.show("window.project_settings") }
            "keybindings" -> MenuAction { EditorViews.windows.show("window.keybindings") }
            else -> null
        }
    }
}
