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

/**
 * The guided entry of a complex component ("simple first, everything still there"): an empty-state
 * card that says what the component is, what to do next and offers its presets as buttons, then a link to its help
 * article; the raw fields go under a folded [advanced] section.
 *
 * A card reads its text from keys under one prefix ([Keys]): `<prefix>.title`, `<prefix>.what` (the "What is this?"
 * line) and `<prefix>.hint` (what to do next). Each [Choice] is a button with its own label and `.tooltip` key.
 */
internal object SetupCard {

    /** One preset or action button; [run] publishes the event or edits the component (one undo step either way). */
    class Choice(val key: String, val enabled: Boolean = true, val run: () -> Unit)

    data class Keys(val title: String, val what: String, val hint: String) {
        constructor(prefix: String) : this("$prefix.title", "$prefix.what", "$prefix.hint")
    }

    const val DOCS_KEY = "setup.card.docs"
    const val ADVANCED_KEY = "setup.card.advanced"

    /** Opens every [advanced] fold, so a headless render test reaches the raw fields. */
    internal var expandAll = false

    /** The help article a card's docs link opens; replaced in tests. */
    internal var openHelp: (String) -> Unit = { HelpRouter.open(it) }

    /**
     * The card: title, "What is this?" line, next-step hint, the [choices] as wrapping buttons, then [extra] (a picker
     * or a drop hint) and the docs link when the component has a [helpTopic].
     */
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

    /** "What is this? …": the info icon and the component's one-line explanation, wrapped to the dock. */
    fun whatIsThis(strings: StringManager, key: String) {
        MImGui.wrappedText("${Icons.INFO} ${strings.getString(key)}")
    }

    /** The help article link: a button (narrowed to the dock when it must) that opens [topic] in the Help window. */
    fun docsLink(strings: StringManager, topic: String) {
        val label = "${Icons.BOOK} ${strings.getString(DOCS_KEY)}##setup_docs"
        if (strings.tippedWith(MImGui.fitButton(label), "$DOCS_KEY${Tooltips.SUFFIX}")) openHelp(topic)
    }

    /** Buttons side by side while they fit the dock, else wrapped to the next line; a disabled choice stays visible. */
    fun choiceRow(strings: StringManager, choices: List<Choice>) {
        val right = ImGui.getCursorScreenPosX() + ImGui.getContentRegionAvailX()
        choices.forEachIndexed { i, choice ->
            val label = strings.label(choice.key)
            // Decided before SameLine: a SameLine then NewLine at the edge would widen the window by the item spacing
            val next = ImGui.getItemRectMaxX() + ImGui.getStyle().itemSpacingX
            if (i > 0 && !wraps(next, MImGui.buttonWidth(label), right)) ImGui.sameLine()
            ImGui.beginDisabled(!choice.enabled)
            if (strings.tipped(MImGui.fitButton(label), choice.key)) choice.run()
            ImGui.endDisabled()
        }
    }

    /** True when a button [width] wide, drawn at [x], would pass the dock's [right] edge: it goes to the next line. */
    fun wraps(x: Float, width: Float, right: Float): Boolean = x + width > right

    /**
     * The raw fields, folded: all there and undoable, out of the way of a first setup. [id] keeps the fold's open state
     * per component type; [forceOpen] opens it (headless render tests).
     */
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
