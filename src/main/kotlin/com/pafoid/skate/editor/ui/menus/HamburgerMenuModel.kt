package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews

object HamburgerMenuModel {
    enum class Kind { ACTION, CHECK, RADIO }

    sealed interface Entry

    data class Item(
        val id: String,
        val labelKey: String,
        val icon: String? = null,
        val shortcut: EditorShortcut? = null,
        val kind: Kind = Kind.ACTION,
        val tooltipKey: String = "$labelKey.tooltip",
        val action: String? = null,
        val shortcutWorks: () -> Boolean = { true },
    ) : Entry {
        val keys: EditorShortcut?
            get() = (shortcut ?: action?.let { EditorActions.find(it)?.shortcut })?.takeIf { shortcutWorks() }
    }

    data class Submenu(val id: String, val labelKey: String, val entries: List<Entry> = emptyList()) : Entry

    data object Separator : Entry

    data class Menu(val id: String, val labelKey: String, val entries: List<Entry>) {
        val items: List<Item> get() = entries.flatMap { flatten(it) }
    }

    private fun flatten(entry: Entry): List<Item> = when (entry) {
        is Item -> listOf(entry)
        is Submenu -> entry.entries.flatMap { flatten(it) }
        Separator -> emptyList()
    }

    val FILE = Menu(
        "file", "menu.file",
        listOf(
            Item("new_project", "menu.file.new_project", Icons.PLUS),
            Item("open_project", "menu.file.open_project_menu", Icons.FOLDER_OPEN, action = "project.open"),
            Submenu("recent", "menu.file.recent_projects"),
            Item("save_project", "menu.file.save_project", Icons.SAVE, action = "project.save"),
            Item("close_project", "menu.file.close_project", Icons.WINDOW_CLOSE),
            Item("update_ai_files", "menu.file.update_ai_files", Icons.ARROW_ROTATE),
            Separator,
            Item("new_scene", "menu.file.new_scene", Icons.PLUS, action = "scene.new"),
            Item("save_scene", "menu.file.save_scene", Icons.SAVE, action = "scene.save"),
            Item("save_scene_as", "menu.file.save_scene_as", Icons.SAVE, action = "scene.save_as"),
            Item("import_city", "menu.file.import_city", Icons.IMPORT_FILE),
            Separator,
            Item("export", "menu.file.export_project", Icons.EXPORT),
            Separator,
            Item("quit", "menu.file.quit", Icons.SIGN_OUT),
        ),
    )

    val EDIT = Menu(
        "edit", "menu.edit",
        listOf(
            Item("undo", "menu.edit.undo", Icons.UNDO, action = "edit.undo"),
            Item("redo", "menu.edit.redo", Icons.REDO, action = "edit.redo"),
            Separator,
            Item("cut", "menu.edit.cut", Icons.CUT, action = "edit.cut"),
            Item("copy", "menu.edit.copy", Icons.COPY, action = "edit.copy"),
            Item("paste", "menu.edit.paste", Icons.PASTE, action = "edit.paste"),
            Item("duplicate", "menu.edit.duplicate", Icons.CLONE, action = "edit.duplicate"),
            Item("delete", "menu.edit.delete", Icons.TRASH, action = "edit.delete"),
            Separator,
            Item("search", "menu.edit.search", Icons.SEARCH, action = "editor.search"),
        ),
    )

    val VIEW = Menu(
        "view", "menu.view",
        listOf(
            Submenu("windows", "menu.view.windows"),
            Item("tool_window_bars", "menu.view.tool_window_bars", kind = Kind.CHECK),
            Item("open_all", "menu.view.windows.open_all", Icons.WINDOW_RESTORE),
            Item("close_all", "menu.view.windows.close_all", Icons.WINDOW_CLOSE),
            Item("reset_layout", "menu.view.reset_layout", Icons.ARROW_ROTATE, action = "view.reset_layout"),
        ),
    )

    val PLAY = Menu(
        "play", "menu.play",
        listOf(
            Item(
                "play_pause", "menu.play.play_pause", Icons.PLAY, EditorShortcuts.PLAY_TOGGLE,
                action = "play.play_pause", shortcutWorks = { EditorViews.play.mode == PlayMode.EDIT },
            ),
            Item(
                "stop", "menu.play.stop", Icons.STOP, EditorShortcuts.PLAY_TOGGLE,
                action = "play.stop", shortcutWorks = { EditorViews.play.mode != PlayMode.EDIT },
            ),
            Item("reset", "menu.play.reset", Icons.ARROW_ROTATE, action = "play.reset"),
        ),
    )

    const val LANGUAGE_PREFIX = "language_"
    const val UNITS_PREFIX = "units_"

    val LANGUAGES = listOf("en" to "settings.editor.language.english", "fr" to "settings.editor.language.french")

    val SETTINGS = Menu(
        "settings", "menu.settings",
        listOf(
            Submenu(
                "language", "menu.settings.language",
                LANGUAGES.map { (code, key) -> Item(LANGUAGE_PREFIX + code, key, kind = Kind.RADIO, tooltipKey = "menu.settings.language.tooltip") },
            ),
            Submenu(
                "units", "menu.settings.units",
                listOf(
                    Item(UNITS_PREFIX + "metric", "settings.unit.metric", kind = Kind.RADIO, tooltipKey = "menu.settings.units.tooltip"),
                    Item(UNITS_PREFIX + "imperial", "settings.unit.imperial", kind = Kind.RADIO, tooltipKey = "menu.settings.units.tooltip"),
                ),
            ),
            Item("show_tooltips", "menu.settings.show_tooltips", kind = Kind.CHECK),
            Item("show_gamepad_overlay", "menu.settings.show_gamepad_overlay", kind = Kind.CHECK),
            Item("show_fps_counter", "menu.settings.show_fps_counter", kind = Kind.CHECK),
            Item("show_frame_time", "menu.settings.show_frame_time", kind = Kind.CHECK),
            Separator,
            Item("editor_settings", "menu.settings.editor_settings", Icons.GEAR),
            Item("project_settings", "menu.settings.project_settings", Icons.SLIDERS),
            Item("keybindings", "menu.settings.keybindings", Icons.KEYBOARD),
        ),
    )

    val TOOLS = Menu(
        "tools", "menu.tools",
        listOf(
            Item("test_input", "menu.tools.test_input", Icons.MOUSE_POINTER, EditorShortcuts.INPUT_TESTING),
            Item("shell", "menu.tools.shell", Icons.TERMINAL),
        ),
    )

    val HELP = Menu(
        "help", "menu.help",
        listOf(
            Item("help_window", "menu.help.window", Icons.QUESTION_CIRCLE),
            Item("getting_started", "menu.help.getting_started", Icons.BOOK),
            Item("shortcuts", "menu.help.shortcuts", Icons.KEYBOARD),
            Item("about", "menu.help.about", Icons.INFO),
        ),
    )

    val MENUS = listOf(FILE, EDIT, VIEW, PLAY, SETTINGS, TOOLS, HELP)
}
