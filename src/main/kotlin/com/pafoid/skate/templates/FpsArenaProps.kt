package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.templates.FpsArenaTemplate.PLATFORM_HEIGHT
import org.joml.Vector3f
import org.joml.Vector4f

internal class FpsArenaProps(private val assetsPrefix: String) {
    fun breakables(): List<GameObject> =
        CRATES.mapIndexed { i, at -> crate(crateName(i), at) } +
            BARRELS.mapIndexed { i, at -> barrel(barrelName(i), at) }

    private fun crate(name: String, at: Vector3f): GameObject {
        val folder = assetsPrefix + AssetFolder.TEXTURES.dirName
        val texture = Texture(filePath = "$folder/${FpsArenaModels.CRATE_TEXTURE}")
        val wood = Material(baseColorTexture = texture, roughnessFactor = 0.85f, surface = SurfaceTypes.WOOD.id)
        return GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, CRATE_HALF, 0f), Vector3f(CRATE_HALF)))
            .addComponent(RenderComponent(model(FpsArenaModels.CRATE), wood))
            .addComponent(RigidBody3D(CRATE_MASS))
            .addComponent(BoxCollider3D(Vector3f(1f)))
            .addComponent(shatter(CRATE_INTEGRITY, "crate"))
    }

    private fun barrel(name: String, at: Vector3f): GameObject {
        val height = FpsArenaModels.BARREL_HEIGHT
        val metal = Material(roughnessFactor = 0.45f, metallicFactor = 0.2f, surface = SurfaceTypes.METAL.id)
        return GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, height / 2f, 0f)))
            .addComponent(RenderComponent(model(FpsArenaModels.BARREL), metal))
            .addComponent(RigidBody3D(BARREL_MASS))
            .addComponent(CylinderCollider3D(radius = FpsArenaModels.BARREL_RADIUS, height = height))
            .addComponent(
                shatter(BARREL_INTEGRITY, "metal").apply {
                    explosionRadius = BLAST_RADIUS
                    explosionDamage = BLAST_DAMAGE
                    explosionImpulse = BLAST_IMPULSE
                },
            )
    }

    private fun shatter(strength: Float, material: String) = DestructibleComponent(
        mode = DestructionMode.SHATTER, fractureSource = FractureSource.RUNTIME, integrity = strength,
        maxRuntimePieces = PIECES, breakImpulse = 1.5f, surface = material,
    )

    private fun model(file: String) = `3dModel`(assetsPrefix + AssetFolder.MODELS.dirName + "/" + file)

    fun heldGuns(): GameObject = GameObject(HELD_GUNS)
        .addComponent(Transform(Vector3f(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)))
        .also { pivot ->
            HELD.forEach { (weapon, held) ->
                val gun = GameObject(heldGunName(weapon))
                    .addComponent(Transform(Vector3f(held.at)))
                    .addComponent(RenderComponent(model(held.model), castShadow = false))
                gun.isVisible = weapon == FpsArenaTemplate.START_WEAPONS.first()
                pivot.addChild(gun)
            }
        }

    fun pickup(spec: FpsArenaTemplate.PickupSpec): GameObject {
        val pickup = WeaponSamples.pickup(spec.name, spec.at, spec.offer)
        val held = HELD[spec.offer.weaponId] ?: return pickup
        pickup.getComponent<Transform>()?.apply {
            translation.y += PICKUP_LIFT
            scale.set(PICKUP_SCALE)
        }
        pickup.getComponent<RenderComponent>()?.apply {
            model = model(held.model)
            material = null
        }
        return pickup
    }

    companion object {
        const val HELD_GUNS = "HeldGuns"
        const val MINIMAP = "Minimap"
        const val CRATE_HALF = 0.5f
        const val CRATE_INTEGRITY = 40f
        const val BARREL_INTEGRITY = 30f
        const val BLAST_RADIUS = 4f
        const val BLAST_DAMAGE = 70f
        private const val BLAST_IMPULSE = 160f
        private const val CRATE_MASS = 25f
        private const val BARREL_MASS = 30f
        private const val PIECES = 10
        private const val PICKUP_LIFT = 0.4f
        private const val PICKUP_SCALE = 1.4f
        private const val MAP_SIZE = 280f
        private const val MAP_VIEW = 26f

        private class Held(val model: String, val at: Vector3f)

        private val HELD: Map<String, Held> = mapOf(
            WeaponSamples.PISTOL to Held(FpsArenaModels.PISTOL, Vector3f(-0.13f, -0.14f, 0.38f)),
            WeaponSamples.RIFLE to Held(FpsArenaModels.RIFLE, Vector3f(-0.13f, -0.15f, 0.42f)),
            WeaponSamples.SHOTGUN to Held(FpsArenaModels.SHOTGUN, Vector3f(-0.14f, -0.17f, 0.4f)),
            WeaponSamples.LAUNCHER to Held(FpsArenaModels.LAUNCHER, Vector3f(-0.16f, -0.19f, 0.4f)),
        )

        val CRATES: List<Vector3f> = listOf(
            Vector3f(-5.6f, 0f, -4f), Vector3f(-5.6f, 1f, -4f), Vector3f(-6.7f, 0f, -4.2f),
            Vector3f(6.4f, 0f, 3.2f), Vector3f(7.5f, 0f, 3f), Vector3f(6.9f, 1f, 3.1f),
            Vector3f(-7f, 0f, 3.4f), Vector3f(9.8f, 0f, -9f),
            Vector3f(3.2f, PLATFORM_HEIGHT, 13.8f),
        )

        val BARRELS: List<Vector3f> = listOf(
            Vector3f(5.6f, 0f, -4f), Vector3f(-9f, 0f, 4f), Vector3f(9f, 0f, 4.2f), Vector3f(2.9f, 0f, 5.2f),
            Vector3f(-3.2f, PLATFORM_HEIGHT, 13.8f),
        )

        fun crateName(index: Int) = "Crate_${index + 1}"

        fun barrelName(index: Int) = "Barrel_${index + 1}"

        fun heldGunName(weapon: String) = "Gun_$weapon"

        private val MAP_FLOOR = Vector4f(0.05f, 0.07f, 0.1f, 0.75f)
        private val MAP_SOLID = Vector4f(0.6f, 0.65f, 0.72f, 0.9f)
        private val MAP_PICKUP = Vector4f(1f, 0.8f, 0.15f, 1f)
        private val MAP_PLAYER = Vector4f(0.2f, 0.9f, 1f, 1f)

        fun minimap(): GameObject {
            val map = GameObject(MINIMAP)
                .addComponent(UIElementComponent().placed(0f, 1f, 30f, -30f, MAP_SIZE, MAP_SIZE))
                .addComponent(UIImageComponent(tint = Vector4f(MAP_FLOOR)))
                .addComponent(
                    UIMapComponent(follow = true, viewSize = MAP_VIEW, target = FpsArenaTemplate.PLAYER)
                        .apply { headingUp = true },
                )
            val floors = setOf(FpsArenaTemplate.FLOOR_NAME, FpsArenaTemplate.PEN)
            FpsArenaTemplate.ARENA.filter { it.name !in floors }.forEach {
                val area = UIMapMarkerComponent(it.center.x, it.center.z, 2f * it.half.x, 2f * it.half.z)
                map.addChild(marker("Map_${it.name}", 0f, MAP_SOLID, area))
            }
            FpsArenaTemplate.PICKUPS.forEach {
                map.addChild(marker("Map_${it.name}", 10f, MAP_PICKUP, UIMapMarkerComponent(it.at.x, it.at.z)))
            }
            val you = UIMapMarkerComponent(tracksTarget = true).apply { showsFacing = true }
            map.addChild(marker("Map_Player", 24f, MAP_PLAYER, you))
            return map
        }

        private fun marker(name: String, size: Float, color: Vector4f, at: UIMapMarkerComponent) = GameObject(name)
            .addComponent(UIElementComponent(width = size, height = size))
            .addComponent(UIImageComponent(tint = Vector4f(color)))
            .addComponent(at)
    }
}
