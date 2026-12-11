package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.navigation.NavAgentState
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/** How a [NavAgentComponent] moves its object. */
enum class NavAgentMode {
    /** Drives the object's own character controller (its Locomotion) through an AI input: walk, run, stairs, animation. */
    CHARACTER,

    /** Moves the object directly at [NavAgentComponent.speed] along the floor (drones, simple movers). */
    KINEMATIC,
}

/**
 * Walks its object to a destination over the scene's Navigation (`NavAgentSystem`): finds the path, follows its
 * corners, re-plans every [repathInterval] s or when the destination moves [repathDistance], and steers round other
 * agents within [neighborDistance] (looking [avoidanceTime] s ahead; an agent gives way to a higher
 * [avoidancePriority]). The destination is [targetName]'s position when set, else what [setDestination] asks.
 *
 * In [NavAgentMode.CHARACTER] mode the object needs an Input State whose source is AI, and a Locomotion; [run] runs.
 */
@Serializable
class NavAgentComponent(
    var mode: NavAgentMode = NavAgentMode.CHARACTER,
    @GameObjectRef var targetName: String = "",
    var run: Boolean = false,
    @Range(min = 0.0, max = 50.0) var speed: Float = 3f,
    @Range(min = 0.0, max = 20.0) var stoppingDistance: Float = 0.5f,
    @Range(min = 0.05, max = 5.0) var radius: Float = 0.35f,
    @Range(min = 0.0, max = 100.0) var avoidancePriority: Int = 50,
    @Range(min = 0.1, max = 10.0) var avoidanceTime: Float = 2f,
    @Range(min = 0.0, max = 50.0) var neighborDistance: Float = 6f,
    @Range(min = 0.1, max = 30.0) var repathInterval: Float = 1f,
    @Range(min = 0.05, max = 50.0) var repathDistance: Float = 1f,
    var debugDraw: Boolean = false,
) : Component() {

    @Transient @JvmTransient val state = NavAgentState()

    /** What the agent is doing now. */
    @Transient @Readout var status: NavAgentStatus = NavAgentStatus.IDLE

    /** Walking distance left along the path (m); 0 with no path. */
    @Transient @Readout var remainingDistance: Float = 0f

    /** Sends the agent to [position] (ignored while [targetName] names an object); [run] runs a character. */
    fun setDestination(position: Vector3f, run: Boolean = this.run) {
        state.destination.set(position)
        state.hasDestination = true
        this.run = run
    }

    /** Stops where it is and forgets the destination. */
    fun stop() {
        state.clear()
        status = NavAgentStatus.IDLE
        remainingDistance = 0f
    }

    val arrived: Boolean get() = status == NavAgentStatus.ARRIVED

    override fun reset() {
        stop()
    }
}
