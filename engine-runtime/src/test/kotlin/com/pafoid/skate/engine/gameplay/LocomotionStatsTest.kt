package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatOp
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LocomotionStatsTest {
    private val dt = 0.016f
    private val step = LocomotionStep()
    private val walk = CharacterInput(move = Vector2f(0f, 1f), grounded = true, digitalMove = true)
    private val run = walk.copy(sprint = true)

    private fun character(vararg stats: String): Pair<LocomotionComponent, StatsComponent> {
        val locomotion = LocomotionComponent()
        val component = StatsComponent(stats.toMutableList())
        GameObject("Hero").addComponent(locomotion).addComponent(component)
        return locomotion to component
    }

    private fun settle(c: LocomotionComponent, input: CharacterInput): CharacterMotion {
        repeat(120) { step.update(c, input, dt) }
        return step.update(c, input, dt)
    }

    private fun launchSpeed(c: LocomotionComponent): Float {
        step.update(c, CharacterInput(grounded = true, jumpPressed = true), dt)
        return step.update(c, CharacterInput(grounded = true), dt).verticalVelocity
    }

    @Test
    fun MoveSpeed_ScalesWalkAndRun_AndTheirClips() {
        val (c, _) = character("moveSpeed=1.2")
        val walking = settle(c, walk)
        assertEquals(c.walkSpeed * 1.2f, c.speed, 1e-3f)
        assertEquals(1.2f, walking.animationRate, 1e-3f)
        val running = settle(c, run)
        assertEquals(c.runSpeed * 1.2f, c.speed, 1e-3f)
        assertEquals(1.2f, running.animationRate, 1e-3f)
    }

    @Test
    fun MoveSpeed_LargeOrSmall_KeepsTheClipInStep() {
        val (fast, _) = character("moveSpeed=2")
        assertEquals(2f, settle(fast, run).animationRate, 1e-3f)
        val (slow, _) = character("moveSpeed=0.2")
        assertEquals(0.2f, settle(slow, walk).animationRate, 1e-3f)
    }

    @Test
    fun MoveSpeed_FollowsAModifierAndItsRemoval() {
        val (c, stats) = character("moveSpeed=1")
        settle(c, run)
        assertEquals(c.runSpeed, c.speed, 1e-3f)
        val boost = stats.set.addModifier(StatModifier(BuiltInStats.MOVE_SPEED, StatOp.PERCENT_ADD, 0.5f))
        settle(c, run)
        assertEquals(c.runSpeed * 1.5f, c.speed, 1e-3f)
        stats.set.removeModifier(boost)
        settle(c, run)
        assertEquals(c.runSpeed, c.speed, 1e-3f)
    }

    @Test
    fun JumpHeight_ScalesTheHeightTheLaunchReaches() {
        val plain = launchSpeed(LocomotionComponent())
        val boosted = launchSpeed(character("jumpHeight=1.5").first)
        assertEquals(1.5f, boosted * boosted / (plain * plain), 1e-3f)
    }

    @Test
    fun WithoutTheStats_EveryMotionIsUnchanged() {
        val plain = LocomotionComponent()
        val (other, _) = character("strength=4")
        val jump = run.copy(jumpPressed = true)
        val air = run.copy(grounded = false, horizontalVelocity = Vector2f(0f, -8f), verticalSpeed = 2f)
        val inputs = List(40) { walk } + List(40) { run } + jump + run + List(20) { air } + List(40) { walk }
        inputs.forEach { assertEquals(step.update(plain, it, dt), step.update(other, it, dt)) }
    }

    @Test
    fun Factor_IsOneUnlessAnEnabledStatIsDeclared_AndNeverNegative() {
        val (c, stats) = character("moveSpeed=-2", "jumpHeight=NaN")
        assertEquals(0f, BuiltInStats.factor(c.gameObject, BuiltInStats.MOVE_SPEED))
        assertEquals(1f, BuiltInStats.factor(c.gameObject, BuiltInStats.JUMP_HEIGHT))
        stats.enabled = false
        assertEquals(1f, BuiltInStats.factor(c.gameObject, BuiltInStats.MOVE_SPEED))
        assertEquals(1f, BuiltInStats.factor(null, BuiltInStats.MOVE_SPEED))
    }
}
