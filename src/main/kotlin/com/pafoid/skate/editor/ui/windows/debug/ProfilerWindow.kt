package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.EngineStats
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.type.ImBoolean
import java.lang.management.ManagementFactory
import java.lang.management.ThreadMXBean
import java.util.Locale

class ProfilerWindow(private val stringManager: StringManager) : EditorWindow("window.profiler", true) {
    private val threadBean: ThreadMXBean = ManagementFactory.getThreadMXBean()
    private val showMemoryStats = ImBoolean(true)
    private val showGraphs = ImBoolean(true)
    private val model = ProfilerModel(::readFigures, ::readThreads)

    override val icon = Icons.CHART_LINE
    override val relatedWindows = listOf("window.console", "window.render_graph")

    init {
        if (threadBean.isThreadCpuTimeSupported) {
            threadBean.isThreadCpuTimeEnabled = true
        }
    }

    private fun renderFigures(figures: ProfilerFigures, history: PerformanceHistory) {
        MImGui.row(stringManager.getString("lbl.profiler.show_mem_stats"), "show_mem_stats") { ImGui.checkbox("##value", showMemoryStats) }
        if (showMemoryStats.get()) {
            val memRatio = figures.usedMemoryMb.toFloat() / figures.totalMemoryMb
            ImGui.progressBar(memRatio, -1f, 0f, "%d%%".format((memRatio * 100).toInt()))
        }

        ImGui.separator()
        MImGui.wrappedText("${Icons.CHART_LINE} ${stringManager.getString("window.profiler.graphs")}")
        MImGui.row(stringManager.getString("lbl.profiler.show_graphs"), "show_graphs") { ImGui.checkbox("##value", showGraphs) }
        if (showGraphs.get() && history.currentSize > 0) {
            val lastIdx = history.lastIndex

            MImGui.row("${Icons.CLOCK} ${stringManager.getString("lbl.profiler.frame_time_graph")}", "lbl.profiler.frame_time_graph") { ImGui.plotLines(
                "##graph",
                history.frameTimes,
                history.currentSize,
                history.currentIndex,
                String.format("%.2f ms", history.frameTimes[lastIdx]),
                0f, 100f, 0f, 80f
            ) }

            MImGui.row("${Icons.CHART_LINE} ${stringManager.getString("lbl.profiler.fps_graph")}", "lbl.profiler.fps_graph") { ImGui.plotLines(
                "##graph",
                history.fpsValues,
                history.currentSize,
                history.currentIndex,
                String.format("%.0f FPS", history.fpsValues[lastIdx]),
                0f, 240f, 0f, 80f
            ) }

            MImGui.row("${Icons.MICROCHIP} ${stringManager.getString("lbl.profiler.physics_graph")}", "lbl.profiler.physics_graph") { ImGui.plotLines(
                "##graph",
                history.physicsStepTimes,
                history.currentSize,
                history.currentIndex,
                String.format("%.2f ms", history.physicsStepTimes[lastIdx]),
                0f, 33f, 0f, 80f
            ) }

            MImGui.row("${Icons.MEMORY} ${stringManager.getString("lbl.profiler.memory_graph")}", "lbl.profiler.memory_graph") { ImGui.plotLines(
                "##graph",
                history.memoryUsage,
                history.currentSize,
                history.currentIndex,
                stringManager.getString("lbl.project.size.mb", history.memoryUsage[lastIdx]),
                0f, figures.totalMemoryMb.toFloat(), 0f, 80f
            ) }
        }
    }

