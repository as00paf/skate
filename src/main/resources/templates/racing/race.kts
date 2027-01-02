// Racing rules as a Skate Kotlin script: a time trial, or a race against three to five computer-driven cars. Attach it to
// one entity of the Racing scene.
// On Play the canvas "Choice" asks for the mode: TrialButton, or Race3Button, Race4Button and Race5Button.
// The car ("Car") is the engine's wheeled vehicle. This script:
//   - drives it from the project actions racing.drive (W/S, arrows, triggers) and racing.steer (A/D, arrows, stick).
//     Holding "back" brakes while the car rolls forward, then reverses. racing.handbrake (Space, gamepad B) locks the
//     rear wheels for drifts and hairpins. The script passes the inputs on as they are: the car's Vehicle Assists
//     component eases the steering at speed and keeps the wheels from spinning and locking;
//   - checks the gates Gate_0 (start/finish), Gate_1, ... in order. A gate is passed when the car crosses its line
//     (the gate object's local X axis) driving along its local +Z, between its posts. Move or turn a gate in the
//     editor and the checkpoint follows;
//   - times LAPS laps (lap, last-lap and best-lap times). In a time trial the clock starts at the first crossing of the
//     start line, in a race at the end of the countdown;
//   - in a race, puts the RIVALS on the grid behind the start line of "RacingLine" with the player last, lets them go
//     together, ranks them by laps and distance along that line, and lists who finished when. Each rival's Vehicle Driver
//     drives it: its Skill is how fast it is. Nobody waits for the player;
//   - puts the car back on the last gate passed when it lies on its side or roof for FLIP_SECONDS, or falls below
//     FALL_HEIGHT;
//   - restarts the race from the start on a tap of racing.reset (R, gamepad Y), and puts the car back on the last gate
//     passed when it is held for HOLD_SECONDS. racing.mode (M, gamepad Back) returns to the choice. The best lap stays
//     until the game is closed.

import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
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

val COUNTDOWN = 3f
/** How long "GO!" stays (s). */
val GO_SECONDS = 1f
/** Metres between two rows of the grid, and from its middle to each of its two columns. */
val GRID_ROW = 8f
val GRID_COLUMN = 3f
/** Where a car can be put back beside a gate's centre (m), when another car stands there. */
val LANES = listOf(0f, 3.5f, -3.5f)
/** Metres that must be free around it. */
val ROOM = 6f
/** Metres around the start line where being just before or just behind it is told by the gates, not by the distance. */
val LINE_SLACK = 50f

class Racer(val entity: String, val nameKey: String, val color: Vector4f)

val PLAYER = Racer("Car", "racing.car.you", Vector4f(1f, 0.62f, 0.25f, 1f))
val RIVALS = listOf(
    Racer("Car_Blue", "racing.car.blue", Vector4f(0.45f, 0.68f, 1f, 1f)),
    Racer("Car_Green", "racing.car.green", Vector4f(0.45f, 0.9f, 0.5f, 1f)),
    Racer("Car_White", "racing.car.white", Vector4f(1f, 1f, 1f, 1f)),
    Racer("Car_Purple", "racing.car.purple", Vector4f(0.8f, 0.55f, 1f, 1f)),
    Racer("Car_Red", "racing.car.red", Vector4f(1f, 0.42f, 0.38f, 1f)),
)
val RACE_BUTTONS = mapOf("TrialButton" to 0, "Race3Button" to 3, "Race4Button" to 4, "Race5Button" to 5)

/** Where the scene has the car: the start of a time trial. */
var trialPlace = Vector3f()
var trialRotation = Vector3f()
/** Where this run starts. */
var start = Vector3f()
var startRotation = Vector3f()
var previous = Vector3f()
var choosing = true
/** The rivals of this race in the order of the grid, the fastest first; none in a time trial. */
var rivals: List<Racer> = emptyList()
/** Seconds since the race was let go, below 0 during the countdown. It runs on after the player's finish. */
var clock = 0f
/** Who finished, in that order, and when. */
val finishers = linkedMapOf<Racer, Float>()
/** Each gate's distance along the racing line; the start line's is the whole lap. */
var gateDistances: List<Float> = emptyList()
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
/** True while the car waits for room at the gate it goes back to. */
var goingBack = false

