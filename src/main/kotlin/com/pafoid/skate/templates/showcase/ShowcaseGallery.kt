package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import org.joml.Vector3f

object ShowcaseGallery {

    const val LANE_SCRIPT = "ShowcaseLane.lua"
    const val LANE_METRES = 4f
    private const val METRES_PROPERTY = "metres"

    val FOOTPRINT = ShowcaseLayout.Footprint(-5f, 12.5f, -5.5f, 12.2f)

    private const val COLUMN = 2.4f
    private const val STAGGERED = 1.2f
    private const val CLIPS_X = -0.4f
    private const val STATES_Z = -4.5f
    private const val SWIM_Z = -1.7f
    private const val BLENDING_Z = 1.1f
    private const val IK_Z = 3.9f
    private const val FRONT_Z = 7.6f

    private const val NAME_SIZE = 0.38f
    private const val NAME_OUTLINE = 0.8f
    private const val NAME_LIFT = 0.05f
    private const val NAME_Z = 0.7f
    private const val OVER_HEAD = 2f

    class Spot(val key: String, val x: Float, val z: Float, name: Vector3f? = null) {
        val name = name ?: Vector3f(x, NAME_LIFT, z + NAME_Z)
    }

    private fun row(z: Float, x: Float, vararg keys: String) =
        keys.mapIndexed { i, key -> Spot(key, x + i * COLUMN, z) }

    val SPOTS: List<Spot> = listOf(
        Spot("character", 0f, 0f, Vector3f(0f, OVER_HEAD, 0f)),
        Spot("walker", FeatureShowcase.WALKER_X, FeatureShowcase.WALKER_Z),
        Spot("stairs.standing", 0f, 0f, Vector3f(-1.9f, OVER_HEAD + 0.3f, -2.3f)),
        Spot("stairs.walking", 0f, 0f, Vector3f(-0.2f, 1.5f, -3.8f)),
        Spot("root.applied", -4.4f, FRONT_Z),
        Spot("warp", -2.2f, FRONT_Z),
        Spot("jump_back", COLUMN, BLENDING_Z),
    ) +
        row(STATES_Z, COLUMN, "vault", "grab", "hang", "shimmy", "climb_up") +
        row(SWIM_Z, STAGGERED, "swim_tread", "swim_surface", "swim_under", "swim_under_idle", "swim_dive_in") +
        row(BLENDING_Z, 2 * COLUMN, "mask", "blend", "lod", "root.inplace") +
        row(IK_Z, STAGGERED + COLUMN, "ik.chains", "ik.presets", "ik.curve", "ik.hips") +
        row(FRONT_Z, CLIPS_X, "climbup_1m", "jump_start", "jump_loop", "jump_land", "roll", "idle_loop")

    private val BY_KEY = SPOTS.associateBy { it.key }

    val STRING_KEYS = SPOTS.map { stringKey(it.key) }

    fun nameOf(key: String) = "[Animation] Name: $key"

    private fun stringKey(key: String) = "showcase.animation.$key"

    fun at(key: String): Vector3f {
        val spot = BY_KEY[key] ?: error("no place for '$key' in the Animation area")
        return ShowcaseLayout.center("animation").add(spot.x, 0f, spot.z)
    }

    fun names(): List<GameObject> = SPOTS.map { spot ->
        GameObject(nameOf(spot.key))
            .addComponent(Transform(ShowcaseLayout.center("animation").add(spot.name)))
            .addComponent(
                WorldTextComponent(
                    key = stringKey(spot.key), size = NAME_SIZE, facing = WorldTextFacing.CAMERA,
                    outline = NAME_OUTLINE, alignY = 1f,
                ),
            )
    }

    fun sendBack(assets: String): ScriptComponent? {
        if (assets.isBlank()) return null
        return ScriptComponent(assets + "Scripts/" + LANE_SCRIPT, mutableMapOf(METRES_PROPERTY to "$LANE_METRES"))
    }
}
