package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import org.joml.Vector3f
import kotlin.math.sin

private typealias Boxes = List<ParkourTemplate.CourseBox>
private typealias Extent = ClosedFloatingPointRange<Float>

object ParkourFlowCourses {
    private fun at(z: Float, stationZ: Float, vararg names: String): Boxes =
        ParkourTemplate.COURSE.filter { it.name in names }.map {
            it.copy(name = "${it.name} $z").moved(0f, z - stationZ)
        }

    private fun ParkourTemplate.CourseBox.moved(x: Float, z: Float) =
        copy(min = Vector3f(min).add(x, 0f, z), max = Vector3f(max).add(x, 0f, z))

    private fun ParkourTemplate.CourseBox.mirrored() =
        copy(min = Vector3f(-max.x, min.y, min.z), max = Vector3f(-min.x, max.y, max.z))

    private fun vault(z: Float) = at(z, ParkourTemplate.VAULT_Z, ParkourTemplate.VAULT)
    private fun stepUp(z: Float) = at(z, ParkourTemplate.STEP_UP_Z, ParkourTemplate.STEP_UP)
    private fun wall(z: Float) = at(z, ParkourTemplate.WALL_RUN_Z, ParkourTemplate.WALL_RUN)
    private fun rock(z: Float) = at(z, ParkourTemplate.CLIMB_WALL_Z, ParkourTemplate.CLIMB_WALL)
    private fun ladder(z: Float) =
        at(z, ParkourTemplate.LADDER_Z, ParkourTemplate.LADDER, ParkourTemplate.LADDER_PLATFORM)
    private fun slide(z: Float) = at(z, ParkourTemplate.SLIDE_Z, ParkourTemplate.SLIDE)
    private fun crawl(z: Float) = at(z, ParkourTemplate.CRAWL_Z, ParkourTemplate.CRAWL)
    private fun pole(z: Float) = at(z, ParkourTemplate.POLE_Z, ParkourTemplate.POLE)
    private fun bars(z: Float) = at(z, ParkourTemplate.BARS_Z, ParkourTemplate.BARS)
    private fun swing(z: Float) = at(z, ParkourTemplate.SWING_Z, ParkourTemplate.SWING)
    private fun side(z: Float) = at(z, ParkourTemplate.SIDE_WALL_Z, ParkourTemplate.SIDE_WALL)

    private val jump = CharacterActions.JUMP
    private val crouch = CharacterActions.CROUCH

    private val ledgeOff = at(2f, ParkourTemplate.LADDER_Z, ParkourTemplate.LADDER_PLATFORM)
        .map { it.copy(min = Vector3f(-10f, 0f, -6f), max = Vector3f(10f, 3f, 4f)) }

