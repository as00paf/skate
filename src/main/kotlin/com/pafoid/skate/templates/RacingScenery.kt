package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import kotlin.random.Random

internal class RacingScenery(private val props: RacingProps) {

    fun groups(): List<GameObject> = listOf(
        group("Town", RacingTown(props).build()),
        group("Skyline", skyline()),
        group("Roadside", lamps() + signs() + startLights()),
        group("Trees", trees()),
    )

    private fun group(name: String, children: List<GameObject>) =
        GameObject(name).addComponent(Transform()).also { children.forEach(it::addChild) }

    private fun skyline(): List<GameObject> =
        (0 until 11).map { i -> props.building("Skyline_$i", i * i + 1, 32f + i % 3 * 4f, 8f + i * 27f, 90f) }

    private fun lamps(): List<GameObject> {
        val count = (RacingTrack.length / LAMP_EVERY).toInt()
        return (0 until count).map { i ->
            val s = RacingTrack.length * i / count
            val at = RacingTrack.at(s).beside(RacingRoad.barrier(s, RoadSide.LEFT) + 1.6f)
            props.lamp("Lamp_$i", at.x, at.z)
        }
    }

    private fun facingDriver(point: RacingTrack.Point) = Math.toDegrees(point.yaw.toDouble()).toFloat() + 90f

    private fun signs(): List<GameObject> = listOf("hairpin", "esses out", "bend").mapIndexed { i, corner ->
        val point = RacingTrack.at(RacingTrack.start(corner) - SIGN_BEFORE)
        val render = props.pack(RacingModels.WARNING_SIGN)
        props.prop("Sign_$i", point.beside(-SIGN_OFFSET), render, facingDriver(point), Vector3f(SIGN_SCALE))
    }

    private fun startLights(): List<GameObject> = ObjMesh.SIDES.mapIndexed { i, side ->
        val point = RacingTrack.at(RacingTemplate.START_LINE + 6f)
        val at = point.beside(side * RacingTemplate.GATE_HALF_WIDTH)
        val render = props.pack(RacingModels.TRAFFIC_LIGHT)
        props.prop("StartLight_$i", at, render, facingDriver(point), Vector3f(LIGHT_SCALE))
    }

    private fun trees(): List<GameObject> {
        val random = Random(TREE_SEED)
        fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)
        val spots = generateSequence { between(-205f, 60f) to between(-125f, 405f) }.filter { (x, z) -> isWood(x, z) }
        return spots.take(TREES).toList().mapIndexed { i, (x, z) ->
            val model = `3dModel`(if (random.nextFloat() < 0.6f) ROUND_TREE else PINE)
            val size = Vector3f(between(1.3f, 2.1f))
            props.prop("Tree_$i", Vector3f(x, GROUND_TOP, z), RenderComponent(model), between(0f, 360f), size)
        }
    }

    private fun isWood(x: Float, z: Float): Boolean {
        val besideSkyline = x > 20f && z in -10f..300f
        return !besideSkyline && !RacingTown.covers(x, z) && RacingTrack.distance(x, z) in 26f..75f
    }

    companion object {
        const val GROUND_TOP = -0.06f

        private const val LAMP_EVERY = 36f
        private const val SIGN_SCALE = 5f
        private const val SIGN_BEFORE = 60f
        private const val SIGN_OFFSET = 9f
        private const val LIGHT_SCALE = 5f
        private const val TREE_SEED = 64
        private const val TREES = 150
        private const val ROUND_TREE = "engine:Models/Foliage/tree_round_lod0.glb"
        private const val PINE = "engine:Models/Foliage/tree_pine_lod0.glb"
    }
}
