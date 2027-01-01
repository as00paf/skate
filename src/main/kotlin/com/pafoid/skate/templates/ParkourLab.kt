package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.gameplay.CharacterActions
import org.joml.Vector3f

internal enum class LabLimit { WITHIN, AT, PAST, PLAIN }

internal data class LabMotion(
    val travel: Vector3f = Vector3f(), val speed: Float = 0f, val turn: Float = 0f, val wait: Float = 0.5f,
    val pushed: Boolean = false,
)

internal data class LabBlock(
    val min: Vector3f, val max: Vector3f, val limit: LabLimit, val rotation: Vector3f = Vector3f(),
    val climb: ClimbKind? = null, val motion: LabMotion? = null,
) {
    val center: Vector3f get() = Vector3f(min).add(max).mul(0.5f)
    val half: Vector3f get() = Vector3f(max).sub(min).mul(0.5f)

    fun climbs(kind: ClimbKind?) = copy(climb = kind)

    fun moves(motion: LabMotion) = copy(motion = motion)

    fun turned(degrees: Float) = about(center.rotateY(radians(degrees)), Vector3f(0f, degrees, 0f))

    fun pitched(degrees: Float) = about(center.rotateX(radians(degrees)), Vector3f(degrees, 0f, 0f))

    fun rolled(degrees: Float) = about(center, Vector3f(0f, 0f, degrees))

    fun raised(up: Float, ahead: Float = 0f) = about(center.add(0f, up, -ahead), rotation)

    private fun about(center: Vector3f, rotation: Vector3f) =
        copy(min = Vector3f(center).sub(half), max = Vector3f(center).add(half), rotation = rotation)

    private fun radians(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
}

internal class LabDrive(val frames: Int, press: LabDrive.() -> Unit) {
    class Event(val frame: Int, val action: String, val value: Float?, val press: Boolean?)

    val events = ArrayList<Event>()

    init {
        press()
    }

    fun run(until: Int, from: Int = START) {
        hold(CharacterActions.SPRINT, from, until)
        walk(until, from)
    }

    fun walk(until: Int, from: Int = START) = push(CharacterActions.MOVE_Y, 1f, from, until)

    fun back(from: Int, until: Int) = push(CharacterActions.MOVE_Y, -1f, from, until)

    fun near(until: Int = NEAR) {
        run(SPRINTED)
        walk(until, SPRINTED)
    }

    fun right(from: Int, until: Int) = push(CharacterActions.MOVE_X, 1f, from, until)

    fun left(from: Int, until: Int) = push(CharacterActions.MOVE_X, -1f, from, until)

    fun crouch(at: Int, until: Int) = hold(CharacterActions.CROUCH, at, until)

    fun jump(at: Int, until: Int = at + HELD) = hold(CharacterActions.JUMP, at, until)

    private fun push(action: String, value: Float, from: Int, until: Int) {
        events += Event(from, action, value, null)
        events += Event(until, action, 0f, null)
    }

    private fun hold(action: String, from: Int, until: Int) {
        events += Event(from, action, null, true)
        events += Event(until, action, null, false)
    }

    companion object {
        const val START = 12
        const val HELD = 24
        const val SPRINTED = 48
        const val NEAR = 110
    }
}

internal class LabLabel(val title: String, val size: List<String>, val at: Vector3f)

internal class LabPool(val hole: LabBlock, val surface: Float, val current: Float = 0f)

@Suppress("LongParameterList")
internal class LabStation(
    val title: String,
    val size: List<String>,
    val expect: String,
    val blocks: List<LabBlock>,
    val goal: LabBlock?,
    val drives: List<LabDrive> = emptyList(),
    val pits: List<LabBlock> = emptyList(),
    val pad: Vector3f = Vector3f(0f, 0f, ParkourLab.RUN_UP),
    val pools: List<LabPool> = emptyList(),
    val labels: List<LabLabel> = emptyList(),
    val width: Float = ParkourLab.SPACING,
    val textHeight: Float = 0f,
) {
    val holes: List<LabBlock> get() = pits + pools.map { it.hole }
}

internal class LabPlace(val name: String, val origin: Vector3f, val station: LabStation)

internal class LabRow(val title: String, val stations: List<LabStation>, val depth: Float = ParkourLab.ROW_DEPTH)

internal object ParkourLab {
    const val NAME = "Lab"
    const val SCRIPT_FILE = "lab.kts"
    const val SCRIPT_RESOURCE = "/templates/parkour/lab.kts"
    const val MOVER_FILE = "mover.kts"
    const val MOVER_RESOURCE = "/templates/parkour/mover.kts"

    const val RUN_UP = 7.5f
    const val ROW_DEPTH = 20f
    const val SPACING = 5f
    const val RIGHT = -16f
    const val LEFT = -106f
    const val PIT = 3f

    private const val FIRST_FACE = -9f

    val ROWS: List<LabRow> = listOf(
        LabRow("steps", ParkourLabGround.steps),
        LabRow("slopes", ParkourLabGround.slopes),
        LabRow("vault", ParkourLabWalls.vaults),
        LabRow("walls", ParkourLabWalls.walls),
        LabRow("edges", ParkourLabEdges.edges),
        LabRow("climbing", ParkourLabClimbs.climbs),
        LabRow("overhead", ParkourLabOverhead.overhead, depth = 30f),
        LabRow("low", ParkourLabLow.low, depth = 22f),
        LabRow("jumps", ParkourLabJumps.jumps, depth = 24f),
        LabRow("beside", ParkourLabBeside.beside, depth = 24f),
        LabRow("water", ParkourLabWater.water, depth = 28f),
        LabRow("moving", ParkourLabMoving.moving, depth = 26f),
    )

    val FAR = -ROWS.map { it.depth }.sum()

    fun origin(row: Int, station: Int): Vector3f {
        val stations = ROWS[row].stations
        val x = RIGHT - stations.take(station).map { it.width }.sum() - stations[station].width / 2f
        return Vector3f(x, 0f, FIRST_FACE - ROWS.take(row).map { it.depth }.sum())
    }

    fun name(row: Int, station: Int) = "${row + 1}.${station + 1}"

    fun places(row: Int): List<LabPlace> =
        ROWS[row].stations.mapIndexed { s, station -> LabPlace(name(row, s), origin(row, s), station) }
}
