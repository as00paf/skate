package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * REN-79: the debug renderer used to drop every line past 3,000 without a word, so a terrain heightfield collider
 * (about 8,000 lines) decided which other colliders the physics debug view showed. Now the buffers grow to what a
 * frame queues, and only a very large hard limit drops, deterministically and with one warning.
 */
class DebugRendererCapacityTest {
    private val cameras = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform(Vector3f(0f, 5f, 20f))
    }
    private lateinit var device: FakeRhiDevice

    @BeforeEach
    fun setUp() { device = FakeRhiDevice(); RhiContext.device = device }

    @AfterEach
    fun tearDown() { RhiContext.device = null }

    private fun DebugRenderer.addLines(n: Int) {
        for (i in 0 until n) addLine3D(Vector3f(i.toFloat(), 0f, 0f), Vector3f(i.toFloat(), 1f, 0f), Vector3f(0f, 1f, 0f))
    }

    @Test
    fun MoreThan3000Lines_AreAllSubmitted_AndTheBufferGrows() {
        val renderer = DebugRenderer(mockk<Shader>(relaxed = true), cameras)
        renderer.addLines(8320) // one 65-sample heightfield collider
        renderer.addGroundLine3D(Vector3f(), Vector3f(1f, 0f, 0f), Vector3f(1f))
        renderer.beginFrame() // the engine's order: systems queue, then the debug pass begins its frame
        assertEquals(8321, renderer.queuedLines)

        renderer.draw()

        assertTrue(renderer.lineCapacity >= 8321, "capacity ${renderer.lineCapacity}")
        assertTrue(device.events.any { it.startsWith("resize ") }, "the GPU buffer grew: ${device.events}")
        assertTrue("draw 2 from 0 x1" in device.events, "the ground line: ${device.events}")
        assertTrue("draw 16640 from 2 x1" in device.events, "every other line: ${device.events}")
    }

    @Test
    fun ThickLinesPast1000Triangles_AreAllSubmitted() {
        val renderer = DebugRenderer(mockk<Shader>(relaxed = true), cameras)
        repeat(800) { renderer.addThickLineQuad3D(Vector3f(it.toFloat(), 0f, 0f), Vector3f(it.toFloat(), 2f, 0f)) }
        renderer.beginFrame()
        assertEquals(1600, renderer.queuedTriangles)

        renderer.draw()

        assertTrue(renderer.triangleCapacity >= 1600)
        assertTrue("draw 4800 from 0 x1" in device.events, "every triangle: ${device.events}")
    }

    @Test
    fun BelowCapacity_NoResize_AndTheBufferIsReusedNextFrame() {
        val renderer = DebugRenderer(mockk<Shader>(relaxed = true), cameras)
        repeat(2) {
            renderer.addLines(100)
            renderer.beginFrame() // drops the previous frame's lines
            renderer.draw()
        }
        assertTrue(device.events.none { it.startsWith("resize ") }, "${device.events}")
        assertEquals(2, device.events.count { it == "draw 200 from 0 x1" })
    }

    @Test
    fun PastTheHardLimit_TheFirstLinesStay_AndOneWarningIsLogged() {
        val warnings = ArrayList<String>()
        val handler = object : Handler() {
            override fun publish(record: LogRecord) { warnings += record.message }
            override fun flush() {}
            override fun close() {}
        }
        val log = Logger.getLogger("skate.render.debug").also { it.addHandler(handler) }
        try {
            val renderer = DebugRenderer(mockk<Shader>(relaxed = true), cameras, maxLines = 50, maxTriangles = 10)
            renderer.addLines(80)
            repeat(8) { renderer.addThickLineQuad3D(Vector3f(it.toFloat(), 0f, 0f), Vector3f(it.toFloat(), 2f, 0f)) }
            assertEquals(50, renderer.queuedLines, "deterministic: the first 50 in add order")
            assertEquals(10, renderer.queuedTriangles, "a quad is kept whole or dropped whole")
            assertEquals(2, warnings.size, "one warning per kind: $warnings")
            renderer.addLines(5)
            assertEquals(2, warnings.size, "logged once")
        } finally {
            log.removeHandler(handler)
        }
    }

    @Test
    fun Destroy_FreesTheStaging_AndStartRebuildsIt() {
        val renderer = DebugRenderer(mockk<Shader>(relaxed = true), cameras)
        renderer.addLines(5000)
        renderer.beginFrame()
        renderer.draw()
        renderer.destroy()
        assertEquals(3000, renderer.lineCapacity)
        renderer.addLines(10)
        renderer.beginFrame()
        renderer.draw()
        assertTrue("draw 20 from 0 x1" in device.events)
    }
}
