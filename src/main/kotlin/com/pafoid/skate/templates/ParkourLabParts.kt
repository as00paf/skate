package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector4f

internal object ParkourLabParts {
    fun block(name: String, block: LabBlock, mover: String?): GameObject {
        val transform = Transform(block.center, block.half).also { it.rotation.set(block.rotation) }
        val motion = block.motion
        val color = when {
            block.climb != null -> CLIMB
            motion != null -> MOVING
            else -> colorOf(block.limit)
        }
        val body = when {
            motion == null -> static()
            motion.pushed -> RigidBody3D(CRATE_MASS, BodyType.Dynamic).also { it.friction = CRATE_FRICTION }
            else -> RigidBody3D(PLATFORM_MASS, BodyType.Kinematic).also { it.friction = 1f }
        }
        val solid = solid(name, transform, color, body)
        block.climb?.let { solid.addComponent(ClimbableComponent(it)) }
        if (motion != null && mover != null) solid.addComponent(ScriptComponent(mover, properties(motion)))
        return solid
    }

    private fun properties(motion: LabMotion): MutableMap<String, String> = with(motion) {
        mutableMapOf(
            "travel" to "${travel.x} ${travel.y} ${travel.z}", "speed" to "$speed",
            "turn" to "$turn", "wait" to "$wait",
        )
    }

    private fun static() = RigidBody3D(0f, BodyType.Static).also { it.friction = 1f }

    fun solid(name: String, transform: Transform, color: Vector4f, body: RigidBody3D = static()) = GameObject(name)
        .addComponent(transform)
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(color), roughnessFactor = 0.8f, surface = SurfaceTypes.CONCRETE.id,
        )))
        .addComponent(body)
        .addComponent(BoxCollider3D(Vector3f(1f)))

    fun floor(slab: ParkourTiles.Slab) = GameObject(slab.name)
        .addComponent(Transform(slab.center, slab.half))
        .addComponent(static())
        .addComponent(BoxCollider3D(Vector3f(1f)))

    fun water(pool: LabPool) = GameObject("Water")
        .addComponent(Transform(pool.hole.center.setComponent(1, pool.surface)))
        .addComponent(WaterComponent(
            sizeX = pool.hole.half.x * 2f, sizeZ = pool.hole.half.z * 2f, depth = pool.surface - pool.hole.min.y,
            waves = WaterPreset.CALM_POOL.waves(), windDrivenWaves = true, material = WaterMaterials.POOL,
        ).also { it.flowVelocity.set(0f, pool.current) })

    fun paint() = GameObject("Paint")
        .addComponent(Transform(Vector3f(0f, PAD_THICK, 0f), Vector3f(PAD_HALF, PAD_THICK, PAD_HALF)))
        .addComponent(RenderComponent(
            `3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(PAD), roughnessFactor = 0.8f),
        ))

    private fun colorOf(limit: LabLimit) = when (limit) {
        LabLimit.WITHIN -> GREEN
        LabLimit.AT -> ORANGE
        LabLimit.PAST -> RED
        LabLimit.PLAIN -> PALE
    }

    private const val PAD_THICK = 0.01f
    private const val PAD_HALF = 0.5f
    private const val PLATFORM_MASS = 1000f
    private const val CRATE_MASS = 15f
    private const val CRATE_FRICTION = 0.3f

    private val PALE = Vector4f(0.8f, 0.8f, 0.82f, 1f)
    private val GREEN = Vector4f(0.4f, 0.66f, 0.35f, 1f)
    private val ORANGE = Vector4f(0.92f, 0.55f, 0.18f, 1f)
    private val RED = Vector4f(0.78f, 0.26f, 0.22f, 1f)
    private val CLIMB = Vector4f(0.85f, 0.65f, 0.15f, 1f)
    private val MOVING = Vector4f(0.5f, 0.35f, 0.75f, 1f)
    private val PAD = Vector4f(0.2f, 0.45f, 0.8f, 1f)
}
