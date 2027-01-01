// A moving block of the Parkour test area, as a Skate Kotlin script. Attach to a Kinematic body: it goes to "travel"
// (x y z, from its place in the scene) and back at "speed" m/s, stops "wait" seconds at each end, and turns at "turn"
// degrees per second. It moves by its velocity, not its transform, so what stands on it is carried.
// On a Dynamic body with speed and turn 0 (the crate) it only does the last part:
//   - event "parkour.lab.go", sent when a station is chosen: back to its place in the scene, and starts again.

import org.joml.Vector3f

var home = Vector3f()
var rotation = Vector3f()
var travel = Vector3f()
var speed = 0f
var turn = 0f
var wait = 0f
var waited = 0f
var away = true

fun ScriptContext.number(name: String) = properties[name]?.toFloatOrNull() ?: 0f

onCreate { ctx ->
    home = Vector3f(ctx.entity.transform.position)
    rotation = Vector3f(ctx.entity.transform.rotation)
    val to = ctx.properties["travel"].orEmpty().split(" ").mapNotNull(String::toFloatOrNull)
    travel = if (to.size == 3) Vector3f(to[0], to[1], to[2]) else Vector3f()
    speed = ctx.number("speed")
    turn = Math.toRadians(ctx.number("turn").toDouble()).toFloat()
    wait = ctx.number("wait")
    waited = 0f
    away = true
    ctx.events.on("parkour.lab.go") {
        ctx.entity.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(home), Vector3f(rotation))
        waited = 0f
        away = true
    }
}

onFixedUpdate { ctx, dt ->
    val body = ctx.entity.getComponent(ScriptRigidBody::class) ?: return@onFixedUpdate
    if (turn != 0f) body.angularVelocity = Vector3f(0f, turn, 0f)
    if (speed == 0f) return@onFixedUpdate
    val length = travel.length()
    val along = Vector3f(ctx.entity.transform.position).sub(home).dot(travel) / length
    if (if (away) along >= length else along <= 0f) {
        waited = 0f
        away = !away
    }
    waited += dt
    val direction = if (away) speed else -speed
    body.linearVelocity = if (waited < wait) Vector3f() else Vector3f(travel).mul(direction / length)
}
