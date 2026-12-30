package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.editor.data.KeyNames
import com.pafoid.skate.editor.data.ShortcutGroup
import com.pafoid.skate.editor.data.ShortcutScope
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.WindowKeys
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.input.BindingProfileStore
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ProviderRawInput
import imgui.ImGui
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.internal.ImGui.beginTable
import imgui.internal.ImGui.button
import imgui.internal.ImGui.combo
import imgui.internal.ImGui.endTable
import imgui.internal.ImGui.separator
import imgui.internal.ImGui.tableHeadersRow
import imgui.internal.ImGui.tableNextRow
import imgui.internal.ImGui.tableSetColumnIndex
import imgui.internal.ImGui.tableSetupColumn
import imgui.internal.ImGui.text
import imgui.type.ImInt
import org.lwjgl.glfw.GLFW
import java.io.File

class KeyBindingsWindow(
    engine: Engine,
    private val settingsManager: EditorSettingsManager,
    private val stringManager: StringManager,
    private val projectManager: ProjectManager
) : EditorDialog("window.keybindings", stringManager, 780f, 520f) {

    override val icon: String = Icons.KEYBOARD
    override val relatedWindows = listOf("window.editor_settings", "window.project_settings")

    internal var keyBindingTab = TAB_ACTIONS

    private var escapeUsedByCapture = false

    internal val actionPanel = ActionBindingsPanel(
        stringManager,
        { engine.systemManager.getSystem<InputSystem>()?.actionMap.takeIf { projectManager.hasProject() } },
        ProviderRawInput(engine.inputProvider),
        { projectManager.getProjectDirectory()?.let { BindingProfileStore(File(it, BindingProfileStore.DIRECTORY)) } },
        { engine.systemManager.getSystem<InputSystem>()?.projectActions.takeIf { projectManager.hasProject() } },
    )

    private val actionsWatch = ProjectActionsWatch(
        file = {
            val path = projectManager.currentProject?.gameplaySettings?.inputMappings?.actionsPath?.takeIf { it.isNotBlank() }
            path?.let { p -> projectManager.getProjectDirectory()?.let { File(it, p) } }
        },
        reload = { engine.systemManager.getSystem<InputSystem>()?.reloadProjectActions() },
    )

    private val testPanel = InputTestPanel(
        stringManager,
        engine.inputProvider,
        { engine.systemManager.getSystem<InputSystem>()?.actionMap },
        { engine.systemManager.getSystem<InputSystem>()?.contexts },
        { engine.systemManager.getSystem<InputSystem>()?.rumble },
        { projectManager.currentProject?.gameplaySettings?.inputMappings?.rumbleProfiles },
    )

    private val inputMappings: EditorInputMappings get() = settingsManager.editorSettings.editorInputMappings

    private var capturing: EditorShortcut? = null

    private val listening: Boolean
        get() = capturing != null || (keyBindingTab == TAB_ACTIONS && actionPanel.isCapturing)

    private var ownsKeyboard = false

    fun openTestTab() {
        keyBindingTab = TAB_TEST
        capturing = null
        open()
    }

    override fun footerButtons(): List<FooterButton> = footer(
        tab = keyBindingTab,
        escapeUsedByCapture = escapeUsedByCapture,
        onResetToDefaults = {
            val mappings = inputMappings
            mappings.resetToDefault()
            settingsManager.updateInputMappings(mappings)
            capturing = null
        },
        onClose = { capturing = null },
    )

    override fun content() {
        claimKeyboard()
        escapeUsedByCapture = listening && WindowKeys.pressed(GLFW.GLFW_KEY_ESCAPE)

        val tabNames = arrayOf(
            stringManager.getString("lbl.keybindings.tab_actions"),
            stringManager.getString(ShortcutGroup.EDITOR.labelKey),
            stringManager.getString(ShortcutGroup.CAMERA.labelKey),
            stringManager.getString(ShortcutGroup.HIERARCHY.labelKey),
            stringManager.getString(ShortcutGroup.TOOL_WINDOWS.labelKey),
            stringManager.getString("tab.keybindings.fixed"),
            stringManager.getString("tab.keybindings.gamepad"),
            stringManager.getString("tab.keybindings.test"),
        )
        val tabSelector = ImInt(keyBindingTab)
        if (combo("##TabSelector", tabSelector, tabNames, tabNames.size)) {
            keyBindingTab = tabSelector.get()
            capturing = null
        }

        separator()

        MImGui.wrapped(::renderTab)

        capture()
    }

    private fun renderTab() {
        when (keyBindingTab) {
            TAB_ACTIONS -> {
                actionsWatch.poll()
                actionPanel.render()
            }
            TAB_EDITOR -> renderGroup(ShortcutGroup.EDITOR)
            TAB_CAMERA -> {
                renderGroup(ShortcutGroup.CAMERA)
                MImGui.textDisabled(stringManager.getString("lbl.keybindings.camera_look_note"))
            }
            TAB_HIERARCHY -> renderGroup(ShortcutGroup.HIERARCHY)
            TAB_TOOL_WINDOWS -> {
                MImGui.textDisabled(stringManager.getString("lbl.keybindings.tool_windows_note"))
                renderGroup(ShortcutGroup.TOOL_WINDOWS)
            }
            TAB_FIXED -> renderFixed()
            TAB_GAMEPAD -> text(stringManager.getString("lbl.keybindings.gamepad_moved"))
            TAB_TEST -> renderTest()
        }
    }

    private fun renderTest() = testPanel.render()

    override fun onClosed() {
        capturing = null
    }

    private fun claimKeyboard() {
        ownsKeyboard = listening || (ownsKeyboard && KEYS.any { ImGui.isKeyDown(it) })
        if (ownsKeyboard) EditorFocus.claimAll()
    }

    private fun capture() {
        val shortcut = capturing ?: return
        if (WindowKeys.pressed(GLFW.GLFW_KEY_ESCAPE)) {
            capturing = null
            return
        }
        val key = KEYS.firstOrNull { it !in KeyNames.modifiers && WindowKeys.pressed(it) } ?: return
        val shiftIsAKey = shortcut.scope == ShortcutScope.CAMERA
        if (key in KeyNames.shifts && !shiftIsAKey) return
        val io = ImGui.getIO()
        val combo = KeyCombo(key, io.keyCtrl, io.keyShift && key !in KeyNames.shifts, io.keyAlt)
        if (!shortcut.takesModifiers && combo != KeyCombo(key)) return
        val mappings = inputMappings
        shortcut.rebind(mappings, combo)
        settingsManager.updateInputMappings(mappings)
        capturing = null
    }

    private fun renderGroup(group: ShortcutGroup) {
        val mappings = inputMappings
        val conflicts = EditorShortcuts.conflicts(mappings)
        val pressKey = stringManager.getString("lbl.keybindings.press_key")
        val keyWidth = MImGui.fieldWidth(150f, pressKey)
        if (!beginTable("##bindings_${group.name}", 3, ImGuiTableFlags.RowBg or ImGuiTableFlags.SizingStretchProp)) return
        val action = stringManager.getString("lbl.keybindings.column.action")
        val key = stringManager.getString("lbl.keybindings.column.key")
        tableSetupColumn(action, ImGuiTableColumnFlags.WidthStretch, 1f)
        tableSetupColumn(key, ImGuiTableColumnFlags.WidthFixed, keyWidth + 10f)
        tableSetupColumn("", ImGuiTableColumnFlags.WidthStretch, 1f)
        tableHeadersRow()
        EditorShortcuts.rebindable.filter { it.group == group }.forEach { shortcut ->
            tableNextRow()
            tableSetColumnIndex(0)
            text(stringManager.getString(shortcut.labelKey))
            tableSetColumnIndex(1)
            val label = if (capturing === shortcut) pressKey else shortcut.display(mappings)
            UiProbe.scope(shortcut.labelKey) {
                val clicked = button("$label###bind_${shortcut.id}", keyWidth, 0f)
                if (stringManager.tippedWith(clicked, "lbl.keybindings.rebind.tooltip")) capturing = shortcut
            }
            tableSetColumnIndex(2)
            val others = conflicts.mapNotNull { (a, b) -> if (a === shortcut) b else if (b === shortcut) a else null }
            renderNote(stringManager, shortcut, others.takeIf { capturing !== shortcut }.orEmpty())
        }
        endTable()
    }

    private fun renderFixed() {
        MImGui.textDisabled(stringManager.getString("lbl.keybindings.fixed_note"))
        if (!beginTable("##bindings_fixed", 2, ImGuiTableFlags.RowBg)) return
        tableSetupColumn(stringManager.getString("lbl.keybindings.column.action"))
        tableSetupColumn(stringManager.getString("lbl.keybindings.column.key"), ImGuiTableColumnFlags.WidthFixed, 160f)
        tableHeadersRow()
        EditorShortcuts.fixedShortcuts.forEach { shortcut ->
            tableNextRow()
            tableSetColumnIndex(0)
            text(stringManager.getString(shortcut.labelKey))
            tableSetColumnIndex(1)
            text(shortcut.display())
        }
        endTable()
    }

    companion object {
        const val TAB_ACTIONS = 0
        const val TAB_EDITOR = 1
        const val TAB_CAMERA = 2
        const val TAB_HIERARCHY = 3
        const val TAB_TOOL_WINDOWS = 4
        const val TAB_FIXED = 5
        const val TAB_GAMEPAD = 6
        const val TAB_TEST = 7

        val REBINDABLE_TABS = TAB_EDITOR..TAB_TOOL_WINDOWS

        private val KEYS = (GLFW.GLFW_KEY_SPACE..GLFW.GLFW_KEY_LAST) - GLFW.GLFW_KEY_ESCAPE

        const val TEST_TAB = "window.keybindings#test"

        internal fun footer(
            tab: Int,
            escapeUsedByCapture: Boolean,
            onResetToDefaults: () -> Unit = {},
            onClose: () -> Unit = {},
        ): List<FooterButton> = buildList {
            if (tab in REBINDABLE_TABS) {
                add(FooterButton("btn.reset_to_defaults", FooterButton.Role.SECONDARY, closes = false, onClick = onResetToDefaults))
            }
            add(FooterButton("btn.close", FooterButton.Role.CANCEL, closes = !escapeUsedByCapture, onClick = onClose))
        }
    }
}

private fun renderNote(strings: StringManager, shortcut: EditorShortcut, conflict: List<EditorShortcut>) {
    val note = when {
        conflict.isNotEmpty() ->
            strings.getString("lbl.keybindings.conflict", conflict.joinToString { strings.getString(it.labelKey) })
        !shortcut.takesModifiers -> strings.getString("lbl.keybindings.single_key")
        else -> return
    }
    val shown = InspectorLayout.fit(note, ImGui.getContentRegionAvailX()) { ImGui.calcTextSize(it).x }
    if (conflict.isNotEmpty()) MImGui.errorText(shown) else MImGui.textDisabled(shown)
    if (shown != note) Tooltips.text(note)
}
