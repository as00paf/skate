// The test area beside the Parkour course, as a Skate Kotlin script. Attach to the "Lab" entity: its children are the
// rows and "Lines", their children the stations, and each station has a "Pad", a "Title" and an "Expect" text, and a
// "Goal" when there is something to pass (the yard has none).
//   - parkour.lab.row1, row2...: to the first station of a row; parkour.lab.next and previous: station by station;
//     parkour.lab.next_row and previous_row: row by row; parkour.lab.open: the lines, the yard, then the start of the
//     course;
//   - parkour.restart (R): back to the pad he used last, and so does falling into a pit;
//   - parkour.lab.go is sent when a station is chosen, for the blocks that move (mover.kts);
//   - shows the station's title and what should happen ("LabTitle", "LabExpect");
//   - when he leaves a station after trying it, logs "LAB 3.4: PASS" if he stood inside its Goal, else "LAB 3.4: FAIL".
// The Goal's position and scale are the middle and half the size of the box his feet must be in.

import org.joml.Vector3f
import kotlin.math.abs

/** Left of this X the course's own script leaves him alone. */
val EDGE = -10.5f
/** His feet below this are in a pit, unless he swims or climbs. A jump into a pool may pass -2. */
val PIT_HEIGHT = -2.5f
val PAD_RADIUS = 0.6f
/** Farther from the pad than this, on the move, he has tried the station. */
val TRIED = 1f

class Station(val name: String, val pad: Vector3f, val goal: Vector3f?, val size: Vector3f, val title: ScriptWorldText?, val expect: ScriptWorldText?)

var rows = listOf<List<Station>>()
var start = Vector3f()
var facing = Vector3f()
/** Index of the group with the free lines and the yard, the last one. */
val lines get() = rows.lastIndex
var row = -1
var column = 0
var tried = false

fun station(entity: ScriptEntity): Station? {
    val parts = entity.children.associateBy { it.name }
    val pad = parts["Pad"] ?: return null
    val goal = parts["Goal"]?.transform
    val at = entity.transform.position
    return Station(
        entity.name, Vector3f(at).add(pad.transform.position), goal?.let { Vector3f(at).add(it.position) },
        Vector3f(goal?.scale ?: Vector3f()), parts["Title"]?.getComponent(ScriptWorldText::class),
        parts["Expect"]?.getComponent(ScriptWorldText::class),
    )
}

fun current(): Station? = rows.getOrNull(row)?.getOrNull(column)

fun place(ctx: ScriptContext, at: Vector3f) {
    ctx.scene.find("Runner")?.getComponent(ScriptRigidBody::class)?.teleport(Vector3f(at).add(0f, start.y, 0f), Vector3f(facing))
}

fun report(ctx: ScriptContext, p: Vector3f) {
    val at = current()
    val goal = at?.goal
    if (at == null || goal == null || !tried) return
    val inside = abs(p.x - goal.x) <= at.size.x && abs(p.y - goal.y) <= at.size.y && abs(p.z - goal.z) <= at.size.z
    val feet = "%.2f, %.2f, %.2f".format(p.x - goal.x, p.y - goal.y, p.z - goal.z)
    ctx.log.info("LAB ${at.name}: " + if (inside) "PASS" else "FAIL, his feet are at $feet from the middle of the goal")
}

fun goTo(ctx: ScriptContext, p: Vector3f, newRow: Int, newColumn: Int) {
    report(ctx, p)
    row = newRow
    column = newColumn
    tried = false
    ctx.events.emit("parkour.lab.go")
    current()?.let { place(ctx, it.pad) }
}

onCreate { ctx ->
    rows = ctx.entity.children.map { it.children.mapNotNull(::station) }.filter { it.isNotEmpty() }
    ctx.scene.find("Runner")?.let {
        start = Vector3f(it.transform.position)
        facing = Vector3f(it.transform.rotation)
    }
    row = -1
    column = 0
    tried = false
}

/** A key pressed this frame, as the station to go to; null when none was. Reads every action, every frame. */
fun wanted(ctx: ScriptContext): Pair<Int, Int>? {
    val pressed = (0 until lines).filter { ctx.input.wasActionPressed("parkour.lab.row${it + 1}") }
    val next = ctx.input.wasActionPressed("parkour.lab.next")
    val previous = ctx.input.wasActionPressed("parkour.lab.previous")
    val nextRow = ctx.input.wasActionPressed("parkour.lab.next_row")
    val previousRow = ctx.input.wasActionPressed("parkour.lab.previous_row")
    val count = rows.getOrNull(row)?.size ?: 0
    return when {
        pressed.isNotEmpty() -> pressed.first() to 0
        row < 0 && (next || previous || nextRow || previousRow) -> 0 to 0
        next -> if (column + 1 < count) row to column + 1 else (row + 1) % rows.size to 0
        previous && column > 0 -> row to column - 1
        previous -> (row + rows.size - 1) % rows.size to rows[(row + rows.size - 1) % rows.size].lastIndex
        nextRow -> (row + 1) % rows.size to 0
        previousRow -> (row + rows.size - 1) % rows.size to 0
        else -> null
    }
}

fun show(ctx: ScriptContext, inLab: Boolean) {
    val at = if (inLab) current() else null
    fun text(name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)
    text("HintText")?.visible = !inLab
    text("LabTitle")?.let { ui ->
        ui.visible = at?.title != null
        at?.title?.let { ui.key = it.key; ui.args = it.args }
    }
    text("LabExpect")?.let { ui ->
        ui.visible = at?.expect != null
        at?.expect?.let { ui.key = it.key; ui.args = it.args }
    }
}

onUpdate { ctx, _ ->
    val runner = ctx.scene.find("Runner") ?: return@onUpdate
    val p = runner.transform.position
    val inLab = p.x < EDGE
    val to = wanted(ctx)
    val again = ctx.input.wasActionPressed("parkour.restart")
    val character = runner.getComponent(ScriptCharacter::class)
    val fell = p.y < PIT_HEIGHT && character?.swim == "NONE" && character.traversal == "NONE"
    val open = ctx.input.wasActionPressed("parkour.lab.open")
    when {
        to != null -> goTo(ctx, p, to.first, to.second)
        open && row != lines -> goTo(ctx, p, lines, 0)
        open && column + 1 < rows[lines].size -> goTo(ctx, p, lines, column + 1)
        open -> {
            goTo(ctx, p, -1, 0)
            place(ctx, Vector3f(start.x, 0f, start.z))
        }
        inLab && (again || fell) -> if (current() == null) place(ctx, Vector3f(p.x, 0f, start.z)) else goTo(ctx, p, row, column)
        inLab -> walked(p, ctx.input.action("moveX") != 0f || ctx.input.action("moveY") != 0f)
    }
    show(ctx, inLab)
}

/** Stepping on a pad chooses its station. Sliding on after a fall put him back, with no stick, is not a try. */
fun walked(p: Vector3f, moving: Boolean) {
    current()?.let { if (moving && p.distance(it.pad) > TRIED) tried = true }
    rows.forEachIndexed { r, stations ->
        stations.forEachIndexed { s, station ->
            if ((r != row || s != column) && abs(p.x - station.pad.x) < PAD_RADIUS && abs(p.z - station.pad.z) < PAD_RADIUS) {
                row = r
                column = s
                tried = false
            }
        }
    }
}
