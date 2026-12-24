package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.render.particles.DustPreset
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * One burst of an explosion. Its speeds and sizes are those of a blast of 1 m radius: they grow with the radius, and
 * its count, lifetimes and gravity do not.
 */
data class ExplosionLayer(
    val name: String,
    val particles: DustPreset,
    /** Degrees from the surface's normal the particles fly at most; in the air they fly everywhere. */
    val spread: Float = 90f,
    /** Radius of the source, as a share of the blast's. */
    val source: Float = 0.15f,
    /** How far off the surface its source is, as a share of the blast's radius: the ground cuts large particles. */
    val lift: Float = 0f,
    /** Only against a surface, in that surface's colour. */
    val isDust: Boolean = false,
) {
    fun particlesFor(radius: Float): DustPreset = particles.copy(
        speedMin = particles.speedMin * radius, speedMax = particles.speedMax * radius,
        startSize = particles.startSize * radius, endSize = particles.endSize * radius,
    )
}

/** [layers] are drawn in order, the last on top. [lightColor] is that of the short flash on what is around. */
data class ExplosionLook(
    val layers: List<ExplosionLayer>,
    val lightColor: Vector3f = Vector3f(1f, 0.62f, 0.3f),
    val lightIntensity: Float = 9f,
    /** Seconds the light takes to fade out. */
    val lightSeconds: Float = 0.3f,
)

object ExplosionLooks {
    private val SMOKE = ExplosionLayer(
        "smoke",
        DustPreset(
            count = 34, speedMin = 0.15f, speedMax = 0.95f, lifetimeMin = 0.9f, lifetimeMax = 2.6f,
            startSize = 0.3f, endSize = 0.75f, gravity = -0.6f, endSpeedScale = 0.05f,
            startColor = Vector4f(0.2f, 0.18f, 0.17f, 0.5f), endColor = Vector4f(0.45f, 0.44f, 0.43f, 0f),
        ),
        source = 0.3f, lift = 0.3f,
    )
    private val DUST = ExplosionLayer(
        "dust",
        DustPreset(
            count = 28, speedMin = 0.4f, speedMax = 1.3f, lifetimeMin = 0.6f, lifetimeMax = 1.5f,
            startSize = 0.12f, endSize = 0.5f, gravity = 0.8f, endSpeedScale = 0.1f, tint = 1f,
            startColor = Vector4f(0.7f, 0.69f, 0.66f, 0.55f), endColor = Vector4f(0.74f, 0.73f, 0.7f, 0f),
        ),
        source = 0.35f, isDust = true,
    )
    private val FIREBALL = ExplosionLayer(
        "fireball",
        DustPreset(
            count = 40, speedMin = 0.4f, speedMax = 2.8f, lifetimeMin = 0.25f, lifetimeMax = 0.6f,
            startSize = 0.35f, endSize = 0.5f, gravity = -0.5f, endSpeedScale = 0.1f, additive = true,
            startColor = Vector4f(1f, 0.5f, 0.14f, 0.5f), endColor = Vector4f(0.8f, 0.1f, 0.02f, 0f),
        ),
        lift = 0.2f,
    )
    private val SPARKS = ExplosionLayer(
        "sparks",
        DustPreset(
            count = 40, speedMin = 1.2f, speedMax = 3.6f, lifetimeMin = 0.3f, lifetimeMax = 0.8f,
            startSize = 0.02f, endSize = 0.006f, gravity = 9.8f, endSpeedScale = 0.6f, additive = true,
            startColor = Vector4f(1f, 0.85f, 0.5f, 1f), endColor = Vector4f(1f, 0.35f, 0.05f, 0f),
        ),
        spread = 80f,
    )
    private val FLASH = ExplosionLayer(
        "flash",
        DustPreset(
            count = 1, speedMin = 0f, speedMax = 0f, lifetimeMin = 0.12f, lifetimeMax = 0.12f,
            startSize = 1.2f, endSize = 1.9f, gravity = 0f, additive = true,
            startColor = Vector4f(1f, 0.92f, 0.75f, 1f), endColor = Vector4f(1f, 0.6f, 0.25f, 0f),
        ),
        source = 0f, lift = 0.4f,
    )

    /** Shown for every blast without a prefab of its own. */
    var default = ExplosionLook(listOf(SMOKE, DUST, FIREBALL, SPARKS, FLASH))
}
