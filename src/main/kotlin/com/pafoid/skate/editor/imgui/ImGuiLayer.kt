package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.automation.EditorScript
import com.pafoid.skate.editor.automation.ImGuiUiInput
import com.pafoid.skate.editor.automation.ScriptableImGuiGlfw
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.automation.UiScriptRunner
import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.data.UiConstants
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorPaths
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.windows.viewport.ViewportImageLayout
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.WindowController
import imgui.ImVec2
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiConfigFlags
import imgui.flag.ImGuiDir
import imgui.flag.ImGuiDockNodeFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiWindowFlags
import imgui.gl3.ImGuiImplGl3
import imgui.internal.ImGui
import imgui.internal.ImGui.begin
import imgui.internal.ImGui.createContext
import imgui.internal.ImGui.destroyContext
import imgui.internal.ImGui.dockBuilderAddNode
import imgui.internal.ImGui.dockBuilderFinish
import imgui.internal.ImGui.dockBuilderRemoveNode
import imgui.internal.ImGui.dockBuilderSetNodeSize
import imgui.internal.ImGui.dockBuilderSplitNode
import imgui.internal.ImGui.dockSpace
import imgui.internal.ImGui.end
import imgui.internal.ImGui.getContentRegionAvail
import imgui.internal.ImGui.getDrawData
import imgui.internal.ImGui.getID
import imgui.internal.ImGui.getIO
import imgui.internal.ImGui.getMainViewport
import imgui.internal.ImGui.image
import imgui.internal.ImGui.newFrame
import imgui.internal.ImGui.popStyleVar
import imgui.internal.ImGui.pushStyleVar
import imgui.internal.ImGui.render
import imgui.internal.ImGui.renderPlatformWindowsDefault
import imgui.internal.ImGui.setNextWindowPos
import imgui.internal.ImGui.setNextWindowSize
import imgui.internal.ImGui.setNextWindowViewport
import imgui.internal.ImGui.updatePlatformWindows
import imgui.type.ImBoolean
import imgui.type.ImInt
import org.lwjgl.glfw.GLFW
import java.io.File