    val singles = listOf(
        FlowRun("run", emptyList(), 260) { run(now.index in 20..200) },
        FlowRun("walk", emptyList(), 260) { if (now.index in 20..200) walk() else run(false) },
        FlowRun("turnback", emptyList(), 200) {
            run()
            if (now.index > 90) hold(CharacterActions.MOVE_Y, -1f)
        },
        FlowRun("turnside", emptyList(), 200) {
            hold(CharacterActions.SPRINT, 1f)
            hold(CharacterActions.MOVE_Y, if (now.index < 90) 1f else 0f)
            hold(CharacterActions.MOVE_X, if (now.index < 90) 0f else 1f)
        },
        FlowRun("jump-run", emptyList(), 200) {
            run()
            tapOnce(jump, whenever = z < -8f)
        },
        FlowRun("jump-stand", emptyList(), 160) { tapOnce(jump, whenever = now.index > 30) },
        FlowRun("vault-walk", vault(-6f), 260) {
            walk()
            tapOnce(jump, whenever = z < -5.2f)
        },
        FlowRun("step-walk", stepUp(-5f), 260) { walk() },
        FlowRun("step-run", stepUp(-8f), 160) { run() },
        FlowRun("ledge-walk", wall(-5f), 420) {
            walk()
            tapOnce(jump, whenever = z < -4.4f)
        },
        FlowRun("ledge-run", wall(-8f), 300) {
            run()
            tapOnce(jump, whenever = z < -7f)
        },
        FlowRun("rock-run", rock(-8f), 460) {
            run()
            tapOnce(jump, whenever = z < -7.3f)
        },
        FlowRun("ladder-run", ladder(-8f), 500) { run() },
        FlowRun("slide", slide(-10f), 240) {
            run()
            tapOnce(crouch, whenever = z < -8.5f)
        },
        FlowRun("crawl", crawl(-5f), 420) {
            walk()
            hold(crouch, if (z < -4f && z > -11f) 1f else 0f)
        },
        FlowRun("pole", pole(-8f), 300) {
            run()
            tapOnce(jump, whenever = z < -7f)
            tapOnce(jump, "off", framesIn(TraversalState.POLE) > 60)
        },
        FlowRun("bars", bars(-8f), 360) {
            run()
            tapOnce(jump, whenever = z < -7f)
            tapOnce(jump, "off", framesIn(TraversalState.BARS) > 90)
        },
        FlowRun("swing", swing(-8f), 300) {
            run()
            tapOnce(jump, whenever = z < -7f)
            tapOnce(jump, "off", framesIn(TraversalState.SWING) > 45)
        },
        FlowRun("side", side(-8f), 260, Vector3f(0.7f, 0.05f, 0f)) {
            run()
            tapOnce(jump, whenever = z < -7f)
        },
        FlowRun("side-kick", side(-8f), 260, Vector3f(0.7f, 0.05f, 0f)) {
            run()
            tapOnce(jump, whenever = z < -7f)
            tapOnce(jump, "off", framesIn(TraversalState.WALL_RUN_SIDE) > 25)
        },
        FlowRun("side-left", side(-8f).map { it.mirrored() }, 260, Vector3f(-0.7f, 0.05f, 0f)) {
            run()
            tapOnce(jump, whenever = z < -7f)
        },
        FlowRun("roll", ledgeOff, 220, Vector3f(0f, 3.05f, 0f)) { run() },
        FlowRun("drop", wall(-5f), 300) {
            hold(CharacterActions.MOVE_Y, if (z > -4.4f) 1f else 0f)
            tapOnce(jump, whenever = z < -4.4f)
            tapOnce(crouch, whenever = framesIn(TraversalState.HANG) > 40)
        },
    ) + (0..7).map { p ->
        FlowRun("vault-run-$p", vault(-8f - 0.7f * p), 200) { run() }
    } + (0..3).map { p ->
        val z = -8f - 1.4f * p
        FlowRun("wallrun-$p", wall(z), 330) {
            run()
            tapOnce(jump, whenever = this.z < z + 2f)
        }
    }

    private fun block(name: String, deep: Extent, high: Extent, climb: ClimbKind? = null) =
        ParkourTemplate.COURSE.first { it.name == ParkourTemplate.LADDER_PLATFORM }.copy(
            name = name,
            min = Vector3f(-2f, high.start, deep.start),
            max = Vector3f(2f, high.endInclusive, deep.endInclusive),
            climb = climb,
        )

    private fun back(name: String, boxes: Boxes, drive: FlowPilot.() -> Unit) = FlowRun("back-$name", boxes, 420) {
        val held = framesIn(TraversalState.HANG) + framesIn(TraversalState.WALL_CLIMB) + framesIn(TraversalState.LADDER)
        if (held == 0) {
            walk()
            tapOnce(jump, whenever = z < -4.4f)
        } else {
            drive()
        }
    }

    private fun FlowPilot.backOffLedge() {
        val hung = framesIn(TraversalState.HANG)
        hold(CharacterActions.MOVE_Y, if (hung > 30 && framesIn(TraversalState.CLIMB_UP) < 40) -1f else 0f)
        tapOnce(jump, "off", framesIn(TraversalState.DROP) > 4)
    }

    private fun FlowPilot.backOffClimb() {
        val gone = framesIn(TraversalState.JUMP_BACK) > 0
        val landsSoon = framesIn(TraversalState.JUMP_BACK) > 40
        if (!gone) walk() else if (now.move == TraversalState.HANG || landsSoon) hold(CharacterActions.MOVE_Y, 0f)
        tapOnce(jump, "off", framesIn(TraversalState.WALL_CLIMB) + framesIn(TraversalState.LADDER) > 90)
    }

