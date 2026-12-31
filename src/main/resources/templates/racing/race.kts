// Racing time trial as a Skate Kotlin script. Attach it to one entity of the Racing scene.
// The car ("Car") is the engine's wheeled vehicle. This script:
//   - drives it from the project actions racing.drive (W/S, arrows, triggers) and racing.steer (A/D, arrows, stick).
//     Holding "back" brakes while the car rolls forward, then reverses. racing.handbrake (Space, gamepad B) locks the
//     rear wheels for drifts and hairpins. The script passes the inputs on as they are: the car's Vehicle Assists
//     component eases the steering at speed and keeps the wheels from spinning and locking;
//   - checks the gates Gate_0 (start/finish), Gate_1, ... in order. A gate is passed when the car crosses its line
//     (the gate object's local X axis) driving along its local +Z, between its posts. Move or turn a gate in the
//     editor and the checkpoint follows;
//   - starts the clock at the first crossing of the start line and times LAPS laps (lap, last-lap and best-lap times);
//   - puts the car back on the last gate passed when it lies on its side or roof for FLIP_SECONDS, or falls below
//     FALL_HEIGHT;
//   - restarts the race from the start on a tap of racing.reset (R, gamepad Y), and puts the car back on the last gate
//     passed when it is held for HOLD_SECONDS. The best lap stays until the game is closed.

import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

val LAPS = 3
/** Half a gate's width, from the centre line to the posts (m). */
val GATE_HALF_WIDTH = 7.6f
/** Below this speed (m/s), holding back reverses instead of braking. */
val REVERSE_BELOW = 1f
val FLIP_SECONDS = 1.5f
/** How long racing.reset is held to go back to the last gate instead of the start (s). */
val HOLD_SECONDS = 0.6f
/** The car's up vector's height below which it counts as on its side or roof. */
val FLIP_UP = 0.3f
val FALL_HEIGHT = -5f
/** Height above a gate's centre the car is put back at (m). */
val RESPAWN_HEIGHT = 1.1f
val NEXT_COLOR = Vector4f(1f, 0.85f, 0.1f, 1f)
val OTHER_COLOR = Vector4f(0.95f, 0.95f, 0.95f, 1f)

var start = Vector3f()
var startRotation = Vector3f()
var previous = Vector3f()
/** Index of the gate to drive through next; 0 is the start/finish line. */
var next = 0
/** Index of the last gate passed, -1 before the start. */
var lastGate = -1
var lap = 0
var running = false
var finished = false
var time = 0f
var lapStart = 0f
var lastLap = -1f
var best = -1f
var flipTime = 0f
var resetTime = 0f

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun format(t: Float): String {
    if (t < 0f) return "-"
    val s = t.toInt()
    return "%d:%02d.%d".format(s / 60, s % 60, ((t - s) * 10).toInt())
}

/** The gates Gate_0, Gate_1, ... up to the first missing one. */
fun gates(ctx: ScriptContext): List<ScriptEntity> {
    val list = mutableListOf<ScriptEntity>()
    while (true) list += ctx.scene.find("Gate_${list.size}") ?: return list
}

/** The driving direction (x, z) of [gate]: its local +Z turned by its yaw. */
fun direction(gate: ScriptEntity): Pair<Float, Float> {
    val yaw = Math.toRadians(gate.transform.rotation.y.toDouble())
    return sin(yaw).toFloat() to cos(yaw).toFloat()
}

/** True when the move from [from] to [to] crosses [gate]'s line forward, between its posts. */
fun crossed(gate: ScriptEntity, from: Vector3f, to: Vector3f): Boolean {
    val c = gate.transform.position
    val (dx, dz) = direction(gate)
    val before = (from.x - c.x) * dx + (from.z - c.z) * dz
    val after = (to.x - c.x) * dx + (to.z - c.z) * dz
    val across = (to.x - c.x) * dz - (to.z - c.z) * dx
    return before < 0f && after >= 0f && abs(across) <= GATE_HALF_WIDTH
}

fun restart(ctx: ScriptContext, car: ScriptEntity) {
    car.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(start), Vector3f(startRotation))
    previous = Vector3f(start)
    next = 0
    lastGate = -1
    lap = 0
    running = false
    finished = false
    time = 0f
    lapStart = 0f
    lastLap = -1f
    flipTime = 0f
}

/** Puts the car back on the last gate passed (the start before the first), facing along it. */
fun respawn(ctx: ScriptContext, car: ScriptEntity) {
    val gate = if (lastGate >= 0) gates(ctx).getOrNull(lastGate) else null
    val position = gate?.let { Vector3f(it.transform.position).add(0f, RESPAWN_HEIGHT, 0f) } ?: Vector3f(start)
    val rotation = gate?.let { Vector3f(0f, it.transform.rotation.y, 0f) } ?: Vector3f(startRotation)
    car.getComponent(ScriptRigidBody::class)?.teleport(position, rotation)
    previous = Vector3f(position)
    flipTime = 0f
}

