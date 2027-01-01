package com.pafoid.skate.engine.gameplay.skate.net
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.pushed
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.PredictionModel
import kotlin.math.atan2
import kotlin.math.sqrt

const val SKATER_PREDICTION_MODEL_ID = "skate"
private const val STEER_GAIN = 2.0
private const val OLLIE_HOLD_TICKS = 3

/**
 * Demo input: pushes up to [cruiseSpeed] but not past it, carves a circle of [radius] m around the origin, ollies every
 * [ollieEveryTicks].
 */
class SkaterPredictionModel(
    private val config: SkateControllerConfig = SkateControllerConfig(),
    private val radius: Float = 1.8f,
    private val cruiseSpeed: Float = 3f,
    private val ollieEveryTicks: Int = 150,
) : PredictionModel {
    override val step = SkaterPredictionStep(config)

    /**
     * Rides counter-clockwise around a circle, bent toward it when off it. The step turns by -steer, so it steers
     * against the error.
     */
    override fun demoInput(view: GameObject, tick: Int): ByteArray {
        val t = view.getComponent<Transform>() ?: return SkaterNetInput().encode()
        val x = t.translation.x
        val z = t.translation.z
        val distance = sqrt(x * x + z * z)
        val radial = if (distance > 1e-3f) (distance - radius) / radius else -1f
        val tangentYaw = atan2(-z, x).toDouble()
        val desiredYaw = tangentYaw - radial.coerceIn(-1f, 1f) * (Math.PI / 2.5)
        val yaw = MotionMath.yawOfRotation(t.orientation).toDouble()
        val error = Math.IEEEremainder(desiredYaw - yaw, 2 * Math.PI)
        val steer = (-error * STEER_GAIN).toFloat().coerceIn(-1f, 1f)
        val speed = SkaterPredictionStep.speed(view)
        return SkaterNetInput(
            steer = steer,
            push = config.push.pushed(speed, share = 1f, mongo = false) < cruiseSpeed,
            ollie = ollieEveryTicks > 0 && tick % ollieEveryTicks < OLLIE_HOLD_TICKS,
        ).encode()
    }
}
