package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.gameplay.ai.AiState.ALERT
import com.pafoid.skate.engine.gameplay.ai.AiState.ATTACK
import com.pafoid.skate.engine.gameplay.ai.AiState.CHASE
import com.pafoid.skate.engine.gameplay.ai.AiState.DEAD
import com.pafoid.skate.engine.gameplay.ai.AiState.FLEE
import com.pafoid.skate.engine.gameplay.ai.AiState.IDLE
import com.pafoid.skate.engine.gameplay.ai.AiState.INVESTIGATE
import com.pafoid.skate.engine.gameplay.ai.AiState.PATROL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Every row of the GPL-74 §4.2 state table, without a window, physics or ECS. */
class AiStepTest {

    private val step = AiStep()
    private val tuning = AiProfile(reactionTime = 0.4f, memoryTime = 5f, fleeHealth = 0.25f, fleeTime = 4f, idleTime = 2f)
    private val dt = 0.1f

    private fun senses(block: AiSenses.() -> Unit = {}) = AiSenses(tuning = tuning).apply(block)

    private fun next(state: AiState, time: Float = 0f, block: AiSenses.() -> Unit = {}) = step.update(state, time, senses(block), dt)

    @Test
    fun Idle_SeesOrIsGivenATarget_Alert_HearsANoise_Investigates_ThenPatrols() {
        assertEquals(IDLE, next(IDLE), "nothing: stays")
        assertEquals(ALERT, next(IDLE) { targetSeen = true })
        assertEquals(ALERT, next(IDLE) { targetGiven = true }, "a hit felt or an ally's alert")
        assertEquals(INVESTIGATE, next(IDLE) { heardNoise = true })
        assertEquals(ALERT, next(IDLE) { targetSeen = true; heardNoise = true }, "sight first")
        assertEquals(IDLE, next(IDLE, 1.5f) { hasPatrol = true }, "waits idleTime first")
        assertEquals(PATROL, next(IDLE, 1.95f) { hasPatrol = true })
        assertEquals(IDLE, next(IDLE, 10f), "no route or wander: stays")
    }

    @Test
    fun Patrol_SeesATarget_Alert_HearsANoise_Investigates() {
        assertEquals(PATROL, next(PATROL, 3f) { hasPatrol = true })
        assertEquals(ALERT, next(PATROL) { hasPatrol = true; targetSeen = true })
        assertEquals(INVESTIGATE, next(PATROL) { hasPatrol = true; heardNoise = true })
    }

    @Test
    fun Alert_AfterTheReactionTime_AttacksInRange_ElseChases() {
        assertEquals(ALERT, next(ALERT, 0.2f) { targetSeen = true; inAttackRange = true }, "a fair moment first")
        assertEquals(ATTACK, next(ALERT, 0.35f) { targetSeen = true; inAttackRange = true })
        assertEquals(CHASE, next(ALERT, 0.35f) { targetSeen = true })
    }

    @Test
    fun Investigate_SeesATarget_Chases_NothingForTheMemoryTime_BackToPatrolOrIdle_ANoiseRestartsTheWait() {
        assertEquals(CHASE, next(INVESTIGATE, 1f) { targetSeen = true })
        assertEquals(CHASE, next(INVESTIGATE, 1f) { targetGiven = true })
        assertEquals(INVESTIGATE, next(INVESTIGATE, 4f) { hasPatrol = true })
        assertEquals(PATROL, next(INVESTIGATE, 4.95f) { hasPatrol = true })
        assertEquals(IDLE, next(INVESTIGATE, 4.95f))
        assertEquals(INVESTIGATE, next(INVESTIGATE, 4.95f) { heardNoise = true })
        assertEquals(dt, step.timeInState, 1e-6f, "a new noise restarts the wait")
    }

    @Test
    fun Chase_InRange_Attacks_LostForTheMemoryTime_Investigates() {
        assertEquals(CHASE, next(CHASE, 2f) { lostFor = 1f })
        assertEquals(ATTACK, next(CHASE) { targetSeen = true; inAttackRange = true })
        assertEquals(INVESTIGATE, next(CHASE, 6f) { lostFor = 5f })
        assertEquals(CHASE, next(CHASE, 6f) { lostFor = 5f; targetGiven = true }, "told where it is: keeps chasing")
    }

    @Test
    fun Attack_OutOfRangeOrSight_Chases_HurtBelowFleeHealth_FleesOnce() {
        assertEquals(ATTACK, next(ATTACK) { targetSeen = true; inAttackRange = true; healthShare = 0.5f })
        assertEquals(CHASE, next(ATTACK) { targetSeen = true })
        assertEquals(FLEE, next(ATTACK) { targetSeen = true; inAttackRange = true; healthShare = 0.2f })
        assertEquals(ATTACK, next(ATTACK) { targetSeen = true; inAttackRange = true; healthShare = 0.2f; mayFlee = false }, "only once")
        val brave = AiSenses(tuning = tuning.copy(fleeHealth = 0f), targetSeen = true, inAttackRange = true, healthShare = 0.01f)
        assertEquals(ATTACK, step.update(ATTACK, 0f, brave, dt), "fleeHealth 0: never")
    }

    @Test
    fun Flee_AfterTheFleeTime_ChasesAgain() {
        assertEquals(FLEE, next(FLEE, 3f))
        assertEquals(CHASE, next(FLEE, 3.95f))
    }

    @Test
    fun Dead_FromAnyState_AndNeverLeaves() {
        AiState.entries.forEach { assertEquals(DEAD, next(it, 1f) { dead = true; targetSeen = true }, "from $it") }
        assertEquals(DEAD, next(DEAD, 1f) { targetSeen = true; heardNoise = true; hasPatrol = true })
        assertEquals(1f + dt, step.timeInState, 1e-6f)
    }
}
