package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import org.joml.Vector3f

internal class LabCourse(private val letter: String) {
    val blocks = ArrayList<LabBlock>()
    val pits = ArrayList<LabBlock>()
    val pools = ArrayList<LabPool>()
    val labels = ArrayList<LabLabel>()

    val marks = LinkedHashMap<String, Float>()
    var at = 0f
        private set
    var height = 0f

    fun free(metres: Float) {
        at += metres
    }

    fun move(name: String, title: String, size: Float, before: Float = LABEL_BEFORE) {
        marks[name] = at
        val place = Vector3f(0f, height, -at + before)
        labels += LabLabel(title, listOf("$letter${labels.size + 1}", metres(size)), place)
    }

    fun deck(length: Float, top: Float = height) {
        height = top
        blocks += labBox(at, at + length, 0f, top, LabLimit.PLAIN, -DECK, DECK)
        at += length
    }

    @Suppress("LongParameterList")
    fun box(depth: Float, bottom: Float, top: Float, half: Float = DECK, climb: ClimbKind? = null, shift: Float = 0f) {
        val near = at + shift
        val block = labBox(near, near + depth, height + bottom, height + top, LabLimit.WITHIN, -half, half)
        blocks += climbable(block, climb)
    }

    fun side(wall: Float, length: Float) {
        val left = if (wall > 0f) wall else wall - WALL_THICK
        val top = height + SIDE_HEIGHT
        blocks += labBox(at - 1f, at + length + 1f, height - 1f, top, LabLimit.WITHIN, left, left + WALL_THICK)
    }

    fun pit(length: Float) {
        pits += labBox(at, at + length, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -HOLE, HOLE)
        at += length
    }

    fun pool(length: Float, edge: Float, depth: Float) {
        pools += LabPool(labBox(at, at + length, -edge - depth, 0f, LabLimit.PLAIN, -HOLE, HOLE), -edge)
        at += length
        height = 0f
    }

    companion object {
        const val DECK = 2.5f
        const val HOLE = 4f
        const val WALL_THICK = 0.5f
        const val SIDE_HEIGHT = 4f
        const val LABEL_BEFORE = 1.6f

        fun climbable(block: LabBlock, climb: ClimbKind?) =
            LabBlock(block.min, block.max, block.limit, block.rotation, climb)
    }
}

internal object ParkourLines {
    const val NAME = "Lines"
    const val RIGHT = -100f
    const val LEFT = -120f
    const val FAR = -110f
    const val GROUND = 5f

    private const val FACE_Z = -6f
    private const val WALL = 2.2f
    private const val VAULT_DEPTH = 0.4f
    private const val BESIDE = 0.6f
    private const val THIN = 0.08f
    private const val STEPS = 3
    private const val TREAD = 0.3f

    val ground = LabCourse("A").apply {
        move("vault", "vault_height", 1f)
        box(VAULT_DEPTH, 0f, 1f)
        free(VAULT_DEPTH + 5f)
        move("slide", "slide", 1.4f)
        box(1f, 1.4f, 2.2f)
        free(1f + 7f)
        move("vault 2", "vault_height", 0.8f)
        box(VAULT_DEPTH, 0f, 0.8f)
        free(VAULT_DEPTH + 5f)
        move("gap", "gap", 5f)
        pit(5f)
        free(6f)
        move("wall", "wall_run", WALL)
        deck(4f, WALL)
        for (i in 1 until STEPS) deck(TREAD, WALL + i * 0.5f / STEPS)
        deck(3f, WALL + 0.5f)
        move("down", "jump_down", height)
        height = 0f
        free(12f)
        move("right", "side_right", 7f)
        side(BESIDE, 7f)
        pit(7f)
        free(6f)
        move("left", "side_left", 7f)
        side(-BESIDE, 7f)
        pit(7f)
    }

    val high = LabCourse("B").apply {
        move("wall", "wall_run", WALL)
        deck(6f, WALL)
        move("gap", "gap", 5f)
        free(5f)
        deck(3f)
        move("beam", "beam", 0.3f)
        box(6f, -0.3f, 0f, half = 0.15f)
        free(6f)
        deck(4f)
        move("swing", "swing", 5f)
        box(THIN, 2.6f, 2.6f + THIN, climb = ClimbKind.SWING, shift = 0.5f)
        free(5f)
        deck(10f)
        move("bars", "bars", 6f)
        box(8f, 2.4f, 2.4f + THIN, half = 0.4f, climb = ClimbKind.BARS, shift = -1f)
        free(6f)
        deck(3f)
        move("ledge", "wall_height", 2f)
        deck(5f, WALL + 2f)
        move("dive", "dive", height)
        pool(20f, edge = 0.6f, depth = 3.5f)
        move("out", "climb_out", 0.6f, before = -1.5f)
    }

    private fun line(title: String, course: LabCourse) = LabStation(
        title, emptyList(), "flows", course.blocks, labGoal(course.at + 1f, course.at + 16f, -0.1f), pits = course.pits,
        pad = Vector3f(0f, 0f, 10f), pools = course.pools, labels = course.labels,
    )

    val PLACES: List<LabPlace> = listOf(
        LabPlace("A", Vector3f(-105f, 0f, FACE_Z), line("line_a", ground)),
        LabPlace("B", Vector3f(-115f, 0f, FACE_Z), line("line_b", high)),
        LabPlace("Yard", Vector3f(-125f, 0f, FAR - 10f), ParkourYard.station),
    )
}
