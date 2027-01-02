package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal object ShowcaseDriver {
    const val CAR = "[Vehicle] Computer-driven car"
    const val TRACK = "[Vehicle] Track"
    const val SIGN = "[Vehicle] Driver sign"
    const val SIGN_KEY = "showcase.vehicle.driver"

    val FOOTPRINT = ShowcaseLayout.Footprint(-7f, 7f, -7.2f, 8.6f)
    val COLOR = Vector4f(0.95f, 0.45f, 0.1f, 1f)

    private const val HALF_X = 6.2f
    private const val HALF_Z = 6.6f
    private const val POINTS = 16
    private const val HALF_ROAD = 1f
    private const val SKILL = 0.3f
    private const val DASH_HEIGHT = 0.03f
    private const val SIGN_SIZE = 0.35f

    fun startAt(center: Vector3f, height: Float): Vector3f = Vector3f(center).add(HALF_X, height, 0f)

    fun driver() = VehicleDriverComponent(drivingPath = TRACK, skill = SKILL)

    fun track(center: Vector3f): GameObject {
        val track = GameObject(TRACK).addComponent(Transform(Vector3f(center)))
            .addComponent(DrivingPathComponent(halfWidth = HALF_ROAD))
        for (i in 0 until POINTS) {
            val angle = 2.0 * PI * i / POINTS
            val along = atan2(-HALF_X * sin(angle), -HALF_Z * cos(angle))
            val dash = Transform(
                Vector3f(HALF_X * cos(angle).toFloat(), DASH_HEIGHT, -HALF_Z * sin(angle).toFloat()),
                Vector3f(0.06f, 0.005f, 0.4f), Vector3f(0f, Math.toDegrees(along).toFloat(), 0f),
            )
            val paint = Material(baseColor = Vector4f(0.95f, 0.95f, 0.9f, 1f))
            track.addChild(
                GameObject("[Vehicle] Track point %02d".format(i)).addComponent(dash)
                    .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), paint, castShadow = false)),
            )
        }
        return track
    }

    fun sign(position: Vector3f): GameObject = GameObject(SIGN).addComponent(Transform(position))
        .addComponent(WorldTextComponent(key = SIGN_KEY, size = SIGN_SIZE, color = Vector4f(0.1f, 0.1f, 0.12f, 1f)))
}
