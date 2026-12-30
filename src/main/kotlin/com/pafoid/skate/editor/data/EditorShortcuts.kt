package com.pafoid.skate.editor.data

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.InputBinding
import org.lwjgl.glfw.GLFW
import kotlin.reflect.KMutableProperty1

data class KeyCombo(val key: Int, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false) {
    val isBound: Boolean get() = key >= 0

    fun display(): String = if (isBound) text() else UNBOUND

    private fun text() = buildString {
        if (ctrl) append(KeyNames.modifier("ctrl")).append('+')
        if (shift) append(KeyNames.modifier("shift")).append('+')
        if (alt) append(KeyNames.modifier("alt")).append('+')
        append(KeyNames.name(key))
    }

    companion object {
        const val UNBOUND = "—"
    }
}

interface ShortcutBinding {
    val name: String
    fun get(mappings: EditorInputMappings): InputBinding
    fun set(mappings: EditorInputMappings, binding: InputBinding)
}

class PropertyBinding(private val property: KMutableProperty1<EditorInputMappings, InputBinding>) : ShortcutBinding {
    override val name: String get() = property.name
    override fun get(mappings: EditorInputMappings) = property.get(mappings)
    override fun set(mappings: EditorInputMappings, binding: InputBinding) = property.set(mappings, binding)
}

class ToolWindowBinding(val window: String) : ShortcutBinding {
    override val name: String get() = "toolWindows.$window"
    override fun get(mappings: EditorInputMappings): InputBinding =
        mappings.toolWindows[window] ?: InputBinding(keyboardKey = ToolWindowShortcuts.defaultKey(window))
    override fun set(mappings: EditorInputMappings, binding: InputBinding) {
        mappings.toolWindows = mappings.toolWindows + (window to binding)
    }
}

enum class ShortcutScope { GLOBAL, CAMERA, HIERARCHY }

enum class ShortcutGroup(val labelKey: String) {
    EDITOR("tab.keybindings.editor"),
    CAMERA("tab.keybindings.camera"),
    HIERARCHY("tab.keybindings.hierarchy"),
    TOOL_WINDOWS("tab.keybindings.tool_windows"),
}

class EditorShortcut internal constructor(
    val id: String,
    val labelKey: String,
    val group: ShortcutGroup,
    val scope: ShortcutScope = ShortcutScope.GLOBAL,
    val binding: ShortcutBinding? = null,
    private val fixed: KeyCombo = KeyCombo(GLFW.GLFW_KEY_UNKNOWN),
) {
    private val defaultModifiers = KeyModifiers(fixed.ctrl, fixed.shift, fixed.alt)

    val rebindable: Boolean get() = binding != null

    val takesModifiers: Boolean get() = scope == ShortcutScope.GLOBAL

    fun combo(mappings: EditorInputMappings = EditorShortcuts.mappings()): KeyCombo {
        val modifiers = binding?.let { mappings.modifiers[it.name] } ?: defaultModifiers
        val key = binding?.get(mappings)?.keyboardKey ?: fixed.key
        return KeyCombo(key, modifiers.ctrl, modifiers.shift, modifiers.alt)
    }

    fun rebind(mappings: EditorInputMappings, combo: KeyCombo) {
        val binding = binding ?: return
        binding.set(mappings, binding.get(mappings).copy(keyboardKey = combo.key))
        val modifiers = KeyModifiers(combo.ctrl, combo.shift, combo.alt)
        val others = mappings.modifiers - binding.name
        mappings.modifiers = if (modifiers == defaultModifiers) others else others + (binding.name to modifiers)
    }

    fun display(mappings: EditorInputMappings = EditorShortcuts.mappings()): String = combo(mappings).display()

    override fun toString() = id
}

object EditorShortcuts {
    @Volatile
    var mappings: () -> EditorInputMappings = { EditorInputMappings() }

    private fun key(id: String, label: String, group: ShortcutGroup, binding: KMutableProperty1<EditorInputMappings, InputBinding>, ctrl: Boolean = false, scope: ShortcutScope = ShortcutScope.GLOBAL, shift: Boolean = false) =
        EditorShortcut(id, label, group, scope, PropertyBinding(binding), KeyCombo(GLFW.GLFW_KEY_UNKNOWN, ctrl, shift))

    private fun fixed(id: String, label: String, key: Int, ctrl: Boolean = true, shift: Boolean = false) =
        EditorShortcut(id, label, ShortcutGroup.EDITOR, fixed = KeyCombo(key, ctrl, shift))

