// Parkour course timer as a Skate Kotlin script. Attach to one entity of the Parkour scene.
// The runner moves with the engine's own components (PlayerController, Locomotion, Traversal); this script only:
//   - starts the clock when "Runner" leaves the start, stops it on the "Goal" pad and keeps the best time;
//   - shows a hint for the obstacle ahead ("HintText") and the time ("TimeText", "BestText");
//   - puts the runner back at the start on the parkour.restart action (Project Settings > Input);
//   - puts the runner back at the last station it reached when it falls off the course (below FALL_HEIGHT) or into one
//     of the pits past the pool (below PIT_HEIGHT), the clock still running;
//   - keeps that station and its time in ctx.saves.data, so a loaded save continues from there.
// The course runs along -Z; the hints change at the Z positions in HINTS. Left of it is the test area, which lab.kts runs:
// going there gives the run up.

import org.joml.Vector3f
import kotlin.math.abs

val RESTART = "parkour.restart"
val STATION = "parkour.station"
val STATION_TIME = "parkour.station.time"
val START_RADIUS = 1.5f
val GOAL_HALF = 1.5f
val FALL_HEIGHT = -5f
/** Left of this X he is in the test area. */
val COURSE_LEFT = -10.5f
val PIT_HEIGHT = -2f
/** The pits start past the pool, whose water is deeper than PIT_HEIGHT. */
val PITS_FROM = -131f
/** The runner has reached a station when it passes its Z with its feet no lower than this. */
val REACH_HEIGHT = -0.3f
/** The stations from the start: the Z where each begins, on clear floor, and its hint. */
val HINTS = listOf(
    -3f to "parkour.hint.vault",
    -15f to "parkour.hint.stairs",
    -27f to "parkour.hint.step",
    -39f to "parkour.hint.wallrun",
    -51f to "parkour.hint.ledge",
    -63f to "parkour.hint.drop",
    -75f to "parkour.hint.shimmy",
    -87f to "parkour.hint.climb",
    -99f to "parkour.hint.ladder",
    -111f to "parkour.hint.pool",
    -131f to "parkour.hint.slide",
    -143f to "parkour.hint.crawl",
    -158f to "parkour.hint.balance",
    -174f to "parkour.hint.pole",
    -185f to "parkour.hint.bars",
    -201f to "parkour.hint.swing",
    -215f to "parkour.hint.sidewall",
    -235f to "parkour.hint.goal",
)

var start = Vector3f()
var startRotation = Vector3f()
var running = false
var finished = false
var time = 0f
var best = -1f
/** Index in HINTS of the last station reached, -1 at the start. */
var station = -1
var loaded = false

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun format(t: Float): String {
    val s = t.toInt()
    return "%d:%02d.%d".format(s / 60, s % 60, ((t - s) * 10).toInt())
}

fun reset(ctx: ScriptContext) {
    running = false
    finished = false
    time = 0f
    forgetStation(ctx)
    ctx.scene.find("Runner")?.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(start), Vector3f(startRotation))
}

fun forgetStation(ctx: ScriptContext) {
    station = -1
    ctx.saves.data.remove(STATION)
    ctx.saves.data.remove(STATION_TIME)
}

fun reach(ctx: ScriptContext, p: Vector3f) {
    val at = HINTS.indexOfLast { p.z < it.first }
    if (at <= station || p.y < REACH_HEIGHT) return
    station = at
    ctx.saves.data[STATION] = station
    ctx.saves.data[STATION_TIME] = time
}

fun continueSave(ctx: ScriptContext) {
    station = (ctx.saves.data[STATION] as? Int ?: -1).coerceIn(-1, HINTS.lastIndex)
    time = ctx.saves.data[STATION_TIME] as? Float ?: 0f
    running = true
    finished = false
    respawn(ctx)
}

/** Back on the floor where the last station begins. */
fun respawn(ctx: ScriptContext) {
    val at = HINTS.getOrNull(station)?.first ?: return reset(ctx)
    ctx.scene.find("Runner")?.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(0f, start.y, at), Vector3f(startRotation))
}

onCreate { ctx ->
    ctx.scene.find("Runner")?.let {
        start = Vector3f(it.transform.position)
        startRotation = Vector3f(it.transform.rotation)
    }
    running = false
    finished = false
    time = 0f
    loaded = STATION in ctx.saves.data
    ctx.events.on("saves.loaded") { loaded = true }
}

/** A restarted scene starts over: the values outlive the scene. */
onDestroy { ctx -> forgetStation(ctx) }

onUpdate { ctx, dt ->
    val runner = ctx.scene.find("Runner") ?: return@onUpdate
    val p = runner.transform.position
    if (loaded) {
        loaded = false
        continueSave(ctx)
        return@onUpdate
    }
    val restart = ctx.input.wasActionPressed(RESTART)
    if (p.x < COURSE_LEFT && p.y > FALL_HEIGHT) {
        running = false
        finished = false
        time = 0f
        forgetStation(ctx)
        return@onUpdate
    }
    if (restart) {
        reset(ctx)
        return@onUpdate
    }
    if (p.y < FALL_HEIGHT || (p.y < PIT_HEIGHT && p.z < PITS_FROM)) {
        respawn(ctx)
        return@onUpdate
    }
    reach(ctx, p)
    if (!running && !finished && Vector3f(p.x, start.y, p.z).distance(start) > START_RADIUS) running = true
    if (running) time += dt

    val goal = ctx.scene.find("Goal")?.transform?.position
    if (running && goal != null && abs(p.x - goal.x) < GOAL_HALF && abs(p.z - goal.z) < GOAL_HALF && p.y < goal.y + 1f) {
        running = false
        finished = true
        if (best < 0f || time < best) best = time
    }

    text(ctx, "TimeText")?.args = listOf(format(time))
    text(ctx, "BestText")?.args = listOf(if (best < 0f) "-" else format(best))
    text(ctx, "HintText")?.let { hint ->
        if (finished) { hint.key = "parkour.finished"; hint.args = listOf(format(time)) }
        else if (!running) { hint.key = "parkour.ready"; hint.args = emptyList() }
        else { hint.key = HINTS.lastOrNull { p.z < it.first }?.second ?: HINTS.first().second; hint.args = emptyList() }
    }
}
