package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.systems.TraversalSystem
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.physics3d.IkProbes
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalDebugDrawSystemTest {

    private val world = BoxWorld().apply {
        box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f))
        box("Box", Vector3f(-2f, 0f, 3f), Vector3f(2f, 1f, 3.4f))
    }
    private val feet = Vector3f(0f, 0f, 2.2f)
    private val colors = ArrayList<Vector3f>()
    private val lines = DebugLines { _, _, color -> colors += color }

    private fun readingAhead(debugDraw: Boolean) = TraversalComponent().apply {
        this.debugDraw = debugDraw
        lastReading = TraversalSensor(IkProbes(world)).classify(feet, Vector3f(0f, 0f, 1f))
    }

    @Test
    fun `debug draw on draws the vault ahead and its landing`() {
        TraversalSystem.drawReading(readingAhead(debugDraw = true), feet, lines)

        assertTrue(TraversalDebugDraw.VAULT in colors, "the line to the edge in the vault colour")
        assertTrue(TraversalDebugDraw.LANDING in colors, "the landing")
    }

    @Test
    fun `nothing is drawn with debug draw off, during a move, or without a sink`() {
        TraversalSystem.drawReading(readingAhead(debugDraw = false), feet, lines)
        assertTrue(colors.isEmpty(), "off by default")

        val moving = readingAhead(debugDraw = true).apply { state = TraversalState.VAULT }
        TraversalSystem.drawReading(moving, feet, lines)
        assertTrue(colors.isEmpty(), "the reading is stale while a move plays")

        TraversalSystem.drawReading(readingAhead(debugDraw = true), feet, null)
        assertTrue(colors.isEmpty(), "debug drawing off engine-wide (DebugDrawSettings)")
        assertFalse(TraversalComponent().debugDraw)
    }
}
