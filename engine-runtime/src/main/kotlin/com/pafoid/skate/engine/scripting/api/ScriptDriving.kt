package com.pafoid.skate.engine.scripting.api

import org.joml.Vector3f

/** Facade of a vehicle driver (name "VehicleDriver"): the computer drives the vehicle along a driving path. */
interface ScriptVehicleDriver {
    /** From 0 to 1: how much of the tyres' grip it uses, and how much throttle. */
    var skill: Float

    /** False: brakes and stands still, for a start grid or after the finish. */
    var driving: Boolean

    /**
     * The entity with the driving path, found by its name. Null: the path nearest to the vehicle; once it has chosen
     * one, that one is read here.
     */
    var path: ScriptEntity?

    /**
     * Times it has crossed the path's first point: 1 from the start line on, when it starts behind it. Set it to 0 when
     * the race starts again, after moving the vehicle back to the grid.
     */
    var lap: Int

    /** Metres along the path from its first point, after the last physics step. */
    val distance: Float

    /**
     * Puts the vehicle back on the path where it last drove on it, at rest and facing along it, on the next physics
     * steps: as soon as no other vehicle is within 6 m, or further back while one stays there. False without a path or
     * when the driver is disabled.
     */
    fun putBack(): Boolean
}

/**
 * Facade of a driving path (name "DrivingPath"): the smooth line through its points, in metres from the first one. On a
 * loop a distance below 0 or past [length] comes round again; otherwise it stays at the end.
 */
interface ScriptDrivingPath {
    /** Metres from the first point to the last, or once round a loop; 0 with too few points. */
    val length: Float

    /** Distance along the path of the place nearest to [position]; null with too few points. */
    fun distanceAt(position: Vector3f): Float?

    /** The point at [distance], [offset] metres to the right of the line; null with too few points. */
    fun pointAt(distance: Float, offset: Float = 0f): Vector3f?

    /** The way the path goes at [distance], level and one metre long; null with too few points. */
    fun directionAt(distance: Float): Vector3f?
}