    val UNDO = fixed("undo", "menu.edit.undo", GLFW.GLFW_KEY_Z)
    val REDO = fixed("redo", "menu.edit.redo", GLFW.GLFW_KEY_Y)
    val REDO_ALT = fixed("redo_alt", "menu.edit.redo", GLFW.GLFW_KEY_Z, shift = true)
    val CUT = fixed("cut", "menu.edit.cut", GLFW.GLFW_KEY_X)
    val COPY = fixed("copy", "menu.edit.copy", GLFW.GLFW_KEY_C)
    val PASTE = fixed("paste", "menu.edit.paste", GLFW.GLFW_KEY_V)
    val NEW_SCENE = fixed("new_scene", "menu.file.new_scene", GLFW.GLFW_KEY_N)
    val SAVE_SCENE = fixed("save_scene", "menu.file.save_scene", GLFW.GLFW_KEY_S)
    val SAVE_SCENE_AS = fixed("save_scene_as", "menu.file.save_scene_as", GLFW.GLFW_KEY_S, shift = true)
    val OPEN_PROJECT = fixed("open_project", "menu.file.open_project_menu", GLFW.GLFW_KEY_O)
    val INPUT_TESTING = fixed("input_testing", "menu.input.testing", GLFW.GLFW_KEY_I, shift = true)
    val VCS_COMMIT = fixed("vcs_commit", "vcs.popup.commit", GLFW.GLFW_KEY_K)

    val SEARCH = key("search", "lbl.keybindings.search", ShortcutGroup.EDITOR, EditorInputMappings::openSearchWindow, ctrl = true)
    val DUPLICATE = key("duplicate", "lbl.hierarchy.duplicate", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyDuplicate, ctrl = true)
    val PLAY_TOGGLE = key("play_toggle", "lbl.keybindings.play_toggle", ShortcutGroup.EDITOR, EditorInputMappings::playToggle)
    val FULLSCREEN = key("fullscreen", "lbl.keybindings.fullscreen", ShortcutGroup.EDITOR, EditorInputMappings::toggleFullScreen)
    val GIZMO_SELECT = key("gizmo_select", "lbl.keybindings.select", ShortcutGroup.EDITOR, EditorInputMappings::gizmoSelect)
    val GIZMO_TRANSLATE = key("gizmo_translate", "lbl.keybindings.translate", ShortcutGroup.EDITOR, EditorInputMappings::gizmoTranslate)
    val GIZMO_ROTATE = key("gizmo_rotate", "lbl.keybindings.rotate", ShortcutGroup.EDITOR, EditorInputMappings::gizmoRotate)
    val GIZMO_SCALE = key("gizmo_scale", "lbl.keybindings.scale", ShortcutGroup.EDITOR, EditorInputMappings::gizmoScale)
    val MEASURE = key("measure", "lbl.keybindings.measure", ShortcutGroup.EDITOR, EditorInputMappings::measureTool)
    val DESELECT = key("deselect", "lbl.keybindings.deselect", ShortcutGroup.EDITOR, EditorInputMappings::deselectAll)
    val FOCUS = key("focus", "lbl.keybindings.focus", ShortcutGroup.EDITOR, EditorInputMappings::focusSelected)
    val FRAME_ALL =
        key("frame_all", "lbl.keybindings.frame_all", ShortcutGroup.EDITOR, EditorInputMappings::frameAll, shift = true)
    val MAXIMIZE_WINDOW = key("maximize_window", "lbl.keybindings.maximize_window", ShortcutGroup.EDITOR, EditorInputMappings::maximizeWindow, shift = true)
    val HELP = key("help", "lbl.keybindings.help", ShortcutGroup.EDITOR, EditorInputMappings::openHelp)

    val CAMERA_FORWARD = key("camera_forward", "lbl.keybindings.move_forward", ShortcutGroup.CAMERA, EditorInputMappings::moveForward, scope = ShortcutScope.CAMERA)
    val CAMERA_BACKWARD = key("camera_backward", "lbl.keybindings.move_backward", ShortcutGroup.CAMERA, EditorInputMappings::moveBackward, scope = ShortcutScope.CAMERA)
    val CAMERA_LEFT = key("camera_left", "lbl.keybindings.move_left", ShortcutGroup.CAMERA, EditorInputMappings::moveLeft, scope = ShortcutScope.CAMERA)
    val CAMERA_RIGHT = key("camera_right", "lbl.keybindings.move_right", ShortcutGroup.CAMERA, EditorInputMappings::moveRight, scope = ShortcutScope.CAMERA)
    val CAMERA_UP = key("camera_up", "lbl.keybindings.move_up", ShortcutGroup.CAMERA, EditorInputMappings::moveUp, scope = ShortcutScope.CAMERA)
    val CAMERA_DOWN = key("camera_down", "lbl.keybindings.move_down", ShortcutGroup.CAMERA, EditorInputMappings::moveDown, scope = ShortcutScope.CAMERA)
    val CAMERA_RESET = key("camera_reset", "lbl.keybindings.camera_reset", ShortcutGroup.CAMERA, EditorInputMappings::cameraReset)

