package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.navigation.NavAgentState
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

enum class NavAgentMode {
    CHARACTER,

    KINEMATIC,
}

/** In [NavAgentMode.CHARACTER] mode the object needs an Input State whose source is AI, and a Locomotion. */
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

    @Transient @Readout var status: NavAgentStatus = NavAgentStatus.IDLE

    /** Walking distance left along the path (m); 0 with no path. */
    @Transient @Readout var remainingDistance: Float = 0f

    /** Sends the agent to [position] (ignored while [targetName] names an object); [run] runs a character. */
    fun setDestination(position: Vector3f, run: Boolean = this.run) {
        state.destination.set(position)
        state.hasDestination = true
        this.run = run
    }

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
