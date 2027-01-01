package com.pafoid.skate.engine.gameplay.traversal

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SurroundingsTest {
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val north = Vector3f(0f, 0f, 1f)

    @Test
    fun Overhead_IsTheFreeHeightAboveTheFeet_NaNWhenOpen() {
        assertTrue(Surroundings.overhead(Vector3f(), 2.5f, Probe(world)).isNaN())
        world.box("Tunnel roof", Vector3f(-1f, 1.1f, -1f), Vector3f(1f, 1.3f, 1f))
        assertEquals(1.1f, Surroundings.overhead(Vector3f(), 2.5f, Probe(world)), 1e-4f)
    }

    @Test
    fun GroundWidth_OfABeam_AcrossTheHeading() {
        val beam = BoxWorld().apply { box("Beam", Vector3f(-0.15f, 0f, -5f), Vector3f(0.15f, 0.5f, 5f)) }
        val feet = Vector3f(0f, 0.5f, 0f)
        assertEquals(0.3f, Surroundings.groundWidth(feet, north, 1f, Probe(beam)), Surroundings.STEP)
        assertTrue(Surroundings.groundWidth(feet, Vector3f(1f, 0f, 0f), 1f, Probe(beam)).isNaN(),
            "walking across it: wide")
        assertTrue(Surroundings.groundWidth(Vector3f(), north, 1f, Probe(world)).isNaN(), "a floor is wide")
        assertTrue(Surroundings.groundWidth(Vector3f(3f, 0.5f, 0f), north, 1f, Probe(beam)).isNaN(),
            "no ground under the feet")
        assertTrue(Surroundings.groundWidth(Vector3f(0f, 0.5f, -4.95f), north, 1f, Probe(beam)).isNaN(),
            "not narrow behind him yet, as at an edge or a stair")
    }
}
