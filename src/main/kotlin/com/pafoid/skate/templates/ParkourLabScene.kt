package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector4f

internal object ParkourLabScene {
    const val FLOOR = "Lab floor"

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
        ground().forEach(lab::addChild)
        ParkourLab.ROWS.forEachIndexed { r, row ->
            val parent = GameObject("${r + 1} ${row.title}").addComponent(Transform())
            parent.addChild(sign(r, row))
            row.stations.forEachIndexed { s, station -> parent.addChild(station(r, s, station)) }
            lab.addChild(parent)
        }
        if (scriptPath != null) lab.addComponent(ScriptComponent(scriptPath))
        return lab
    }

    private fun holes(): List<Pair<Rect, Float>> = ParkourLab.ROWS.flatMapIndexed { r, row ->
        row.stations.flatMapIndexed { s, station ->
            val at = ParkourLab.origin(r, s)
            station.pits.map {
                Rect(at.x + it.min.x, at.x + it.max.x, at.z + it.min.z, at.z + it.max.z) to it.min.y
            }
        }
    }

    private fun ground(): List<GameObject> {
        val far = -ParkourLab.ROWS.size * ParkourLab.ROW_DEPTH
        val lab = Rect(ParkourLab.LEFT, ParkourLab.RIGHT, far, ParkourTemplate.FLOOR_START_Z)
        val holes = holes()
        val floor = holes.fold(listOf(lab)) { rects, (hole, _) -> rects.flatMap { it.without(hole) } }
        val bridge = Rect(ParkourLab.RIGHT, -ParkourTemplate.HALF_WIDTH, -BRIDGE, ParkourTemplate.FLOOR_START_Z)
        return (floor + bridge).mapIndexed { i, rect -> slab("$FLOOR $i", rect, -ParkourLab.PIT, 0f, GROUND) } +
            holes.mapIndexed { i, (rect, bottom) ->
                slab("Lab pit $i", rect, -ParkourLab.PIT - 0.5f, bottom, PIT_FLOOR)
            }
    }

    private fun slab(name: String, rect: Rect, bottom: Float, top: Float, color: Vector4f): GameObject {
        val center = Vector3f((rect.left + rect.right) / 2f, (bottom + top) / 2f, (rect.far + rect.near) / 2f)
        val half = Vector3f((rect.right - rect.left) / 2f, (top - bottom) / 2f, (rect.near - rect.far) / 2f)
        return solid(name, Transform(center, half), color)
    }

    private fun solid(name: String, transform: Transform, color: Vector4f) = GameObject(name)
        .addComponent(transform)
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(color), roughnessFactor = 0.8f, surface = SurfaceTypes.CONCRETE.id,
        )))
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun station(row: Int, index: Int, station: LabStation): GameObject {
        val name = ParkourLab.name(row, index)
        val parent = GameObject(name).addComponent(Transform(ParkourLab.origin(row, index)))
        parent.addChild(GameObject("Pad").addComponent(Transform(station.pad))
            .also { it.addChild(paint()) })
        parent.addChild(GameObject("Goal").addComponent(Transform(station.goal.center, station.goal.half)))
        fun floorText(name: String, key: String, args: List<String>, size: Float, z: Float) = GameObject(name)
            .addComponent(Transform(Vector3f(station.pad.x, station.pad.y + TEXT_LIFT, z)))
            .addComponent(WorldTextComponent(
                "parkour.lab.$key", args, size = size, facing = WorldTextFacing.FLOOR, color = Vector4f(INK),
            ))
        parent.addChild(floorText("Title", station.title, listOf(name) + station.size, TITLE_SIZE, TITLE_Z))
        parent.addChild(floorText("Expect", "expect.${station.expect}", emptyList(), EXPECT_SIZE, EXPECT_Z))
        station.blocks.forEachIndexed { i, block ->
            val transform = Transform(block.center, block.half).also { it.rotation.set(block.rotation) }
            parent.addChild(solid("Block_${i + 1}", transform, colorOf(block.limit)))
        }
        return parent
    }

    private fun paint() = GameObject("Paint")
        .addComponent(Transform(Vector3f(0f, PAD_THICK, 0f), Vector3f(PAD_HALF, PAD_THICK, PAD_HALF)))
        .addComponent(RenderComponent(
            `3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(PAD), roughnessFactor = 0.8f),
        ))

    private fun sign(row: Int, title: LabRow) = GameObject("Sign")
        .addComponent(Transform(ParkourLab.origin(row, 0).add(2f, SIGN_HEIGHT, ParkourLab.RUN_UP)))
        .addComponent(WorldTextComponent(
            "parkour.lab.row.${title.title}", listOf("${row + 1}"), size = 0.6f, facing = WorldTextFacing.CAMERA,
            outline = 1f,
        ))

    private fun colorOf(limit: LabLimit) = when (limit) {
        LabLimit.WITHIN -> GREEN
        LabLimit.AT -> ORANGE
        LabLimit.PAST -> RED
        LabLimit.PLAIN -> PALE
    }

    private const val MIN_SIDE = 0.01f
    private const val BRIDGE = 5f
    private const val TEXT_LIFT = 0.02f
    private const val TITLE_SIZE = 0.42f
    private const val EXPECT_SIZE = 0.26f
    private const val TITLE_Z = 4.6f
    private const val EXPECT_Z = 4f
    private const val PAD_THICK = 0.01f
    private const val PAD_HALF = 0.5f
    private const val SIGN_HEIGHT = 2.6f

    private val GROUND = Vector4f(0.62f, 0.62f, 0.64f, 1f)
    private val PIT_FLOOR = Vector4f(0.4f, 0.41f, 0.44f, 1f)
    private val PALE = Vector4f(0.8f, 0.8f, 0.82f, 1f)
    private val GREEN = Vector4f(0.4f, 0.66f, 0.35f, 1f)
    private val ORANGE = Vector4f(0.92f, 0.55f, 0.18f, 1f)
    private val RED = Vector4f(0.78f, 0.26f, 0.22f, 1f)
    private val PAD = Vector4f(0.2f, 0.45f, 0.8f, 1f)
    private val INK = Vector4f(0.08f, 0.09f, 0.12f, 1f)
}
