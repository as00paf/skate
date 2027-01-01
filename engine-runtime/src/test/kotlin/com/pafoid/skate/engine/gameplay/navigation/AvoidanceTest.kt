package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class AvoidanceTest {

    private val dt = 1f / 30f

    private class Walker(start: Vector3f, val goal: Vector3f, val priority: Int = 0) {
        val position = Vector3f(start)
        val velocity = Vector3f()
        val agent get() = AvoidanceAgent(Vector3f(position), Vector3f(velocity), 0.35f, priority)
        fun preferred(speed: Float) = Vector3f(goal).sub(position).let { if (it.length() < 0.1f) it.zero() else it.normalize(speed) }
    }

    /** Returns the smallest distance between any two walkers. */
    private fun simulate(walkers: List<Walker>, seconds: Float, speed: Float = 1.5f): Float {
        var closest = Float.MAX_VALUE
        repeat((seconds / dt).toInt()) {
            val agents = walkers.map { it.agent }
            val chosen = walkers.mapIndexed { i, w ->
                Avoidance.choose(agents[i], w.preferred(speed), speed, agents.filterIndexed { j, _ -> j != i }, horizon = 2f, speeds = floatArrayOf(1f, 0.5f))
            }
            walkers.forEachIndexed { i, w ->
                w.velocity.set(chosen[i])
                w.position.fma(dt, chosen[i])
            }
            for (i in walkers.indices) for (j in i + 1 until walkers.size) {
                closest = minOf(closest, walkers[i].position.distance(walkers[j].position))
            }
        }
        return closest
    }

    @Test
    fun NoNeighbour_ThePreferredVelocity() {
        val v = Avoidance.choose(AvoidanceAgent(Vector3f(), Vector3f(), 0.35f), Vector3f(1f, 0f, 0.5f), 2f, emptyList(), 2f)
        assertEquals(Vector3f(1f, 0f, 0.5f), v)
    }

    @Test
    fun AFullGoal_HasNoRoom_SoItIsWaitedFor() {
        fun standingRound(count: Int) = List(count) { i ->
            val angle = i * 2f * Math.PI.toFloat() / 6f
            AvoidanceAgent(Vector3f(0f, 0f, 1f).rotateY(angle), Vector3f(), 0.35f)
        }
        assertTrue(Avoidance.hasRoom(Vector3f(), 1f, 0.35f, standingRound(3)))
        assertFalse(Avoidance.hasRoom(Vector3f(), 1f, 0.35f, standingRound(6)))
    }

    @Test
    fun HeadOn_BothPassWithoutTouching_AndArrive() {
        val a = Walker(Vector3f(-5f, 0f, 0f), Vector3f(5f, 0f, 0f))
        val b = Walker(Vector3f(5f, 0f, 0f), Vector3f(-5f, 0f, 0f))
        val closest = simulate(listOf(a, b), 15f)
        assertTrue(closest >= 0.7f, "the bodies never touch: closest $closest")
        assertTrue(a.position.distance(a.goal) < 0.3f && b.position.distance(b.goal) < 0.3f, "${a.position} ${b.position}")
    }

    @Test
    fun ACrowdCrossingAtRightAngles_NeverTouches() {
        val walkers = listOf(
            Walker(Vector3f(-5f, 0f, 0f), Vector3f(5f, 0f, 0f)),
            Walker(Vector3f(5f, 0f, 0f), Vector3f(-5f, 0f, 0f)),
            Walker(Vector3f(0f, 0f, -5f), Vector3f(0f, 0f, 5f)),
            Walker(Vector3f(0f, 0f, 5f), Vector3f(0f, 0f, -5f)),
        )
        assertTrue(simulate(walkers, 20f) >= 0.7f)
        assertTrue(walkers.all { it.position.distance(it.goal) < 0.3f }, walkers.map { it.position }.toString())
    }

    @Test
    fun ALowerPriority_GivesWay_TheHigherKeepsItsLine() {
        val boss = Walker(Vector3f(-5f, 0f, 0f), Vector3f(5f, 0f, 0f), priority = 100)
        val minion = Walker(Vector3f(5f, 0f, 0f), Vector3f(-5f, 0f, 0f), priority = 0)
        var drift = 0f
        repeat((15f / dt).toInt()) {
            val agents = listOf(boss.agent, minion.agent)
            val vb = Avoidance.choose(agents[0], boss.preferred(1.5f), 1.5f, listOf(agents[1]), 2f)
            val vm = Avoidance.choose(agents[1], minion.preferred(1.5f), 1.5f, listOf(agents[0]), 2f)
            boss.velocity.set(vb); boss.position.fma(dt, vb)
            minion.velocity.set(vm); minion.position.fma(dt, vm)
            drift = maxOf(drift, abs(boss.position.z))
            assertTrue(boss.position.distance(minion.position) >= 0.7f)
        }
        assertEquals(0f, drift, 1e-5f, "the higher priority goes straight")
    }

    @Test
    fun TimeToCollision_OfTwoApproachingBodies() {
        val self = AvoidanceAgent(Vector3f(), Vector3f(), 0.5f, priority = 0)
        val wall = AvoidanceAgent(Vector3f(3f, 0f, 0f), Vector3f(), 0.45f, priority = 1)
        assertEquals(2f, Avoidance.timeToCollision(self, Vector3f(1f, 0f, 0f), wall), 1e-4f, "3 m apart, 1 m of bodies, 1 m/s")
        assertEquals(Float.POSITIVE_INFINITY, Avoidance.timeToCollision(self, Vector3f(-1f, 0f, 0f), wall))
        assertEquals(Float.POSITIVE_INFINITY, Avoidance.timeToCollision(self, Vector3f(0f, 0f, 1f), wall))
    }

    @Test
    fun ACandidateOffTheFloor_IsNeverChosen() {
        val v = Avoidance.choose(AvoidanceAgent(Vector3f(), Vector3f(), 0.35f), Vector3f(1f, 0f, 0f), 1f, emptyList(), 2f, allowed = { it.x <= 0.2f })
        assertTrue(v.x <= 0.2f, "$v")
    }
}
