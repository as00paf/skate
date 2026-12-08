package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.events.ConsoleAction
import com.pafoid.skate.editor.imgui.ImGuiIds
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.input.ActionBindingsModel
import com.pafoid.skate.editor.ui.windows.input.GamepadLayout
import com.pafoid.skate.editor.ui.windows.input.InputContextRows
import com.pafoid.skate.editor.ui.windows.input.InputEventLog
import com.pafoid.skate.editor.ui.windows.input.InputLogAction
import com.pafoid.skate.editor.ui.windows.input.InputLogEntry
import com.pafoid.skate.editor.ui.windows.input.InputTestingModel
import com.pafoid.skate.editor.ui.windows.input.RumbleTestSettings
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.RUMBLE_MAX_DURATION
import com.pafoid.skate.engine.input.RUMBLE_MIN_DURATION
import com.pafoid.skate.engine.input.RumblePattern
import com.pafoid.skate.engine.input.RumbleProfile
import com.pafoid.skate.engine.input.RumbleProfileProblem
import imgui.ImGui
import imgui.flag.ImGuiTableFlags
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImInt
import imgui.type.ImString
import org.lwjgl.glfw.GLFW

/**
 * Key Bindings › Test (EDT-51 §3.1, moved from the Input Testing window): what the editor receives right now (keys,
 * mouse, gamepads), the input context stack, and the event log whose Action column shows the bound actions each
 * press fired, and a rumble tester (INP-13) that saves named rumble profiles with the project (INP-17). Polls only while drawn.
 */
