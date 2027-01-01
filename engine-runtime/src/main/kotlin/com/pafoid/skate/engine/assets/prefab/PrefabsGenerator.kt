package com.pafoid.skate.engine.assets.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.procedural.PropShapes
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skateboard
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateparkShapes
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * @param loadAssets false keeps models, textures and clips as path references (no GL, Assimp or file reads), so it can
 *   run on a worker; opening the saved scene loads them. Scene generation always uses [referencesOnly].
 */
class PrefabsGenerator(
    private val engine: Engine,
    private val loadAssets: Boolean = true,
) {
    private val logger = engine.logger
    private val assetsManager = engine.assetsManager
    private val sceneManager = engine.sceneManager

    /** With a trailing separator. Engine defaults are `engine:` references, not read from here. */
    var projectAssetsDir: String = ""

    fun referencesOnly(): PrefabsGenerator =
        if (!loadAssets) this else PrefabsGenerator(engine, loadAssets = false).also { it.projectAssetsDir = projectAssetsDir }

    private fun model(path: String): `3dModel` = if (loadAssets) assetsManager.loadModel(path) else `3dModel`(path)

    private fun texture(path: String): Texture = if (loadAssets) assetsManager.getTexture(path) else Texture(filePath = path)

    /** A path-only clip is named after its file; the Animator loads it on open. */
    private fun animation(path: String): Animation = if (loadAssets) assetsManager.loadAnimationSync(path)
        else Animation(path.substringAfterLast('/').substringBeforeLast('.'), emptyList(), 0f, path)

    fun spawnSkateboard(): GameObject = Skateboard(model(EngineDefaults.Models.SKATEBOARD))

    /**
     * The project's copy of the controller overrides the engine's. A path-only skater gets it when its scene opens.
     */
    fun spawnSkater(skate: GameObject? = null): Skater {
        val model = model(EngineDefaults.Models.JAMES)
        val animations = Skater.DEFAULT_ANIMATIONS.map(::animation)
        val skater = Skater("Skater", model, skate, animations = animations)
        if (loadAssets) skater.animator.resolveController(logger, read = { assetsManager.readText(it)?.ifEmpty { null } })
        return skater
    }

    /** Its top at y = 0. */
    fun spawnFloor(size: Int = 20): GameObject {
        val modelPath = EngineDefaults.Models.CUBE
        val material = Material(texture(EngineDefaults.Textures.ASPHALT)).apply { surface = SurfaceTypes.ASPHALT.id }
        val model = `3dModel`(path = modelPath, mesh = model(modelPath).mesh)
        return Floor("Floor", model, material, size = size / 2)
    }

    /** [Jimbo], playing [clipPath]. */
    fun spawnAnimatedCharacter(
        name: String,
        position: Vector3f,
        clipPath: String,
        extraClips: List<String> = emptyList(),
        accent: Vector4f = Jimbo.ACCENT,
    ): GameObject {
        val model = model(EngineDefaults.Models.JIMBO)
        val clip = animation(clipPath)
        val clips = (listOf(clip) + (extraClips - clipPath).map(::animation)).toMutableList()
        val go = GameObject(name)
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model))
            .addComponent(Animator(animations = clips, isPlaying = true).also { it.currentAnimation = clip })
            .addComponent(Jimbo.look(accent))
        model.skeleton?.let { go.addComponent(SkeletonComponent(SkeletonPose(it))) }
        return go
    }

    /** Lights hang 3 m up. Returned detached; callers add it to a scene. */
    fun spawn(type: PrefabType, position: Vector3f? = null, material: MaterialType? = null): GameObject {
        val pos = PrefabCatalog.defaultPosition(type).add(position ?: Vector3f())
        val surface = PrefabCatalog.materialFor(type, material)
        return when (type) {
            PrefabType.SKATEBOARD -> spawnSkateboard().placedAt(position)
            PrefabType.SKATER -> spawnSkater().placedAt(position)
            PrefabType.JIMBO -> spawnAnimatedCharacter("Jimbo", pos, EngineDefaults.Animations.IDLE_0)
            PrefabType.LEDGE -> spawnLedge(pos, surface)
            PrefabType.MANUAL_PAD -> spawnManualPad(pos, surface)
            PrefabType.RAIL -> spawnRail(pos, surface)
            PrefabType.POINT_LIGHT -> GameObject("PointLight").addComponent(Transform(pos)).addComponent(PointLightComponent())
            PrefabType.SPOT_LIGHT -> GameObject("SpotLight").addComponent(Transform(pos)).addComponent(SpotLightComponent())
            PrefabType.CRATE -> spawnCrate(pos, surface)
            PrefabType.BARREL -> spawnBarrel(pos, surface)
            PrefabType.BENCH -> spawnStatic("Bench", type, pos, surface, PropShapes.benchHulls(), friction = 0.6f)
            PrefabType.TRIGGER_VOLUME -> spawnTrigger(pos)
            PrefabType.SPAWN_POINT -> GameObject("SpawnPoint").addComponent(Transform(pos))
                .addComponent(ReplayIgnored()).also { it.tag = SPAWN_POINT_TAG }
            else -> {
                val shape = requireNotNull(PrefabCatalog.shape(type)) { "no generated shape for $type" }
                spawnStatic(pascalName(type), type, pos, surface, shape.hulls, friction = if (type.isRail()) 0.05f else 0.5f)
                    .also { if (type.isGrindable()) it.tag = GRINDABLE_TAG }
            }
        }
    }

    private fun GameObject.placedAt(position: Vector3f?): GameObject {
        if (position != null) getComponent<Transform>()?.translation?.set(position)
        return this
    }

    /** The material's surface sets the board's roll and landing sounds. */
    private fun surfaceModel(type: PrefabType, material: MaterialType?): Pair<`3dModel`, Material?> {
        val modelPath = PrefabCatalog.entry(type).modelPath
        fun MaterialType.surfaced(texture: Texture) = Material(texture).also { it.surface = surface }
        if (!loadAssets) {
            return `3dModel`(modelPath) to material?.let { it.surfaced(Texture(filePath = it.texturePath)) }
        }
        val baseModel = assetsManager.loadModel(modelPath)
        val newMaterial = material?.let {
            val texture = assetsManager.getTexture(it.texturePath)
            return@let { it.surfaced(texture) }
        }
        val model = `3dModel`(
            path = modelPath,
            mesh = newMaterial?.let { create -> baseModel.mesh.map { it.copy(material = create()) } }
                ?: baseModel.mesh,
        )
        return model to newMaterial?.invoke()
    }

    private fun spawnStatic(
        name: String, type: PrefabType, position: Vector3f, material: MaterialType?, hulls: List<List<Vector3f>>,
        friction: Float,
    ): GameObject {
        val (model, mat) = surfaceModel(type, material)
        return GameObject(name)
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model, mat, castShadow = true, receiveShadow = true))
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static).apply { this.friction = friction })
            .addComponent(CompoundHullCollider3D(hulls))
    }

    /** `rail.obj` is a 2 m bar along Z, 0.5-0.6 m above its origin. */
    fun spawnRail(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.RAIL, material ?: MaterialType.METAL)
        return GameObject("Rail")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static).apply { friction = 0.05f })
            .addComponent(CylinderCollider3D(radius = 0.05f, height = 2.0f, axis = 2, offset = Vector3f(0f, 0.55f, 0f)))
            .also { it.tag = GRINDABLE_TAG }
    }

    /** `ledge.obj` is 1 x 0.5 x 1 m, standing on its origin. */
    fun spawnLedge(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val mat = material ?: MaterialType.CONCRETE
        val (model, _) = surfaceModel(PrefabType.LEDGE, mat)
        return GameObject("${mat.displayName}_Ledge")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model = model))
            .addComponent(RigidBody3D(0f).apply { friction = 0.6f; bodyType = BodyType.Static })
            .addComponent(BoxCollider3D(Vector3f(0.5f, 0.25f, 0.5f), offset = Vector3f(0f, 0.25f, 0f)))
            .also { it.tag = GRINDABLE_TAG }
    }

    /** `manual_pad.obj` is 2 x 0.2 x 2 m, standing on its origin. */
    fun spawnManualPad(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.MANUAL_PAD, material ?: MaterialType.CONCRETE)
        return GameObject("ManualPad")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(0f).apply { friction = 0.6f; bodyType = BodyType.Static })
            .addComponent(BoxCollider3D(Vector3f(1f, 0.1f, 1f), offset = Vector3f(0f, 0.1f, 0f)))
    }

    /** The collider is in model units (the unit cube spans -1..1): Bullet scales it with the transform. */
    private fun spawnCrate(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.CRATE, material)
        return GameObject("Crate")
            .addComponent(Transform(position, Vector3f(0.4f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(20f))
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    /**
     * The collider is in model units (`cylinder.obj` is r 1, h 2.85, centred): Bullet scales it with the transform.
     */
    private fun spawnBarrel(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.BARREL, material)
        return GameObject("Barrel")
            .addComponent(Transform(position, Vector3f(0.3f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(15f))
            .addComponent(CylinderCollider3D(radius = 1f, height = 2.85f, axis = 1))
    }

    private fun spawnTrigger(position: Vector3f): GameObject = GameObject("TriggerVolume")
        .addComponent(Transform(position))
        .addComponent(RigidBody3D(0f, bodyType = BodyType.Static).apply { isTrigger = true })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun PrefabType.isRail() = this == PrefabType.HANDRAIL || this == PrefabType.KINKED_RAIL

    private fun PrefabType.isGrindable() = isRail() || this == PrefabType.HUBBA || this == PrefabType.GRIND_BOX

    private fun pascalName(type: PrefabType) =
        type.name.split('_').joinToString("") { part -> part.lowercase().replaceFirstChar { it.uppercase() } }

    /** Path references only: safe on a worker, the scene loads its assets when it opens. */
    fun spawnDefaultsSync(): List<GameObject> {
        if (loadAssets) return referencesOnly().spawnDefaultsSync()
        val camera = GameObject(CAMERA_THIRD_PERSON)
            .addComponent(CameraComponent(isDefault = true))
            .addComponent(Transform(Vector3f(0f, 2.2f, -3.9f)))
            .addComponent(FollowCameraComponent(targetName = "Skater"))
            .addComponent(CameraCycleComponent(
                cameraNames = listOf(CAMERA_THIRD_PERSON, CAMERA_FIRST_PERSON, CAMERA_SPOT).joinToString(", "),
            ))
        val firstPerson = GameObject(CAMERA_FIRST_PERSON)
            .addComponent(CameraComponent(fov = 70f, nearPlane = 0.05f))
            .addComponent(Transform(Vector3f(0f, 1.75f, 0.25f)))
            .addComponent(FirstPersonCameraComponent(targetName = "Skater"))
            .addComponent(FlickComponent(characterName = "Skater"))
        val spotCamera = GameObject(CAMERA_SPOT)
            .addComponent(CameraComponent())
            .addComponent(Transform(Vector3f(5f, 3.5f, 7f)).apply { lookAt(Vector3f(0f, 0.8f, 0f)) })
        val skater = spawnSkater()
        val skate = spawnSkateboard()
        return listOf(camera, firstPerson, spotCamera, skate, skater) + spawnSkatepark() + spawnTrailPatches() + spawnSwimBasin() +
            spawnCameraSpots()
    }

    /** The spot camera films from the one nearest the skater. */
    fun spawnCameraSpots(): List<GameObject> = listOf(
        "Plaza" to Vector3f(5f, 3.5f, 7f),
        "Street" to Vector3f(-6f, 4f, 18f),
        "Flat" to Vector3f(-18f, 3f, -4f),
        "Transition" to Vector3f(18f, 4.5f, 6f),
        "Bowl" to Vector3f(16f, 4f, -16f),
    ).map { (zone, position) ->
        GameObject("CameraSpot_$zone").addComponent(Transform(position)).addComponent(ReplayIgnored())
            .also { it.tag = CAMERA_SPOT_TAG }
    }

    /**
     * Obstacles face +Z (the way the skater starts) unless turned to be ridden up toward +Z. The kicker's lip faces -Z
     * and a bank slopes down toward +Z, so those two are turned.
     */
    fun spawnSkatepark(): List<GameObject> {
        val concrete = MaterialType.CONCRETE
        val wood = MaterialType.WOOD_TAN
        fun place(name: String, type: PrefabType, x: Float, z: Float, material: MaterialType? = concrete, yaw: Float = 0f) =
            spawn(type, Vector3f(x, 0f, z), material).also { go ->
                go.name = name
                go.getComponent<Transform>()?.rotation?.y = yaw
            }
        fun curb(name: String, height: Float, z: Float) = place(name, PrefabType.MANUAL_PAD, -5f, z).also { go ->
            go.getComponent<Transform>()?.scale?.set(1f, height / MANUAL_PAD_HEIGHT, 0.5f)
        }
        val stairs5Z = 14f
        val stairs3Z = 6f
        return listOf(
            spawnFloor(PARK_SIZE),
            spawnLedge(Vector3f(3f, 0f, -3f), concrete),
            place("QuarterPipe", PrefabType.QUARTER_PIPE, 0f, -6f, wood),
            place("Street_ManualPad", PrefabType.MANUAL_PAD, -2f, 5f),
            curb("Street_CurbLow", height = 0.11f, z = 1.5f),
            curb("Street_CurbHigh", height = 0.17f, z = 3.4f),
            place("Street_Rail", PrefabType.RAIL, 2f, 6f, null),
            place("Street_EuroGap", PrefabType.EURO_GAP, 0f, stairs5Z + SkateparkShapes.euroGapOffset(5)),
            place("Street_Stairs5", PrefabType.STAIRS_5, 0f, stairs5Z),
            place("Street_Hubba", PrefabType.HUBBA, 1.05f, stairs5Z),
            place("Street_Handrail", PrefabType.HANDRAIL, -1.05f, stairs5Z, null),
            place("Street_GrindBox", PrefabType.GRIND_BOX, 6f, 12f),
            place("Street_KinkedRail", PrefabType.KINKED_RAIL, -6f, 12f, null),
            place("Flat_Kicker", PrefabType.KICKER, -12f, -2f, wood, yaw = 180f),
            place("Funbox", PrefabType.FUNBOX, -12f, 3f),
            place("Flat_ManualPad1", PrefabType.MANUAL_PAD, -12f, 8.5f),
            place("Flat_ManualPad2", PrefabType.MANUAL_PAD, -12f, 11.5f),
            place("Flat_Bank", PrefabType.BANK, -17f, stairs3Z - 1.95f, yaw = 180f),
            place("Flat_Stairs3", PrefabType.STAIRS_3, -17f, stairs3Z),
            place("Transition_HalfPipe", PrefabType.HALF_PIPE, 13f, 0f, wood),
            place("Transition_Bank", PrefabType.BANK, 8f, 7f, wood, yaw = 180f),
            place("Transition_QuarterPipe", PrefabType.QUARTER_PIPE, 13f, 10f, wood, yaw = 180f),
            place("Bowl", PrefabType.BOWL, 12f, -12f),
        )
    }

    /** Flat terrains level with the floor; sand fills trails in after a while, snow keeps them. */
    fun spawnTrailPatches(): List<GameObject> = listOf(
        trailPatch(SAND_PATCH, SurfaceTypes.SAND.id, layer = 0, Vector3f(-PARK_SIZE / 2f - TRAIL_PATCH_SIZE / 2f, 0f, -TRAIL_PATCH_SIZE / 2f)),
        trailPatch(SNOW_PATCH, SurfaceTypes.SNOW.id, layer = 3, Vector3f(-PARK_SIZE / 2f - TRAIL_PATCH_SIZE / 2f, 0f, TRAIL_PATCH_SIZE / 2f)),
    )

    /** Climb out onto the north coping (a jump at the surface) or wade out up the east ramp. */
    fun spawnSwimBasin(): List<GameObject> {
        val west = BASIN_X - BASIN_HALF_X
        val east = BASIN_X + BASIN_HALF_X
        val south = BASIN_NORTH_Z - BASIN_LENGTH
        val centerZ = BASIN_NORTH_Z - BASIN_LENGTH / 2f
        val bottom = BASIN_SURFACE_Y - BASIN_DEPTH
        val wallHalfY = -bottom / 2f
        val wall = BASIN_WALL / 2f
        val rampRise = -bottom
        val rampAngle = atan2(rampRise, BASIN_LENGTH)
        val rampHalfLength = sqrt(rampRise * rampRise + BASIN_LENGTH * BASIN_LENGTH) / 2f
        val rampHalfThickness = 0.2f
        val rampCenter = Vector3f(east - BASIN_RAMP_WIDTH / 2f, bottom + rampRise / 2f, centerZ)
            .sub(0f, cos(rampAngle) * rampHalfThickness, -sin(rampAngle) * rampHalfThickness)
        return listOf(
            GameObject(SWIM_BASIN).addComponent(Transform(Vector3f(BASIN_X, BASIN_SURFACE_Y, centerZ))).addComponent(WaterComponent(
                sizeX = 2f * BASIN_HALF_X, sizeZ = BASIN_LENGTH, depth = BASIN_DEPTH, waves = WaterPreset.CALM_POOL.waves(),
                windDrivenWaves = true, material = WaterMaterials.POOL,
                ambienceClip = WaterAudio.DEFAULT_AMBIENCE, ambienceVolume = WaterAudioConfig().ambienceVolume,
                splashClips = WaterAudio.DEFAULT_SPLASHES,
            )),
            basinSlab("${SWIM_BASIN}_Floor", Vector3f(BASIN_X, bottom - 0.5f, centerZ), Vector3f(BASIN_HALF_X + BASIN_WALL, 0.5f, BASIN_LENGTH / 2f + BASIN_WALL)),
            basinSlab(BASIN_COPING, Vector3f(BASIN_X, -wallHalfY, BASIN_NORTH_Z + wall), Vector3f(BASIN_HALF_X + BASIN_WALL, wallHalfY, wall)),
            basinSlab("${SWIM_BASIN}_SouthWall", Vector3f(BASIN_X, -wallHalfY, south - wall), Vector3f(BASIN_HALF_X + BASIN_WALL, wallHalfY, wall)),
            basinSlab("${SWIM_BASIN}_WestWall", Vector3f(west - wall, -wallHalfY, centerZ), Vector3f(wall, wallHalfY, BASIN_LENGTH / 2f)),
            basinSlab("${SWIM_BASIN}_EastWall", Vector3f(east + wall, -wallHalfY, centerZ), Vector3f(wall, wallHalfY, BASIN_LENGTH / 2f)),
            basinSlab(BASIN_RAMP, rampCenter, Vector3f(BASIN_RAMP_WIDTH / 2f, rampHalfThickness, rampHalfLength),
                pitch = -Math.toDegrees(rampAngle.toDouble()).toFloat()),
        )
    }

    private fun basinSlab(name: String, center: Vector3f, half: Vector3f, pitch: Float = 0f): GameObject {
        val modelPath = EngineDefaults.Models.CUBE
        val concrete = MaterialType.CONCRETE
        val material = Material(texture(concrete.texturePath)).apply { surface = concrete.surface }
        return GameObject(name)
            .addComponent(Transform(center, Vector3f(half), Vector3f(pitch, 0f, 0f)))
            .addComponent(RenderComponent(model = `3dModel`(path = modelPath, mesh = model(modelPath).mesh), material = material, receiveShadow = true))
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f, 1f, 1f)))
    }

    /** [layer] picks the colour. */
    private fun trailPatch(name: String, surface: String, layer: Int, center: Vector3f): GameObject {
        val terrain = TerrainComponent(
            sizeMetres = TRAIL_PATCH_SIZE, sampleSpacing = 0.5f, chunkQuads = 8,
            recipe = TerrainPreset.FLAT.recipe(),
            biomes = mutableListOf(Biome(name, layerRules = listOf(LayerRule(layer = layer)))),
            streaming = TerrainStreaming.OFF,
            seedName = "terrain/" + name.lowercase().replace(' ', '-'),
        )
        terrain.layers[layer] = terrain.layers[layer].copy(surface = surface)
        return GameObject(name).addComponent(Transform(center)).addComponent(terrain)
    }

    companion object {
        const val SAND_PATCH = "Sand patch"
        const val SNOW_PATCH = "Snow patch"
        const val TRAIL_PATCH_SIZE = 12f

        const val PARK_SIZE = 40

        private const val MANUAL_PAD_HEIGHT = 0.2f

        const val SWIM_BASIN = "Swim basin"
        const val BASIN_COPING = "Swim basin_Coping"
        const val BASIN_RAMP = "Swim basin_Ramp"
        const val BASIN_X = -6f
        const val BASIN_HALF_X = 5f
        /** The park floor's south edge is 0.3 m north of it. */
        const val BASIN_NORTH_Z = -PARK_SIZE / 2f - 0.3f
        const val BASIN_LENGTH = 10f
        /** Below the floor's top (y = 0), so the coping is a climbable edge. */
        const val BASIN_SURFACE_Y = -0.4f
        const val BASIN_DEPTH = 3.2f
        const val BASIN_WALL = 0.3f
        const val BASIN_RAMP_WIDTH = 3f

        const val CAMERA_THIRD_PERSON = "Camera"
        const val CAMERA_FIRST_PERSON = "FirstPersonCamera"
        /** Follows the skater from the nearest zone spot. */
        const val CAMERA_SPOT = "SpotCamera"
        const val CAMERA_SPOT_TAG = "CameraSpot"

        const val GRINDABLE_TAG = "GRINDABLE"

        const val SPAWN_POINT_TAG = "SpawnPoint"
    }
}