class ImGuiLayer(
    private val engine: Engine,
    editor: Editor,
    projectManager: ProjectManager,
) {
    private val stringManager = engine.stringManager
    private val settingsManager = editor.settingsManager
    private val closeGuard = editor.closeGuard

    private val unsavedAssetsModal = UnsavedAssetsModal(engine.stringManager, closeGuard)
    private val logger = engine.logger
    private val eventSystem = engine.eventSystem
    private val renderer = engine.renderer
    private val inputProvider = engine.inputProvider

    // The real mouse and keys are ignored while a UI script drives the editor.
    private val imGuiGlfw = ScriptableImGuiGlfw { script != null }
    private var script: UiScriptRunner? = null
    private var glfwWindow = 0L
    private val imGuiGl3 = ImGuiImplGl3()
    private val glslVersion = "#version 330"

    private val tempVec2 = ImVec2()

    val fullScreen = ViewportFullScreen()
    var isViewportMaximized: Boolean
        get() = fullScreen.on
        set(value) {
            fullScreen.on = value
        }

    private var layoutInitialized = false
    private var forceLayoutRebuild = false

    private val layoutStore = EditorLayoutStore(
        EditorPaths.file(EditorPaths.IMGUI_INI), EditorPaths.file(EditorPaths.OPEN_WINDOWS_FILE),
        EditorPaths.file(EditorPaths.TOOL_BARS_FILE),
    )

    private val windowRegistry = WindowRegistry(engine, editor, projectManager)
    private val windowManager = WindowManager(stringManager, windowRegistry, engine.eventSystem)

    // Maximize; its layout changes run at safe points of the frame.
    private val maximize = MaximizeDriver(
        windowOf = { windowRegistry.getWindow(it) },
        titleOf = { window, id -> window.title(stringManager, id = id) },
        saveLayout = { saveLayout() },
        setAutosave = { on -> getIO().iniFilename = if (on) layoutStore.iniFile.path else null },
    )

    // The tool window bars on the left and right.
    private val toolBars = ToolWindowBarsController(
        windowOf = { windowRegistry.getWindow(it) },
        load = { layoutStore.loadToolBars() },
        save = { layoutStore.saveToolBars(it) },
        show = { eventSystem.publish(WindowAction.Show(it)) },
        focus = { maximize.focus(it) },
    )
    private val toolBarView = ToolWindowBarView(stringManager, toolBars) { windowRegistry.getWindow(it) }

    fun init(windowController: WindowController) {
        createContext()
        // Only the editor has an ImGui context; engine input asks through these hooks.
        ImGuiCaptureHooks.install(inputProvider, { getIO().wantCaptureKeyboard }, { getIO().wantCaptureMouse })

        with(getIO()) {
            iniFilename = layoutStore.iniFile.path
            backendPlatformName = "imgui_java_impl_glfw"
            addConfigFlags(ImGuiConfigFlags.DockingEnable or ImGuiConfigFlags.ViewportsEnable)
            val fontsByteArray =
                this.javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)?.readAllBytes()
            fontsByteArray?.let { loadFonts(it) }
        }

        glfwWindow = windowController.glfwWindow
        imGuiGlfw.init(windowController.glfwWindow, true)
        imGuiGl3.init(glslVersion)

        loadThemes()
        MImGui.strings = stringManager

        layoutStore.removeDockIds(windowRegistry.windows.filterIsInstance<EditorDialog>().map { it.name })
        windowManager.init()
        eventSystem.subscribe<WindowAction.ResetLayout> { resetLayout() }
        MaximizeSession.model = maximize.model
        MaximizeSession.defaultMode = { settingsManager.editorSettings.maximizeMode }
        eventSystem.subscribe<WindowAction.ToggleMaximizeFocused> { toggleMaximizeFocused() }
        // F1 opens the focused window's article, or the Help window's start page when none had focus.
        eventSystem.subscribe<WindowAction.HelpForFocused> {
            EditorWindow.lastFocused?.let { windowRegistry.getWindow(it) }?.openHelp()
                ?: windowRegistry.helpWindow.isOpen.set(true)
        }
        eventSystem.subscribe<WindowAction.RestoreMaximized> { MaximizeSession.requestRestore() }
        eventSystem.subscribe<WindowAction.ToggleToolWindow> { toolBars.toggle(it.name) }
        eventSystem.subscribe<WindowAction.Show> { event ->
            if (windowRegistry.getWindow(event.name)?.isDialog == false) maximize.model.onWindowShown(event.name)
        }
        windowController.onToggleMaximize = { maximized -> windowRegistry.menuBar.setMaximized(maximized) }
        // File > Quit, the title bar's close button and the OS close (Alt+F4) ask about unsaved assets first.
        eventSystem.subscribe<EditorEvent.Exit> { closeGuard.request(CloseTarget.EDITOR) { windowController.close() } }
        GLFW.glfwSetWindowCloseCallback(windowController.glfwWindow) { handle ->
            if (closeGuard.unsaved().isNotEmpty()) {
                GLFW.glfwSetWindowShouldClose(handle, false)
                closeGuard.request(CloseTarget.EDITOR) { windowController.close() }
            }
        }
        eventSystem.subscribe<EditorEvent.Minimize> { windowController.minimize() }
        eventSystem.subscribe<EditorEvent.ToggleMaximize> { windowController.toggleMaximize() }
    }

    /** Reopens the saved windows after a project opens; false when the editor should show the default windows. */
    fun restoreWindowState(): Boolean {
        val restorable = windowRegistry.dockableWindows.map { it.name }
        val open = EditorLayoutStore.windowsToRestore(layoutStore.loadOpenWindows(), restorable) ?: return false
        windowRegistry.windows.forEach { it.isOpen.set(it !is EditorDialog && it.name in open) }
        return true
    }

    private fun saveLayout(ini: String? = null) {
        if (ini == null) ImGui.saveIniSettingsToDisk(layoutStore.iniFile.path) else layoutStore.iniFile.writeText(ini)
        layoutStore.saveOpenWindows(windowRegistry.dockableWindows.filter { it.isOpen.get() }.map { it.name })
        layoutStore.saveToolBars(toolBars.encode())
    }

    private fun resetLayout() {
        // The maximize state is dropped, not restored: the layout is replaced anyway.
        maximize.onResetLayout()
        layoutStore.clear()
        toolBars.reset() // Buttons back to their default sections
        windowRegistry.showDefaultWindows()
        forceLayoutRebuild = true
        layoutInitialized = false
    }

    private fun setupLayout(dockspaceId: Int) {
        if (layoutInitialized) return
        layoutInitialized = true

        if (!forceLayoutRebuild && layoutStore.hasSavedDockLayout()) return
        forceLayoutRebuild = false

        dockBuilderRemoveNode(dockspaceId)
        dockBuilderAddNode(dockspaceId, ImGuiDockNodeFlags.PassthruCentralNode)
        dockBuilderSetNodeSize(dockspaceId, getMainViewport().sizeX, getMainViewport().sizeY)

        val mainBodyId = ImInt(0)
        val leftId = dockBuilderSplitNode(dockspaceId, ImGuiDir.Left, DefaultDockLayout.LEFT_RATIO, null, mainBodyId)
        val rightId = dockBuilderSplitNode(mainBodyId.get(), ImGuiDir.Right, DefaultDockLayout.RIGHT_RATIO, null, mainBodyId)
        val rightTopId = ImInt(0)
        val rightLowerId =
            dockBuilderSplitNode(rightId, ImGuiDir.Down, DefaultDockLayout.RIGHT_LOWER_RATIO, null, rightTopId)
        val bottomId = dockBuilderSplitNode(mainBodyId.get(), ImGuiDir.Down, DefaultDockLayout.BOTTOM_RATIO, null, mainBodyId)

        // The viewport's node shows a tab bar only when another window is docked over it.
        DockLayoutFlags.applyCentral(ImGui.dockBuilderGetNode(mainBodyId.get()))

        windowManager.dockWindows(mainBodyId, leftId, rightTopId.get(), rightLowerId, bottomId)

        dockBuilderFinish(dockspaceId)
    }

    fun update(dt: Float) {
        maximize.beforeFrame()

        startFrame()

        if (isViewportMaximized) {
            setNextWindowPos(getMainViewport().workPosX, getMainViewport().workPosY, ImGuiCond.Always)
            setNextWindowSize(getMainViewport().workSizeX, getMainViewport().workSizeY, ImGuiCond.Always)
            begin(
                ImGuiIds.stable(
                    stringManager.getString("window.game_viewport.maximized", stringManager.getString("window.game_viewport")),
                    "window.game_viewport.maximized",
                ),
                ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse or ImGuiWindowFlags.NoDecoration
            )

            getContentRegionAvail(tempVec2)

            val fullscreenRect = ViewportImageLayout.fullscreenRect(
                ImGui.getCursorScreenPosX(), ImGui.getCursorScreenPosY(), tempVec2.x, tempVec2.y,
            )
            val texId = renderer.frameBuffer.getTextureId()
            image(texId.toLong(), tempVec2.x, tempVec2.y, 0f, 1f, 1f, 0f)
            engine.inputProvider.mouseListener.setViewRect(fullscreenRect)

            val margin = UiConstants.TOOLBAR_BUTTON_SPACING
            UiProbe.scope("window.game_viewport") {
                UiProbe.item(ViewportRenderer.IMAGE_KEY)
                val exitText = stringManager.getString(FullScreenButton.EXIT_LABEL_KEY)
                val exitWidth = ImGui.calcTextSize(exitText).x + ImGui.getStyle().framePaddingX * 2
                ImGui.setCursorPos(
                    ImGui.getWindowContentRegionMaxX() - exitWidth - margin,
                    ImGui.getWindowContentRegionMinY() + margin,
                )
                FullScreenButton.renderExit(stringManager, eventSystem)
                if (!engine.runtimePlaying && ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
                    eventSystem.publish(ViewportAction.ToggleFullScreen)
                }
            }

            end()
        } else {
            setupDockSpace()
        }
        // At the frame's root, so the unsaved-assets prompt also shows over F12 viewport full screen.
        unsavedAssetsModal.render()

        endFrame()
    }

    private fun loadThemes() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(EditorResources.path("themes")))
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library.errors.forEach { logger.logEditor("Theme skipped: $it", LoggerService.LogLevel.WARN) }
        ImGuiStyleManager.sync(settingsManager.editorSettings.theme)
    }

    fun startFrame() {
        // A theme switch (settings window or saved setting) applies between frames.
        ImGuiStyleManager.sync(settingsManager.editorSettings.theme)
        imGuiGlfw.newFrame()
        imGuiGl3.newFrame()
        newFrame()
    }

    /**
     * Starts the UI script at [path] (`--script`): from the next frame it drives the editor through ImGui's
     * input queue, and the real mouse and keys are ignored until it ends.
     */
    fun runScript(path: String) {
        val input = ImGuiUiInput(imGuiGlfw, inputProvider.keyListener, glfwWindow)
        script = EditorScript.load(path, input) { message, error ->
            val level = if (error) LoggerService.LogLevel.ERROR else LoggerService.LogLevel.INFO
            logger.log("${UiScriptRunner.LOG_TAG} $message", level, source = "editor", outputToConsole = true)
        }
    }

    /**
     * One frame of the running script, with the items of the frame just drawn. Runs before the editor's shortcuts read
     * the keys (the engine clears a key's press at the frame's end) and before ImGui's new frame.
     */
    fun stepScript() {
        val runner = script ?: return
        UiProbe.endFrame()
        runner.frame(getIO().deltaTime)
        if (runner.state != UiScriptRunner.State.RUNNING) {
            script = null
            UiProbe.active = false
        }
    }

    fun endFrame() {
        render()
        imGuiGl3.renderDrawData(getDrawData())

        if (getIO().hasConfigFlags(ImGuiConfigFlags.ViewportsEnable)) {
            val backupWindowPtr = GLFW.glfwGetCurrentContext()
            updatePlatformWindows()
            renderPlatformWindowsDefault()
            GLFW.glfwMakeContextCurrent(backupWindowPtr)
        }
    }

    private fun setupDockSpace() {
        var windowFlags = ImGuiWindowFlags.MenuBar or ImGuiWindowFlags.NoDocking

        val viewport = getMainViewport()
        val statusBarHeight = UiConstants.STATUS_BAR_HEIGHT

        setNextWindowPos(viewport.workPosX, viewport.workPosY, ImGuiCond.Always)
        setNextWindowSize(viewport.workSizeX, viewport.workSizeY - statusBarHeight, ImGuiCond.Always)
        setNextWindowViewport(viewport.id)

        windowFlags = windowFlags or (ImGuiWindowFlags.NoTitleBar or ImGuiWindowFlags.NoCollapse or
                ImGuiWindowFlags.NoResize or ImGuiWindowFlags.NoMove or
                ImGuiWindowFlags.NoBringToFrontOnFocus or ImGuiWindowFlags.NoNavFocus)

        pushStyleVar(ImGuiStyleVar.FramePadding, 12f, 22f)
        pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f)
        pushStyleVar(ImGuiStyleVar.WindowRounding, 0.0f)
        pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0.0f)

        // Stable ID: the dock space below is keyed on this window, so a translated title would drop the whole layout.
        begin(stringManager.label("lbl.editor_title"), ImBoolean(true), windowFlags)

        popStyleVar(4)

        // The tool window bars on the left and right, the dock space between them. The full-editor host
        // covers the dock space's area.
        val frame = ToolWindowBarView.frame(
            ImGui.getCursorScreenPosX(), ImGui.getCursorScreenPosY(), ImGui.getContentRegionAvailX(), ImGui.getContentRegionAvailY(),
            barWidth = if (settingsManager.editorSettings.showToolWindowBars) ToolWindowBarView.width() else 0f,
        )
        frame.left?.let { toolBarView.render(left = true, it.x, it.y, it.height) }
        frame.right?.let { toolBarView.render(left = false, it.x, it.y, it.height) }
        MaximizeSession.hostArea = frame.dock
        ImGui.setCursorScreenPos(frame.dock.x, frame.dock.y)
        val dockspaceId = getID("DockSpace")
        setupLayout(dockspaceId)
        // While a window fills the editor the dock nodes stay alive but are not drawn, and their windows are skipped.
        dockSpace(dockspaceId, frame.dock.width, frame.dock.height, maximize.dockSpaceFlags())
        maximize.afterDockSpace(ImGui.dockBuilderGetCentralNode(dockspaceId))

        windowManager.update()

        maximize.afterWindows(engine.runtimePlaying)

        end()
    }

    private fun toggleMaximizeFocused() {
        val target = maximize.model.window ?: MaximizeSession.focused ?: return
        if (isViewportMaximized) eventSystem.publish(ViewportAction.ToggleFullScreen)
        MaximizeSession.request(target)
    }

    fun destroy() {
        // Save the layout from before maximizing, never the temporary one.
        val held = maximize.onExit()
        if (held == null) saveLayout() else saveLayout(held)
        MaximizeSession.reset()
        imGuiGl3.shutdown()
        imGuiGlfw.shutdown()
        // Input read after this point must not touch the destroyed context.
        ImGuiCaptureHooks.reset(inputProvider)
        destroyContext()
    }
}