class InputTestPanel(
    private val strings: StringManager,
    private val events: EventSystem,
    private val input: InputProvider,
    private val actionMap: () -> ActionMap?,
    private val contexts: () -> InputContextStack?,
    private val rumble: () -> RumbleManager? = { null },
    /** The open project's rumble profiles (INP-17), or null without a project. */
    private val rumbleProfiles: () -> List<RumbleProfile>? = { null },
) {
    private val rumbleSettings = RumbleTestSettings()
    internal val profileEditor = RumbleProfileEditor(rumbleSettings) { events.publish(it) }
    private val profileName = ImString(64)
    private var rumblePad = -1

    private val log = InputEventLog<InputLogEntry>()
    private val previousButtons = HashMap<Int, BooleanArray>()
    private val keysDown = BooleanArray(GLFW.GLFW_KEY_LAST + 1)
    private val mouseDown = BooleanArray(GLFW.GLFW_MOUSE_BUTTON_LAST + 1)

    private fun s(key: String) = strings.getString(key)
    private fun translated(key: String): String? = s(key).takeUnless { it.startsWith("!!") }

    private fun tip(key: String) {
        Tooltips.text(s(key))
    }

    /**
     * EDT-123: a rumble control as an inspector row, label on the left or above at narrow docks ([MImGui.row]), instead
     * of ImGui's label on the right, which is cut off when the dock is narrow.
     */
    private fun labeled(key: String, control: () -> Boolean): Boolean = MImGui.field(s(key), key, control)

    /** EDT-123: long messages wrap at the dock's edge instead of running past it. */
    private fun wrapped(text: () -> Unit) {
        ImGui.pushTextWrapPos(0f)
        text()
        ImGui.popTextWrapPos()
    }

    /** The next button on the same line when it fits, else below it (EDT-100). */
    private fun sameLineIfFits(key: String) {
        MImGui.sameLineIfFits(ImGui.calcTextSize(s(key)).x + ImGui.getStyle().framePaddingX * 2)
    }

    fun render() {
        pollEvents()
        val pads = (GLFW.GLFW_JOYSTICK_1..GLFW.GLFW_JOYSTICK_LAST).filter { input.isJoystickPresent(it) }
        if (ImGui.collapsingHeader(ImGuiIds.stable(s("lbl.input_testing.devices"), "lbl.input_testing.devices"), ImGuiTreeNodeFlags.DefaultOpen)) renderDevices(pads)
        if (ImGui.collapsingHeader(ImGuiIds.stable(s("lbl.input_testing.contexts"), "lbl.input_testing.contexts"))) renderContexts()
        if (ImGui.collapsingHeader(ImGuiIds.stable(s("lbl.input_testing.rumble"), "lbl.input_testing.rumble"))) renderRumble(pads)
        if (ImGui.collapsingHeader(ImGuiIds.stable(s("lbl.input_testing.event_log"), "lbl.input_testing.event_log"), ImGuiTreeNodeFlags.DefaultOpen)) renderLog()
    }

    private fun record(event: String, source: ActionBinding, down: Boolean) {
        // Actions fire on the press; a release only ends them, so it shows no action.
        val actions = if (down) InputTestingModel.actionsFor(actionMap(), contexts(), source) else emptyList()
        log.add(InputLogEntry("$event ${state(down)}", actions))
    }

    private fun pollEvents() {
        for (k in GLFW.GLFW_KEY_SPACE..GLFW.GLFW_KEY_LAST) {
            val down = input.isKeyPressed(k)
            if (down != keysDown[k]) record("${s("lbl.input_testing.keyboard")}: ${keyName(k)}", ActionBinding.Key(k), down)
            keysDown[k] = down
        }
        for (b in mouseDown.indices) {
            val down = input.isMouseButtonDown(b, true)
            if (down != mouseDown[b]) record("${s("lbl.input_testing.mouse")}: ${s("lbl.input_testing.button")} $b", ActionBinding.MouseButton(b), down)
            mouseDown[b] = down
        }
        for (jid in GLFW.GLFW_JOYSTICK_1..GLFW.GLFW_JOYSTICK_LAST) {
            if (!input.isJoystickPresent(jid)) {
                previousButtons.remove(jid)
                continue
            }
            val buttons = input.getButtons(jid)
            val previous = previousButtons[jid]
            buttons?.indices?.forEach { i ->
                val was = previous?.getOrNull(i) ?: false
                if (buttons[i] != was) {
                    record("${s("lbl.input_testing.gamepad")} ${jid + 1}: ${GamepadLayout.buttonName(i)}", ActionBinding.GamepadButton(i), buttons[i])
                }
            }
            previousButtons[jid] = buttons?.copyOf() ?: BooleanArray(0)
        }
    }

    private fun keyName(k: Int) = GLFW.glfwGetKeyName(k, 0) ?: Keys.nameOf(k)

    private fun state(down: Boolean) = s(if (down) "lbl.input_testing.pressed" else "lbl.input_testing.released")

    private fun renderDevices(pads: List<Int>) {
        ImGui.indent()
        ImGui.text(s("lbl.input_testing.keyboard"))
        val down = (GLFW.GLFW_KEY_SPACE..GLFW.GLFW_KEY_LAST).filter { keysDown[it] }.joinToString(", ") { keyName(it) }
        ImGui.textWrapped("  " + s("lbl.input_testing.keys_down").format(down.ifEmpty { "-" }))

        ImGui.text(s("lbl.input_testing.mouse"))
        ImGui.text("  " + s("lbl.input_testing.mouse_pos").format(input.getMouseViewPos().x, input.getMouseViewPos().y))
        ImGui.text("  " + s("lbl.input_testing.mouse_delta").format(input.getMouseDx(), input.getMouseDy()))
        ImGui.text("  " + s("lbl.input_testing.mouse_buttons").format(
            mouseDown.indices.filter { mouseDown[it] }.joinToString(", ").ifEmpty { "-" },
        ))

        ImGui.text(s("lbl.input_testing.gamepads"))
        if (pads.isEmpty()) MImGui.errorText("  " + s("lbl.input_testing.no_gamepad"))
        pads.forEach { jid ->
            MImGui.successText("  ${jid + 1}: ${GLFW.glfwGetJoystickName(jid) ?: s("lbl.input_testing.unknown_device")}")
            ImGui.sameLine()
            if (ImGui.smallButton(s("btn.input_testing.copy_info") + "##pad$jid")) {
                events.publish(
                    ConsoleAction.CopyToClipboard(
                        InputTestingModel.deviceInfo(jid, GLFW.glfwGetJoystickName(jid), input.getAxes(jid), input.getButtons(jid)),
                    ),
                )
            }
            tip("tip.input_testing.copy_info")
        }
        ImGui.unindent()
    }

    /** INP-10: the live input context stack, top first; entries under a modal (blocking "all") one are greyed out. */
    private fun renderContexts() {
        val stack = contexts()
        if (stack == null) {
            ImGui.textDisabled(s("lbl.input_testing.no_input_system"))
            return
        }
        for (row in InputContextRows.of(stack)) {
            val label = ActionBindingsModel.contextLabel(row.context, ::translated)
            val text = s("lbl.input_testing.context_row").format(
                label, row.priority, s("lbl.input_testing.blocking.${row.blocking.name.lowercase()}"), row.owner.ifEmpty { "-" },
            )
            if (row.silenced) ImGui.textDisabled(text) else ImGui.text(text)
        }
    }

    /** INP-13: plays a timed effect on one pad through [InputSystem.rumble]; shows the motor levels it sends. */
    internal fun renderRumble(pads: List<Int>) {
        val manager = rumble()
        if (manager == null) {
            ImGui.textDisabled(s("lbl.input_testing.no_input_system"))
            return
        }
        ImGui.indent()
        if (!manager.supported) wrapped { MImGui.warningText(s("lbl.input_testing.rumble.unsupported")) }
        rumblePad = RumbleTestSettings.targetPad(rumblePad, pads)
        if (pads.isEmpty()) {
            wrapped { MImGui.errorText(s("lbl.input_testing.no_gamepad")) }
        } else {
            val names = pads.map { "${it + 1}: ${GLFW.glfwGetJoystickName(it) ?: s("lbl.input_testing.unknown_device")}" }.toTypedArray()
            val pick = ImInt(pads.indexOf(rumblePad))
            if (labeled("lbl.input_testing.rumble.pad") { ImGui.combo("##value", pick, names) }) {
                manager.stop(rumblePad)
                rumblePad = pads[pick.get()]
            }
            tip("tip.input_testing.rumble.pad")
        }
        val profiles = rumbleProfiles()
        if (profiles != null) renderProfilePicker(profiles)
        rumbleSettings.strong = rumbleSlider("strong", rumbleSettings.strong, 0f, 1f, "%.2f")
        rumbleSettings.weak = rumbleSlider("weak", rumbleSettings.weak, 0f, 1f, "%.2f")
        rumbleSettings.duration = rumbleSlider("duration", rumbleSettings.duration, RUMBLE_MIN_DURATION, RUMBLE_MAX_DURATION, "%.2f s")
        val patterns = RumblePattern.entries.map { s("lbl.input_testing.rumble.pattern.${it.name.lowercase()}") }.toTypedArray()
        val pattern = ImInt(rumbleSettings.pattern.ordinal)
        if (labeled("lbl.input_testing.rumble.pattern") { ImGui.combo("##value", pattern, patterns) }) {
            rumbleSettings.pattern = RumblePattern.entries[pattern.get()]
        }
        tip("tip.input_testing.rumble.pattern")

        if (pads.isEmpty()) ImGui.beginDisabled()
        if (strings.tipped(ImGui.button(s("btn.input_testing.rumble.play")), "btn.input_testing.rumble.play")) rumbleSettings.play(manager, rumblePad)
        sameLineIfFits("btn.input_testing.rumble.stop")
        if (strings.tipped(ImGui.button(s("btn.input_testing.rumble.stop")), "btn.input_testing.rumble.stop")) manager.stop(rumblePad)
        if (pads.isEmpty()) ImGui.endDisabled()

        if (profiles == null) wrapped { ImGui.textDisabled(s("lbl.input_testing.rumble.profile.no_project")) } else renderProfileSave(profiles)

        if (rumblePad >= 0) {
            val (strong, weak) = manager.output(rumblePad)
            // EDT-123: as wide as the dock (at most 200 px), never wider
            val barWidth = minOf(200f, ImGui.getContentRegionAvailX())
            ImGui.progressBar(manager.progress(rumblePad), barWidth, 14f, s("lbl.input_testing.rumble.progress"))
            ImGui.progressBar(strong, barWidth, 14f, s("lbl.input_testing.rumble.strong_out").format(strong))
            ImGui.progressBar(weak, barWidth, 14f, s("lbl.input_testing.rumble.weak_out").format(weak))
        }
        ImGui.unindent()
    }

    /** INP-17: loads a saved profile into the tester, or keeps unsaved test values. */
    private fun renderProfilePicker(profiles: List<RumbleProfile>) {
        profileEditor.sync(profiles)
        val items = (listOf(s("lbl.input_testing.rumble.profile.unsaved")) + profiles.map { it.id }).toTypedArray()
        val pick = ImInt(profileEditor.selected?.let { id -> profiles.indexOfFirst { it.id == id } + 1 } ?: 0)
        if (labeled("lbl.input_testing.rumble.profile") { ImGui.combo("##value", pick, items) }) {
            profileEditor.select(profiles, profiles.getOrNull(pick.get() - 1)?.id)
        }
        tip("tip.input_testing.rumble.profile")
        if (profileName.get() != profileEditor.name) profileName.set(profileEditor.name)
    }

    /** INP-17: the profile id, Save (one undoable change, the project is saved) and Delete. */
    private fun renderProfileSave(profiles: List<RumbleProfile>) {
        ImGui.separator()
        if (labeled("lbl.input_testing.rumble.profile.id") { ImGui.inputText("##value", profileName) }) {
            profileEditor.name = profileName.get()
        }
        tip("tip.input_testing.rumble.profile.id")
        val problem = profileEditor.problem(profiles)
        when (problem) {
            RumbleProfileProblem.INVALID_ID -> if (profileEditor.name.isNotBlank()) wrapped { MImGui.errorText(s("msg.keybindings.id_invalid")) }
            RumbleProfileProblem.DUPLICATE_ID -> wrapped { MImGui.errorText(s("msg.keybindings.id_taken")) }
            null -> Unit
        }
        val canSave = problem == null && profileEditor.dirty(profiles)
        if (!canSave) ImGui.beginDisabled()
        if (strings.tipped(ImGui.button(s("btn.input_testing.rumble.profile.save")), "btn.input_testing.rumble.profile.save")) {
            profileEditor.save(profiles)
        }
        if (!canSave) ImGui.endDisabled()
        sameLineIfFits("btn.input_testing.rumble.profile.delete")
        val canDelete = profileEditor.selected != null
        if (!canDelete) ImGui.beginDisabled()
        if (strings.tipped(ImGui.button(s("btn.input_testing.rumble.profile.delete")), "btn.input_testing.rumble.profile.delete")) {
            profileEditor.delete(profiles)
        }
        if (!canDelete) ImGui.endDisabled()
    }

    private fun rumbleSlider(field: String, value: Float, min: Float, max: Float, format: String): Float {
        val v = floatArrayOf(value)
        labeled("lbl.input_testing.rumble.$field") { ImGui.sliderFloat("##value", v, min, max, format) }
        tip("tip.input_testing.rumble.$field")
        return v[0].coerceIn(min, max)
    }

    private fun actionName(action: InputLogAction): String {
        val name = actionMap()?.definition(action.actionId)?.let { translated(it.displayKey) } ?: action.actionId
        return if (action.live) name else s("lbl.input_testing.action_inactive").format(name)
    }

    private fun renderLog() {
        ImGui.indent()
        if (ImGui.checkbox(s("lbl.input_testing.pause"), log.paused)) log.paused = !log.paused
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(s("btn.input_testing.clear")), "btn.input_testing.clear")) log.clear()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(s("btn.input_testing.copy_log")), "btn.input_testing.copy_log")) {
            events.publish(ConsoleAction.CopyToClipboard(log.lines.joinToString("\n") { it.line(::actionName) }))
        }
        val flags = ImGuiTableFlags.RowBg or ImGuiTableFlags.ScrollY or ImGuiTableFlags.BordersInnerV
        if (ImGui.beginTable("##inputLog", 2, flags, 0f, 180f)) {
            ImGui.tableSetupScrollFreeze(0, 1)
            ImGui.tableSetupColumn(s("lbl.input_testing.column.event"))
            ImGui.tableSetupColumn(s("lbl.input_testing.column.action"))
            ImGui.tableHeadersRow()
            log.lines.asReversed().forEach { entry ->
                ImGui.tableNextRow()
                ImGui.tableSetColumnIndex(0)
                ImGui.textUnformatted(entry.event)
                ImGui.tableSetColumnIndex(1)
                if (entry.actions.isEmpty()) ImGui.textDisabled("-")
                entry.actions.forEachIndexed { i, action ->
                    if (i > 0) ImGui.sameLine()
                    val text = actionName(action) + if (i < entry.actions.lastIndex) "," else ""
                    if (action.live) ImGui.textUnformatted(text) else ImGui.textDisabled(text)
                }
            }
            ImGui.endTable()
        }
        ImGui.unindent()
    }
}
