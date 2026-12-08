package com.pafoid.skate.engine.assets.prefab

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.procedural.PropShapes
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.game.prefabs.Floor
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.game.ui.GameUi
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabCatalog
import com.pafoid.skate.game.prefabs.PrefabType
import com.pafoid.skate.game.prefabs.Skateboard
import com.pafoid.skate.game.prefabs.Skater
import com.pafoid.skate.game.prefabs.SkateparkShapes
import org.joml.Vector3f
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.joml.Vector4f
import java.io.File

/**
 * Spawns prefabs and writes the default project scenes.
 *
 * @param loadAssets false keeps models, textures and clips as path references only (no GL, assimp or file reads), so
 *   it can run on a worker thread. Scenes saved that way are complete: opening one reloads every model, texture and
 *   clip by path. Scene generation ([spawnDefaultsSync], `FeatureShowcase.populate`) always runs that way
 *   ([referencesOnly], GPL-37); only live spawns into an open scene (the editor's prefab menu) load.
 */
class PrefabsGenerator(
    private val engine: Engine,
    private val loadAssets: Boolean = true,
) {
    private val logger = engine.logger
    private val assetsManager = engine.assetsManager
    private val sceneManager = engine.sceneManager

    /**
     * The open project's `Assets` folder with a trailing separator, where samples write project files (scripts,
     * materials). Engine defaults are not read from here: they are `engine:` references (AST-26).
     */
    var projectAssetsDir: String = ""

    /**
     * This generator when it already keeps path references only, otherwise one that does, with the same
     * [projectAssetsDir] (GPL-37): what scene generation spawns with, so it never loads an asset.
     */
    fun referencesOnly(): PrefabsGenerator =
        if (!loadAssets) this else PrefabsGenerator(engine, loadAssets = false).also { it.projectAssetsDir = projectAssetsDir }

    /** The model at [path]: loaded, or a path reference (no mesh or skeleton) the scene loads when it opens. */
    private fun model(path: String): `3dModel` = if (loadAssets) assetsManager.loadModel(path) else `3dModel`(path)

    /** The texture at [path]: loaded, or a path reference the scene loads when it opens. */
    private fun texture(path: String): Texture = if (loadAssets) assetsManager.getTexture(path) else Texture(filePath = path)

    /** The clip at [path]: loaded, or a key-less path reference (named after the file) the Animator loads on open. */
    private fun animation(path: String): Animation = if (loadAssets) assetsManager.loadAnimationSync(path)
        else Animation(path.substringAfterLast('/').substringBeforeLast('.'), emptyList(), 0f, path)

    fun spawnSkateboard(): GameObject = Skateboard(model(EngineDefaults.Models.SKATEBOARD))

    fun spawnSkater(skate: GameObject? = null): Skater {
        val model = model(EngineDefaults.Models.JAMES)
        val animations = Skater.DEFAULT_ANIMATIONS.map(::animation)
        val skater = Skater("Skater", model, skate, animations = animations)
        // GPL-26: the project's copy of the controller (Assets/Animations) overrides the engine's. A path-only skater
        // gets it when its scene opens (SceneManager resolves every Animator's controller).
        if (loadAssets) skater.animator.resolveController(logger, read = { assetsManager.readText(it)?.ifEmpty { null } })
        return skater
    }

    /** Asphalt floor of [size] × [size] metres, its top at y = 0. */
    fun spawnFloor(size: Int = 20): GameObject {
        val modelPath = EngineDefaults.Models.CUBE
        val material = Material(texture(EngineDefaults.Textures.ASPHALT)).apply { surface = SurfaceTypes.ASPHALT.id }
        val model = `3dModel`(path = modelPath, mesh = model(modelPath).mesh)
        return Floor("Floor", model, material, size = size / 2)
    }

    /**
     * A plain animated character (bundled James model, no controller or physics) looping [clipPath] (a bundled
     * animation path such as [EngineDefaults.Animations.WALKING]).
     */
    fun spawnAnimatedCharacter(
        name: String,
        position: Vector3f,
        clipPath: String,
        /** More bundled clips for the Animator (e.g. the clips a controller needs); [clipPath] stays the one playing. */
        extraClips: List<String> = emptyList(),
    ): GameObject {
        val model = model(EngineDefaults.Models.JAMES)
        val clip = animation(clipPath)
        val clips = (listOf(clip) + (extraClips - clipPath).map(::animation)).toMutableList()
        val go = GameObject(name)
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model))
            .addComponent(Animator(animations = clips, isPlaying = true).also { it.currentAnimation = clip })
        model.skeleton?.let { go.addComponent(SkeletonComponent(SkeletonPose(it))) }
        return go
    }

    /**
     * Spawns any catalog prefab (see [PrefabCatalog]) standing on the ground point [position] (null: the origin),
     * raised by its default height (lights hang 3 m up), with the surface [material] when the prefab offers it.
     * The object is returned detached; callers add it to a scene.
     */
    fun spawn(type: PrefabType, position: Vector3f? = null, material: MaterialType? = null): GameObject {
        val pos = PrefabCatalog.defaultPosition(type).add(position ?: Vector3f())
        val surface = PrefabCatalog.materialFor(type, material)
        return when (type) {
            PrefabType.SKATEBOARD -> spawnSkateboard().placedAt(position)
            PrefabType.SKATER -> spawnSkater().placedAt(position)
            PrefabType.LEDGE -> spawnLedge(pos, surface)
            PrefabType.MANUAL_PAD -> spawnManualPad(pos, surface)
            PrefabType.RAIL -> spawnRail(pos, surface)
            PrefabType.POINT_LIGHT -> GameObject("PointLight").addComponent(Transform(pos)).addComponent(PointLightComponent())
            PrefabType.SPOT_LIGHT -> GameObject("SpotLight").addComponent(Transform(pos)).addComponent(SpotLightComponent())
            PrefabType.CRATE -> spawnCrate(pos, surface)
            PrefabType.BARREL -> spawnBarrel(pos, surface)
            PrefabType.BENCH -> spawnStatic("Bench", type, pos, surface, PropShapes.benchHulls(), friction = 0.6f)
            PrefabType.TRIGGER_VOLUME -> spawnTrigger(pos)
            PrefabType.SPAWN_POINT -> GameObject("SpawnPoint").addComponent(Transform(pos)).also { it.tag = SPAWN_POINT_TAG }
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

    /** Textured model of a catalog prefab, loaded from the project's bundled copy. */
    private fun surfaceModel(type: PrefabType, material: MaterialType?): Pair<`3dModel`, Material?> {
        val modelPath = PrefabCatalog.entry(type).bundledModelPath
        // GPL-52: the material's surface sets the board's roll and landing sounds on it.
        fun surfaced(texture: Texture) = Material(texture).apply { surface = material!!.surface }
        if (!loadAssets) {
            return `3dModel`(modelPath) to material?.let { surfaced(Texture(filePath = it.texturePath)) }
        }
        val baseModel = assetsManager.loadModel(modelPath)
        val texture = material?.let { assetsManager.getTexture(it.texturePath) }
        val model = `3dModel`(
            path = modelPath,
            mesh = if (texture == null) baseModel.mesh else baseModel.mesh.map { it.copy(material = surfaced(texture)) },
        )
        return model to texture?.let(::surfaced)
    }

    /** Static, shadowed obstacle whose collision is the given convex [hulls], all in one compound-hull collider. */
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

    fun spawnRail(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.RAIL, material ?: MaterialType.METAL)
        return GameObject("Rail")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static).apply { friction = 0.05f })
            // rail.obj is a 2 m bar along Z, 0.5-0.6 m above its origin.
            .addComponent(CylinderCollider3D(radius = 0.05f, height = 2.0f, axis = 2, offset = Vector3f(0f, 0.55f, 0f)))
            .also { it.tag = GRINDABLE_TAG }
    }

    fun spawnLedge(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val mat = material ?: MaterialType.CONCRETE
        val (model, _) = surfaceModel(PrefabType.LEDGE, mat)
        return GameObject("${mat.displayName}_Ledge")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model = model))
            .addComponent(RigidBody3D(0f).apply { friction = 0.6f; bodyType = BodyType.Static })
            // ledge.obj is 1 x 0.5 x 1 m standing on its origin.
            .addComponent(BoxCollider3D(Vector3f(0.5f, 0.25f, 0.5f), offset = Vector3f(0f, 0.25f, 0f)))
            .also { it.tag = GRINDABLE_TAG }
    }

    fun spawnManualPad(position: Vector3f = Vector3f(), material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.MANUAL_PAD, material ?: MaterialType.CONCRETE)
        return GameObject("ManualPad")
            .addComponent(Transform(position))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(0f).apply { friction = 0.6f; bodyType = BodyType.Static })
            // manual_pad.obj is 2 x 0.2 x 2 m standing on its origin.
            .addComponent(BoxCollider3D(Vector3f(1f, 0.1f, 1f), offset = Vector3f(0f, 0.1f, 0f)))
    }

    /** 0.8 m wooden crate that can be pushed around. */
    private fun spawnCrate(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.CRATE, material)
        return GameObject("Crate")
            .addComponent(Transform(position, Vector3f(0.4f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(20f))
            // The unit cube spans -1..1; Bullet scales box colliders with the transform.
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    /** Upright 0.6 m wide metal barrel. */
    private fun spawnBarrel(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.BARREL, material)
        return GameObject("Barrel")
            .addComponent(Transform(position, Vector3f(0.3f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(15f))
            // In model units like the mesh (cylinder.obj is r 1, h 2.85, centred): Bullet applies the 0.3 transform
            // scale to every collider shape, so pre-scaled sizes ended up 0.3x too small and sank into the ground.
            .addComponent(CylinderCollider3D(radius = 1f, height = 2.85f, axis = 1))
    }

    /** 2 m invisible box that reports overlaps (trigger events) and never blocks. */
    private fun spawnTrigger(position: Vector3f): GameObject = GameObject("TriggerVolume")
        .addComponent(Transform(position))
        .addComponent(RigidBody3D(0f, bodyType = BodyType.Static).apply { isTrigger = true })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun PrefabType.isRail() = this == PrefabType.HANDRAIL || this == PrefabType.KINKED_RAIL

    private fun PrefabType.isGrindable() = isRail() || this == PrefabType.HUBBA || this == PrefabType.GRIND_BOX

    private fun pascalName(type: PrefabType) =
        type.name.split('_').joinToString("") { part -> part.lowercase().replaceFirstChar { it.uppercase() } }

    /**
     * The default skate scene: a follow camera (GPL-05) on the skater, the board, the floor and a few obstacles. The
     * quarter pipe behind the spawn and the funbox give the camera's spring arm something to collide with. The
     * [CameraCycle.ACTION] input cycles third-person, first-person and spot cameras (GPL-22, GPL-23); there is no HUD button
     * for it (GPL-30). Path references only (GPL-37): safe on a worker, the scene loads its assets when it opens.
     */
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
            // GPL-46: the same flick as the board's pop, reused as a step while the skater walks or runs.
            .addComponent(FlickComponent(characterName = "Skater"))
        // Placed at the start plaza's spot; SpotCameraSystem moves it to the zone's spot and follows the skater (GPL-23).
        val spotCamera = GameObject(CAMERA_SPOT)
            .addComponent(CameraComponent())
            .addComponent(Transform(Vector3f(5f, 3.5f, 7f)).apply { lookAt(Vector3f(0f, 0.8f, 0f)) })
        val skater = spawnSkater()
        val skate = spawnSkateboard()
        return listOf(camera, firstPerson, spotCamera, skate, skater) + spawnSkatepark() + spawnTrailPatches() + spawnSwimBasin() +
            spawnCameraSpots() + spawnHud()
    }

    /**
     * One filmer's spot per park zone (GPL-23 §7), tagged [CAMERA_SPOT_TAG]: the spot camera films from the one
     * nearest the skater. Move them in the editor to change the angles.
     */
    fun spawnCameraSpots(): List<GameObject> = listOf(
        "Plaza" to Vector3f(5f, 3.5f, 7f),
        "Street" to Vector3f(-6f, 4f, 18f),
        "Flat" to Vector3f(-18f, 3f, -4f),
        "Transition" to Vector3f(18f, 4.5f, 6f),
        "Bowl" to Vector3f(16f, 4f, -16f),
    ).map { (zone, position) ->
        GameObject("CameraSpot_$zone").addComponent(Transform(position)).also { it.tag = CAMERA_SPOT_TAG }
    }

    /**
     * The MainScene skatepark (GPL-23, docs/design/GPL-23.md §2): a 40 m floor with a start plaza around the spawn and
     * four zones. Obstacles face +Z (the way the skater starts) unless turned to be ridden up toward +Z.
     */
    fun spawnSkatepark(): List<GameObject> {
        val concrete = MaterialType.CONCRETE
        val wood = MaterialType.WOOD_TAN
        fun place(name: String, type: PrefabType, x: Float, z: Float, material: MaterialType? = concrete, yaw: Float = 0f) =
            spawn(type, Vector3f(x, 0f, z), material).also { go ->
                go.name = name
                go.getComponent<Transform>()?.rotation?.y = yaw
            }
        val stairs5Z = 14f
        val stairs3Z = 6f
        return listOf(
            spawnFloor(PARK_SIZE),
            // Start plaza: the ledge beside the spawn and the quarter pipe behind it.
            spawnLedge(Vector3f(3f, 0f, -3f), concrete),
            place("QuarterPipe", PrefabType.QUARTER_PIPE, 0f, -6f, wood),
            // Street line (north): manual pad and rail, then up the Euro-gap deck onto the 5-stair, hubba and handrail.
            place("Street_ManualPad", PrefabType.MANUAL_PAD, -2f, 5f),
            place("Street_Rail", PrefabType.RAIL, 2f, 6f, null),
            place("Street_EuroGap", PrefabType.EURO_GAP, 0f, stairs5Z + SkateparkShapes.euroGapOffset(5)),
            place("Street_Stairs5", PrefabType.STAIRS_5, 0f, stairs5Z),
            place("Street_Hubba", PrefabType.HUBBA, 1.05f, stairs5Z),
            place("Street_Handrail", PrefabType.HANDRAIL, -1.05f, stairs5Z, null),
            place("Street_GrindBox", PrefabType.GRIND_BOX, 6f, 12f),
            place("Street_KinkedRail", PrefabType.KINKED_RAIL, -6f, 12f, null),
            // Flat-ground (west): kicker into the funbox, two manual pads, a bank up to the 3-stair.
            // The kicker's lip faces -Z (like the quarter pipe), so it is turned to launch north into the funbox.
            place("Flat_Kicker", PrefabType.KICKER, -12f, -2f, wood, yaw = 180f),
            place("Funbox", PrefabType.FUNBOX, -12f, 3f),
            place("Flat_ManualPad1", PrefabType.MANUAL_PAD, -12f, 8.5f),
            place("Flat_ManualPad2", PrefabType.MANUAL_PAD, -12f, 11.5f),
            // A bank slopes down toward +Z, so it is turned to rise toward the 3-stair's landing.
            place("Flat_Bank", PrefabType.BANK, -17f, stairs3Z - 1.95f, yaw = 180f),
            place("Flat_Stairs3", PrefabType.STAIRS_3, -17f, stairs3Z),
            // Transition (east): half pipe, a bank and a quarter pipe facing back south.
            place("Transition_HalfPipe", PrefabType.HALF_PIPE, 13f, 0f, wood),
            place("Transition_Bank", PrefabType.BANK, 8f, 7f, wood, yaw = 180f),
            place("Transition_QuarterPipe", PrefabType.QUARTER_PIPE, 13f, 10f, wood, yaw = 180f),
            // Bowl corner (south-east).
            place("Bowl", PrefabType.BOWL, 12f, -12f),
        )
    }

    /**
     * GPL-50 (REN-44 §4): a sand patch and a snow patch off the park floor's west edge (flat terrains level with the
     * floor), to ride and walk onto from the flat-ground zone. Wheels, feet and bails leave trails in both; sand fills
     * in after a while, snow keeps them.
     */
    fun spawnTrailPatches(): List<GameObject> = listOf(
        trailPatch(SAND_PATCH, SurfaceTypes.SAND.id, layer = 0, Vector3f(-PARK_SIZE / 2f - TRAIL_PATCH_SIZE / 2f, 0f, -TRAIL_PATCH_SIZE / 2f)),
        trailPatch(SNOW_PATCH, SurfaceTypes.SNOW.id, layer = 3, Vector3f(-PARK_SIZE / 2f - TRAIL_PATCH_SIZE / 2f, 0f, TRAIL_PATCH_SIZE / 2f)),
    )

    /**
     * GPL-72 (GPL-29): a deep swim basin off the park floor's south edge, west of the bowl: [BASIN_DEPTH] m of calm
     * water whose surface is [BASIN_SURFACE_Y] below the floor. Ride or walk off the floor into it; climb out onto the
     * north coping (a jump at the surface facing it), or wade out up the ramp along its east side back onto the floor.
     */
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
        // The top face's middle, moved down along the face's normal by half the thickness.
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
            // Rising toward +Z (north), from the bottom to the coping's top: turned down about X.
            basinSlab(BASIN_RAMP, rampCenter, Vector3f(BASIN_RAMP_WIDTH / 2f, rampHalfThickness, rampHalfLength),
                pitch = -Math.toDegrees(rampAngle.toDouble()).toFloat()),
        )
    }

    /** A static concrete box of [half] extents at [center], tipped by [pitch] degrees about X. */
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

    /** A flat [TRAIL_PATCH_SIZE] m terrain at [center], painted with default [layer] (its colour) given [surface]. */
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

    /**
     * In-game (non-ImGui) HUD, the one HUD of editor Play and the exported game (GPL-23 §6): the combo chain top
     * centre, the trick name bottom centre with the control hint under it, the manual balance meter and the
     * interaction prompt (GPL-24d) above it, and the breath meter under the combo line (GPL-68). [com.pafoid.skate.game.ui.SkateHudSystem] fills them while riding; no
     * score yet. Restart is in the Esc menu; cameras cycle with the [CameraCycle.ACTION] input (GPL-30).
     */
    fun spawnHud(): GameObject {
        val canvas = GameObject("HUD").addComponent(UICanvasComponent())
        fun text(name: String, size: Float, anchorY: Float, y: Float, width: Float) = canvas.addChild(
            GameObject(name)
                .addComponent(UIElementComponent().placed(0.5f, anchorY, 0f, y, width, size * 1.3f))
                .addComponent(UITextComponent("", fontSize = size, alignX = 0.5f))
        )
        text(COMBO_TEXT, 48f, 0f, 30f, 1600f)
        text(TRICK_TEXT, 72f, 1f, -120f, 1000f)
        text(HINT_TEXT, 30f, 1f, -50f, 1600f)
        canvas.addChild(
            GameObject(BALANCE_METER)
                .addComponent(UIElementComponent(visible = false).placed(0.5f, 1f, 0f, -230f, 360f, 18f))
                .addComponent(UIProgressBarComponent(value = 0.5f, fillColor = Vector4f(0.95f, 0.75f, 0.2f, 1f)))
        )
        text(PROMPT_TEXT, 40f, 1f, -280f, 800f)
        // GPL-68: the breath meter, top centre under the combo line, with its label above it; hidden while full.
        text(BREATH_LABEL, 26f, 0f, 100f, 400f)
        canvas.addChild(
            GameObject(BREATH_METER)
                .addComponent(UIElementComponent(visible = false).placed(0.5f, 0f, 0f, 140f, 300f, 14f))
                .addComponent(UIProgressBarComponent(value = 1f, fillColor = Vector4f(0.35f, 0.75f, 1f, 1f)))
        )
        return canvas
    }

    companion object {
        const val DEFAULT_SCENE = "MainScene"

        /** MainScene's sand and snow patches (GPL-50), [TRAIL_PATCH_SIZE] m square, off the floor's west edge. */
        const val SAND_PATCH = "Sand patch"
        const val SNOW_PATCH = "Snow patch"
        const val TRAIL_PATCH_SIZE = 12f

        /** Side of the MainScene skatepark floor in metres (GPL-23). */
        const val PARK_SIZE = 40

        /** MainScene's swim basin (GPL-72): the water, its north coping to climb out onto and its wade-out ramp. */
        const val SWIM_BASIN = "Swim basin"
        const val BASIN_COPING = "Swim basin_Coping"
        const val BASIN_RAMP = "Swim basin_Ramp"
        const val BASIN_X = -6f
        const val BASIN_HALF_X = 5f
        /** Inner face of the north coping; the park floor's south edge is 0.3 m north of it. */
        const val BASIN_NORTH_Z = -PARK_SIZE / 2f - 0.3f
        const val BASIN_LENGTH = 10f
        /** The water's surface, under the floor's top (y = 0), so the coping is a climbable edge. */
        const val BASIN_SURFACE_Y = -0.4f
        const val BASIN_DEPTH = 3.2f
        const val BASIN_WALL = 0.3f
        const val BASIN_RAMP_WIDTH = 3f

        /** MainScene cameras, in the order the [CameraCycle.ACTION] input cycles them (GPL-22). */
        const val CAMERA_THIRD_PERSON = "Camera"
        const val CAMERA_FIRST_PERSON = "FirstPersonCamera"
        /** Follows the skater from the nearest zone spot (GPL-23; it replaced the fixed camera). */
        const val CAMERA_SPOT = "SpotCamera"
        /** [GameObject.tag] of the spot camera's zone spots. */
        const val CAMERA_SPOT_TAG = "CameraSpot"
        /** HUD text showing the current / last landed trick (empty key: hidden). */
        const val TRICK_TEXT = GameUi.TRICK_NAME
        /** HUD text showing the combo chain (GPL-23; empty key: hidden). */
        const val COMBO_TEXT = GameUi.COMBO_NAME
        /** HUD text showing the control hint (GPL-23; empty key: hidden). */
        const val HINT_TEXT = GameUi.HINT_NAME
        /** HUD progress bar showing the manual balance (GPL-23; hidden outside manuals). */
        const val BALANCE_METER = GameUi.BALANCE_NAME
        /** HUD text showing the interaction prompt (GPL-24d; empty key: hidden). */
        const val PROMPT_TEXT = GameUi.PROMPT_NAME
        /** HUD progress bar showing the breath underwater (GPL-68; hidden while full). */
        const val BREATH_METER = GameUi.BREATH_NAME
        /** HUD text over the breath meter (GPL-68; empty key: hidden). */
        const val BREATH_LABEL = GameUi.BREATH_LABEL_NAME

        /** [GameObject.tag] of rails, ledges and boxes that trucks can lock onto (docs/obstacles.md). */
        const val GRINDABLE_TAG = "GRINDABLE"

        /** [GameObject.tag] of spawn points; their transform gives the spawn position and +Z heading. */
        const val SPAWN_POINT_TAG = "SpawnPoint"
    }
}
