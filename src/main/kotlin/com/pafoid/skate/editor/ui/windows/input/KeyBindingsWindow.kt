package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyNames
import com.pafoid.skate.editor.data.ShortcutGroup
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.MImGui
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
        escapeUsedByCapture = (capturing != null || actionPanel.isCapturing) && WindowKeys.pressed(GLFW.GLFW_KEY_ESCAPE)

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

    private fun capture() {
        val shortcut = capturing ?: return
        val binding = shortcut.binding ?: return
        if (WindowKeys.pressed(GLFW.GLFW_KEY_ESCAPE)) {
            capturing = null
            return
        }
        for (key in GLFW.GLFW_KEY_SPACE..GLFW.GLFW_KEY_LAST) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key in KeyNames.modifiers || !WindowKeys.pressed(key)) continue
            val mappings = inputMappings
            binding.set(mappings, binding.get(mappings).copy(keyboardKey = key))
            settingsManager.updateInputMappings(mappings)
            capturing = null
            return
        }
    }

    private fun renderGroup(group: ShortcutGroup) {
        val mappings = inputMappings
        val conflicts = EditorShortcuts.conflicts(mappings)
        if (!beginTable("##bindings_${group.name}", 3, ImGuiTableFlags.RowBg or ImGuiTableFlags.SizingStretchProp)) return
        tableSetupColumn(stringManager.getString("lbl.keybindings.column.action"))
        tableSetupColumn(stringManager.getString("lbl.keybindings.column.key"), ImGuiTableColumnFlags.WidthFixed, 160f)
        tableSetupColumn("", ImGuiTableColumnFlags.WidthStretch)
        tableHeadersRow()
        EditorShortcuts.rebindable.filter { it.group == group }.forEach { shortcut ->
            tableNextRow()
            tableSetColumnIndex(0)
            text(stringManager.getString(shortcut.labelKey))
            tableSetColumnIndex(1)
            val label = if (capturing === shortcut) stringManager.getString("lbl.keybindings.press_key") else shortcut.display(mappings)
            UiProbe.scope(shortcut.labelKey) {
                if (stringManager.tippedWith(button("$label###bind_${shortcut.id}", 150f, 0f), "lbl.keybindings.rebind.tooltip")) {
                    capturing = shortcut
                }
            }
            tableSetColumnIndex(2)
            val others = conflicts.mapNotNull { (a, b) -> if (a === shortcut) b else if (b === shortcut) a else null }
            if (others.isNotEmpty()) {
                MImGui.errorText(stringManager.getString("lbl.keybindings.conflict", others.joinToString { stringManager.getString(it.labelKey) }))
            }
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
