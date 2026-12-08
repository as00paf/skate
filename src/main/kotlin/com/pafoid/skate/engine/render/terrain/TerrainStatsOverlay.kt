package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.ui.UiRenderSystem
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The terrain streaming stats overlay (REN-67, REN-28 §15.5): the `EngineStats.terrain*` counters, the worst frame of
 * the last seconds and one line per streamed terrain. The lines are rebuilt [REFRESH_SECONDS] apart, not every frame,
 * so they stay readable and cost no strings per frame.
 */
class TerrainStatsOverlay(
    /** One line per streamed terrain (`TerrainStreamingSystem.statsLines()`). */
    private val terrainLines: () -> List<String> = { emptyList() },
) {
    private var sinceRefresh = Float.MAX_VALUE
    private var worstWindow = 0f
    private var windowTime = 0f
    /** Worst frame time (s) of the last full window of [WORST_WINDOW_SECONDS], or of the current one while it fills. */
    var worstFrame = 0f
        private set

    /** The lines shown, as of the last refresh. */
    var lines: List<String> = emptyList()
        private set

    /** Records a frame of [dt] seconds and refreshes [lines] when due. */
    fun update(dt: Float) {
        worstWindow = max(worstWindow, dt)
        windowTime += dt
        worstFrame = max(worstFrame, worstWindow)
        if (windowTime >= WORST_WINDOW_SECONDS) {
            worstFrame = worstWindow
            worstWindow = 0f
            windowTime = 0f
        }
        sinceRefresh += dt
        if (sinceRefresh >= REFRESH_SECONDS) refresh()
    }

    /** Rebuilds [lines] now. */
    fun refresh() {
        sinceRefresh = 0f
        lines = buildList {
            add("Terrain streaming")
            add("resident ${EngineStats.terrainResidentChunks.get()}, queued ${EngineStats.terrainQueued.get()}, far tiles ${EngineStats.terrainFarTiles.get()}")
            add("upload ${ms(EngineStats.terrainUploadNs.get() / 1e6)} ms, worst frame ${ms(worstFrame * 1000.0)} ms")
            add("GPU ${mb(EngineStats.terrainGpuBytes.get())} MB, CPU ${mb(EngineStats.terrainCpuBytes.get())} MB, state ${EngineStats.terrainStateBytes.get()} B")
            add("frozen focus ${EngineStats.terrainFrozenFocus.get()}, triangles ${EngineStats.terrainTriangles.get()}, trail tiles ${EngineStats.trailTiles.get()}")
            addAll(terrainLines())
        }
    }

    /** Forgets the worst frame and the lines, e.g. when the overlay is switched off. */
    fun reset() {
        sinceRefresh = Float.MAX_VALUE
        worstWindow = 0f
        windowTime = 0f
        worstFrame = 0f
        lines = emptyList()
    }

    /** Draws [lines] at the top-left of the screen: a dark panel, one line of [textSize] px per entry. */
    fun draw(list: UiDrawList, font: UiFont, textSize: Float = TEXT_SIZE) {
        if (lines.isEmpty()) return
        val lineH = font.lineHeight(textSize)
        var width = 0f
        for (l in lines) width = max(width, font.measure(l, textSize))
        list.drawQuad(MARGIN, MARGIN, (width + 2 * PADDING).roundToInt().toFloat(), (lines.size * lineH + 2 * PADDING).roundToInt().toFloat(), 0f, 0f, 0f, 0.6f)
        var y = MARGIN + PADDING
        for ((i, l) in lines.withIndex()) {
            val c = if (i == 0) 1f else 0.85f
            font.draw(list, l, MARGIN + PADDING, y.roundToInt().toFloat(), textSize, c, c, if (i == 0) 0.6f else c, 1f)
            y += lineH
        }
    }

    companion object {
        const val REFRESH_SECONDS = 0.25f
        const val WORST_WINDOW_SECONDS = 2f
        const val TEXT_SIZE = 16f
        const val MARGIN = 8f
        const val PADDING = 6f

        private fun ms(v: Double) = String.format(Locale.ROOT, "%.1f", v)
        private fun mb(bytes: Long) = String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0))
    }
}

/**
 * Shows the [TerrainStatsOverlay] while the scene's [EnvironmentComponent.streamingStatsOverlay] is on, in the editor,
 * in Play and in the exported game. Draws after the runtime UI, on top of it.
 */
class TerrainStatsOverlaySystem(
    private val drawList: () -> UiDrawList?,
    private val font: () -> UiFont?,
    terrainLines: () -> List<String> = { emptyList() },
    /** Frame clock in nanoseconds: render systems get no `dt`, the overlay times the frames it draws. */
    private val nanoTime: () -> Long = java.lang.System::nanoTime,
) : System(priority = ExecutionPriority.LATE) {
    override val phase = SystemPhase.RENDER
    override val runsAfter get() = listOf(UiRenderSystem::class)

    val overlay = TerrainStatsOverlay(terrainLines)
    private var lastFrame = Long.MIN_VALUE

    /** The scene's switch. */
    val shown: Boolean get() = scene.getComponent<EnvironmentComponent>()?.streamingStatsOverlay == true

    override fun render(alpha: Float) {
        if (!shown) {
            if (lastFrame != Long.MIN_VALUE) { overlay.reset(); lastFrame = Long.MIN_VALUE }
            return
        }
        val now = nanoTime()
        overlay.update(if (lastFrame == Long.MIN_VALUE) 0f else (now - lastFrame) / 1e9f)
        lastFrame = now
        val list = drawList() ?: return
        val f = font() ?: return
        overlay.draw(list, f)
    }
}
