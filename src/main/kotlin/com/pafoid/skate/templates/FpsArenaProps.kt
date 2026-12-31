package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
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
import com.pafoid.skate.engine.physics3d.BodyType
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
            BARRELS.mapIndexed { i, at -> barrel(barrelName(i), at) } +
            GLASSES.mapIndexed { i, at -> glass("Glass_${i + 1}", at) } +
            STONES.mapIndexed { i, at -> stone("Stone_${i + 1}", at) }

    fun crate(name: String, at: Vector3f): GameObject {
        val texture = Texture(filePath = path(AssetFolder.TEXTURES, FpsArenaModels.CRATE_TEXTURE))
        val wood = Material(baseColorTexture = texture, roughnessFactor = 0.85f, surface = SurfaceTypes.WOOD.id)
        return GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, CRATE_HALF, 0f), Vector3f(CRATE_HALF)))
            .addComponent(RenderComponent(`3dModel`(path(AssetFolder.MODELS, FpsArenaModels.CRATE)), wood))
            .addComponent(RigidBody3D(CRATE_MASS))
            .addComponent(BoxCollider3D(Vector3f(1f)))
            .addComponent(shatter(CRATE_INTEGRITY, "crate"))
    }

    fun barrel(name: String, at: Vector3f): GameObject {
        val height = FpsArenaModels.BARREL_HEIGHT
        val metal = Material(
            baseColorTexture = Texture(filePath = path(AssetFolder.TEXTURES, FpsArenaModels.BARREL_TEXTURE)),
            roughnessFactor = 0.45f, metallicFactor = 0.2f, surface = SurfaceTypes.METAL.id,
        )
        return GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, height / 2f, 0f)))
            .addComponent(RenderComponent(`3dModel`(path(AssetFolder.MODELS, FpsArenaModels.BARREL)), metal))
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

    fun glass(name: String, at: Vector3f): GameObject = pane(
        name, Vector3f(at).add(0f, GLASS_HALF.y, 0f), GLASS_HALF, shatter(GLASS_INTEGRITY, "glass"),
        Material(
            name = "glass", baseColor = Vector4f(0.65f, 0.85f, 1f, 0.35f), roughnessFactor = 0.05f,
            alphaMode = AlphaMode.BLEND,
        ),
    )

    fun target(name: String, at: Vector3f): GameObject = pane(
        name, Vector3f(at).add(0f, TARGET_HEIGHT, 0f), TARGET_HALF, shatter(TARGET_INTEGRITY, "wood"),
        Material(
            baseColorTexture = Texture(filePath = path(AssetFolder.TEXTURES, FpsArenaModels.TARGET_TEXTURE)),
            roughnessFactor = 0.8f,
            surface = SurfaceTypes.WOOD.id,
        ),
    )

    private fun pane(name: String, center: Vector3f, half: Vector3f, breaks: DestructibleComponent, look: Material) =
        GameObject(name)
            .addComponent(Transform(center, Vector3f(half)))
            .addComponent(RenderComponent(`3dModel`(path(AssetFolder.MODELS, FpsArenaModels.CRATE)), look))
            .addComponent(RigidBody3D(0f, BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f)))
            .addComponent(breaks)

    fun stone(name: String, at: Vector3f): GameObject {
        val concrete = Material(
            baseColorTexture = Texture(filePath = EngineDefaults.Textures.CONCRETE_SIMPLE), roughnessFactor = 0.9f,
            surface = SurfaceTypes.CONCRETE.id,
        )
        return GameObject(name)
            .addComponent(Transform(Vector3f(at).add(0f, STONE_HALF.y, 0f), Vector3f(STONE_HALF)))
            .addComponent(RenderComponent(`3dModel`(path(AssetFolder.MODELS, FpsArenaModels.CRATE)), concrete))
            .addComponent(RigidBody3D(STONE_MASS))
            .addComponent(BoxCollider3D(Vector3f(1f)))
            .addComponent(shatter(STONE_INTEGRITY, "stone"))
    }

    private fun shatter(strength: Float, material: String) = DestructibleComponent(
        mode = DestructionMode.SHATTER, fractureSource = FractureSource.RUNTIME, integrity = strength,
        maxRuntimePieces = PIECES, breakImpulse = 1.5f, surface = material,
    )

    private fun path(folder: AssetFolder, file: String) = assetsPrefix + folder.dirName + "/" + file

    fun pickup(spec: FpsArenaTemplate.PickupSpec): GameObject {
        val pickup = WeaponSamples.pickup(spec.name, spec.at, spec.offer)
        val held = WeaponModels.model(assetsPrefix, spec.offer.weaponId) ?: return pickup
        pickup.getComponent<Transform>()?.apply {
            translation.y += PICKUP_LIFT
            scale.set(PICKUP_SCALE)
        }
        pickup.getComponent<RenderComponent>()?.apply {
            model = held
            material = null
        }
        return pickup
    }

    companion object {
        const val MINIMAP = "Minimap"
        const val CRATE_HALF = 0.5f
        const val CRATE_INTEGRITY = 40f
        const val BARREL_INTEGRITY = 30f
        const val BLAST_RADIUS = 4f
        const val BLAST_DAMAGE = 70f
        const val GLASS_INTEGRITY = 10f
        const val STONE_INTEGRITY = 90f
        const val TARGET_INTEGRITY = 50f
        const val TARGET_HEIGHT = 1.5f
        private const val STONE_MASS = 200f
        private val GLASS_HALF = Vector3f(0.8f, 1f, 0.03f)
        private val STONE_HALF = Vector3f(0.35f, 0.9f, 0.35f)
        private val TARGET_HALF = Vector3f(0.45f, 0.45f, 0.04f)
        private const val BLAST_IMPULSE = 160f
        private const val CRATE_MASS = 25f
        private const val BARREL_MASS = 30f
        private const val PIECES = 10
        private const val PICKUP_LIFT = 0.4f
        private const val PICKUP_SCALE = 1.4f
        private const val MAP_SIZE = 330f
        private const val MAP_VIEW = 60f

        val CRATES: List<Vector3f> = listOf(
            Vector3f(-5.6f, 0f, -4f), Vector3f(-5.6f, 1f, -4f), Vector3f(-6.7f, 0f, -4.2f),
            Vector3f(6.4f, 0f, 3.2f), Vector3f(7.5f, 0f, 3f), Vector3f(6.9f, 1f, 3.1f),
            Vector3f(-7f, 0f, 3.4f), Vector3f(9.8f, 0f, -9f),
            Vector3f(3.2f, PLATFORM_HEIGHT, 13.8f),
        )

        val BARRELS: List<Vector3f> = listOf(
            Vector3f(5.6f, 0f, -4f), Vector3f(-9f, 0f, 4f), Vector3f(9f, 0f, 4.2f), Vector3f(2.9f, 0f, 5.2f),
            Vector3f(-3.2f, PLATFORM_HEIGHT, 13.8f), Vector3f(-8f, 0f, 0f), Vector3f(8f, 0f, 0f),
        )

        private val GLASSES: List<Vector3f> = listOf(Vector3f(-14.2f, 0f, -9f), Vector3f(14.2f, 0f, -9f))
        private val STONES: List<Vector3f> = listOf(Vector3f(-13.2f, 0f, -4f), Vector3f(13.2f, 0f, -4f))

        fun crateName(index: Int) = "Crate_${index + 1}"

        fun barrelName(index: Int) = "Barrel_${index + 1}"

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
                map.addChild(marker("Map_${it.name}", 8f, MAP_PICKUP, UIMapMarkerComponent(it.at.x, it.at.z)))
            }
            FpsArenaTemplate.WAVES.forEachIndexed { wave, kinds ->
                kinds.forEachIndexed { i, kind ->
                    val enemy = FpsArenaTemplate.enemyName(wave + 1, i)
                    map.addChild(marker("Map_$enemy", 14f, kind.color, UIMapMarkerComponent(follows = enemy)))
                }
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
