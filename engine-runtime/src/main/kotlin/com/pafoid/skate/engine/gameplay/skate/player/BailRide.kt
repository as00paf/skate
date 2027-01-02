package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion

/** Takes a skater through his [Bail]; holds no state of its own. [idle] puts his board in the IDLE state. */
internal class BailRide(
    private val skate: SkateStateComponent,
    private val rider: MountRiderComponent,
    private val ragdoll: () -> RagdollComponent?,
    private val idle: () -> Unit,
) {
    fun leaveBoard(input: CharacterInput, goofy: Boolean, dt: Float): CharacterMotion {
        val canFall = ragdoll()?.takeIf { Bail.FALL in skate.animations }
        rider.mounted = false
        rider.launch = skate.bailing.start(input, skate.bail, goofy, skate.facing.backward >= HALF, canFall)
        rider.mountSpin = null
        follow()
        return motion(input, dt)
    }

    /** Null while there is none; [walkOn] when it is over. */
    fun step(input: CharacterInput, dt: Float, walkOn: (CharacterInput) -> Unit): CharacterMotion? {
        if (!skate.bailing.active) return null
        if (skate.bailing.advance(input, ragdoll(), dt)) {
            follow()
        } else {
            stop()
            walkOn(input)
        }
        return if (skate.bailing.active) motion(input, dt) else null
    }

    /** At once on his feet, e.g. because he swims. */
    fun end() {
        if (skate.bailing.active) stop()
    }

    private fun stop() {
        skate.bailing.stop()
        ragdoll()?.takeIf { it.state in LIMP }?.state = RagdollState.BLENDING
        follow()
        idle()
    }

    private fun motion(input: CharacterInput, dt: Float) = skate.bailing.motion(input, ragdoll(), skate.animations, dt)

    private fun follow() {
        rider.steppingOff = skate.bailing.onHisWayDown
        rider.raised = skate.bailing.raised
        rider.down = skate.bailing.active
    }

    private companion object {
        const val HALF = 0.5f
        val LIMP = setOf(RagdollState.POWERED, RagdollState.RAGDOLL)
    }
}