    val ledgeAhead = listOf(block("Ledge", -7f..-5f, 0f..2.2f))
    private val wallAhead = block("Wall", -7f..-5f, 0f..6f, ClimbKind.WALL)
    private val ladderAhead = block("Ladder", -5.1f..-5f, 0f..6f, ClimbKind.LADDER)

    val backs = listOf(
        back("ledge-ledge", ledgeAhead + listOf(block("Behind", -3f..-0.5f, 2.1f..2.4f))) { backOffLedge() },
        back("ledge-deck", ledgeAhead + listOf(block("Deck", -2f..3f, -0.2f..0.01f))) { backOffLedge() },
        back("ledge-land", ledgeAhead + listOf(block("Deck", -3.2f..1f, -0.2f..0.8f))) { backOffLedge() },
        back("wall-ledge", listOf(wallAhead, block("Behind", -3f..-0.5f, 2.9f..3.2f))) { backOffClimb() },
        back("wall-deck", listOf(wallAhead)) { backOffClimb() },
        back("ladder-ledge", listOf(ladderAhead, block("Behind", -3f..-0.5f, 2.9f..3.2f))) { backOffClimb() },
        back("ladder-deck", listOf(ladderAhead)) { backOffClimb() },
    )

    private fun beam(deep: Extent) = block("Bars $deep", deep, 2.4f..2.48f, ClimbKind.BARS)
    private val post = block("Pole", -8.15f..-8f, 0f..3f, ClimbKind.POLE).let {
        it.copy(min = Vector3f(-0.075f, 0f, it.min.z), max = Vector3f(0.075f, 3f, it.max.z))
    }

    val stepsOff = listOf(
        FlowRun("bars-gap", listOf(beam(-11f..-7f), beam(-15f..-11.6f)), 460) {
            run()
            tapOnce(jump, whenever = z < -7f)
        },
        FlowRun("pole-deck", listOf(post, block("Deck", -12f..-8.65f, 0f..1.2f)), 360) {
            if (z > -7f) run() else walk()
            if (z < -7f) hold(CharacterActions.SPRINT, 0f)
            tapOnce(jump, whenever = z < -7f)
        },
    )

    private fun block(name: String, left: Float, right: Float, deep: Extent) =
        block(name, deep, 0f..2f)
            .copy(min = Vector3f(left, 0f, deep.start), max = Vector3f(right, 2f, deep.endInclusive))

    private fun corner(name: String, boxes: Boxes) = listOf("right" to 1f, "left" to -1f).map { (to, side) ->
        FlowRun("corner-$name-$to", boxes, 500) {
            val hung = framesIn(TraversalState.HANG)
            if (hung == 0) hold(CharacterActions.MOVE_Y, if (z > -4.4f) 1f else 0f)
            tapOnce(jump, whenever = z < -4.4f)
            val goes = hung > 60 && framesIn(TraversalState.SHIMMY) < CORNER_FRAMES
            hold(CharacterActions.MOVE_X, if (goes) side else 0f)
        }
    }

    private const val CORNER_FRAMES = 190

    val corners = corner("out", listOf(block("Block", -0.6f, 0.6f, -6.2f..-5f))) + corner(
        "in", listOf(
            block("Front", -2f, 2f, -7f..-5f), block("Left", -1.6f, -1f, -5f..-3.7f),
            block("Right", 1f, 1.6f, -5f..-3.7f),
        ),
    )

    private fun FlowPilot.hangs() {
        if (framesIn(TraversalState.HANG) == 0) hold(CharacterActions.MOVE_Y, if (z > -4.4f) 1f else 0f)
        tapOnce(jump, whenever = z < -4.4f)
    }

    private fun FlowPilot.hopsTwice() {
        tapOnce(jump, "first", framesIn(TraversalState.HANG) + framesIn(TraversalState.SHIMMY) > HANG_FRAMES + 20)
        tapOnce(jump, "second", framesIn(TraversalState.HOP) > 15)
    }

    private fun above(name: String, back: Float, step: Float) = FlowRun(
        "hop-up-$name", (0..2).map { block("Ledge $it", -9f..-5f - back * it, 0f..2f + step * it) }, 420,
    ) {
        hangs()
        hopsTwice()
    }

