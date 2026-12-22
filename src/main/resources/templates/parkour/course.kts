// Parkour course timer as a Skate Kotlin script. Attach to one entity of the Parkour scene.
// The runner moves with the engine's own components (PlayerController, Locomotion, Traversal); this script only:
//   - starts the clock when "Runner" leaves the start, stops it on the "Goal" pad and keeps the best time;
//   - shows a hint for the obstacle ahead ("HintText") and the time ("TimeText", "BestText");
//   - puts the runner back at the start on the parkour.restart action (Project Settings > Input), or when it falls
//     off the course (below FALL_HEIGHT);
//   - puts the runner back before the station when it falls into one of the pits past the pool (below PIT_HEIGHT),
//     the clock still running.
// The course runs along -Z; the hints change at the Z positions in HINTS.

import org.joml.Vector3f
import kotlin.math.abs

val RESTART = "parkour.restart"
val START_RADIUS = 1.5f
val GOAL_HALF = 1.5f
val FALL_HEIGHT = -5f
val PIT_HEIGHT = -2f
/** The pits start past the pool, whose water is deeper than PIT_HEIGHT. */
val PITS_FROM = -131f
/** Hint keys by the Z the runner has passed (the course's stations, from the start). */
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
    -173f to "parkour.hint.pole",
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

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun format(t: Float): String {
    val s = t.toInt()
    return "%d:%02d.%d".format(s / 60, s % 60, ((t - s) * 10).toInt())
}

fun reset(ctx: ScriptContext) {
    running = false
    finished = false
    time = 0f
    ctx.scene.find("Runner")?.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(start), Vector3f(startRotation))
}

/** Back on the floor where the hint of the station it fell at showed. */
fun respawn(ctx: ScriptContext, z: Float) {
    val at = HINTS.lastOrNull { z < it.first }?.first ?: return reset(ctx)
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
}

onUpdate { ctx, dt ->
    val runner = ctx.scene.find("Runner") ?: return@onUpdate
    val p = runner.transform.position
    if (ctx.input.wasActionPressed(RESTART) || p.y < FALL_HEIGHT) {
        reset(ctx)
        return@onUpdate
    }
    if (p.y < PIT_HEIGHT && p.z < PITS_FROM) {
        respawn(ctx, p.z)
        return@onUpdate
    }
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