    override fun imgui() {
        if (!beginWindow(stringManager)) {
            ImGui.end()
            return
        }

        model.sample(System.nanoTime())
        val figures = model.figures
        val history = model.history

        header(stringManager) { renderDiagnosticsToolbar() }

        if (model.frozen) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.8f, 0.2f, 1f)
            MImGui.wrappedText(stringManager.getString("lbl.profiler.frozen"))
            ImGui.popStyleColor()
            ImGui.separator()
        }

        MImGui.wrappedText(stringManager.getString("lbl.profiler.avg_ms", figures.frameTimeMs, figures.fps))
        MImGui.wrappedText(stringManager.getString("lbl.profiler.draw_calls", figures.drawCalls))
        MImGui.wrappedText(stringManager.getString("lbl.profiler.physics_step", figures.physicsMs))
        MImGui.wrappedText(
            stringManager.getString("lbl.profiler.ram_usage", figures.usedMemoryMb, figures.totalMemoryMb)
        )
        MImGui.wrappedText(stringManager.getString("lbl.profiler.replay_buffer", figures.replayMb))

        ImGui.separator()
        MImGui.wholeLabels("profiler") { renderFigures(figures, history) }

        ImGui.separator()

        if (!threadBean.isThreadCpuTimeSupported) {
            EmptyState.render(stringManager, Icons.MICROCHIP, "lbl.profiler.thread_cpu_unsupported")
            ImGui.end()
            return
        }

        if (model.threads.isEmpty()) {
            EmptyState.nothingYet(stringManager, Icons.MICROCHIP, "empty.profiler.threads")
            ImGui.end()
            return
        }

        ImGui.columns(3, "ThreadColumns")
        ImGui.text(stringManager.getString("lbl.profiler.thread_name"))
        ImGui.nextColumn()
        ImGui.text(stringManager.getString("lbl.profiler.cpu_usage"))
        ImGui.nextColumn()
        ImGui.text(stringManager.getString("lbl.profiler.state"))
        ImGui.nextColumn()
        ImGui.separator()

        model.threads.forEach { thread ->
            ImGui.text(thread.name)
            ImGui.nextColumn()
            ImGui.progressBar(thread.percent / 100f, -1f, 0f, "%.2f%%".format(Locale.getDefault(), thread.percent))
            ImGui.nextColumn()
            ImGui.text(thread.state)
            ImGui.nextColumn()
        }

        ImGui.columns(1)
        ImGui.end()
    }

    private fun renderDiagnosticsToolbar() {
        if (model.frozen) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.6f, 0.4f, 0.1f, 1f)
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.7f, 0.5f, 0.2f, 1f)
            if (MImGui.fitButton("${Icons.PLAY} ${stringManager.getString("btn.profiler.unfreeze")}")) {
                model.unfreeze()
            }
            ImGui.popStyleColor(2)
            Tooltips.text(stringManager.getString("tooltip.profiler.unfreeze"))
        } else {
            if (MImGui.fitButton("${Icons.PAUSE} ${stringManager.getString("btn.profiler.freeze")}")) {
                model.freeze()
            }
            Tooltips.text(stringManager.getString("tooltip.profiler.freeze"))
        }

        val reset = "${Icons.ARROW_ROTATE} ${stringManager.getString("btn.profiler.reset_stats")}"
        MImGui.sameLineIfFits(MImGui.buttonWidth(reset))

        if (MImGui.fitButton(reset)) {
            model.history.reset()
        }
        Tooltips.text(stringManager.getString("tooltip.profiler.reset_stats"))
    }

    private fun readFigures(): ProfilerFigures {
        val fps = ImGui.getIO().framerate
        val runtime = Runtime.getRuntime()
        return ProfilerFigures(
            frameTimeMs = 1000.0f / fps,
            fps = fps,
            physicsMs = EngineStats.physicsStepTime.get().toFloat() / 1_000_000f,
            drawCalls = EngineStats.drawCalls.get(),
            usedMemoryMb = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024,
            totalMemoryMb = runtime.totalMemory() / 1024 / 1024,
            replayMb = EngineStats.replayBytes.get() / BYTES_PER_MEGABYTE,
        )
    }

    private fun readThreads(): List<ThreadReading> {
        if (!threadBean.isThreadCpuTimeSupported) return emptyList()
        return threadBean.getThreadInfo(threadBean.allThreadIds)
            .filterNotNull()
            .filter { info -> SHOWN_THREADS.any { info.threadName.contains(it, ignoreCase = true) } }
            .map {
                val cpuNanos = threadBean.getThreadCpuTime(it.threadId)
                ThreadReading(it.threadId, it.threadName, it.threadState.toString(), cpuNanos)
            }
    }
}

private val SHOWN_THREADS = listOf("Main", "Physics", "DefaultDispatcher", "IO")
private const val BYTES_PER_MEGABYTE = 1024f * 1024f
