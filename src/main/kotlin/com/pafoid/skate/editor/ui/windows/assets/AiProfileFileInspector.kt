package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.components.AiProfileRows
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.io.File

private const val PROFILE = "aiprofile.file"

/**
 * Edits of one `.aiprofile` until Apply or Revert (EDT-167). Reloads when another file is shown, or when the file
 * changes on disk while nothing is being edited. Pure.
 */
class AiProfileFileDraft {
    var file: File? = null
        private set
    private var saved: AiProfile? = null

    var profile: AiProfile = AiProfile()
        private set

    /** The file is not a readable profile: nothing to edit. */
    var error: String? = null
        private set

    val dirty: Boolean get() = saved != null && profile != saved

    fun show(file: File, text: String) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { AiProfile.decode(text) }
        error = parsed.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        saved = parsed.getOrNull()
        revert()
    }

    fun edit(next: AiProfile) {
        profile = next
    }

    fun revert() {
        profile = saved ?: AiProfile()
    }

    fun applied() {
        saved = profile
    }

    fun text(): String = profile.encode()
}

/**
 * The Properties window section for an `.aiprofile` (EDT-167, GPL-74 §5): an enemy's tuning, the rows the Enemy AI
 * inspector shows, with Revert and Apply (an undoable [SaveConfigFileCommand]). The AIs using the profile read it
 * again once it is saved (hot reload).
 */
class AiProfileFileInspector(
    private val strings: StringManager,
    /** Runs the save as an undoable command; the editor's undo manager reports a failure in the error dialog. */
    private val execute: (Command) -> Unit = { it.execute() },
) : FileInspector {
    internal val draft = AiProfileFileDraft()
    private var loadedFor: Pair<File, Long>? = null

    override fun handles(file: File): Boolean = file.isFile && file.extension.equals(AiProfile.EXTENSION, ignoreCase = true)

    internal fun refresh(file: File) {
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it) }
    }

    /** Saves the draft to [file]; false when the write failed. */
    internal fun apply(file: File): Boolean {
        val command = SaveConfigFileCommand(file, draft.text())
        execute(command)
        if (!command.wasSuccessful()) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }

    override fun render(file: File) {
        refresh(file)
        ImGui.text("${Icons.CROSSHAIRS} ${file.name}")
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("$PROFILE.hint"))
        ImGui.popTextWrapPos()
        ImGui.separator()
        draft.error?.let {
            ImGui.pushTextWrapPos(0f)
            MImGui.warningText("${Icons.INFO} ${strings.getString("$PROFILE.invalid", it)}")
            ImGui.popTextWrapPos()
            return
        }
        AiProfileRows.draw(strings, "aiprofile", draft.profile)?.let(draft::edit)

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.config.revert", "${Icons.UNDO} ")), "btn.config.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.config.apply", "${Icons.CHECK} ")), "btn.config.apply")) apply(file)
        ImGui.endDisabled()
    }
}
