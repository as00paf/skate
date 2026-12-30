package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiKeyTrace
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiMouseButton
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
        PRIMARY,
        DANGER,
    }

    val isMain: Boolean get() = role == Role.PRIMARY || role == Role.DANGER
}

private fun itemWasActiveLastFrame(): Boolean {
    val storage = ImGui.getStateStorage()
    val id = ImGui.getID("##footer_item_active")
    return storage.getBool(id).also { storage.setBool(id, ImGui.isAnyItemActive()) }
}

object DialogFooter {
    private const val MIN_BUTTON_WIDTH = 96f

    fun order(buttons: List<FooterButton>): List<FooterButton> = buttons.sortedBy { it.role.ordinal }

    fun height(frameHeightWithSpacing: Float, itemSpacingY: Float): Float =
        frameHeightWithSpacing + itemSpacingY * 4f + 1f

    fun height(): Float = height(ImGui.getFrameHeightWithSpacing(), ImGui.getStyle().itemSpacingY)

    fun escapeTarget(buttons: List<FooterButton>): FooterButton? =
        buttons.firstOrNull { it.role == FooterButton.Role.CANCEL } ?: buttons.singleOrNull { it.closes }

    fun closeTarget(buttons: List<FooterButton>): FooterButton? = escapeTarget(buttons)?.takeIf { it.enabled }

    fun enterTarget(buttons: List<FooterButton>): FooterButton? = buttons.lastOrNull { it.isMain && it.enabled }

    fun render(
        strings: StringManager,
        buttons: List<FooterButton>,
        enterStaysInField: Boolean = false,
    ): FooterButton? {
        val takesKeys = hadFocusBeforeThisFrame()
        val fieldHadEnter = itemWasActiveLastFrame() && enterStaysInField
        val takesClick = clickBeganInThisWindow()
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
            if (drawButton(strings, button, widths[i], takesClick)) clicked = button
        }

        if (clicked == null && takesKeys) {
            clicked = when {
                ImGui.isKeyPressed(ImGuiKey.Escape, false) -> escapeTarget(buttons)
                fieldHadEnter || ImGui.isAnyItemActive() -> null
                ImGui.isKeyPressed(ImGuiKey.Enter, false) -> enterTarget(buttons)
                else -> null
            }
            if (clicked != null) UiKeyTrace.shortcutFired()
        }
        clicked?.takeIf { it.enabled }?.onClick?.invoke()
        return clicked?.takeIf { it.enabled }
    }

    private fun hadFocusBeforeThisFrame(): Boolean {
        val ownWindows = ImGuiFocusedFlags.RootAndChildWindows or ImGuiFocusedFlags.NoPopupHierarchy
        if (!ImGui.isWindowFocused(ownWindows)) return false
        val storage = ImGui.getStateStorage()
        val id = ImGui.getID("##footer_focused_frame")
        val hadFocus = storage.getInt(id, -1) == ImGui.getFrameCount() - 1
        storage.setInt(id, ImGui.getFrameCount())
        return hadFocus && !ImGui.isWindowAppearing()
    }

    private fun clickBeganInThisWindow(): Boolean {
        val storage = ImGui.getStateStorage()
        val id = ImGui.getID("##footer_own_click")
        val clicks = ImGui.getMouseClickedCount(ImGuiMouseButton.Left)
        when {
            ImGui.isWindowAppearing() -> storage.setBool(id, false)
            clicks == 1 -> storage.setBool(id, true)
        }
        return clicks < 2 || storage.getBool(id)
    }

    private fun drawButton(strings: StringManager, button: FooterButton, width: Float, takesClick: Boolean): Boolean {
        val colors = when (button.role) {
            FooterButton.Role.PRIMARY -> ImGui.getStyle().getColor(ImGuiCol.ButtonActive)
            FooterButton.Role.DANGER -> DANGER
            else -> null
        }
        colors?.let { ImGui.pushStyleColor(ImGuiCol.Button, it.x, it.y, it.z, it.w) }
        ImGui.beginDisabled(!button.enabled || !takesClick)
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

    protected abstract val titleKey: String

    protected abstract fun content()

    protected abstract fun buttons(): List<FooterButton>

    protected open val helpWindow: EditorWindow? = null

    private var showHelp = false

    protected open val wantsOpen: Boolean get() = false

    protected open val priority: Int = 0

    fun open() {
        requested = true
    }

    fun render() {
        if (!ModalPriority.admits(this, priority, wantsOpen)) return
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
        val onClose = closeTarget?.takeIf { ImGui.isPopupOpen(title) }?.let { { pressClose(); Unit } }
        if (!ModalPopup.begin(title, flags, onClose)) return
        helpWindow?.let {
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

    internal fun closeTarget(): FooterButton? = DialogFooter.closeTarget(buttons())

    internal fun pressClose(): Boolean {
        val target = closeTarget() ?: return false
        target.onClick()
        return true
    }

    private companion object {
        const val INLINE_HELP_HEIGHT = 260f
    }
}

object ModalPopup {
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

object ModalPriority {
    const val UNSAVED = 1
    const val CONFLICT = 2
    const val ERROR = 3
    const val LOADING = 4

    private var holder: EditorModal? = null
    private var held = 0

    fun admits(modal: EditorModal, priority: Int, wantsOpen: Boolean): Boolean {
        if (wantsOpen && priority > held) {
            holder = modal
            held = priority
        } else if (!wantsOpen && holder === modal) {
            reset()
        }
        return holder == null || holder === modal
    }

    fun reset() {
        holder = null
        held = 0
    }
}
