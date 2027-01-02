package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.gait.CharacterFeet
import com.pafoid.skate.engine.gameplay.ground.GrindEdge
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.StepClimb
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
class GroundStateComponent(
    var footOffset: Float = 0f,
    @Range(min = 0.0) var probeStartHeight: Float = 0.1f,
    @Range(min = 0.0) var groundedDistance: Float = 0.05f,
    @Range(min = 0.0) var snapDistance: Float = 0.3f,
    @Range(min = 0.0) var sampleRadius: Float = 0.15f,
    var maxSlopeDeg: Float = 50f,
    @Range(min = 0.0) var stepHeight: Float = 0.3f,
    @Range(min = 0.0) var stepProbeDistance: Float = 0.4f,
    @Range(min = 0.0) var maxSnapSpeed: Float = 6f,
    var snapToGround: Boolean = true,
    var stepUp: Boolean = true,
) : Component() {

    @Transient
    var ground = GroundInfo()

    @Transient
    var groundTag: String? = null

    /** What a mounted rider can grind under his feet; null over anything else. */
    @Transient
    var grindEdge: GrindEdge? = null

    /** The surface id of the mesh underfoot; null for terrain (read at the point) or nothing underfoot. */
    @Transient
    var groundSurface: String? = null

    /** Seconds until a rider in the air comes down; NaN on the ground or with none under its fall. */
    @Transient
    var landingIn = Float.NaN

    @Transient
    val climb = StepClimb()

    @Transient
    val feet = CharacterFeet()

    @Transient
    var wasGrounded = false

    /** At the edge of a drop that is no stair: it falls off it and is not pulled down. */
    @Transient
    var atEdge = false

    /** [atEdge], with the middle of the feet already over the drop. */
    @Transient
    var pastEdge = false

    /** Sent up on purpose, until it no longer rises. */
    @Transient
    var jumping = false

    /** Has stood, or jumped, since it appeared. */
    @Transient
    var settled = false

    /** Placed a little above the ground and still dropping onto it: not a fall. */
    val isSettling: Boolean
        get() = !settled && ground.found && ground.walkable && ground.distance <= snapDistance

    /** Steep slopes count as airborne. */
    val isGrounded: Boolean get() = ground.standing

    val config: GroundConfig
        get() = GroundConfig(
            footOffset, probeStartHeight, groundedDistance, snapDistance, sampleRadius, maxSlopeDeg,
            stepHeight, stepProbeDistance, maxSnapSpeed, snapToGround, stepUp,
        )

    fun apply(config: GroundConfig) {
        footOffset = config.footOffset
        probeStartHeight = config.probeStartHeight
        groundedDistance = config.groundedDistance
        snapDistance = config.snapDistance
        sampleRadius = config.sampleRadius
        maxSlopeDeg = config.maxSlopeDeg
        stepHeight = config.stepHeight
        stepProbeDistance = config.stepProbeDistance
        maxSnapSpeed = config.maxSnapSpeed
        snapToGround = config.snapToGround
        stepUp = config.stepUp
    }

    override fun reset() {
        ground = GroundInfo()
        groundTag = null
        grindEdge = null
        groundSurface = null
        landingIn = Float.NaN
        climb.cancel()
        feet.lift()
        atEdge = false
        pastEdge = false
        jumping = false
        settled = false
        wasGrounded = false
    }
}

fun groundStateOf(config: GroundConfig) = GroundStateComponent().also { it.apply(config) }
