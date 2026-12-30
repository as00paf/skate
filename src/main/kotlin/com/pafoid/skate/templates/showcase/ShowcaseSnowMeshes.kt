package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

object ShowcaseSnowMeshes {

    const val WITH_TRAILS = "[Surfaces] Snow mesh (Receive Trails)"
    const val WITHOUT_TRAILS = "[Surfaces] Snow mesh (no trails)"

    const val WITH_TRAILS_X = -17.8f
    const val WITHOUT_TRAILS_X = -14.6f
    const val SLED_X = 0.7f
    const val MIDDLE_Z = 4.2f

    private const val SLOPE_DEGREES = 16f
    private const val HALF_WIDTH = 1.4f
    private const val HALF_RUN = 2.4f
    private const val HALF_THICKNESS = 0.2f
    private const val FOOT_HEIGHT = 0.1f
    private const val SLED_Z = 2.5f
    private const val SLED_GAP = 0.01f
    private const val SLED_MASS = 60f
    private const val SLED_FRICTION = 0.02f
    private const val STOP_HALF_HEIGHT = 0.2f
    private const val STOP_HALF_DEPTH = 0.06f

    private val SLOPE = Math.toRadians(SLOPE_DEGREES.toDouble()).toFloat()
    private val SLED_HALF: Vector3f get() = Vector3f(0.35f, 0.1f, 0.5f)
    private val SLED_COLORS = listOf(Vector4f(0.8f, 0.15f, 0.1f, 1f), Vector4f(0.1f, 0.3f, 0.8f, 1f))

    fun sledName(mesh: String, index: Int) = "[Surfaces] Sled ${index + 1}, ${mesh.substringAfter("] ")}"

    fun objects(center: Vector3f): List<GameObject> =
        slope(WITH_TRAILS, Vector3f(center).add(WITH_TRAILS_X, 0f, 0f), takesTrails = true) +
            slope(WITHOUT_TRAILS, Vector3f(center).add(WITHOUT_TRAILS_X, 0f, 0f), takesTrails = false)

    private fun slope(name: String, foot: Vector3f, takesTrails: Boolean): List<GameObject> {
        val snow = Material(
            baseColor = Vector4f(0.9f, 0.92f, 0.95f, 1f), roughnessFactor = 0.8f, surface = SurfaceTypes.SNOW.id,
        )
        val half = Vector3f(HALF_WIDTH, HALF_THICKNESS, HALF_RUN / cos(SLOPE))
        val slab = box(name, onSlope(foot, 0f, MIDDLE_Z, -HALF_THICKNESS), half, snow, RigidBody3D(0f, BodyType.Static))
        slab.tilt()
        slab.requireComponent<RenderComponent>().receiveTrails = takesTrails
        val stopAt = Vector3f(foot).add(0f, STOP_HALF_HEIGHT, MIDDLE_Z + HALF_RUN + STOP_HALF_DEPTH)
        val stop = box(
            "$name: stop", stopAt, Vector3f(HALF_WIDTH, STOP_HALF_HEIGHT, STOP_HALF_DEPTH),
            Material(baseColor = Vector4f(0.45f, 0.32f, 0.2f, 1f)), RigidBody3D(0f, BodyType.Static),
        )
        return listOf(slab, stop) + SLED_COLORS.mapIndexed { i, color ->
            val x = if (i == 0) -SLED_X else SLED_X
            sled(sledName(name, i), onSlope(foot, x, SLED_Z, SLED_HALF.y + SLED_GAP), color)
        }
    }

    private fun sled(name: String, at: Vector3f, color: Vector4f): GameObject {
        val body = RigidBody3D(SLED_MASS).apply { friction = SLED_FRICTION }
        val sled = box(name, at, SLED_HALF, Material(baseColor = Vector4f(color)), body).addComponent(
            TrailWriterComponent(
                wheels = true, wheelHalfTrack = 0.8f, wheelHalfBase = 0.8f, wheelHeight = -1f, wheelRadius = 0.1f,
                wheelStrength = 1f,
            ),
        )
        sled.tilt()
        return sled
    }

    private fun onSlope(foot: Vector3f, x: Float, z: Float, above: Float): Vector3f {
        val top = FOOT_HEIGHT + (MIDDLE_Z + HALF_RUN - z) * tan(SLOPE)
        return Vector3f(foot).add(x, top + above * cos(SLOPE), z + above * sin(SLOPE))
    }

    private fun GameObject.tilt() {
        requireComponent<Transform>().rotation.x = SLOPE_DEGREES
    }

    private fun box(name: String, at: Vector3f, half: Vector3f, material: Material, body: RigidBody3D) =
        GameObject(name)
            .addComponent(Transform(at, half))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material))
            .addComponent(body)
            .addComponent(BoxCollider3D(Vector3f(1f)))
}
