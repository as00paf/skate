package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

/** How a vehicle answers its driver. Every assist is a strength: 0 is off, 1 is full. */
@Serializable
data class VehicleDriveConfig(
    /** How fast the steering follows the input away from centre, in full inputs per second; 0 is at once. */
    @field:Range(min = 0.0, max = 100.0, step = 0.1)
    var steerRate: Float = 4f,
    /** How fast the steering goes back to centre, in full inputs per second; 0 is at once. */
    @field:Range(min = 0.0, max = 100.0, step = 0.1)
    var steerReturnRate: Float = 7f,
    /** Share of `VehicleComponent.maxSteerAngle` at full input against speed in m/s. */
    val steerSpeedCurve: MutableList<CurvePoint> = defaultSteerSpeedCurve(),
    /**
     * Cuts the throttle when a driven wheel spins faster than [tractionSlip]. Like [antiLock], it works only on tyres
     * whose `WheelConfig.longitudinalFriction` starts near its peak instead of at 0.
     */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var tractionControl: Float = 1f,
    /** Slip ratio the traction control holds; the tyres grip best near the peak of their longitudinal curve. */
    @field:Range(min = 0.01, max = 1.0, step = 0.01)
    var tractionSlip: Float = 0.08f,
    /** Eases the brake of each wheel that is about to lock. The hand brake still locks its wheels. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var antiLock: Float = 1f,
    /** Slip ratio the anti-lock brakes hold. */
    @field:Range(min = 0.01, max = 1.0, step = 0.01)
    var antiLockSlip: Float = 0.08f,
    /** Steers by itself: straightens a slide wider than [driftHelpAngle], and holds a drift. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var driftHelp: Float = 1f,
    /** Angle between the vehicle's heading and its motion where [driftHelp] starts, in degrees. */
    @field:Range(min = 0.0, max = 90.0, step = 0.5)
    var driftHelpAngle: Float = 8f,
    /**
     * Share of the sideways grip the rear tyres keep in a drift: more corners tighter, but over about 0.6 the slide
     * closes by itself. The hand brake with steering starts a drift, and throttle with steering holds it; without
     * either the vehicle straightens. 1 turns drifting off.
     */
    @field:Range(min = 0.1, max = 1.0, step = 0.01)
    var driftGrip: Float = 0.5f,
    /**
     * Slide angle a drift holds at full steering, in degrees, at most a little over the largest steering angle.
     * Steering against the drift slowly narrows it.
     */
    @field:Range(min = 10.0, max = 45.0, step = 0.5)
    var driftAngle: Float = 31f,
    /** With every wheel off the ground: levels the vehicle, and the steering turns it. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var airControl: Float = 0.5f,
)

/** Full lock at parking speed, then about what a road car needs for 1 g of cornering. */
fun defaultSteerSpeedCurve(): MutableList<CurvePoint> = mutableListOf(
    CurvePoint(6f, 1f),
    CurvePoint(10f, 0.52f),
    CurvePoint(15f, 0.32f),
    CurvePoint(22f, 0.195f),
    CurvePoint(33f, 0.135f),
    CurvePoint(60f, 0.1f),
)