fun isRace() = rivals.isNotEmpty()

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun show(ctx: ScriptContext, name: String, visible: Boolean) {
    ctx.scene.find(name)?.getComponent(ScriptUiElement::class)?.visible = visible
}

fun line(ctx: ScriptContext) = ctx.scene.find("RacingLine")?.getComponent(ScriptDrivingPath::class)

fun driver(ctx: ScriptContext, racer: Racer) = ctx.scene.find(racer.entity)?.getComponent(ScriptVehicleDriver::class)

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

/** Place [slot] of the grid, two cars to a row, the first right behind the start line: position and rotation. */
fun gridPlace(line: ScriptDrivingPath, slot: Int): Pair<Vector3f, Vector3f>? {
    val along = -GRID_ROW * (1 + slot / 2)
    val place = line.pointAt(along, if (slot % 2 == 0) GRID_COLUMN else -GRID_COLUMN) ?: return null
    val way = line.directionAt(along) ?: return null
    val yaw = Math.toDegrees(atan2(way.x, way.z).toDouble()).toFloat()
    return place.add(0f, RESPAWN_HEIGHT, 0f) to Vector3f(0f, yaw, 0f)
}

fun place(car: ScriptEntity, position: Vector3f, rotation: Vector3f) {
    car.transform.position.set(position)
    car.transform.rotation.set(rotation)
    car.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(position), Vector3f(rotation))
}

/** Puts every car of this run where it starts, and everything back to zero. */
fun restart(ctx: ScriptContext) {
    start = Vector3f(trialPlace)
    startRotation = Vector3f(trialRotation)
    val line = line(ctx)
    if (line != null) {
        for (racer in RIVALS) {
            val car = ctx.scene.find(racer.entity) ?: continue
            car.active = racer in rivals
            val grid = gridPlace(line, rivals.indexOf(racer)) ?: continue
            if (!car.active) continue
            place(car, grid.first, grid.second)
            driver(ctx, racer)?.let {
                it.driving = false
                it.lap = 0
            }
        }
        if (isRace()) gridPlace(line, rivals.size)?.let {
            start = it.first
            startRotation = it.second
        }
        gateDistances = gates(ctx).mapIndexed { i, gate ->
            if (i == 0) line.length else line.distanceAt(gate.transform.position) ?: line.length
        }
    }
    ctx.scene.find(PLAYER.entity)?.let { place(it, start, startRotation) }
    previous = Vector3f(start)
    next = 0
    lastGate = -1
    lap = 0
    running = false
    finished = false
    time = 0f
    clock = -COUNTDOWN
    finishers.clear()
    lapStart = 0f
    lastLap = -1f
    flipTime = 0f
    resetTime = 0f
    goingBack = false
}

/** Starts a race against the first [count] RIVALS, or a time trial for 0. */
fun begin(ctx: ScriptContext, count: Int) {
    choosing = false
    rivals = RIVALS.take(count).sortedByDescending { driver(ctx, it)?.skill ?: 0f }
    restart(ctx)
}

fun choose(ctx: ScriptContext) {
    choosing = true
    rivals = emptyList()
    restart(ctx)
}

fun isFree(ctx: ScriptContext, place: Vector3f) =
    rivals.none { (ctx.scene.find(it.entity)?.transform?.position?.distance(place) ?: ROOM) < ROOM }

/**
 * Puts the car back on the last gate passed (the start before the first), facing along it, beside a rival that stands
 * there. Without any room it waits for the next frame.
 */
