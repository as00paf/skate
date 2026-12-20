package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiConfigFlags
import imgui.flag.ImGuiDir
import imgui.flag.ImGuiDockNodeFlags
import imgui.flag.ImGuiWindowFlags
import imgui.internal.ImGuiDockNode
import imgui.type.ImInt
import imgui.internal.ImGui as Internal

class HeadlessDock(
    private val zones: Map<String, DefaultDockLayout.Zone>,
    private val centralFlags: (ImGuiDockNode) -> Unit = {},
) {
    var dockspaceId = 0
        private set
    var centralId = 0
        private set

    val dockIds = HashMap<String, Int>()

    val hidden = HashSet<String>()

    var extra: () -> Unit = {}

    private var built = false

    fun create() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable)
        io.fonts.addFontDefault()
        io.fonts.build()
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
    }

    fun destroy() = ImGui.destroyContext()

    fun frame(
        dockSpaceFlags: Int = 0,
        beforeDockSpace: () -> Unit = {},
        afterDockSpace: (ImGuiDockNode) -> Unit = {},
        windows: () -> Unit = { drawWindows() },
        afterWindows: () -> Unit = {},
        dockSpaceSize: () -> Pair<Float, Float> = { 0f to 0f },
    ) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(1600f, 1000f)
        ImGui.begin(
            "Host", ImGuiWindowFlags.NoDocking or ImGuiWindowFlags.NoTitleBar or ImGuiWindowFlags.NoResize or
                ImGuiWindowFlags.NoMove or ImGuiWindowFlags.NoBringToFrontOnFocus or ImGuiWindowFlags.NoSavedSettings,
        )
        dockspaceId = ImGui.getID("DockSpace")
        beforeDockSpace()
        if (!built) build()
        val (dockWidth, dockHeight) = dockSpaceSize()
        ImGui.dockSpace(dockspaceId, dockWidth, dockHeight, dockSpaceFlags)
        val central = Internal.dockBuilderGetCentralNode(dockspaceId)
        centralId = central.id
        afterDockSpace(central)
        extra()
        windows()
        afterWindows()
        ImGui.end()
        ImGui.render()
    }

    fun central(): ImGuiDockNode = Internal.dockBuilderGetCentralNode(dockspaceId)

    fun drawWindows() {
        for (name in zones.keys) {
            if (name in hidden) continue
            ImGui.begin(name)
            dockIds[name] = ImGui.getWindowDockID()
            ImGui.text(name)
            ImGui.end()
        }
    }

    fun frames(n: Int) = repeat(n) { frame() }

    private fun build() {
        built = true
        Internal.dockBuilderRemoveNode(dockspaceId)
        Internal.dockBuilderAddNode(dockspaceId, ImGuiDockNodeFlags.PassthruCentralNode or (1 shl 10) /* DockSpace */)
        Internal.dockBuilderSetNodeSize(dockspaceId, 1600f, 1000f)
        val body = ImInt(0)
        val left = Internal.dockBuilderSplitNode(dockspaceId, ImGuiDir.Left, DefaultDockLayout.LEFT_RATIO, null, body)
        val right = Internal.dockBuilderSplitNode(body.get(), ImGuiDir.Right, DefaultDockLayout.RIGHT_RATIO, null, body)
        val rightTop = ImInt(0)
        val rightLower =
            Internal.dockBuilderSplitNode(right, ImGuiDir.Down, DefaultDockLayout.RIGHT_LOWER_RATIO, null, rightTop)
        val bottom = Internal.dockBuilderSplitNode(body.get(), ImGuiDir.Down, DefaultDockLayout.BOTTOM_RATIO, null, body)
        centralFlags(Internal.dockBuilderGetNode(body.get()))
        for ((name, zone) in zones) {
            val id = when (zone) {
                DefaultDockLayout.Zone.LEFT -> left
                DefaultDockLayout.Zone.RIGHT -> rightTop.get()
                DefaultDockLayout.Zone.RIGHT_LOWER -> rightLower
                DefaultDockLayout.Zone.BOTTOM -> bottom
                DefaultDockLayout.Zone.CENTER -> body.get()
            }
            Internal.dockBuilderDockWindow(name, id)
        }
        Internal.dockBuilderFinish(dockspaceId)
    }
}
