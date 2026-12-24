package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class ErrorQueue(private val capacity: Int = 20) {
    private val pending = ArrayDeque<EditorError>()

    val current: EditorError? get() = pending.firstOrNull()
    val size: Int get() = pending.size

    fun push(error: EditorError) {
        if (pending.lastOrNull() == error) return
        if (pending.size < capacity) pending.addLast(error)
    }

    fun dismiss() {
        pending.removeFirstOrNull()
    }
}

class ErrorDialog(eventSystem: EventSystem, strings: StringManager) : EditorModal(strings, Icons.INFO) {
    val queue = ErrorQueue()

    init {
        eventSystem.subscribe<EditorError> { queue.push(it) }
    }

    override val titleKey: String get() = queue.current?.titleKey ?: FALLBACK_TITLE

    override val wantsOpen: Boolean get() = queue.current != null

    override val priority = ModalPriority.ERROR

    override fun content() {
        val error = queue.current ?: return
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 40f)
        ImGui.textWrapped(if (error.messageArgs.isEmpty()) strings.getString(error.messageKey) else strings.getString(error.messageKey, *error.messageArgs.toTypedArray()))
        error.detail?.takeIf { it.isNotBlank() }?.let { detail ->
            ImGui.spacing()
            ImGui.textDisabled(detail)
        }
        ImGui.popTextWrapPos()
        if (queue.size > 1) {
            ImGui.spacing()
            ImGui.textDisabled(strings.getString("error.dialog.more", queue.size - 1))
        }
    }

    override fun buttons(): List<FooterButton> {
        val error = queue.current ?: return emptyList()
        val copy = FooterButton("error.dialog.copy", FooterButton.Role.SECONDARY, closes = false) {
            ImGui.setClipboardText("${strings.getString(error.titleKey)}\n${strings.getString(error.messageKey, *error.messageArgs.toTypedArray())}\n${error.detail}")
        }
        val ok = FooterButton("error.dialog.ok", FooterButton.Role.PRIMARY) { queue.dismiss() }
        return if (error.detail.isNullOrBlank()) listOf(ok) else listOf(copy, ok)
    }

    private companion object {
        const val FALLBACK_TITLE = "error.dialog.title"
    }
}
