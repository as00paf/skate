// Feature Showcase (SCR-12): drives [Vehicle] Car from the project actions showcase.drive (I forward, K reverse),
// showcase.steer (J left, L right) and showcase.brake (B). Rebind them in Key Bindings.
// Every fixed step it runs an overlap query: a box in front of the car (behind it while reversing). A barrier inside
// the box turns red, and with "assist" on the car brakes instead of driving into it.
// Parameters (select [Vehicle] Car, Script component):
// @param power: Float = 0.8
// @param maxSpeed: Float = 4
// @param assist: Bool = true
// @param lookAhead: Float = 1.5

import kotlin.math.atan2
import kotlin.math.sign

val barriers = listOf("[Vehicle] Barrier Front", "[Vehicle] Barrier Back")
val idle = Vector4f(0.95f, 0.8f, 0.2f, 1f)
val alert = Vector4f(0.95f, 0.2f, 0.15f, 1f)
/** Car centre to bumper (half its 1.6 m length) plus a small gap, in metres. */
val bumper = 0.9f

onFixedUpdate { ctx, _ ->
    val car = ctx.entity.getComponent<ScriptVehicle>() ?: return@onFixedUpdate
    val power = (ctx.properties["power"]?.toFloatOrNull() ?: 0.8f).coerceIn(0f, 1f)
    val maxSpeed = (ctx.properties["maxSpeed"]?.toFloatOrNull() ?: 4f).coerceIn(0.5f, 20f)
    val assist = ctx.properties["assist"] != "false"
    val lookAhead = (ctx.properties["lookAhead"]?.toFloatOrNull() ?: 1.5f).coerceIn(0.5f, 10f)

    val drive = ctx.input.action("showcase.drive")
    val direction = if (drive < 0f || car.speed < -0.5f) -1f else 1f

    // Overlap query: a car-wide box from the bumper out to lookAhead metres, turned with the car.
    val forward = car.forward
    val yaw = Math.toDegrees(atan2(forward.x, forward.z).toDouble()).toFloat()
    val center = Vector3f(forward).mul(direction * (bumper + lookAhead / 2f)).add(ctx.entity.transform.position)
    val ahead = ctx.physics.overlapBox(center, Vector3f(0.5f, 0.3f, lookAhead / 2f), yaw)
        .map { it.name }.filter { it in barriers }

    barriers.forEach { name ->
        ctx.scene.find(name)?.getComponent<ScriptMaterial>()?.color = if (name in ahead) alert else idle
    }

    // Speed limiter: full throttle well below maxSpeed, fading to none at it (in the direction being driven).
    val headroom = (maxSpeed - car.speed * sign(drive)).coerceIn(0f, 1f)
    val blocked = assist && ahead.isNotEmpty() && drive * direction > 0f
    car.throttle = if (blocked) 0f else drive * power * headroom
    car.brake = if (blocked) 1f else ctx.input.action("showcase.brake")
    car.steering = ctx.input.action("showcase.steer")
}