    private fun beside(gap: Float, to: String, side: Float) = FlowRun(
        "hop-$to-$gap", (0..2).map {
            val near = if (it == 0) -0.5f else 0.5f + gap + (it - 1) * (0.6f + gap)
            val far = if (it == 0) 0.5f else near + 0.6f
            block("Ledge $it", minOf(near * side, far * side), maxOf(near * side, far * side), -7f..-5f)
        }, 420,
    ) {
        hangs()
        hopsTwice()
        val hopped = framesIn(TraversalState.HOP)
        hold(CharacterActions.MOVE_X, if (framesIn(TraversalState.HANG) > HANG_FRAMES && hopped < 40) side else 0f)
    }

    private const val HANG_FRAMES = 60

    val hops = listOf(above("far", 0.3f, 1.8f), above("near", 0.35f, 1.4f)) +
        listOf(0.5f, 1.4f).flatMap { listOf(beside(it, "right", 1f), beside(it, "left", -1f)) }

    private fun down(name: String, under: Boxes = emptyList(), drive: FlowPilot.() -> Unit) =
        FlowRun(
            "down-$name", listOf(block("Deck", -5f..3f, 0f..4f)) + under, 420, Vector3f(0f, 4.05f, 0f), drive = drive,
        )

    private fun FlowPilot.toTheEdge() {
        hold(CharacterActions.MOVE_Y, if (z > -4.5f) 1f else 0f)
        tapOnce(crouch, whenever = framesSince(-4.5f) > 20)
    }

    private fun FlowPilot.turnsAtTheEdge(action: String, value: Float) {
        val there = framesSince(-4.7f)
        if (there == 0) walk()
        if (there == 1) hold(CharacterActions.MOVE_Y, 0f)
        if (there > 1) hold(action, if (there in 20..27) value else 0f)
        tapOnce(crouch, whenever = there > 40)
    }

    val downs = listOf(
        down("stands") { toTheEdge() },
        down("walks") {
            walk()
            tapOnce(crouch, whenever = z < -4.5f)
        },
        down("away") { turnsAtTheEdge(CharacterActions.MOVE_Y, -1f) },
        down("right") { turnsAtTheEdge(CharacterActions.MOVE_X, 1f) },
        down("left") { turnsAtTheEdge(CharacterActions.MOVE_X, -1f) },
        down("ladder", listOf(block("Ladder", -5.1f..-5f, 0f..4f, ClimbKind.LADDER))) { toTheEdge() },
        down("wall", listOf(block("Wall", -5.1f..-5f, 0f..4f, ClimbKind.WALL))) { toTheEdge() },
    )

    private fun slopedTop(degrees: Float): FlowRun {
        val length = 2f
        val low = 1.93f + minOf(0f, length * sin(Math.toRadians(degrees.toDouble()).toFloat()))
        val boxes = listOf(
            block("Wall", -7f..-5f, 0f..low), block("Face", -5.02f..-5f, 0f..1.97f), block("Top", -7f..-5f, 1.96f..2f),
        )
        val tilts = mapOf("Top" to FlowTilt(degrees, Vector3f(0f, 2f, -5f)))
        return FlowRun("top-${degrees.toInt()}", boxes, 360, tilts = tilts) {
            hangs()
            tapOnce(jump, "up", framesIn(TraversalState.HANG) > HANG_FRAMES)
        }
    }

    val slopedTops = listOf(0f, 10f, 20f, -20f).map(::slopedTop)

    private const val ASIDE_RIGHT = 60
    private const val ASIDE_LEFT = 240
    private const val ASIDE_SLANT = 560
    private const val ASIDE_UP = 660

    private fun aside(name: String, lean: Float) = FlowRun(
        "aside-$name", listOf(block("Wall", -7f..-5f, 0f..4f, ClimbKind.WALL)), 1000,
        tilts = mapOf("Wall" to FlowTilt(-lean, Vector3f(0f, 0f, -5f))),
    ) {
        val held = framesIn(TraversalState.WALL_CLIMB)
        val done = framesIn(TraversalState.CLIMB_UP) > 0
        tapOnce(jump, whenever = z < -4.4f)
        val up = held !in ASIDE_RIGHT until ASIDE_SLANT
        hold(CharacterActions.MOVE_Y, if (up && !done) 1f else 0f)
        hold(CharacterActions.MOVE_X, when (held) {
            in ASIDE_RIGHT until ASIDE_LEFT, in ASIDE_SLANT until ASIDE_UP -> 1f
            in ASIDE_LEFT until ASIDE_SLANT -> -1f
            else -> 0f
        })
    }

