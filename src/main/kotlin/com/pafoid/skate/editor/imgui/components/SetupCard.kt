package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiTreeNodeFlags

internal object SetupCard {

    class Choice(val key: String, val enabled: Boolean = true, val run: () -> Unit)

    data class Keys(val title: String, val what: String, val hint: String) {
        constructor(prefix: String) : this("$prefix.title", "$prefix.what", "$prefix.hint")
    }

    const val DOCS_KEY = "setup.card.docs"
    const val ADVANCED_KEY = "setup.card.advanced"

    internal var expandAll = false

    internal var openHelp: (String) -> Unit = { HelpRouter.open(it) }

    fun draw(
        strings: StringManager,
        prefix: String,
        helpTopic: String?,
        choices: List<Choice>,
        extra: () -> Unit = {},
    ) {
        val keys = Keys(prefix)
        sectionHeader(strings.getString(keys.title))
        whatIsThis(strings, keys.what)
        wrappedHint(strings.getString(keys.hint))
        choiceRow(strings, choices)
        extra()
        if (helpTopic != null) docsLink(strings, helpTopic)
        ImGui.spacing()
    }

    fun whatIsThis(strings: StringManager, key: String) {
        MImGui.wrappedText("${Icons.INFO} ${strings.getString(key)}")
    }

    fun docsLink(strings: StringManager, topic: String) {
        val label = "${Icons.BOOK} ${strings.getString(DOCS_KEY)}##setup_docs"
        if (strings.tippedWith(MImGui.fitButton(label), "$DOCS_KEY${Tooltips.SUFFIX}")) openHelp(topic)
    }

    fun choiceRow(strings: StringManager, choices: List<Choice>) {
        val right = ImGui.getCursorScreenPosX() + ImGui.getContentRegionAvailX()
        choices.forEachIndexed { i, choice ->
            val label = strings.label(choice.key)
            val next = ImGui.getItemRectMaxX() + ImGui.getStyle().itemSpacingX
            if (i > 0 && !wraps(next, MImGui.buttonWidth(label), right)) ImGui.sameLine()
            ImGui.beginDisabled(!choice.enabled)
            if (strings.tipped(MImGui.fitButton(label), choice.key)) choice.run()
            ImGui.endDisabled()
        }
    }

    fun wraps(x: Float, width: Float, right: Float): Boolean = x + width > right

    fun advanced(
        strings: StringManager,
        id: String,
        labelKey: String = ADVANCED_KEY,
        forceOpen: Boolean = expandAll,
        body: () -> Unit,
    ) {
        if (forceOpen) ImGui.setNextItemOpen(true)
        val open = MImGui.treeHeader(strings.getString(labelKey), "advanced_$id", ImGuiTreeNodeFlags.None)
        Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
        if (!open) return
        body()
        ImGui.treePop()
    }
}