    val CREATE_EMPTY = key("create_empty", "lbl.hierarchy.create_new", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyCreateNew)
    val DELETE = key("delete", "lbl.hierarchy.delete", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyDelete)
    val RENAME = key("rename", "lbl.hierarchy.rename", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyRename)
    val TOGGLE_VISIBILITY = key("toggle_visibility", "lbl.hierarchy.toggle_visibility", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyToggleVisibility)
    val TOGGLE_LOCK = key("toggle_lock", "lbl.hierarchy.toggle_lock", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyToggleLock)
    val NAVIGATE_UP = key("navigate_up", "lbl.hierarchy.navigate_up", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyNavigateUp, scope = ShortcutScope.HIERARCHY)
    val NAVIGATE_DOWN = key("navigate_down", "lbl.hierarchy.navigate_down", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchyNavigateDown, scope = ShortcutScope.HIERARCHY)
    val SELECT_FIRST = key("select_first", "lbl.hierarchy.select_first", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchySelectFirst, scope = ShortcutScope.HIERARCHY)
    val SELECT_LAST = key("select_last", "lbl.hierarchy.select_last", ShortcutGroup.HIERARCHY, EditorInputMappings::hierarchySelectLast, scope = ShortcutScope.HIERARCHY)

    val TOOL_WINDOWS: List<EditorShortcut> = ToolWindowShortcuts.WINDOWS.map { window ->
        EditorShortcut(
            "tool_window.${window.removePrefix("window.")}", window, ShortcutGroup.TOOL_WINDOWS,
            binding = ToolWindowBinding(window), fixed = KeyCombo(GLFW.GLFW_KEY_UNKNOWN, alt = true),
        )
    }

    fun toolWindow(window: String): EditorShortcut? = TOOL_WINDOWS.firstOrNull { (it.binding as ToolWindowBinding).window == window }

    val fixedShortcuts: List<EditorShortcut> = listOf(UNDO, REDO, REDO_ALT, CUT, COPY, PASTE, NEW_SCENE, SAVE_SCENE, SAVE_SCENE_AS, OPEN_PROJECT, INPUT_TESTING, VCS_COMMIT)

    val rebindable: List<EditorShortcut> = listOf(
        SEARCH, PLAY_TOGGLE, FULLSCREEN, MAXIMIZE_WINDOW, HELP, GIZMO_SELECT, GIZMO_TRANSLATE, GIZMO_ROTATE, GIZMO_SCALE, MEASURE, DESELECT, FOCUS, FRAME_ALL,
        CAMERA_FORWARD, CAMERA_BACKWARD, CAMERA_LEFT, CAMERA_RIGHT, CAMERA_UP, CAMERA_DOWN, CAMERA_RESET,
        CREATE_EMPTY, DELETE, DUPLICATE, RENAME, TOGGLE_VISIBILITY, TOGGLE_LOCK, NAVIGATE_UP, NAVIGATE_DOWN, SELECT_FIRST, SELECT_LAST,
    ) + TOOL_WINDOWS

    val all: List<EditorShortcut> = fixedShortcuts + rebindable

    private val TOOL_KEYS = setOf(GIZMO_SELECT, GIZMO_TRANSLATE, GIZMO_ROTATE, GIZMO_SCALE)

    private fun toolOverCamera(a: EditorShortcut, b: EditorShortcut) =
        (a in TOOL_KEYS && b.scope == ShortcutScope.CAMERA) || (b in TOOL_KEYS && a.scope == ShortcutScope.CAMERA)

    fun conflicts(mappings: EditorInputMappings = mappings()): List<Pair<EditorShortcut, EditorShortcut>> {
        fun bucket(s: EditorShortcut) = if (s.scope == ShortcutScope.HIERARCHY) 1 else 0
        val result = mutableListOf<Pair<EditorShortcut, EditorShortcut>>()
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]
            val b = all[j]
            val combo = a.combo(mappings)
            val clash = combo.isBound && bucket(a) == bucket(b) && combo == b.combo(mappings)
            if (clash && !toolOverCamera(a, b)) result += a to b
        }
        return result
    }

    fun conflictsOf(shortcut: EditorShortcut, mappings: EditorInputMappings = mappings()): List<EditorShortcut> =
        conflicts(mappings).mapNotNull { (a, b) -> if (a === shortcut) b else if (b === shortcut) a else null }
}

object EditorFocus {
    private var current: Set<KeyCombo> = emptySet()
    private val next = mutableSetOf<KeyCombo>()
    private var allClaimed = false
    private var claimAllNext = false

    fun claim(vararg combos: KeyCombo) {
        next.addAll(combos)
    }

    fun claimAll() {
        claimAllNext = true
    }

    fun isClaimed(combo: KeyCombo): Boolean = allClaimed || combo in current

    fun endFrame() {
        current = next.toSet()
        next.clear()
        allClaimed = claimAllNext
        claimAllNext = false
    }
}

object KeyNames {
    @Volatile
    var strings: StringManager? = null

    val modifiers = setOf(
        GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL, GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT,
        GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER,
    )

    val shifts = setOf(GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT)

    fun name(key: Int): String = BindingNames.of(ActionBinding.Key(key)).resolve(::text)

    fun modifier(id: String): String = text("lbl.key.modifier.$id") ?: id.replaceFirstChar(Char::uppercase)

    private fun text(key: String): String? = strings?.takeIf { it.hasString(key) }?.getString(key)
}
