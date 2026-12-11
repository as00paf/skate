package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.gameplay.StateMachine
import com.pafoid.skate.engine.gameplay.ai.AiState.ALERT
import com.pafoid.skate.engine.gameplay.ai.AiState.ATTACK
import com.pafoid.skate.engine.gameplay.ai.AiState.CHASE
import com.pafoid.skate.engine.gameplay.ai.AiState.DEAD
import com.pafoid.skate.engine.gameplay.ai.AiState.FLEE
import com.pafoid.skate.engine.gameplay.ai.AiState.IDLE
import com.pafoid.skate.engine.gameplay.ai.AiState.INVESTIGATE
import com.pafoid.skate.engine.gameplay.ai.AiState.PATROL

/**
 * The enemy brain's states, pure: no ECS, window or physics. Each [update] restores the AI's saved state
 * and time in it, then takes at most one transition from what it perceives ([AiSenses]):
 *
 * - IDLE: a target seen or given → ALERT; a noise → INVESTIGATE; after `idleTime` with a patrol → PATROL.
 * - PATROL: a target seen or given → ALERT; a noise → INVESTIGATE.
 * - ALERT: after `reactionTime` → ATTACK when in range, else CHASE.
 * - INVESTIGATE: a target seen or given → CHASE; nothing for `memoryTime` → PATROL (or IDLE without a patrol). A new
 *   noise restarts the wait.
 * - CHASE: in range → ATTACK; the target lost for `memoryTime` → INVESTIGATE.
 * - ATTACK: health under `fleeHealth` (once per life) → FLEE; out of range or sight → CHASE.
 * - FLEE: after `fleeTime` → CHASE.
 * - any state: dead → DEAD, which it never leaves.
 */
class AiStep {

    private val machine: StateMachine<AiState, AiSenses> = StateMachine(IDLE)
    private val time get() = machine.timeInState

    init {
        machine
            .transition(null, DEAD, priority = 100) { it.dead }
            .transition(IDLE, ALERT, priority = 10) { it.aware }
            .transition(IDLE, INVESTIGATE, priority = 5) { it.heardNoise }
            .transition(IDLE, PATROL) { it.hasPatrol && time >= it.tuning.idleTime }
            .transition(PATROL, ALERT, priority = 10) { it.aware }
            .transition(PATROL, INVESTIGATE, priority = 5) { it.heardNoise }
            .transition(ALERT, ATTACK, priority = 10) { time >= it.tuning.reactionTime && it.inAttackRange }
            .transition(ALERT, CHASE, priority = 5) { time >= it.tuning.reactionTime }
            .transition(INVESTIGATE, CHASE, priority = 10) { it.aware }
            .transition(INVESTIGATE, PATROL, priority = 5) { it.hasPatrol && time >= it.tuning.memoryTime }
            .transition(INVESTIGATE, IDLE, priority = 4) { !it.hasPatrol && time >= it.tuning.memoryTime }
            .transition(CHASE, ATTACK, priority = 10) { it.inAttackRange }
            .transition(CHASE, INVESTIGATE, priority = 5) { !it.aware && it.lostFor >= it.tuning.memoryTime }
            .transition(ATTACK, FLEE, priority = 20) { it.mayFlee && it.tuning.fleeHealth > 0f && it.healthShare < it.tuning.fleeHealth }
            .transition(ATTACK, CHASE, priority = 5) { !it.inAttackRange }
            .transition(FLEE, CHASE) { time >= it.tuning.fleeTime }
    }

    /** Seconds in the state [update] returned. */
    val timeInState: Float get() = machine.timeInState

    /** The state after [dt] seconds more, from [state] held for [time] seconds, given [senses]. */
    fun update(state: AiState, time: Float, senses: AiSenses, dt: Float): AiState {
        if (state == DEAD) {
            machine.restore(DEAD, time + dt)
            return DEAD
        }
        machine.restore(state, if (state == INVESTIGATE && senses.heardNoise) 0f else time)
        machine.update(senses, dt)
        return machine.current
    }
}
