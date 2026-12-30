package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.data.UiConstants.STATUS_BAR_HEIGHT
import com.pafoid.skate.editor.scripting.code.CodeStatusText
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.assetBrowser.TileName
import com.pafoid.skate.editor.ui.windows.debug.ConsoleCounts
import com.pafoid.skate.editor.ui.windows.vcs.BranchStatusButton
import com.pafoid.skate.editor.ui.windows.vcs.VcsModals
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiWindowFlags

class EditorStatusBar(
    engine: Engine,
    private val branchButton: BranchStatusButton? = null,
    private val vcsModals: VcsModals? = null,
) {
    private val stringManager = engine.stringManager
    private val sceneManager = engine.sceneManager
    private var scripting: ScriptingSystem? = null
    private val compileStatus = ScriptCompileStatus(
        compiling = {
            val system = scripting ?: engine.systemManager.getSystem<ScriptingSystem>().also { scripting = it }
            system?.isCompiling == true
        },
        label = stringManager::getString,
    )

    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    private var codeStatus: CodeStatusText? = null

    init {
        eventSystem.subscribe<CodeEvent.StateChanged> { codeStatus = CodeStatusText.of(it.state) }
    }

    fun render() {
        branchButton?.update()
        val currentScene = sceneManager.currentScene
        val viewport = ImGui.getMainViewport()
        ImGui.setNextWindowPos(
            viewport.workPosX,
            viewport.workPosY + viewport.workSizeY - STATUS_BAR_HEIGHT,
            ImGuiCond.Always
        )
        ImGui.setNextWindowSize(viewport.workSizeX, STATUS_BAR_HEIGHT, ImGuiCond.Always)
        ImGui.setNextWindowViewport(viewport.id)

        val windowFlags = ImGuiWindowFlags.NoDecoration or
                ImGuiWindowFlags.NoDocking or
                ImGuiWindowFlags.NoSavedSettings or
                ImGuiWindowFlags.NoFocusOnAppearing or
                ImGuiWindowFlags.NoNav

        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, 6f)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f)

        if (ImGui.begin("##StatusBar", windowFlags)) {
            val fps = ImGui.getIO().framerate
            ImGui.text(stringManager.getString("lbl.status_bar.fps").format(fps))

            ImGui.sameLine()
            ImGui.textDisabled(" | ")
            ImGui.sameLine()

            val rt = Runtime.getRuntime()
            val usedMB = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
            val totalMB = rt.totalMemory() / (1024 * 1024)
            ImGui.text(stringManager.getString("lbl.status_bar.memory").format(usedMB, totalMB))

            maximizedStatus()

            compileStatus.text()?.let { compiling ->
                ImGui.sameLine()
                ImGui.textDisabled(" | ")
                ImGui.sameLine()
                ImGui.textColored(0.95f, 0.8f, 0.35f, 1f, compiling)
            }

            codeStatus?.let { codeStatus(it) }
            consoleErrors()

            val sceneName = currentScene?.name ?: stringManager.getString("lbl.status_bar.no_scene")
            val sceneText = stringManager.getString("lbl.status_bar.scene").format(sceneName)
            val textSize = ImGui.calcTextSize(sceneText)
            val windowWidth = ImGui.getWindowWidth()
            val buttonWidth = branchButton?.width() ?: 0f
            val gap = if (buttonWidth > 0f) ImGui.getStyle().itemSpacingX * 2f else 0f
            val sceneX = windowWidth - textSize.x - buttonWidth - gap - 16f

            EditorToast.current()?.let { message(it, sceneX) }

            ImGui.sameLine(sceneX)
            ImGui.text(sceneText)
            UiProbe.item("lbl.status_bar.scene", sceneText)
            if (buttonWidth > 0f) {
                ImGui.sameLine(windowWidth - buttonWidth - 16f)
                branchButton?.render()
            }
        }
        ImGui.end()

        ImGui.popStyleVar(3)
        vcsModals?.render()
    }

    private fun message(notice: String, endX: Float) {
        ImGui.sameLine()
        ImGui.textDisabled(" | ")
        ImGui.sameLine()
        val line = notice.replace(LINE_BREAKS, " ")
        val free = endX - ImGui.getCursorPosX() - ImGui.getStyle().itemSpacingX * 2f
        val shown = TileName.middleEllipsis(line, free) { ImGui.calcTextSize(it).x }
        if (EditorToast.isError) {
            MImGui.coloredText(shown, 1f, 0.4f, 0.4f)
        } else {
            MImGui.coloredText(shown, 0.55f, 0.85f, 0.55f)
        }
        UiProbe.item("status_bar.message", shown)
        if (shown != notice) Tooltips.always(notice)
    }

    private fun consoleErrors() {
        if (ToolWindowStates.inFront(CONSOLE_WINDOW)) return
        val errors = ConsoleCounts.errors(logger.logs)
        if (errors == 0) return
        ImGui.sameLine()
        ImGui.textDisabled(" | ")
        ImGui.sameLine()
        ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f)
        val text = stringManager.getString("lbl.status_bar.console.errors", errors)
        val clicked = ImGui.smallButton("${Icons.LIST} $text###status_console")
        ImGui.popStyleColor()
        if (stringManager.tippedWith(clicked, "lbl.status_bar.console.errors.tooltip")) {
            EditorViews.windows.show(CONSOLE_WINDOW)
        }
    }

    private fun codeStatus(status: CodeStatusText) {
        ImGui.sameLine()
        ImGui.textDisabled(" | ")
        ImGui.sameLine()
        val text = "${Icons.FILE_CODE} " + stringManager.getString(status.key, status.count)
        when {
            status.error -> {
                ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f)
                val clicked = ImGui.smallButton("$text###status_code")
                ImGui.popStyleColor()
                if (stringManager.tippedWith(clicked, "lbl.status_bar.code.errors.tooltip")) {
                    EditorViews.windows.show(CONSOLE_WINDOW)
                    EditorViews.console.showCodeErrors()
                }
            }
            status.key == CodeStatusText.COMPILING -> ImGui.textColored(0.95f, 0.8f, 0.35f, 1f, text)
            else -> {
                ImGui.textDisabled(text)
                Tooltips.showIfPresent(stringManager, "lbl.status_bar.code.ready.tooltip")
            }
        }
    }

    private fun maximizedStatus() {
        val window = MaximizeSession.model?.window ?: return
        ImGui.sameLine()
        ImGui.textDisabled(" | ")
        ImGui.sameLine()
        ImGui.text("${Icons.WINDOW_MAXIMIZE} " + stringManager.getString("lbl.status_bar.maximized", stringManager.getString(window)))
        ImGui.sameLine()
        val label = "${Icons.WINDOW_RESTORE} ${stringManager.getString("btn.status_bar.restore")}##status_restore"
        if (stringManager.tipped(ImGui.smallButton(label), "btn.status_bar.restore", EditorShortcuts.MAXIMIZE_WINDOW)) {
            MaximizeSession.requestRestore()
        }
    }
}

private const val CONSOLE_WINDOW = "window.console"
private val LINE_BREAKS = Regex("\\s*\\R\\s*")
