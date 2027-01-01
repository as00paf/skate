package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

internal object ParkourLabScene {
    data class Rect(val left: Float, val right: Float, val far: Float, val near: Float) {
        fun without(hole: Rect): List<Rect> {
            val l = maxOf(left, hole.left)
            val r = minOf(right, hole.right)
            val f = maxOf(far, hole.far)
            val n = minOf(near, hole.near)
            if (l >= r || f >= n) return listOf(this)
            return listOf(
                Rect(left, right, n, near), Rect(left, right, far, f), Rect(left, l, f, n), Rect(r, right, f, n),
            ).filter { it.right - it.left > MIN_SIDE && it.near - it.far > MIN_SIDE }
        }
    }

    fun build(scriptPath: String?): GameObject {
        val lab = GameObject(ParkourLab.NAME).addComponent(Transform())
        val mover = scriptPath?.let { File(it).resolveSibling(ParkourLab.MOVER_FILE).path }
        GROUND.forEach { lab.addChild(ParkourLabParts.floor(it)) }
        ParkourLab.ROWS.forEachIndexed { r, row ->
            val parent = GameObject("${r + 1} ${row.title}").addComponent(Transform())
            parent.addChild(sign(r, row))
            ParkourLab.places(r).forEach { parent.addChild(station(it, mover)) }
            lab.addChild(parent)
        }
        val lines = GameObject(ParkourLines.NAME).addComponent(Transform())
        ParkourLines.PLACES.forEach { lines.addChild(station(it, mover)) }
        lab.addChild(lines)
        if (scriptPath != null) lab.addComponent(ScriptComponent(scriptPath))
        return lab
    }

    val GROUND: List<ParkourTiles.Slab> by lazy(::ground)

    private fun ground(): List<ParkourTiles.Slab> {
        val start = ParkourTemplate.FLOOR_START_Z
        val lab = Rect(ParkourLab.LEFT, ParkourLab.RIGHT, ParkourLab.FAR, start)
        val bridge = Rect(ParkourLab.RIGHT, -ParkourTemplate.HALF_WIDTH, -BRIDGE, start)
        val toLines = Rect(ParkourLines.RIGHT, ParkourLab.LEFT, -BRIDGE, start)
        val lines = Rect(ParkourLines.LEFT, ParkourLines.RIGHT, ParkourLines.FAR, start)
        val yard = Rect(ParkourYard.LEFT, ParkourLines.RIGHT, ParkourYard.FAR, ParkourLines.FAR)
        val stations = ParkourLab.ROWS.indices.flatMap(ParkourLab::places)
        return dug("Lab", listOf(lab, bridge, toLines), stations) +
            dug("Lines", listOf(lines, yard), ParkourLines.PLACES)
    }

    private fun dug(name: String, rects: List<Rect>, places: List<LabPlace>): List<ParkourTiles.Slab> {
        val holes = places.flatMap { place ->
            val at = place.origin
            place.station.holes.map {
                Rect(at.x + it.min.x, at.x + it.max.x, at.z + it.min.z, at.z + it.max.z) to it.min.y
            }
        }
        val floor = holes.fold(rects) { left, (hole, _) -> left.flatMap { it.without(hole) } }
        return floor.mapIndexed { i, rect -> slab("$name floor $i", rect, -ParkourLines.GROUND, 0f) } +
            holes.mapIndexed { i, (rect, bottom) -> slab("$name pit $i", rect, -ParkourLines.GROUND - 0.5f, bottom) }
    }

    private fun slab(name: String, rect: Rect, bottom: Float, top: Float) =
        ParkourTiles.Slab(name, Vector3f(rect.left, bottom, rect.far), Vector3f(rect.right, top, rect.near))

    private fun station(place: LabPlace, mover: String?): GameObject {
        val (name, station) = place.name to place.station
        val parent = GameObject(name).addComponent(Transform(place.origin))
        parent.addChild(GameObject("Pad").addComponent(Transform(station.pad))
            .also { it.addChild(ParkourLabParts.paint()) })
        station.goal?.let { parent.addChild(GameObject("Goal").addComponent(Transform(it.center, it.half))) }
        fun floorText(name: String, key: String, args: List<String>, size: Float, at: Vector3f) = GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, TEXT_LIFT, 0f)))
            .addComponent(WorldTextComponent(
                "parkour.lab.$key", args, size = size, facing = WorldTextFacing.FLOOR, color = Vector4f(INK),
            ))
        val title = Vector3f(station.pad).add(0f, station.textHeight, -TITLE_AHEAD)
        val expect = Vector3f(station.pad).add(0f, station.textHeight, -EXPECT_AHEAD)
        parent.addChild(floorText("Title", station.title, listOf(name) + station.size, TITLE_SIZE, title))
        parent.addChild(floorText("Expect", "expect.${station.expect}", emptyList(), EXPECT_SIZE, expect))
        station.labels.forEach { parent.addChild(floorText("Label", it.title, it.size, TITLE_SIZE, it.at)) }
        station.pools.forEach { parent.addChild(ParkourLabParts.water(it)) }
        station.blocks.forEachIndexed { i, block ->
            parent.addChild(ParkourLabParts.block("Block_${i + 1}", block, mover))
        }
        return parent
    }

    private fun sign(row: Int, title: LabRow) = GameObject("Sign")
        .addComponent(Transform(Vector3f(SIGN_X, SIGN_HEIGHT, ParkourLab.origin(row, 0).z + ParkourLab.RUN_UP)))
        .addComponent(WorldTextComponent(
            "parkour.lab.row.${title.title}", listOf("${row + 1}"), size = 0.6f, facing = WorldTextFacing.CAMERA,
            outline = 1f, alignX = 0f,
        ))

    private const val MIN_SIDE = 0.01f
    private const val BRIDGE = 5f
    private const val TEXT_LIFT = 0.02f
    private const val TITLE_SIZE = 0.42f
    private const val EXPECT_SIZE = 0.26f
    private const val TITLE_AHEAD = 2.9f
    private const val EXPECT_AHEAD = 3.5f
    private const val SIGN_HEIGHT = 3f
    private const val SIGN_X = -13.5f

    private val INK = Vector4f(0.08f, 0.09f, 0.12f, 1f)
}
