package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import org.joml.Vector2f

/**
 * How far the wind has carried the clouds and changed their shape. When the wind changes they go on from where they
 * are; with a steady wind the distance is its speed times the environment's clock. [step] follows the wind on fixed
 * steps, so every machine sees the same sky.
 */
class CloudMotion {
    private val velocity = Vector2f()
    private var evolution = 0f
    private val carried = Vector2f()
    private val changed = Vector2f()

    /** The clock when the wind last changed; [carried] and [changed] are the distances until then. */
    private var since = 0f
    private var started = false
    private var replaying = false
    private val replayedDrift = Vector2f()
    private val replayedShape = Vector2f()
    private val wind = Vector2f()

    internal fun step(clouds: CloudLayerComponent, env: EnvironmentComponent) {
        val time = env.runtime.animationTime
        clouds.windVelocity(env, wind)
        if (time < since) reset()
        if (!started) {
            adopt(clouds)
            started = true
        } else if (velocity != wind || evolution != clouds.evolutionSpeed) {
            offsets(time, carried, changed)
            since = time
            adopt(clouds)
        }
    }

    private fun adopt(clouds: CloudLayerComponent) {
        velocity.set(wind)
        evolution = clouds.evolutionSpeed
    }

    private fun reset() {
        started = false
        since = 0f
        carried.zero()
        changed.zero()
    }

    /**
     * Metres the clouds have moved ([drift]) and their shape has ([shape]), both along x and z, at the time [env]
     * renders. Before the first [step] (a scene no system runs) as if today's wind had always blown.
     */
    internal fun at(clouds: CloudLayerComponent, env: EnvironmentComponent, drift: Vector2f, shape: Vector2f) {
        if (replaying) {
            drift.set(replayedDrift)
            shape.set(replayedShape)
            return
        }
        if (!started) {
            clouds.windVelocity(env, wind)
            adopt(clouds)
        }
        offsets(env.runtime.renderTime(), drift, shape)
    }

    private fun offsets(time: Float, drift: Vector2f, shape: Vector2f) {
        val seconds = time - since
        val reshaped = seconds * evolution
        shape.set(changed.x + velocity.x * reshaped, changed.y + velocity.y * reshaped)
        drift.set(carried.x + velocity.x * seconds, carried.y + velocity.y * seconds)
    }

    /** Shows recorded distances until [live]. */
    internal fun replay(driftX: Float, driftZ: Float, shapeX: Float, shapeZ: Float) {
        replaying = true
        replayedDrift.set(driftX, driftZ)
        replayedShape.set(shapeX, shapeZ)
    }

    internal fun live() {
        replaying = false
    }
}

/** The clouds' speed over the ground along x and z, m/s. */
internal fun CloudLayerComponent.windVelocity(env: EnvironmentComponent, out: Vector2f): Vector2f {
    val wind = env.wind()
    val direction = (if (followWind) wind.directionDeg else 0f) + windDirectionOffset
    return CloudMath.windVelocity(direction, (if (followWind) wind.speed else 1f) * windSpeedMultiplier, out)
}
