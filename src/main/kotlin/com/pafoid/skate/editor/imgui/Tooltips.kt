package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiHoveredFlags

object Tooltips {
    const val SUFFIX = ".tooltip"

    var enabled: () -> Boolean = { true }

    fun shows(kind: Kind): Boolean = kind == Kind.ALWAYS || enabled()

    enum class Kind {
        HELP,

        ALWAYS,
    }

    val PROPERTY_KIND = Kind.HELP

    const val WRAP_EM = 45f

    fun wrapped(text: String) {
        ImGui.beginTooltip()
        ImGui.pushTextWrapPos(ImGui.getFontSize() * WRAP_EM)
        ImGui.textUnformatted(text)
        ImGui.popTextWrapPos()
        ImGui.endTooltip()
    }

    fun keyFor(labelKey: String): String = labelKey + SUFFIX

    fun showIfPresent(strings: StringManager, tooltipKey: String) {
        if (shows(PROPERTY_KIND) && ImGui.isItemHovered() && strings.hasString(tooltipKey)) {
            wrapped(strings.getString(tooltipKey))
        }
    }

    fun show(strings: StringManager, tooltipKey: String, shortcut: EditorShortcut? = null) {
        if (shows(Kind.HELP) && ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) {
            wrapped(withShortcut(strings, strings.getString(tooltipKey), shortcut))
        }
    }

    fun text(text: String) {
        if (shows(Kind.HELP) && ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) wrapped(text)
    }

    fun always(text: String) {
        if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) wrapped(text)
    }

    fun set(kind: Kind, text: String): Boolean {
        if (!shows(kind)) return false
        wrapped(text)
        return true
    }

    fun withShortcut(strings: StringManager, text: String, shortcut: EditorShortcut?): String =
        if (shortcut == null) text else "$text\n${strings.getString("tooltip.shortcut", shortcut.display())}"
}

fun StringManager.tipped(clicked: Boolean, labelKey: String, shortcut: EditorShortcut? = null): Boolean {
    UiProbe.item(labelKey, getString(labelKey))
    Tooltips.show(this, Tooltips.keyFor(labelKey), shortcut)
    return clicked
}

fun StringManager.tippedWith(clicked: Boolean, tooltipKey: String, shortcut: EditorShortcut? = null): Boolean {
    UiProbe.item(tooltipKey, getString(tooltipKey))
    Tooltips.show(this, tooltipKey, shortcut)
    return clicked
}
