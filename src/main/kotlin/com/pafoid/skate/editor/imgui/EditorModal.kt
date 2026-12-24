package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean

class FooterButton(
    val labelKey: String,
    val role: Role,
    val enabled: Boolean = true,
    val closes: Boolean = true,
    val onClick: () -> Unit = {},
) {
    enum class Role {
        SECONDARY,
        CANCEL,
        APPLY,
        /** The main action, highlighted, rightmost; Enter runs it. */
        PRIMARY,
        DANGER,
    }

    val isMain: Boolean get() = role == Role.PRIMARY || role == Role.DANGER
}

/**
 * The standard footer of dialogs and modals: a separator, then right-aligned buttons in the order [Secondary…] [Cancel]
 * [Apply] [Main].
 */
object DialogFooter {
    private const val MIN_BUTTON_WIDTH = 96f

    fun order(buttons: List<FooterButton>): List<FooterButton> = buttons.sortedBy { it.role.ordinal }

    /**
     * The height [render] takes below the content: spacing, separator, spacing and one row of buttons, plus one item
     * spacing of slack so content sized to end above it never scrolls.
     */
    fun height(frameHeightWithSpacing: Float, itemSpacingY: Float): Float = frameHeightWithSpacing + itemSpacingY * 4f + 1f

    fun height(): Float = height(ImGui.getFrameHeightWithSpacing(), ImGui.getStyle().itemSpacingY)

    fun escapeTarget(buttons: List<FooterButton>): FooterButton? =
        buttons.firstOrNull { it.role == FooterButton.Role.CANCEL } ?: buttons.singleOrNull { it.closes }

    /**
     * The button the title bar's close (X) stands for: the one Escape runs, when it is enabled. Null means the dialog has
     * no X (it must be answered, or it has no buttons, like the loading screen).
     */
    fun closeTarget(buttons: List<FooterButton>): FooterButton? = escapeTarget(buttons)?.takeIf { it.enabled }

    fun enterTarget(buttons: List<FooterButton>): FooterButton? = buttons.lastOrNull { it.isMain && it.enabled }

    fun render(strings: StringManager, buttons: List<FooterButton>): FooterButton? {
        ImGui.spacing()
        ImGui.separator()
        ImGui.spacing()
        val ordered = order(buttons)
        val style = ImGui.getStyle()
        val widths = ordered.map {
            maxOf(MIN_BUTTON_WIDTH, ImGui.calcTextSize(strings.getString(it.labelKey)).x + style.framePaddingX * 2)
        }
        val total = widths.sum() + style.itemSpacingX * (ordered.size - 1).coerceAtLeast(0)
        ImGui.setCursorPosX(ImGui.getCursorPosX() + (ImGui.getContentRegionAvailX() - total).coerceAtLeast(0f))

        var clicked: FooterButton? = null
        ordered.forEachIndexed { i, button ->
            if (i > 0) ImGui.sameLine()
            if (drawButton(strings, button, widths[i])) clicked = button
        }

        if (clicked == null && ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
            clicked = when {
                ImGui.isKeyPressed(ImGuiKey.Escape) -> escapeTarget(buttons)
                ImGui.isKeyPressed(ImGuiKey.Enter) && !ImGui.isAnyItemActive() -> enterTarget(buttons)
                else -> null
            }
        }
        clicked?.takeIf { it.enabled }?.onClick?.invoke()
        return clicked?.takeIf { it.enabled }
    }

    private fun drawButton(strings: StringManager, button: FooterButton, width: Float): Boolean {
        val colors = when (button.role) {
            FooterButton.Role.PRIMARY -> ImGui.getStyle().getColor(ImGuiCol.ButtonActive)
            FooterButton.Role.DANGER -> DANGER
            else -> null
        }
        colors?.let { ImGui.pushStyleColor(ImGuiCol.Button, it.x, it.y, it.z, it.w) }
        ImGui.beginDisabled(!button.enabled)
        val pressed = ImGui.button(strings.label(button.labelKey), width, 0f)
        if (strings.hasString(Tooltips.keyFor(button.labelKey))) Tooltips.text(strings.getString(Tooltips.keyFor(button.labelKey)))
        UiProbe.item(button.labelKey, strings.getString(button.labelKey))
        ImGui.endDisabled()
        colors?.let { ImGui.popStyleColor() }
        return pressed
    }

