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

    fun spawnSkater(skate: GameObject? = null): Skater {
        val model = model(EngineDefaults.Models.JAMES)
        val animations = Skater.DEFAULT_ANIMATIONS.map(::animation)
        val skater = Skater("Skater", model, skate, animations = animations)
        // The project's copy of the controller overrides the engine's; a path-only skater gets it when its scene opens.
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

    fun spawnAnimatedCharacter(
        name: String,
        position: Vector3f,
        clipPath: String,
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

    /** Lights hang 3 m up. Returned detached; callers add it to a scene. */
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

    private fun surfaceModel(type: PrefabType, material: MaterialType?): Pair<`3dModel`, Material?> {
        val modelPath = PrefabCatalog.entry(type).bundledModelPath
        // The surface sets the board's roll and landing sounds.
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

    private fun spawnCrate(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.CRATE, material)
        return GameObject("Crate")
            .addComponent(Transform(position, Vector3f(0.4f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(20f))
            // The unit cube spans -1..1; Bullet scales box colliders with the transform.
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    private fun spawnBarrel(position: Vector3f, material: MaterialType?): GameObject {
        val (model, mat) = surfaceModel(PrefabType.BARREL, material)
        return GameObject("Barrel")
            .addComponent(Transform(position, Vector3f(0.3f)))
            .addComponent(RenderComponent(model, mat))
            .addComponent(RigidBody3D(15f))
            // In model units (cylinder.obj is r 1, h 2.85, centred): Bullet applies the transform scale to every collider shape.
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
            // The board's pop flick, reused as a step while the skater walks or runs.
            .addComponent(FlickComponent(characterName = "Skater"))
        // SpotCameraSystem moves it to the nearest zone's spot.
        val spotCamera = GameObject(CAMERA_SPOT)
            .addComponent(CameraComponent())
            .addComponent(Transform(Vector3f(5f, 3.5f, 7f)).apply { lookAt(Vector3f(0f, 0.8f, 0f)) })
        val skater = spawnSkater()
        val skate = spawnSkateboard()
        return listOf(camera, firstPerson, spotCamera, skate, skater) + spawnSkatepark() + spawnTrailPatches() + spawnSwimBasin() +
            spawnCameraSpots() + spawnHud()
    }

    /** The spot camera films from the one nearest the skater. */
    fun spawnCameraSpots(): List<GameObject> = listOf(
        "Plaza" to Vector3f(5f, 3.5f, 7f),
        "Street" to Vector3f(-6f, 4f, 18f),
        "Flat" to Vector3f(-18f, 3f, -4f),
        "Transition" to Vector3f(18f, 4.5f, 6f),
        "Bowl" to Vector3f(16f, 4f, -16f),
    ).map { (zone, position) ->
        GameObject("CameraSpot_$zone").addComponent(Transform(position)).also { it.tag = CAMERA_SPOT_TAG }
    }

    /** Obstacles face +Z (the way the skater starts) unless turned to be ridden up toward +Z. */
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
            spawnLedge(Vector3f(3f, 0f, -3f), concrete),
            place("QuarterPipe", PrefabType.QUARTER_PIPE, 0f, -6f, wood),
            place("Street_ManualPad", PrefabType.MANUAL_PAD, -2f, 5f),
            place("Street_Rail", PrefabType.RAIL, 2f, 6f, null),
            place("Street_EuroGap", PrefabType.EURO_GAP, 0f, stairs5Z + SkateparkShapes.euroGapOffset(5)),
            place("Street_Stairs5", PrefabType.STAIRS_5, 0f, stairs5Z),
            place("Street_Hubba", PrefabType.HUBBA, 1.05f, stairs5Z),
            place("Street_Handrail", PrefabType.HANDRAIL, -1.05f, stairs5Z, null),
            place("Street_GrindBox", PrefabType.GRIND_BOX, 6f, 12f),
            place("Street_KinkedRail", PrefabType.KINKED_RAIL, -6f, 12f, null),
            // The kicker's lip faces -Z, so it is turned to launch north into the funbox.
            place("Flat_Kicker", PrefabType.KICKER, -12f, -2f, wood, yaw = 180f),
            place("Funbox", PrefabType.FUNBOX, -12f, 3f),
            place("Flat_ManualPad1", PrefabType.MANUAL_PAD, -12f, 8.5f),
            place("Flat_ManualPad2", PrefabType.MANUAL_PAD, -12f, 11.5f),
            // A bank slopes down toward +Z, so it is turned to rise toward the 3-stair's landing.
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

    /** The one HUD of editor Play and the exported game. */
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
        // Hidden while full.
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

        const val SAND_PATCH = "Sand patch"
        const val SNOW_PATCH = "Snow patch"
        const val TRAIL_PATCH_SIZE = 12f

        const val PARK_SIZE = 40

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
        const val TRICK_TEXT = GameUi.TRICK_NAME
        const val COMBO_TEXT = GameUi.COMBO_NAME
        const val HINT_TEXT = GameUi.HINT_NAME
        const val BALANCE_METER = GameUi.BALANCE_NAME
        const val PROMPT_TEXT = GameUi.PROMPT_NAME
        const val BREATH_METER = GameUi.BREATH_NAME
        const val BREATH_LABEL = GameUi.BREATH_LABEL_NAME

        const val GRINDABLE_TAG = "GRINDABLE"

        const val SPAWN_POINT_TAG = "SpawnPoint"
    }
}