/** The car's up vector's height, from its Euler rotation (degrees, XYZ). */
fun upHeight(car: ScriptEntity): Float {
    val r = car.transform.rotation
    val q = Quaternionf().rotationXYZ(
        Math.toRadians(r.x.toDouble()).toFloat(), Math.toRadians(r.y.toDouble()).toFloat(), Math.toRadians(r.z.toDouble()).toFloat(),
    )
    return Vector3f(0f, 1f, 0f).rotate(q).y
}

/** The gate after [gateIndex] was passed: starts the clock, ends a lap or the race. */
fun pass(gateIndex: Int, gateCount: Int) {
    lastGate = gateIndex
    if (gateIndex == 0) {
        if (!running) {
            running = true
            lap = 1
            time = 0f
            lapStart = 0f
        } else {
            lastLap = time - lapStart
            if (best < 0f || lastLap < best) best = lastLap
            if (lap >= LAPS) {
                running = false
                finished = true
            } else {
                lap++
                lapStart = time
            }
        }
    }
    next = (gateIndex + 1) % gateCount
}

onCreate { ctx ->
    ctx.scene.find("Car")?.let {
        start = Vector3f(it.transform.position)
        startRotation = Vector3f(it.transform.rotation)
        previous = Vector3f(start)
    }
    next = 0
    lastGate = -1
    lap = 0
    running = false
    finished = false
    time = 0f
    lastLap = -1f
    flipTime = 0f
    resetTime = 0f
}

onUpdate { ctx, dt ->
    val car = ctx.scene.find("Car") ?: return@onUpdate
    val vehicle = car.getComponent(ScriptVehicle::class)

    val held = resetTime
    resetTime = if (ctx.input.action("racing.reset") > 0.5f) held + dt else 0f
    if (held < HOLD_SECONDS && resetTime >= HOLD_SECONDS && !finished) {
        respawn(ctx, car)
        return@onUpdate
    }
    if (resetTime == 0f && held > 0f && (held < HOLD_SECONDS || finished)) {
        restart(ctx, car)
        return@onUpdate
    }

    if (vehicle != null) {
        if (finished) {
            vehicle.throttle = 0f
            vehicle.brake = 1f
            vehicle.handBrake = 1f
            vehicle.steering = 0f
        } else {
            val drive = ctx.input.action("racing.drive")
            if (drive < 0f && vehicle.speed > REVERSE_BELOW) {
                vehicle.throttle = 0f
                vehicle.brake = -drive
            } else {
                vehicle.throttle = drive
                vehicle.brake = 0f
            }
            vehicle.steering = ctx.input.action("racing.steer")
            vehicle.handBrake = ctx.input.action("racing.handbrake")
        }
    }

    val position = Vector3f(car.transform.position)
    flipTime = if (upHeight(car) < FLIP_UP) flipTime + dt else 0f
    if (flipTime >= FLIP_SECONDS || position.y < FALL_HEIGHT) {
        respawn(ctx, car)
        return@onUpdate
    }

    if (running) time += dt
    val gates = gates(ctx)
    if (!finished && gates.isNotEmpty()) {
        val gate = gates[next.coerceIn(0, gates.size - 1)]
        if (crossed(gate, previous, position)) pass(next, gates.size)
    }
    previous = position

    text(ctx, "LapText")?.args = listOf("$lap", "$LAPS")
    text(ctx, "TimeText")?.args = listOf(format(time))
    text(ctx, "LastLapText")?.args = listOf(format(lastLap))
    text(ctx, "BestText")?.args = listOf(format(best))
    text(ctx, "SpeedText")?.args = listOf("${abs((vehicle?.speed ?: 0f) * 3.6f).toInt()}")
    text(ctx, "HintText")?.let { hint ->
        if (finished) { hint.key = "racing.finished"; hint.args = listOf(format(time), format(best)) }
        else if (!running) { hint.key = "racing.ready"; hint.args = emptyList() }
        else { hint.key = "racing.next"; hint.args = emptyList() }
    }
    ctx.scene.find("HintPanel")?.getComponent(ScriptUiElement::class)?.visible = !running
    ctx.scene.find("NextPanel")?.getComponent(ScriptUiElement::class)?.visible = running
    gates.forEachIndexed { i, gate ->
        ctx.scene.find("${gate.name}_Banner")?.getComponent(ScriptMaterial::class)?.color =
            if (!finished && i == next && (running || i == 0)) NEXT_COLOR else OTHER_COLOR
    }
}