fun respawn(ctx: ScriptContext, car: ScriptEntity) {
    val gate = if (lastGate >= 0) gates(ctx).getOrNull(lastGate) else null
    val rotation = gate?.let { Vector3f(0f, it.transform.rotation.y, 0f) } ?: Vector3f(startRotation)
    val places = if (gate == null) listOf(Vector3f(start)) else LANES.map { beside ->
        val (dx, dz) = direction(gate)
        Vector3f(gate.transform.position).add(dz * beside, RESPAWN_HEIGHT, -dx * beside)
    }
    val position = places.firstOrNull { isFree(ctx, it) }
    goingBack = position == null
    if (position == null) return
    car.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(position), rotation)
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
        if (lap == 0) {
            running = true
            lap = 1
            lapStart = time
        } else {
            lastLap = time - lapStart
            if (best < 0f || lastLap < best) best = lastLap
            if (lap >= LAPS) {
                running = false
                finished = true
                finishers[PLAYER] = time
            } else {
                lap++
                lapStart = time
            }
        }
    }
    next = (gateIndex + 1) % gateCount
}

/** How far the player is: whole laps and metres, never past the gate still to be driven through. */
fun playerProgress(line: ScriptDrivingPath, position: Vector3f): Float {
    val along = line.distanceAt(position) ?: return 0f
    val goal = gateDistances.getOrElse(next) { line.length }
    return lap * line.length + when {
        lastGate == 0 && along > line.length - LINE_SLACK -> along - line.length
        next == 0 && along < LINE_SLACK -> line.length
        else -> minOf(along, goal)
    }
}

/** Everyone in the race, the first one first: who finished, then the others by how far they are. */
fun order(ctx: ScriptContext, position: Vector3f): List<Racer> {
    val line = line(ctx) ?: return emptyList()
    val progress = (rivals + PLAYER).filter { it !in finishers }.associateWith { racer ->
        if (racer === PLAYER) playerProgress(line, position)
        else driver(ctx, racer)?.let { it.lap * line.length + it.distance } ?: 0f
    }
    return finishers.keys.toList() + progress.keys.sortedByDescending { progress.getValue(it) }
}

/** Runs the countdown and the race's clock, and notes the rivals that finish. */
fun race(ctx: ScriptContext, dt: Float) {
    val waited = clock < 0f
    clock += dt
    if (waited && clock >= 0f) {
        running = true
        rivals.forEach { driver(ctx, it)?.driving = true }
    }
    rivals.filter { it !in finishers && (driver(ctx, it)?.lap ?: 0) > LAPS }.forEach { finishers[it] = clock }
}

