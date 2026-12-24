package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.templates.warehouse.WarehouseGround.bounds
import com.pafoid.skate.templates.warehouse.WarehouseLayout.DOOR
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WALL
import com.pafoid.skate.templates.warehouse.WarehouseParts.HALL_LIGHT
import com.pafoid.skate.templates.warehouse.WarehouseParts.HALL_PARTS
import com.pafoid.skate.templates.warehouse.WarehouseParts.YARD_LIGHT
import com.pafoid.skate.templates.warehouse.WarehouseParts.YARD_PARTS
import org.joml.Vector3f
import org.joml.Vector4f

internal class Warehouse(private val assetsPrefix: String) {
    private val looks = WarehouseLooks(assetsPrefix)

    fun hall(): GameObject = group(HALL_NAME, HALL_PARTS).also { hall ->
        hall.addChild(GameObject(BOUNDS).addComponent(Transform()).solid(SolidMesh().apply { bounds() }.hulls))
        WarehouseLayout.HALL_LAMPS.forEachIndexed { i, at ->
            hall.addChild(lamp("Hall_Lamp_${i + 1}", at, HALL_BEAM))
        }
        val overDoor = Vector3f(-3f, DOOR.north + 1.2f, HALL.south + 0.24f)
        hall.addChild(sign("Sign_Yard", WarehouseFiles.YARD_KEY, overDoor, yaw = 0f))
    }

    fun yard(): GameObject = group(YARD_NAME, YARD_PARTS).also { yard ->
        WarehouseLayout.YARD_LAMPS.forEachIndexed { i, at ->
            yard.addChild(lamp("Yard_Lamp_${i + 1}", at, YARD_BEAM))
        }
        val overDoor = Vector3f(-7f, DOOR.north + 1.35f, HALL.south - WALL - 0.03f)
        yard.addChild(sign("Sign_Park", WarehouseFiles.PARK_KEY, overDoor, yaw = 180f))
    }

    fun benches(prefabs: PrefabsGenerator): List<GameObject> = listOf(2.6f, 5.2f).mapIndexed { i, x ->
        prefabs.spawn(PrefabType.BENCH, Vector3f(x, 0f, -32.6f), null).also { it.name = "Yard_Bench_${i + 1}" }
    }

    fun cameraSpots(): List<GameObject> = WarehouseLayout.CAMERA_SPOTS.map { (zone, at) ->
        GameObject("CameraSpot_$zone").addComponent(Transform(Vector3f(at))).addComponent(ReplayIgnored())
            .also { it.tag = PrefabsGenerator.CAMERA_SPOT_TAG }
    }

    fun sun(): GameObject = SceneSun.create(DirectionalLightComponent(shadowDistance = SHADOW_DISTANCE))

    fun keepCameraInside(camera: FollowCameraComponent) {
        camera.minDistance = CAMERA_MIN_DISTANCE
    }

    fun shelter(park: List<GameObject>) = park.forEach { piece ->
        if (piece.name in UNSHADED || piece.name.startsWith(PrefabsGenerator.SWIM_BASIN)) return@forEach
        piece.getComponent<TerrainComponent>()?.let { terrain ->
            val snowy = piece.name == PrefabsGenerator.SNOW_PATCH
            val (layer, material) = if (snowy) 3 to WarehouseFiles.SNOW else 0 to WarehouseFiles.SAND
            terrain.layers[layer] = terrain.layers[layer].copy(material = material)
        }
        val render = piece.getComponent<RenderComponent>() ?: return@forEach
        if (piece.name == FLOOR) {
            render.material = looks.indoorConcrete()
            render.textureScale = PrefabsGenerator.PARK_SIZE / WarehouseLooks.CONCRETE_TILE
        } else {
            render.material = looks.indoors(render.material ?: looks.concrete())
        }
    }

    private fun group(name: String, parts: List<WarehousePart>): GameObject {
        val group = GameObject(name).addComponent(Transform())
        parts.forEach { part ->
            val go = GameObject(part.name).addComponent(Transform())
            val render = part.look(looks)
            render.model = `3dModel`("${assetsPrefix}Models/${part.model}.obj")
            go.addComponent(render)
            part.ground?.let {
                go.addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(WarehouseGround.groundCollider(it))
            }
            if (part.solid.hulls.isNotEmpty()) go.solid(part.solid.hulls)
            group.addChild(go)
        }
        return group
    }

    private fun lamp(name: String, at: Vector3f, beam: SpotLightComponent) = GameObject(name)
        .addComponent(Transform(Vector3f(at)))
        .addComponent(beam.copy(direction = Vector3f(beam.direction), color = Vector3f(beam.color)))

    private fun sign(name: String, key: String, at: Vector3f, yaw: Float) = GameObject(name)
        .addComponent(Transform(Vector3f(at), rotation = Vector3f(0f, yaw, 0f)))
        .addComponent(WorldTextComponent(key = key, size = 1.1f, color = Vector4f(1f, 0.93f, 0.8f, 1f), outline = 0.6f))

    companion object {
        const val HALL_NAME = "Warehouse"
        const val YARD_NAME = "Yard"
        const val BOUNDS = "Warehouse_Bounds"
        const val FLOOR = "Floor"
        const val SHADOW_DISTANCE = 80f
        const val CAMERA_MIN_DISTANCE = 0.1f

        private const val HALL_LIGHT_INTENSITY = 3.6f
        private const val YARD_LIGHT_INTENSITY = 7f

        private val HALL_BEAM = SpotLightComponent(
            Vector3f(0f, -1f, 0f), HALL_LIGHT, HALL_LIGHT_INTENSITY,
            cutOff = 50f, outerCutOff = 78f, linear = 0.03f, quadratic = 0.008f,
        )
        private val YARD_BEAM = SpotLightComponent(
            Vector3f(0f, -1f, -1.2f).normalize(), YARD_LIGHT, YARD_LIGHT_INTENSITY,
            cutOff = 48f, outerCutOff = 74f, linear = 0.02f, quadratic = 0.006f,
        )

        private val UNSHADED = setOf("Skater", "Skateboard")
    }
}

private fun GameObject.solid(hulls: List<List<Vector3f>>) =
    addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(CompoundHullCollider3D(hulls))