    val asides = listOf(aside("upright", 0f), aside("leaning", 10f))

    private fun held(name: String, from: Float, drive: FlowPilot.() -> Unit) = FlowRun(name, emptyList(), 200) {
        drive()
        hold(jump, if (z <= from && now.index > 30) 1f else 0f)
    }

    val jumps = listOf(held("held-stand", 0.1f) { }, held("held-walk", -3f) { walk() }) +
        (0..3).map { held("held-run-$it", -6f - 0.6f * it) { run() } }

    val stairs = (0..5).flatMap { p ->
        val steps = ParkourTemplate.COURSE.filter { it.name.startsWith(ParkourTemplate.STAIRS) }
            .map { it.moved(0f, -3f - ParkourTemplate.STAIRS_Z) }
        val start = Vector3f(0f, 0.05f, p * 0.07f)
        listOf(
            FlowRun("stairs-walk-$p", steps, 200, start) { walk() },
            FlowRun("stairs-run-$p", steps, 90, start) { run() },
        )
    }

    val underBars = FlowRun("bars-under", bars(-8f), 300) { run() }

    fun step(height: Float, walks: Boolean = false, from: Vector3f = Vector3f(0f, 0.05f, 0f)): FlowRun {
        val tread = stepUp(-8f).map { it.copy(max = Vector3f(it.max).setComponent(1, height)) }
        return FlowRun("step-$height", tread, if (walks) 300 else 160, from) { if (walks) walk() else run() }
    }

    private class Piece(val boxes: (Float) -> Boxes, val action: String? = null, val before: Float = 0f)

    private val second = mapOf(
        "vault" to Piece(::vault), "slide" to Piece(::slide, crouch, 1.5f),
        "jump" to Piece({ emptyList() }, jump),
        "wallrun" to Piece(::wall, jump, 2f), "ladder" to Piece(::ladder), "pole" to Piece(::pole, jump, 1f),
        "bars" to Piece(::bars, jump, 1f), "swing" to Piece(::swing, jump, 1f), "side" to Piece(::side, jump, 1f),
    )

    private class First(val boxes: Boxes, val lands: Float, val y: Float = 0f, val drive: FlowPilot.() -> Unit = {})

    private val first = mapOf(
        "vault" to First(vault(-8f), -9.6f),
        "slide" to First(slide(-9f), -15.5f) { tapOnce(crouch, "first", z < -7.5f) },
        "jump" to First(emptyList(), -11.2f) { tapOnce(jump, "first", z < -7f) },
        "wallrun" to First(wall(-8f), -15f) { tapOnce(jump, "first", z < -6f) },
        "roll" to First(ledgeOff, -15f, 3f),
        "side" to First(side(-8f), -16f) { tapOnce(jump, "first", z < -7f) },
    )

    fun pair(x: String, y: String, gap: Float): FlowRun {
        val a = first.getValue(x)
        val b = second.getValue(y)
        val z = a.lands - gap
        val lane = if (x == "side" || y == "side") 0.7f else 0f
        val later = b.boxes(z).map { if (y == "side") it else it.moved(lane, 0f) }
        return FlowRun("$x-$y-$gap", a.boxes + later, 300, Vector3f(lane, a.y + 0.05f, 0f)) {
            run()
            a.drive(this)
            b.action?.let { tapOnce(it, "second", this.z < z + b.before) }
        }
    }

    fun lettingGo(base: FlowRun, move: TraversalState) =
        FlowRun("${base.name}-whole", base.boxes, base.frames, base.from) {
            if (now.move == move) run(false) else base.drive(this)
        }

    fun early(base: FlowRun, action: String, pressFrame: Int) =
        FlowRun("${base.name}-$action-$pressFrame", base.boxes, base.frames, base.from) {
            base.drive(this)
            tapOnce(action, "early", now.index >= pressFrame)
        }
}