fun drive(ctx: ScriptContext, vehicle: ScriptVehicle) {
    if (choosing || finished || isRace() && clock < 0f) {
        vehicle.throttle = 0f
        vehicle.brake = 1f
        vehicle.handBrake = 1f
        vehicle.steering = 0f
        return
    }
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

/** One line of a list of cars ("Rank_1", "Result_1", ...): place, name and, with [times], when it finished. */
fun showRows(ctx: ScriptContext, name: String, racers: List<Racer>, times: Boolean) {
    for (i in 0..RIVALS.size) {
        val racer = racers.getOrNull(i)
        show(ctx, "$name${i + 1}", racer != null)
        if (racer == null) continue
        text(ctx, "$name${i + 1}_Name")?.let {
            it.args = listOf("${i + 1}", "@${racer.nameKey}")
            it.color = racer.color
        }
        if (times) text(ctx, "$name${i + 1}_Time")?.args = listOf(format(finishers[racer] ?: -1f))
    }
}

fun showRace(ctx: ScriptContext, position: Vector3f) {
    val going = isRace() && clock >= 0f
    val order = if (going) order(ctx, position) else emptyList()
    val place = order.indexOf(PLAYER) + 1
    show(ctx, "PlacePanel", going && !finished)
    text(ctx, "PlaceText")?.args = listOf("$place", "${order.size}")
    showRows(ctx, "Rank_", if (finished) emptyList() else order, times = false)
    showRows(ctx, "Result_", if (finished) order else emptyList(), times = true)
    show(ctx, "AgainPanel", finished)
    show(ctx, "CountText", isRace() && clock < GO_SECONDS)
    text(ctx, "CountText")?.let {
        it.key = if (clock < 0f) "racing.count" else "racing.go"
        it.args = if (clock < 0f) listOf("${ceil(-clock).toInt()}") else emptyList()
    }
    text(ctx, "HintText")?.let { hint ->
        val (key, args) = when {
            finished && !isRace() -> "racing.finished" to listOf(format(time), format(best))
            finished && place == 1 -> "racing.won" to listOf(format(time))
            finished -> "racing.lost" to listOf("$place", "${order.size}")
            running -> "racing.next" to emptyList()
            isRace() -> "racing.grid" to emptyList()
            else -> "racing.ready" to emptyList()
        }
        hint.key = key
        hint.args = args
    }
    show(ctx, "Choice", choosing)
    show(ctx, "HintText", !choosing)
    show(ctx, "HintPanel", !running && !choosing)
    show(ctx, "NextPanel", running)
}

onCreate { ctx ->
    ctx.scene.find(PLAYER.entity)?.let {
        trialPlace = Vector3f(it.transform.position)
        trialRotation = Vector3f(it.transform.rotation)
    }
    choose(ctx)
    ctx.events.on(ScriptUiEvents.CLICKED) { payload ->
        val count = RACE_BUTTONS[(payload as? ScriptUiClick)?.entity?.name]
        if (choosing && count != null) begin(ctx, count)
    }
}

onUpdate { ctx, dt ->
    val car = ctx.scene.find(PLAYER.entity) ?: return@onUpdate
    val vehicle = car.getComponent(ScriptVehicle::class)
    vehicle?.let { drive(ctx, it) }
    if (isRace()) race(ctx, dt)

    if (!choosing) {
        if (ctx.input.wasActionPressed("racing.mode")) {
            choose(ctx)
            return@onUpdate
        }
        val held = resetTime
        resetTime = if (ctx.input.action("racing.reset") > 0.5f) held + dt else 0f
        if (held < HOLD_SECONDS && resetTime >= HOLD_SECONDS && !finished) goingBack = true
        if (resetTime == 0f && held > 0f && (held < HOLD_SECONDS || finished)) {
            restart(ctx)
            return@onUpdate
        }
    }

    val position = Vector3f(car.transform.position)
    flipTime = if (upHeight(car) < FLIP_UP) flipTime + dt else 0f
    if (flipTime >= FLIP_SECONDS || position.y < FALL_HEIGHT) goingBack = true
    if (goingBack) {
        respawn(ctx, car)
        if (!goingBack) return@onUpdate
    }

    if (running) time = if (isRace()) clock else time + dt
    val gates = gates(ctx)
    if (!finished && !choosing && gates.isNotEmpty()) {
        val gate = gates[next.coerceIn(0, gates.size - 1)]
        if (crossed(gate, previous, position)) pass(next, gates.size)
    }
    previous = position

    text(ctx, "LapText")?.args = listOf("$lap", "$LAPS")
    text(ctx, "TimeText")?.args = listOf(format(time))
    text(ctx, "LastLapText")?.args = listOf(format(lastLap))
    text(ctx, "BestText")?.args = listOf(format(best))
    text(ctx, "SpeedText")?.args = listOf("${abs((vehicle?.speed ?: 0f) * 3.6f).toInt()}")
    showRace(ctx, position)
    gates.forEachIndexed { i, gate ->
        ctx.scene.find("${gate.name}_Banner")?.getComponent(ScriptMaterial::class)?.color =
            if (!finished && i == next && (running || i == 0)) NEXT_COLOR else OTHER_COLOR
    }
}
