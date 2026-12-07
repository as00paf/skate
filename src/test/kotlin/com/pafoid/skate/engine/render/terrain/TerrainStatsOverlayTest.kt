package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-67: the terrain streaming stats overlay a scene switches on (TLG-20 feature A). */
class TerrainStatsOverlayTest {
    /** Records the text drawn, 8 px per character. */
    private class RecordingFont : UiFont {
        val drawn = ArrayList<String>()
        override fun measure(text: String, size: Float) = text.length * 8f
        override fun draw(list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float): Float {
            drawn += text
            return measure(text, size)
        }
    }

    private val font = RecordingFont()
    private val list = UiDrawList()
    private var now = 0L

    @AfterEach
    fun tearDown() {
        EngineStats.terrainResidentChunks.set(0)
        EngineStats.terrainQueued.set(0)
        EngineStats.terrainCpuBytes.set(0)
        EngineStats.terrainStateBytes.set(0)
    }

    private fun frame(system: TerrainStatsOverlaySystem, dtSeconds: Float = 1f / 60f) {
        list.clear()
        font.drawn.clear()
        now += (dtSeconds * 1e9f).toLong()
        system.render(0f)
    }

    @Test
    fun WhenOn_TheOverlayShowsTheStreamingStats_AndEveryStreamedTerrain_WhenOffNothing() {
        val env = EnvironmentComponent()
        val terrain = TerrainComponent(
            sizeMetres = 1024f, chunkQuads = 32, streaming = TerrainStreaming.ON,
            recipe = TerrainPreset.ROLLING_HILLS.recipe(), biomes = mutableListOf(),
        )
        val scene = Scene("S").apply {
            addComponent(env)
            addChild(GameObject("Island").addComponent(Transform()).addComponent(terrain))
        }
        val build = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        val stream = TerrainStreamingSystem(executor = { it.run() }).apply { rings = StreamingRings(32f, 96f); init(scene) }
        build.update(0f)
        stream.prefetch(0f, 0f)
        repeat(8) { stream.update(0.016f) }
        assertTrue(EngineStats.terrainResidentChunks.get() > 0)

        val overlay = TerrainStatsOverlaySystem({ list }, { font }, stream::statsLines, nanoTime = { now }).apply { init(scene) }
        frame(overlay)
        assertEquals(0, list.quadCount, "off by default: nothing drawn")
        assertTrue(font.drawn.isEmpty())

        env.streamingStatsOverlay = true
        frame(overlay)
        assertTrue(list.quadCount >= 1, "a panel behind the text")
        assertEquals("Terrain streaming", font.drawn.first())
        val text = font.drawn.joinToString("\n")
        assertTrue("resident ${EngineStats.terrainResidentChunks.get()}, queued " in text, text)
        assertTrue("GPU " in text && "CPU " in text && "frozen focus " in text && "worst frame " in text, text)
        assertTrue(font.drawn.any { it.startsWith("Island: ") && " resident, " in it }, "one line per streamed terrain: $text")

        env.streamingStatsOverlay = false
        frame(overlay)
        assertEquals(0, list.quadCount)
        assertTrue(font.drawn.isEmpty())
        assertTrue(overlay.overlay.lines.isEmpty(), "switched off: forgotten")
    }

    @Test
    fun TheLinesRefreshAFewTimesASecond_AndTheWorstFrameCoversTheLastTwoSeconds() {
        val overlay = TerrainStatsOverlay()
        EngineStats.terrainQueued.set(3)
        overlay.update(0.016f)
        assertTrue("queued 3," in overlay.lines[1])
        EngineStats.terrainQueued.set(7)
        overlay.update(0.016f)
        assertTrue("queued 3," in overlay.lines[1], "not rebuilt every frame")
        repeat(20) { overlay.update(0.016f) }
        assertTrue("queued 7," in overlay.lines[1])

        overlay.update(0.1f) // a hitch
        repeat(60) { overlay.update(0.016f) }
        assertEquals(0.1f, overlay.worstFrame, 1e-6f, "still within its window")
        repeat(200) { overlay.update(0.016f) }
        assertEquals(0.016f, overlay.worstFrame, 1e-6f, "two seconds later the hitch is gone")
        assertTrue("worst frame 16.0 ms" in overlay.lines[2], overlay.lines[2])
    }

    @Test
    fun TheSwitch_IsSaved_OffInOlderScenes_AndResetTurnsItOff() {
        val json = Serializer().json
        val saved = json.encodeToString(Component.serializer(), EnvironmentComponent(streamingStatsOverlay = true))
        assertTrue((json.decodeFromString(Component.serializer(), saved) as EnvironmentComponent).streamingStatsOverlay)
        val older = saved.replace(Regex(""",?\s*"streamingStatsOverlay"\s*:\s*true"""), "")
        assertFalse("streamingStatsOverlay" in older)
        assertFalse((json.decodeFromString(Component.serializer(), older) as EnvironmentComponent).streamingStatsOverlay)
        assertFalse(EnvironmentComponent(streamingStatsOverlay = true).apply { reset() }.streamingStatsOverlay)
    }
}
