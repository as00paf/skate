package com.pafoid.skate.engine.gameplay.traversal

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApproachTest {
    private val dt = 1f / 60f
    private val pole = Vector3f(0f, 2f, 5f)

    /** Where the body is in each frame of a hold on [pole] that does not move. */
    private fun caught(from: Vector3f, speed: Vector3f): List<Vector3f> {
        val approach = Approach(pole, from, speed)
        return listOf(from) + (1..20).map { Vector3f(pole).add(approach.advance(pole, dt)) }
    }

    @Test
    fun Approach_KeepsHisSpeedAtFirst_AndEndsOnTheHold() {
        val speed = Vector3f(0f, 1f, 3f)
        val at = caught(Vector3f(0f, 1.8f, 4.6f), speed)
        val first = Vector3f(at[1]).sub(at[0]).div(dt)
        assertTrue(first.distance(speed) < 1f, "came at $speed, goes on at $first")
        assertEquals(0f, at.last().distance(pole), 1e-5f)
        val hitch = at.windowed(3).maxOf { (a, b, c) -> Vector3f(c).sub(b).distance(Vector3f(b).sub(a)) }
        assertTrue(hitch < 0.02f, "$hitch m")
    }

    @Test
    fun Approach_AFastRunDoesNotCarryHimThroughTheWall() {
        val most = caught(Vector3f(pole), Vector3f(0f, 0f, 12f)).maxOf { it.z } - pole.z
        assertTrue(most <= 0.16f, "$most m too far")
    }

    @Test
    fun Approach_FromTheGround_IntoAMoveThatRises_NeverSinks() {
        val floor = Vector3f()
        val approach = Approach(floor, floor, Vector3f(0f, 0f, 8f))
        repeat(20) { i ->
            val path = Vector3f(0f, (i + 1) * 0.05f, 0f)
            assertTrue(approach.advance(path, dt).y >= 0f, "frame $i")
        }
    }
}