    private val DANGER = imgui.ImVec4(0.70f, 0.16f, 0.18f, 1f)
}

abstract class EditorModal(
    protected val strings: StringManager,
    private val icon: String? = null,
    private val minWidth: Float = 360f,
) {
    private var requested = false

    /** The title's string key; also the modal's stable ImGui ID. */
    protected abstract val titleKey: String

    protected abstract fun content()

    protected abstract fun buttons(): List<FooterButton>

    /**
     * The registered window this modal stands for (a modal host such as New Project), whose article the modal's `?`
     * shows.
     */
    protected open val helpWindow: EditorWindow? = null

    private var showHelp = false

    /** True while the modal must stay up whether or not [open] was called. */
    protected open val wantsOpen: Boolean get() = false

    fun open() {
        requested = true
    }

    fun render() {
        // ImGui keeps one modal per level, so a second root modal opened each frame would close this one.
        val over = ModalPriority.holder
        if (over != null && over !== this) return
        val key = titleKey
        val title = ImGuiIds.stable((icon?.let { "$it " } ?: "") + strings.getString(key), key)
        if ((requested || wantsOpen) && !ImGui.isPopupOpen(title)) ImGui.openPopup(title)
        requested = false
        val viewport = ImGui.getMainViewport()
        ImGui.setNextWindowPos(
            viewport.workPosX + viewport.workSizeX / 2f, viewport.workPosY + viewport.workSizeY / 2f,
            ImGuiCond.Appearing, 0.5f, 0.5f,
        )
        ImGui.setNextWindowSizeConstraints(minWidth, 0f, 720f, 600f)
        val closeTarget = closeTarget()
        val flags = ImGuiWindowFlags.AlwaysAutoResize or ImGuiWindowFlags.NoSavedSettings
        if (!ModalPopup.begin(title, flags, closeTarget?.let { { pressClose() } })) return
        helpWindow?.let {
            // The `?` sits in the modal's title bar, left of the close (X) button when there is one.
            if (WindowHeader.titleBar(strings, null, closeButton = closeTarget != null, onHelp = {})) showHelp = !showHelp
            if (showHelp) {
                ImGui.beginChild("##modal_help", 0f, INLINE_HELP_HEIGHT, true)
                HelpRouter.renderInline(it.helpId)
                ImGui.endChild()
            }
        }
        val clicked = UiProbe.scope(key, strings.getString(key)) {
            content()
            DialogFooter.render(strings, buttons())
        }
        if (clicked?.closes == true) ImGui.closeCurrentPopup()
        ImGui.endPopup()
    }

    /** The button the title bar's X runs, or null when the modal shows no X. */
    internal fun closeTarget(): FooterButton? = DialogFooter.closeTarget(buttons())

    /** What the X does: the same as the [closeTarget] button (Cancel), so closing never applies anything. */
    internal fun pressClose(): Boolean {
        val target = closeTarget() ?: return false
        target.onClick()
        return true
    }

    private companion object {
        const val INLINE_HELP_HEIGHT = 260f
    }
}

/** Opens a modal popup with a close (X) button in its title bar when [onClose] is given. */
object ModalPopup {
    /**
     * [ImGui.beginPopupModal] with an X: pressing it closes the popup and runs [onClose] (which should do what the
     * dialog's Cancel does). Returns whether the popup is showing; call `endPopup` only when true.
     */
    fun begin(title: String, flags: Int, onClose: (() -> Unit)?): Boolean {
        val open = ImBoolean(true)
        val shown = ImGui.beginPopupModal(title, if (onClose == null) null else open, flags)
        if (onClose != null && !open.get()) onClose()
        if (shown) {
            UiProbe.modal(title.substringAfter(ImGuiIds.STABLE))
            UiProbe.window(title.substringAfter(ImGuiIds.STABLE))
        }
        return shown
    }
}

/** The modal that stands over every other while it shows: the loading screen. */
object ModalPriority {
    var holder: EditorModal? = null
}
