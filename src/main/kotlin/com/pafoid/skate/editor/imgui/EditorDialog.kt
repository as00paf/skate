package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiWindowFlags

abstract class EditorDialog(
    name: String,
    private val stringManager: StringManager,
    private val defaultWidth: Float = 520f,
    private val defaultHeight: Float = 600f,
) : EditorWindow(name) {

    protected abstract fun content()

    protected open fun footerButtons(): List<FooterButton> = listOf(FooterButton("btn.close", FooterButton.Role.CANCEL))

    protected open val enterStaysInField: Boolean get() = false

    final override val isDialog: Boolean get() = true

    fun open() = bringToFront()

    fun close() = isOpen.set(false)

    fun toggle() = if (isOpen.get()) close() else open()

    final override fun imgui() {
        ImGui.setNextWindowSize(defaultWidth, defaultHeight, ImGuiCond.FirstUseEver)
        val viewport = ImGui.getMainViewport()
        ImGui.setNextWindowPos(
            viewport.workPosX + viewport.workSizeX / 2f, viewport.workPosY + viewport.workSizeY / 2f,
            ImGuiCond.FirstUseEver, 0.5f, 0.5f,
        )
        if (beginWindow(stringManager, ImGuiWindowFlags.NoDocking or ImGuiWindowFlags.NoCollapse)) {
            header(stringManager)
            content()
            if (DialogFooter.render(stringManager, footerButtons(), enterStaysInField)?.closes == true) close()
        }
        ImGui.end()
    }
}
