package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.procedural.MeshBuilder
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.engine.ecs.components.meshColliderFromTriangles
import com.pafoid.skate.engine.utils.WORLD_UP
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.Blend1DChild
import com.pafoid.skate.engine.animation.graph.Blend1DDef
import com.pafoid.skate.engine.animation.graph.ClipRef
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.game.ui.GameUi
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.defaultTerrainLayers
import com.pafoid.skate.engine.ecs.components.showcaseIslandTerrain
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.MapBounds
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.engine.ui.UiListItem
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.game.items.SkateItems
import com.pafoid.skate.game.net.SKATER_PREDICTION_MODEL_ID
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.game.prefabs.Skater
import com.pafoid.skate.game.prefabs.PrefabCatalog
import com.pafoid.skate.game.prefabs.PrefabType
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Feature Showcase scene: one labelled demo area per engine feature on a shared floor, plus an in-game UI overlay
 * with a legend. [FeatureShowcaseTemplate] creates it and the CLI writes it as the `FeatureShowcase` sample. New
 * features add an area here (GameEngine.md rule 8); see docs/samples.md for what to check in each.
 *
 * Objects are top-level (physics and animation only drive top-level objects) and named `[Area] Name`; each area also
 * has a coloured ground pad named `[Area] Area`.
 */
object FeatureShowcase {

    /** A demo area: [key] names its legend string (`showcase.area.<key>`), [center] is the middle of its ground pad. */
    class Area(val key: String, val label: String, val center: Vector3f, val size: Vector3f, val color: Vector4f)

    const val SCENE_NAME = "FeatureShowcase"

    /** The `.skmat` written next to the showcase (`Assets/Materials/`) and linked by `[Materials] Asset`. */
    const val ASSET_MATERIAL_DIR = "Materials"
    const val ASSET_MATERIAL_NAME = "ShowcaseJade"
    val ASSET_MATERIAL: MaterialAsset get() = MaterialAsset.from(
        Material(baseColor = Vector4f(0.1f, 0.75f, 0.55f, 1f), metallicFactor = 0.1f, roughnessFactor = 0.2f),
        ASSET_MATERIAL_NAME,
    )

    private const val BACK = -12f
    private const val MIDDLE = 2f
    private const val FRONT = 14.5f
    /** The row behind the back row, where the floor was extended. */
    private const val FAR = -27f
    /** The row in front of the front row (TLG-35), where the floor was extended toward the overview camera. */
    private const val NEAR = 28.5f

    val AREAS = listOf(
        Area("lights", "Lights", Vector3f(-22f, 0f, BACK), Vector3f(6f, 0f, 5f), Vector4f(0.35f, 0.3f, 0.45f, 1f)),
        Area("shadows", "Shadows", Vector3f(-7f, 0f, BACK), Vector3f(6f, 0f, 5f), Vector4f(0.55f, 0.55f, 0.5f, 1f)),
        Area("materials", "Materials", Vector3f(8f, 0f, BACK), Vector3f(6f, 0f, 5f), Vector4f(0.3f, 0.4f, 0.35f, 1f)),
        Area("particles", "Particles", Vector3f(22f, 0f, BACK), Vector3f(6f, 0f, 5f), Vector4f(0.25f, 0.25f, 0.3f, 1f)),
        Area("physics", "Physics", Vector3f(-22f, 0f, MIDDLE), Vector3f(6f, 0f, 5f), Vector4f(0.45f, 0.35f, 0.3f, 1f)),
        Area("joints", "Joints", Vector3f(-7f, 0f, MIDDLE), Vector3f(6f, 0f, 5f), Vector4f(0.3f, 0.35f, 0.5f, 1f)),
        Area("vehicle", "Vehicle", Vector3f(8f, 0f, MIDDLE), Vector3f(6f, 0f, 5f), Vector4f(0.4f, 0.4f, 0.3f, 1f)),
        Area("audio", "Audio", Vector3f(22f, 0f, MIDDLE), Vector3f(6f, 0f, 5f), Vector4f(0.3f, 0.45f, 0.45f, 1f)),
        Area("prefabs", "Prefabs", Vector3f(-13f, 0f, FRONT), Vector3f(15f, 0f, 5f), Vector4f(0.45f, 0.45f, 0.45f, 1f)),
        Area("netcode", "Netcode", Vector3f(6f, 0f, FRONT), Vector3f(3.5f, 0f, 4f), Vector4f(0.25f, 0.3f, 0.4f, 1f)),
        Area("animation", "Animation", Vector3f(13.5f, 0f, FRONT), Vector3f(3.5f, 0f, 4f), Vector4f(0.4f, 0.3f, 0.4f, 1f)),
        Area("fog", "Fog", Vector3f(24f, 0f, FRONT), Vector3f(4f, 0f, 4f), Vector4f(0.5f, 0.55f, 0.6f, 1f)),
        Area("nature", "Nature", Vector3f(-15f, 0f, FAR), Vector3f(7.5f, 0f, 5f), Vector4f(0.55f, 0.72f, 0.78f, 1f)),
        Area("terrain", "Terrain", Vector3f(6f, 0f, FAR), Vector3f(6f, 0f, 5f), Vector4f(0.4f, 0.45f, 0.3f, 1f)),
        Area("items", "Items", Vector3f(17f, 0f, FAR), Vector3f(3.5f, 0f, 4f), Vector4f(0.5f, 0.4f, 0.25f, 1f)),
        Area("postfx", "PostFX", Vector3f(25.5f, 0f, FAR), Vector3f(3.5f, 0f, 4f), Vector4f(0.2f, 0.2f, 0.25f, 1f)),
        // TLG-42: between the pool's east wall (x = -8.8) and the Terrain pad (x = 0)
        Area("city", "City", Vector3f(-3.9f, 0f, FAR), Vector3f(3.5f, 0f, 4f), Vector4f(0.35f, 0.32f, 0.3f, 1f)),
        Area("surfaces", "Surfaces", Vector3f(0f, 0f, NEAR), Vector3f(20f, 0f, 7f), Vector4f(0.42f, 0.42f, 0.4f, 1f)),
        // TLG-46: right of the Surfaces row, in front of Fog
        Area("destruction", "Destruction", Vector3f(25f, 0f, NEAR), Vector3f(4f, 0f, 5f), Vector4f(0.45f, 0.38f, 0.33f, 1f)),
        // TLG-54: left of the Surfaces row, beside the swim basin off the floor's west edge
        Area("swim", "Swim", Vector3f(-27f, 0f, NEAR), Vector3f(2.6f, 0f, 6f), Vector4f(0.25f, 0.42f, 0.5f, 1f)),
    )

    /**
     * TLG-42 (AST-34, AST-53): a city generated from an OpenStreetMap tile, placed in the City area as a diorama.
     * The template generates it (the OSM generator is editor-only); [attribution] is the licence notice shown beside
     * it, [place] the place name.
     */
    class City(val root: GameObject, val place: String, val attribution: String)

    /** The City area's base; the city stands on it. */
    const val CITY_PLINTH = "[City] Plinth"
    /** The city instance, renamed so it is labelled like every other showcase object. */
    const val CITY = "[City] OSM City"
    /** The overlay label with the map data attribution (ODbL asks for it wherever the map is shown). */
    const val CITY_ATTRIBUTION = "CityAttribution"
    const val CITY_PLINTH_HEIGHT = 0.2f
    /** The bundled MACBA tile is about 270 x 280 m: at 1:40 it fits the 7 x 8 m pad. */
    const val CITY_SCALE = 1f / 40f
    /**
     * TLG-50 (EDT-161): the world-space height between the city's stacked flat layers (ground, then grass, water and
     * plazas, then paths, then roads), against z-fighting. The generator's default step (2 cm) shrinks to 0.5 mm at
     * [CITY_SCALE], below depth precision from the overview camera, so the template generates with [CITY_LAYER_STEP].
     */
    const val CITY_LAYER_GAP = 0.02f
    /** The city's layer step in its own metres (`CityOptions.layerStep`): [CITY_LAYER_GAP] in the world at [CITY_SCALE], 0.8 m. */
    const val CITY_LAYER_STEP = CITY_LAYER_GAP / CITY_SCALE
    /**
     * TLG-51: the city's ground (its local y = 0) stands one [CITY_LAYER_GAP] above the plinth's top, not on it: two
     * coplanar faces z-fight. [CITY_Y] is where the city is placed.
     */
    const val CITY_GROUND_LIFT = CITY_LAYER_GAP
    const val CITY_Y = CITY_PLINTH_HEIGHT + CITY_GROUND_LIFT

    /** The floor: 60 m wide, from z = -34 (behind the Nature row) to z = 36 (in front of the Surfaces row). */
    val FLOOR_CENTER = Vector3f(0f, -0.5f, 1f)
    val FLOOR_HALF = Vector3f(30f, 0.5f, 35f)

    /**
     * The Nature area's pool, a raised basin whose floor is the showcase floor. The water is
     * [POOL_SIZE_X] x [POOL_SIZE_Z] m and [POOL_DEPTH] m deep, its surface at [POOL_DEPTH]; [POOL_CENTER_X] is the
     * pool's offset in the area (the steps stick out on the -X side).
     */
    /**
     * TLG-54 (GPL-29 t1): a swim basin sunk just past the floor's west edge (x = -30), beside the Swim pad. The water
     * ([SWIM_WATER]) is [SWIM_DEPTH] m deep, its surface [SWIM_FREEBOARD] m below the floor's top. Along its deep part
     * the floor's edge ([SWIM_EDGE_Z_MIN]..[SWIM_SLOPE_Z_MIN]) is the climb-out edge, 0.3 m above the water: a treading
     * swimmer reaches it (`SwimComponent.climbOutMinHeight`..`climbOutMaxHeight` above the feet). Its south part is
     * [SWIM_SLOPE], a ramp from the basin's floor up to the floor's edge, to wade out. The Surfaces skater swims
     * (`WaterResponse.SWIM`, a `SwimComponent`): walk it off its board into the basin.
     */
    const val SWIM_WATER = "[Swim] Basin water"
    const val SWIM_SLOPE = "[Swim] Wade-out slope"
    const val SWIM_FLOOR = "[Swim] Basin floor"
    const val SWIM_EDGE_WALL = "[Swim] Climb-out edge"
    const val SWIM_DEPTH = 3.5f
    const val SWIM_FREEBOARD = 0.3f
    const val SWIM_MIN_X = -40f
    /** The floor's west edge. */
    const val SWIM_MAX_X = -30f
    const val SWIM_MIN_Z = 23f
    const val SWIM_MAX_Z = 34f
    /** The deep part (the climb-out edge) is [SWIM_EDGE_Z_MIN]..[SWIM_SLOPE_Z_MIN]; the slope fills the rest. */
    const val SWIM_EDGE_Z_MIN = SWIM_MIN_Z
    const val SWIM_SLOPE_Z_MIN = 30f
    private const val SWIM_WALL = 0.5f
    private const val SWIM_SLAB = 0.5f
    val SWIM_WATER_LEVEL get() = -SWIM_FREEBOARD
    val SWIM_BOTTOM get() = SWIM_WATER_LEVEL - SWIM_DEPTH
    /** The slope's angle, from the basin's floor at [SWIM_MIN_X] up to the floor's top at [SWIM_MAX_X]. */
    val SWIM_SLOPE_DEG get() = Math.toDegrees(kotlin.math.atan2(-SWIM_BOTTOM, SWIM_MAX_X - SWIM_MIN_X).toDouble()).toFloat()

    const val POOL = "[Nature] Pool"
    /**
     * TLG-48 (REN-38): a strip of the built-in grass ([FoliageComponent], flat placement) along the pool's front edge,
     * between its wall and the edge of the Nature pad. It sways in the scene wind (the Cycle wind button).
     */
    const val NATURE_GRASS = "[Nature] Grass (Foliage)"
    /** The grass strip: centre Z from the Nature pad's centre, and its size (m). */
    const val NATURE_GRASS_Z = 4.2f
    const val NATURE_GRASS_SIZE_X = 14f
    const val NATURE_GRASS_SIZE_Z = 1.4f
    const val POOL_SIZE_X = 10f
    const val POOL_SIZE_Z = 6f
    const val POOL_DEPTH = 1.5f
    const val POOL_CENTER_X = 0.9f
    private const val POOL_WALL = 0.3f
    private const val POOL_RIM = 0.1f
    private const val STEP_RISE = 0.4f
    private const val STEP_RUN = 0.6f
    private const val STEP_HALF_WIDTH = 1f

    /** Floating crates: name suffix to density in kg/m³ (lighter ones ride higher). */
    val CRATE_DENSITIES = listOf("Light" to 200f, "Medium" to 500f, "Heavy" to 850f)
    const val CRATE_HALF = 0.35f
    const val BALL = "[Nature] Ball"
    const val BALL_DENSITY = 100f
    /** Uniform scale of `sphere.obj` (radius 0.7). */
    private const val BALL_SCALE = 0.4f
    const val LOG = "[Nature] Log"
    const val LOG_DENSITY = 600f
    /** Scale of `cylinder.obj` (radius 1, 2.85 m tall): a 0.22 m radius, 2 m log. */
    private val LOG_SCALE = Vector3f(0.22f, 0.7f, 0.22f)
    private const val CYLINDER_MODEL_HEIGHT = 2.85f
    private const val SPHERE_MODEL_RADIUS = 0.7f

    const val IK_CHARACTER = "[Animation] IK Setup (select me: IkSetup chains)"
    const val IK_TARGET_LEFT = "[Animation] IK target left foot"
    const val IK_TARGET_RIGHT = "[Animation] IK target right foot"
    const val IK_TARGET_LOOK = "[Animation] IK target look"

    /** An IkSetup with no chains yet: pick a preset, then "Create target here" per chain, with IK preview on. */
    const val IK_PRESET_CHARACTER = "[Animation] IK presets (select me: pick a preset)"

    /**
     * Walks a clip ([IK_CURVE_CLIP], the walk plus an IK weight curve, written to `Assets/Animations/`) whose "Left foot"
     * weight is 0 for most of the cycle and 1 mid-step: in Play the left foot reaches [IK_CURVE_TARGET] only then.
     */
    const val IK_CURVE_CHARACTER = "[Animation] IK weight curve (Play: left foot reaches mid-step)"
    const val IK_CURVE_TARGET = "[Animation] IK curve target left foot"

    /** GPL-54: the stairs of the Animation area and their two foot IK characters. */
    const val STAIRS_STEP_PREFIX = "[Animation] Stairs step "
    const val STAIRS_STANDING = "[Animation] Stairs: standing across two steps (foot IK)"
    const val STAIRS_WALKING = "[Animation] Stairs: walking up in place (foot IK lookahead)"
    const val STAIRS_STEPS = 5
    const val STAIRS_RISER = 0.15f
    const val STAIRS_TREAD = 0.3f
    const val STAIRS_LANDING = 0.8f
    const val STAIRS_WIDTH = 2f
    const val STAIRS_START_X = -2.2f
    const val STAIRS_Z = -2.8f
    const val IK_CURVE_CLIP = "ShowcaseIkWeights.skanim"
    /** The engine copy of [IK_CURVE_CLIP] (built by [ikCurveClip], kept current by `ShowcaseClipsGoldenTest`). */
    const val IK_CURVE_CLIP_SOURCE = "engine:Animations/Showcase/$IK_CURVE_CLIP"
    const val IK_CURVE_CHAIN = "Left foot"

    /** ANI-45: the walk with root motion on: it plays on the spot, its movement goes to gameplay. */
    const val ROOT_MOTION_IN_PLACE = "[Animation] Root motion (walks on the spot)"
    /** ANI-45: root motion with "Move the object": the walk moves the object itself (Play: walks forward). */
    const val ROOT_MOTION_APPLIED = "[Animation] Root motion moves the object (Play: walks forward)"

    /**
     * ANI-47: walks [WARP_CLIP] (the walk with its root movement baked in and a [WARP_WINDOW] warp window from 20 % to
     * 80 % of the step) with root motion moving the object; in Play its first step bends to land on [WARP_TARGET],
     * facing the marker's direction, then it walks on.
     */
    const val WARP_CHARACTER = "[Animation] Motion warp (Play: first step lands on the marker)"
    const val WARP_TARGET = "[Animation] Warp target (the step lands here)"
    const val WARP_CLIP = "ShowcaseWarp.skanim"
    /** The engine copy of [WARP_CLIP] (built by [warpClip] on James, kept current by `ShowcaseClipsGoldenTest`). */
    const val WARP_CLIP_SOURCE = "engine:Animations/Showcase/$WARP_CLIP"
    /** Where the walk's hips are, from their start, when the [WARP_WINDOW] window ends (80 % of the cycle). */
    val WARP_LANDING = Vector3f(0.003f, 0f, 1.295f)
    const val WARP_WINDOW = "land"

    /** Where [WARP_TARGET] stands, from where the step lands on its own: 0.2 m to the side, 0.1 m further, turned 25 degrees. */
    val WARP_TARGET_SHIFT = Vector3f(0.2f, 0f, 0.1f)
    const val WARP_TARGET_TURN = 25f

    /**
     * ANI-46: an idle character with a HIPS chain (its hips pulled to [HIPS_TARGET], 0.25 m back and 0.15 m down, as
     * against a wall) and a CHAIN chain (its spine, SPINE to NECK, leaning to [LEAN_TARGET], forward and down, as over
     * a vault). Visible in Play or with IK preview on.
     */
    const val HIPS_CHAIN_CHARACTER = "[Animation] Hips and spine IK (Play: hips back, spine leans forward)"
    const val HIPS_TARGET = "[Animation] Hips target"
    const val LEAN_TARGET = "[Animation] Spine lean target"
    const val HIPS_CHAIN = "Hips"
    const val LEAN_CHAIN = "Spine"

    /** ANI-48: one character per CC0 parkour clip ([ParkourClips]), named this plus the clip's source name. */
    const val PARKOUR_PREFIX = "[Animation] Parkour clip: "
    /** ANI-51: one character per traversal state, playing the Mixamo clip that state plays: prefix + state name. */
    const val PARKOUR_STATE_PREFIX = "[Animation] Parkour state: "
    /** ANI-51: the row of [PARKOUR_STATE_PREFIX] characters, between the first characters and the IK row. */
    const val PARKOUR_STATE_Z = 1.25f
    /** ANI-52: one character per Mixamo swim clip ([MixamoSwimClips]), playing it in place: prefix + clip name. */
    const val SWIM_CLIP_PREFIX = "[Animation] Swim clip: "
    /** ANI-52: where the [SWIM_CLIP_PREFIX] row starts, right of the parkour state row on its line. */
    const val SWIM_CLIP_X = 4f

    /** The walk [walk] with its root movement baked in for [skeleton] and a [WARP_WINDOW] window over 20..80 % of the cycle. */
    fun warpClip(walk: Animation, skeleton: Skeleton): SkClip {
        val base = Reduction.reduce(RootMotionBake.bake(SkAnimFormat.fromAnimation(walk), walk, skeleton))
        val d = base.duration
        return base.copy(name = WARP_CLIP.substringBeforeLast('.'), warpWindows = listOf(SkWarpWindow(WARP_WINDOW, 0.2f * d, 0.8f * d)))
    }

    /** The walk [walk] with a smooth [IK_CURVE_CHAIN] weight curve: 0, rising to 1 from 30 to 45 %, back to 0 at 70 %. */
    fun ikCurveClip(walk: Animation): SkClip {
        val base = Reduction.reduce(SkAnimFormat.fromAnimation(walk))
        val d = base.duration
        val curve = SkIkCurve(IK_CURVE_CHAIN, smooth = true, keys = listOf(
            SkWeightKey(0f, 0f), SkWeightKey(0.3f * d, 0f), SkWeightKey(0.45f * d, 1f), SkWeightKey(0.55f * d, 1f), SkWeightKey(0.7f * d, 0f),
        ))
        return base.copy(name = IK_CURVE_CLIP.substringBeforeLast('.'), ikCurves = listOf(curve))
    }
    fun crateName(suffix: String) = "[Nature] Crate$suffix"

    /** A breakable crate whose inspector shows every DestructibleComponent field. */
    const val DESTRUCTIBLE = "[Physics] Destructible"
    const val CUSTOM_HULL = "[Physics] Custom hull"
    const val NON_PICKABLE = "[Physics] Click-through glass"

    /**
     * A copy of the engine bank (`Assets/Models/ShowcaseImportedBank.obj`) whose import settings ask for a
     * triangle-mesh collider. Dragged from the Assets panel onto [IMPORTED_MODEL_PAD], it gets that collider and
     * [IMPORTED_MODEL_BALL] rolls down it in Play.
     */
    const val IMPORTED_MODEL_NAME = "ShowcaseImportedBank"
    const val IMPORTED_MODEL_PAD = "[Physics] Drop ShowcaseImportedBank here"
    const val IMPORTED_MODEL_BALL = "[Physics] Ball over imported bank"
    val IMPORTED_MODEL_IMPORT = ModelImportSettings(collision = ModelCollision.MESH)

    /** The bank's copy under [assetsDir], in the engine bank's folder with its extension. */
    fun importedModelFile(assetsDir: File): File {
        val logical = EngineDefaults.logicalPath(EngineDefaults.Models.BANK)!!
        return File(File(assetsDir, logical.substringBeforeLast('/')), "$IMPORTED_MODEL_NAME.${logical.substringAfterLast('.')}")
    }

    /** Copies the engine bank to [importedModelFile] with [IMPORTED_MODEL_IMPORT] in its `.meta`; null without one. */
    fun writeImportedModel(assetsDir: File): File? {
        val source = EngineDefaults.logicalPath(EngineDefaults.Models.BANK)?.let { EngineDefaultResolver().engineFile(it) } ?: return null
        val target = importedModelFile(assetsDir).also { it.parentFile.mkdirs() }
        source.copyTo(target, overwrite = true)
        val meta = AssetMeta.read(target) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(target))
        AssetMeta.write(target, IMPORTED_MODEL_IMPORT.applyTo(meta))
        return target
    }
    const val REVERB_ZONE = "[Audio] Reverb zone"
    const val INPUT_CONTEXT = "[Input] Context"
    const val ATTACHED = "[Animation] Head attachment"

    /**
     * A walking character with a scene `RagdollComponent`. Its bones are built from the skeleton when Play
     * starts (nothing in code fills them) and it goes limp after [RAGDOLL_AFTER_SECONDS].
     */
    const val RAGDOLL = "[Physics] Ragdoll"

    /** Boxes `[Physics] Solver tower_0`..`_9`, bottom to top. */
    const val SOLVER_TOWER = "[Physics] Solver tower_"
    const val SOLVER_TOWER_BOXES = 10
    const val RAGDOLL_AFTER_SECONDS = 2f

    /**
     * A small streamed terrain, an island mound [TERRAIN_SIZE] m wide and
     * up to [TERRAIN_HEIGHT] m high in 4 m chunks, with one biome whose rock scatter rule uses the engine's grey
     * rock material. [TERRAIN_BALL] carries a [StreamingFocus] so the physics ring (the heightfield collider)
     * streams around it; it drops onto the mound, rolls off and comes to rest beside it ([TERRAIN_BALL_DAMPING]).
     * Undamped it would roll off the floor and fall forever, taking the physics ring and its colliders with it.
     */
    const val TERRAIN = "[Terrain] Hills"
    const val TERRAIN_BALL = "[Terrain] Ball"
    const val TERRAIN_SIZE = 8f
    const val TERRAIN_HEIGHT = 2.5f
    /** Linear and angular damping of [TERRAIN_BALL]: it stops within a few metres of the mound. */
    const val TERRAIN_BALL_DAMPING = 0.6f
    const val TERRAIN_ROCK_RULE = "rocks"

    /**
     * SCR-18: [TERRAIN] also scatters [TERRAIN_CRATE] prefab entities ([TERRAIN_CRATE_PREFAB_FILE] under `Assets/`,
     * rule [TERRAIN_CRATE_RULE]). [CRATE_PICKER] runs [PICKER_SCRIPT]: in Play, T detaches every crate still on the
     * mound through the script API (recorded as taken) and lifts it 2 m.
     */
    const val TERRAIN_CRATE_RULE = "crates"
    const val TERRAIN_CRATE = "ScatterCrate"
    const val TERRAIN_CRATE_PREFAB_ID = "showcase.scatterCrate"
    const val TERRAIN_CRATE_PREFAB_FILE = "Prefabs/ShowcaseScatterCrate.prefab"
    const val TERRAIN_CRATE_HALF = 0.2f
    const val CRATE_PICKER = "[Terrain] Crate Picker (T: take crates)"
    const val PICKER_SCRIPT = "ShowcasePicker.lua"

    /** The crate prefab's root: its origin is the ground point, a 0.4 m brown box sits on it. */
    fun terrainCrate(): GameObject = GameObject(TERRAIN_CRATE).addComponent(Transform()).also { root ->
        root.addChild(GameObject("Box")
            .addComponent(Transform(Vector3f(0f, TERRAIN_CRATE_HALF, 0f), Vector3f(TERRAIN_CRATE_HALF)))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(0.6f, 0.4f, 0.2f, 1f)))))
    }
    /** Above the area pad, so the pad does not show through the low ground. */
    private const val TERRAIN_LIFT = 0.03f

    /**
     * The 96 m showcase island (REN-28 §11, TLG-18): `showcaseIslandTerrain()` with its three default biomes, centred
     * behind the floor's back edge so it never overlaps the areas. Its stamp flattens a pad at local
     * ([ISLAND_PAD_X], [ISLAND_PAD_Z]), [ISLAND_PAD_HEIGHT] m up, and [ISLAND_RAMP] (a kicker) stands on it.
     */
    const val ISLAND = "[Terrain] Island"
    const val ISLAND_RAMP = "[Terrain] Island Ramp"
    const val ISLAND_PAD_X = -18f
    const val ISLAND_PAD_Z = 10f
    const val ISLAND_PAD_HEIGHT = 3f
    /** 2 m behind the floor's back edge (z = -34) plus half the island. */
    val ISLAND_CENTER = Vector3f(0f, 0f, -84f)

    fun island(): TerrainComponent = showcaseIslandTerrain(ISLAND_PAD_X, ISLAND_PAD_Z, ISLAND_PAD_HEIGHT).apply { rerollButton = REROLL_BUTTON }

    /**
     * The sea around [ISLAND]. Its Auto shore follows the largest terrain, the island: a shallow shelf (-1.6 m) runs
     * off its beaches, so the surf stays a band along them, then drops to -33 m before the terrain's edge, while the floor
     * stands above the water like a pier. The waves are [OCEAN_WAVE_SCALE] of the ocean swell and follow the scene wind
     * (the Cycle wind button): flat when calm, rough in the storm, the crests still [OCEAN_CLEARANCE] m under the floor.
     */
    const val OCEAN = "[Terrain] Sea"
    const val OCEAN_SEA_LEVEL = -1f
    const val OCEAN_WAVE_SCALE = 0.25f
    /** The highest storm crest stays this far below the floor's top (y = 0). */
    const val OCEAN_CLEARANCE = 0.2f

    fun ocean(): OceanComponent = OceanComponent(
        seaLevel = OCEAN_SEA_LEVEL,
        waves = WaterPreset.OCEAN_SWELL.waves().onEach { it.amplitude *= OCEAN_WAVE_SCALE },
        windDrivenWaves = true,
        shoreMask = ShoreMask.AUTO,
    )

    /** The Terrain area's terrain; [TERRAIN]'s component (tests build and query it headless). */
    fun terrain(): TerrainComponent {
        val rocks = ScatterRule(
            id = TERRAIN_ROCK_RULE, model = BiomePresets.ROCK_MODEL, material = BiomePresets.ROCK_MATERIAL,
            densityPer100m2 = 30f, minSpacing = 1.2f, minHeight = 0.1f, scaleMin = 0.25f, scaleMax = 0.45f,
        )
        val crates = ScatterRule(
            id = TERRAIN_CRATE_RULE, prefab = "Assets/$TERRAIN_CRATE_PREFAB_FILE", densityPer100m2 = 20f, minSpacing = 1.5f,
            minHeight = 0.1f, maxSlope = 45f, scaleMin = 1f, scaleMax = 1f, maxEntities = 8,
        )
        val hills = Biome(
            name = "Showcase hills",
            debugColor = listOf(0.4f, 0.6f, 0.3f),
            // Default layers: 0 sand, 1 grass, 2 rock, 3 snow.
            layerRules = listOf(LayerRule(1, maxSlope = 30f, blendSlope = 8f), LayerRule(2, minSlope = 30f, blendSlope = 8f)),
            scatter = listOf(rocks, crates),
        )
        return TerrainComponent(
            sizeMetres = TERRAIN_SIZE, sampleSpacing = 0.5f, heightScaleMetres = TERRAIN_HEIGHT, chunkQuads = 8,
            recipe = TerrainPreset.ISLAND.recipe(),
            biomes = mutableListOf(hills),
            // Every climate cell is the one biome.
            climate = BiomeClimate(grid = List(9) { 0 }),
            streaming = TerrainStreaming.ON,
            seedName = "terrain/showcase-hills",
        )
    }

    /**
     * TLG-46 (PHY-29 slice 29k): the Destruction corner. Every prop has a `DestructibleComponent`; the crates, the
     * glass pane, the fence panels and the statue SHATTER into pieces cut at runtime from the project's own models
     * ([DESTRUCTION_BLOCK_FILE], [DESTRUCTION_STATUE_FILE]). The three crates start [CRATE_DROP_HEIGHT] m up and fall
     * when Play starts: the weak one breaks on landing, the medium one cracks, the strong one holds.
     */
    const val DESTRUCTION_CRATE_WEAK = "[Destruction] Crate: weak (breaks when it lands)"
    const val DESTRUCTION_CRATE_MEDIUM = "[Destruction] Crate: medium (cracks when it lands)"
    const val DESTRUCTION_CRATE_STRONG = "[Destruction] Crate: strong (holds)"
    const val DESTRUCTION_GLASS = "[Destruction] Glass pane"
    const val DESTRUCTION_FENCE_PREFIX = "[Destruction] Fence panel "
    const val DESTRUCTION_FENCE_PANELS = 2
    const val DESTRUCTION_BARREL = "[Destruction] Explosive barrel"
    const val DESTRUCTION_STATUE = "[Destruction] Statue (runtime fracture)"
    const val DESTRUCTION_PLINTH = "[Destruction] Plinth"
    /** The barrel's explosion (PHY-56): radius (m), damage and push (N·s) at its centre, both falling off to 0 at the radius. */
    const val BARREL_EXPLOSION_RADIUS = 3f
    const val BARREL_EXPLOSION_DAMAGE = 300f
    const val BARREL_EXPLOSION_IMPULSE = 400f
    /** Height (m) the crates' bottoms start above the floor. */
    const val CRATE_DROP_HEIGHT = 4f
    const val DESTRUCTION_CRATE_HALF = 0.4f
    const val DESTRUCTION_CRATE_MASS = 20f
    /** The corner's models, under the project's `Assets/`: a closed unit block (-1..1) and a closed revolved statue. */
    const val DESTRUCTION_MODEL_DIR = "Models"
    const val DESTRUCTION_BLOCK_NAME = "ShowcaseBlock.obj"
    const val DESTRUCTION_STATUE_NAME = "ShowcaseStatue.obj"
    const val DESTRUCTION_BLOCK_FILE = "$DESTRUCTION_MODEL_DIR/$DESTRUCTION_BLOCK_NAME"
    const val DESTRUCTION_STATUE_FILE = "$DESTRUCTION_MODEL_DIR/$DESTRUCTION_STATUE_NAME"
    const val DESTRUCTION_PLINTH_HEIGHT = 0.6f

    /** (integrity, impact threshold in N·s) of the weak, medium and strong crates. */
    val DESTRUCTION_CRATE_STRENGTHS = listOf(
        DESTRUCTION_CRATE_WEAK to (25f to 40f),
        DESTRUCTION_CRATE_MEDIUM to (100f to 120f),
        DESTRUCTION_CRATE_STRONG to (400f to 300f),
    )

    /** The statue's profile, (radius, height) in metres from the foot up: a robed figure 1.8 m tall. */
    private val STATUE_PROFILE = listOf(
        0.32f to 0f, 0.32f to 0.12f, 0.24f to 0.18f, 0.2f to 0.6f, 0.26f to 0.95f, 0.3f to 1.2f, 0.27f to 1.32f,
        0.1f to 1.4f, 0.09f to 1.47f, 0.13f to 1.55f, 0.14f to 1.65f, 0.11f to 1.75f, 0.05f to 1.8f,
    )
    private const val STATUE_SECTORS = 16

    /** Wavefront OBJ of the unit block: 24 vertices (flat faces), 12 triangles, closed once welded. */
    fun blockObj(): String = MeshBuilder().box(Vector3f(-1f), Vector3f(1f)).toObj("ShowcaseBlock")

    /**
     * Wavefront OBJ of the statue: [STATUE_PROFILE] revolved in [STATUE_SECTORS] sectors, with flat caps at the foot
     * and the head. Each ring's points are shared by its side quads and the cap, so the mesh is closed (runtime
     * fracture refuses open meshes).
     */
    fun statueObj(): String {
        val sb = StringBuilder("# ShowcaseStatue (TLG-46, generated, do not edit)\no ShowcaseStatue\n")
        fun f(v: Float) = String.format(java.util.Locale.ROOT, "%.4f", v)
        val rings = STATUE_PROFILE.size
        for ((r, y) in STATUE_PROFILE) for (k in 0 until STATUE_SECTORS) {
            val a = 2.0 * PI * k / STATUE_SECTORS
            sb.append("v ").append(f((r * sin(a)).toFloat())).append(' ').append(f(y)).append(' ').append(f((r * cos(a)).toFloat())).append('\n')
        }
        val bottom = rings * STATUE_SECTORS + 1
        val top = bottom + 1
        sb.append("v 0 ").append(f(STATUE_PROFILE.first().second)).append(" 0\n")
        sb.append("v 0 ").append(f(STATUE_PROFILE.last().second)).append(" 0\n")
        fun v(ring: Int, k: Int) = ring * STATUE_SECTORS + (k % STATUE_SECTORS) + 1
        for (i in 0 until rings - 1) for (k in 0 until STATUE_SECTORS) {
            // Counter-clockwise seen from outside: k grows toward +X seen from +Z.
            sb.append("f ${v(i, k)} ${v(i, k + 1)} ${v(i + 1, k + 1)}\n")
            sb.append("f ${v(i, k)} ${v(i + 1, k + 1)} ${v(i + 1, k)}\n")
        }
        for (k in 0 until STATUE_SECTORS) {
            sb.append("f $bottom ${v(0, k + 1)} ${v(0, k)}\n")
            sb.append("f $top ${v(rings - 1, k)} ${v(rings - 1, k + 1)}\n")
        }
        return sb.toString()
    }

    /** Writes [blockObj] and [statueObj] under [assetsDir] (the GUIDs in their `.meta` files are kept on a rewrite). */
    fun writeDestructionModels(assetsDir: File) {
        listOf(DESTRUCTION_BLOCK_FILE to blockObj(), DESTRUCTION_STATUE_FILE to statueObj()).forEach { (path, text) ->
            val file = File(assetsDir, path).also { it.parentFile.mkdirs() }
            file.writeText(text)
            if (AssetMeta.read(file) == null) AssetMeta.write(file, AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file)))
        }
    }

    /**
     * TLG-35 (REN-44 §11 task 11): the Surfaces area, a row of grounds to ride across. From left to right (looking
     * down -Z from the start line): a sand pit, an ice patch and a snow slope (small terrains whose every layer is
     * that surface: per-contact grip, trails and the skater's response read terrain layers), then one lane per skate
     * surface ([SURFACE_LANES], static boxes whose material names the surface) with a coping ledge on the park lane.
     * [SURFACES_SKATER] stands at the start line beside [SURFACES_BOARD]; like the Walker its input source is None, so
     * press T near it in Play to ride it with [SURFACES_CAMERA] following (or set it to Local and press C to cycle).
     */
    const val SURFACES_SKATER = "[Surfaces] Skater"
    const val SURFACES_BOARD = "[Surfaces] Skateboard"
    const val SURFACES_CAMERA = "[Surfaces] Camera"
    const val SAND_PIT = "[Surfaces] Sand pit"
    const val ICE_PATCH = "[Surfaces] Ice patch"
    /** A translucent glossy sheet over [ICE_PATCH] (no collider): the terrain's own layers have no ice texture. */
    const val ICE_SHEEN = "[Surfaces] Ice sheen"
    const val SNOW_SLOPE = "[Surfaces] Snow slope"
    const val COPING_LEDGE = "[Surfaces] Coping ledge"
    /** The snow slope's ridge, this high (m) above its terrain, near the start line; it runs down toward -Z. */
    const val SNOW_RIDGE_HEIGHT = 1.2f
    /** The ridge's centre, terrain-local Z (toward the start line). */
    const val SNOW_RIDGE_Z = 1.5f
    /**
     * Size (m) of the sand pit and the ice patch (the smallest terrain), and of the snow slope. Terrains build whole
     * 4 m chunks (8 quads at 0.5 m), so both are multiples of 4: a 10 m terrain would cover 12 m.
     */
    const val SURFACE_PATCH_SIZE = 8f
    const val SNOW_SLOPE_SIZE = 12f
    /** Terrains and lanes stand this high, above the area pad (which would hide them). */
    const val SURFACE_LIFT = 0.03f
    /** The skate surface lanes, left to right; each is named [surfaceLane]. */
    val SURFACE_LANES = listOf(
        SurfaceTypes.CONCRETE, SurfaceTypes.PARK_CONCRETE, SurfaceTypes.PLYWOOD,
        SurfaceTypes.BRICK, SurfaceTypes.TILE, SurfaceTypes.CARPET,
    ).map { it.id }
    fun surfaceLane(surface: String) = "[Surfaces] Lane: $surface"
    /** Area-local X of the terrains' centres and of the first lane's left edge; lanes are [SURFACE_LANE_WIDTH] wide. */
    const val SAND_PIT_X = -15.5f
    const val ICE_PATCH_X = -7f
    const val SNOW_SLOPE_X = 3.5f
    const val SURFACE_LANES_X = 10f
    const val SURFACE_LANE_WIDTH = 1.5f
    /** Area-local Z: the terrains' and lanes' far ends are at [SURFACE_FAR_Z]; the skater starts at [SURFACE_START_Z]. */
    const val SURFACE_FAR_Z = -6.5f
    const val SURFACE_START_Z = 5f

    /**
     * A flat terrain of [size] m whose every layer is [surface], shaded with default layer [layer] (0 sand, 3 snow),
     * plus [stamps]. One biome with no scatter, so nothing grows on it.
     */
    fun surfaceTerrain(surface: String, layer: Int, size: Float, stamps: List<TerrainStamp> = emptyList()) = TerrainComponent(
        sizeMetres = size, sampleSpacing = 0.5f, heightScaleMetres = 1f, chunkQuads = 8,
        recipe = TerrainPreset.FLAT.recipe(),
        stamps = stamps.toMutableList(),
        layers = defaultTerrainLayers().map { it.copy(surface = surface) }.toMutableList(),
        biomes = mutableListOf(Biome(name = "Showcase $surface", layerRules = listOf(LayerRule(layer)))),
        climate = BiomeClimate(grid = List(9) { 0 }),
        streaming = TerrainStreaming.OFF,
        seedName = "terrain/showcase-$surface",
    )

    /**
     * The snow slope: a ridge [SNOW_RIDGE_HEIGHT] m high across the whole terrain, just on the start line's side of its
     * middle. Walk up from the start line, get on the board on the ridge and ride down toward -Z.
     */
    fun snowSlope(): TerrainComponent = surfaceTerrain(SurfaceTypes.SNOW.id, 3, SNOW_SLOPE_SIZE, listOf(
        // Terrain-local: the ridge spans z 0.75..2.25, so its back fades out just inside the +Z edge (z = 6)
        TerrainStamp(z = SNOW_RIDGE_Z, y = SNOW_RIDGE_HEIGHT, width = SNOW_SLOPE_SIZE + 2f, depth = 1.5f, mode = StampMode.RAISE_TO, falloff = 4f),
    ))

    /**
     * A secondary first-person camera on `[Animation] Character`. Select it while playing and edit
     * its `FirstPersonCameraComponent`: the Game Viewport follows on the next frame.
     */
    const val FIRST_PERSON_CAMERA = "[Camera] FirstPerson"
    const val FIRST_PERSON_TARGET = "[Animation] Character"

    /**
     * A `CameraCycleComponent` that cycles [CAMERA_CYCLE_CAMERAS] with the
     * `camera.cycle` action (C, gamepad Back). Select it to see the input action picker on its `actionId`.
     */
    const val CAMERA_CYCLE = "[Camera] Cycle"
    val CAMERA_CYCLE_CAMERAS = listOf("Camera", FIRST_PERSON_CAMERA, SURFACES_CAMERA)

    /**
     * A character whose controller ([blendController], written to
     * `Assets/Animations/`[BLEND_CONTROLLER]) plays one state, a 1D blend tree from walking (-1) to running (+1) on
     * the float parameter [BLEND_PARAMETER]. Parameters start at 0, so it jogs half-and-half until one is set.
     */
    const val BLEND_CHARACTER = "[Animation] Blend tree"

    /** Walks with a short-range [LOD_DEMO]: step a few metres back with the camera and the walk turns choppy. */
    const val LOD_CHARACTER = "[Animation] LOD (back away: choppier)"
    val LOD_DEMO = AnimationLodSettings(nearDistance = 4f, farDistance = 8f, midRate = 8f, farRate = 2f, offscreenRate = 1f)

    /**
     * A player built from the engine's character components only (input state, player controller, ground
     * state, locomotion, character animation; no skate component), proving on-foot control needs no game code. Its
     * input source is None so it stands still while the free-fly camera uses WASD; press T in Play to walk it ([WALKER_CAMERA]).
     */
    const val WALKER = "[Gameplay] Walker (engine components only)"
    /**
     * GPL-62: the camera that follows the Walker while you control it. The Walker and [SURFACES_SKATER] each have a
     * Take Control component: in Play, T takes the one nearest the view (WASD walks it, this camera or
     * [SURFACES_CAMERA] follows it) and T again gives the free camera back.
     */
    const val WALKER_CAMERA = "[Gameplay] Walker camera"
    /** GPL-55: the box the Walker vaults (Traversal component). */
    const val VAULT_BOX = "[Animation] Vault box (run into it, or jump near it)"
    /** The Walker's spot in the Animation area, and the vault box's near face this far from it toward -Z (m). */
    const val WALKER_X = -1.8f
    const val WALKER_Z = 2.5f
    const val VAULT_BOX_DISTANCE = 2.6f
    /** Half extents of the vault box: 1.2 m wide, 1 m high, 0.4 m deep. */
    val VAULT_BOX_HALF: Vector3f get() = Vector3f(0.6f, 0.5f, 0.2f)
    /** GPL-56: the wall whose top edge the Walker grabs, hangs from, shimmies along, climbs onto or drops from. */
    const val LEDGE_WALL = "[Animation] Ledge wall (jump near it: hang, shimmy, climb up, drop)"
    /** The ledge wall's face, this far toward -X from the Walker (it faces +X), and its centre along Z. */
    const val LEDGE_WALL_DISTANCE = 0.9f
    const val LEDGE_WALL_Z = 2.5f
    /** Half extents of the ledge wall: 0.8 m deep, 2 m high, 3 m long. */
    val LEDGE_WALL_HALF: Vector3f get() = Vector3f(0.4f, 1f, 1.5f)
    /**
     * GPL-61: the climbing course behind the Walker (toward +Z, in the strip between the front row and the Surfaces
     * row): a step to step up onto, a climbable wall, and a ladder up a platform, all facing the Walker (-Z).
     */
    const val STEP_BOX = "[Animation] Step (walk into it: step up)"
    const val CLIMB_WALL = "[Animation] Climbing wall (jump at it: climb up, down, onto the top)"
    const val LADDER = "[Animation] Ladder (walk into it: climb)"
    const val LADDER_PLATFORM = "[Animation] Ladder platform"
    /** Where the course's faces are, along Z from the Walker's spot (local to the Animation area). */
    const val COURSE_FACE_Z = 4.6f
    /** The step: 1.2 m wide, 0.35 m high, 0.8 m deep, straight ahead (+Z) of the Walker. */
    val STEP_CENTER: Vector3f get() = Vector3f(WALKER_X, 0.175f, COURSE_FACE_Z + 0.4f)
    val STEP_HALF: Vector3f get() = Vector3f(0.6f, 0.175f, 0.4f)
    /** The climbing wall: 1.2 m wide, 3.2 m high (above every ledge band), 1 m deep. */
    val CLIMB_WALL_CENTER: Vector3f get() = Vector3f(0f, 1.6f, COURSE_FACE_Z + 0.5f)
    val CLIMB_WALL_HALF: Vector3f get() = Vector3f(0.6f, 1.6f, 0.5f)
    /** The ladder (0.6 m wide, 0.1 m thick) up the front of a 2.6 m platform (1.4 m wide, 1 m deep). */
    val LADDER_CENTER: Vector3f get() = Vector3f(1.9f, 1.3f, COURSE_FACE_Z + 0.05f)
    val LADDER_HALF: Vector3f get() = Vector3f(0.3f, 1.3f, 0.05f)
    val LADDER_PLATFORM_CENTER: Vector3f get() = Vector3f(1.9f, 1.3f, COURSE_FACE_Z + 0.6f)
    val LADDER_PLATFORM_HALF: Vector3f get() = Vector3f(0.7f, 1.3f, 0.5f)
    /** The traversal states with a character playing their clip in place ([PARKOUR_STATE_PREFIX]); the others play on the Walker. */
    val PARKOUR_STATE_ROW = listOf("VAULT", "GRAB", "HANG", "SHIMMY", "CLIMB_UP")
    const val BLEND_CONTROLLER = "ShowcaseBlend.controller.json"
    const val BLEND_PARAMETER = "speed"
    const val BLEND_STATE = "locomotion"

    fun blendController(): AnimationControllerAsset = AnimationControllerAsset(
        name = "Showcase blend tree",
        defaultState = BLEND_STATE,
        states = listOf(StateDef(BLEND_STATE, BLEND_STATE)),
        motions = mapOf(BLEND_STATE to Blend1DDef(BLEND_PARAMETER, listOf(
            Blend1DChild(-1f, ClipRef(clipName(EngineDefaults.Animations.WALKING))),
            Blend1DChild(1f, ClipRef(clipName(EngineDefaults.Animations.RUNNING))),
        ))),
        parameters = listOf(ParameterDef(BLEND_PARAMETER, ParameterType.FLOAT)),
    )

    /** A clip's name in the Animator: its file name without the extension. */
    private fun clipName(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    /** Writes [blendController] into [assetsDir]`/Animations`. */
    fun writeControllers(assetsDir: File) {
        File(File(assetsDir, "Animations").also { it.mkdirs() }, BLEND_CONTROLLER).writeText(blendController().toJson())
    }

    /**
     * Import settings of the project's copy of the emitter's music: always streamed, and no loop
     * region, so the song plays to its end before the emitter loops it, in the editor and in an exported game.
     */
    val MUSIC_IMPORT = SoundImportSettings(streamMode = StreamMode.ALWAYS)

    /** The colour chart written into `Assets/Textures/` three times, each imported differently. */
    const val CHART_DIR = "Textures"
    val CHART_IMPORTS = listOf(
        "Linear" to TextureImportSettings(),
        "sRGB" to TextureImportSettings(srgb = true),
        "Compressed" to TextureImportSettings(srgb = true, compression = TextureCompression.COMPRESSED),
    )

    /**
     * A 64x64 chart of 4-pixel cells: eight brightness steps running diagonally, rows tinted neutral, warm and cool,
     * so any part of it (cube faces map to parts of the texture) shows several steps. Imported as linear data the
     * dark steps come out washed out; as sRGB colour they keep their contrast (the default shader re-encodes sRGB).
     */
    fun colorChart(): BufferedImage = BufferedImage(CHART_SIZE, CHART_SIZE, BufferedImage.TYPE_INT_RGB).apply {
        val tints = arrayOf(floatArrayOf(1f, 1f, 1f), floatArrayOf(1f, 0.55f, 0.35f), floatArrayOf(0.4f, 0.7f, 1f))
        for (y in 0 until CHART_SIZE) for (x in 0 until CHART_SIZE) {
            val cx = x / CHART_CELL
            val cy = y / CHART_CELL
            val level = ((cx + cy) % 8) * 255f / 7f
            val tint = tints[cy % tints.size]
            val (r, g, b) = tint.map { (level * it).toInt().coerceIn(0, 255) }
            setRGB(x, y, (r shl 16) or (g shl 8) or b)
        }
    }

    private const val CHART_CELL = 4

    private const val CHART_SIZE = 64

    /** Writes the chart PNG to [file] with [settings] in its `.meta` (GUID kept on a rewrite). */
    fun writeChart(file: File, settings: TextureImportSettings) {
        file.parentFile.mkdirs()
        ImageIO.write(colorChart(), "png", file)
        val meta = AssetMeta.read(file) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file))
        AssetMeta.write(file, settings.applyTo(meta))
    }

    /** Writes [MUSIC_IMPORT] into [music]'s `.meta`, keeping its GUID and engine-copy keys. */
    fun writeMusicSettings(music: File) {
        val meta = AssetMeta.read(music) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(music))
        AssetMeta.write(music, MUSIC_IMPORT.applyTo(meta))
    }

    /**
     * A character wearing the bundled hat and glasses ([ITEMS_WEARER], `EquipmentComponent`,
     * shown in Play by `AppearanceSystem`), with an inventory and health, and a chest holding items.
     */
    /** The prefab instance with overrides, its prefab id and its file under `Assets/`. */
    const val PREFAB_INSTANCE = "[Prefabs] Instance"
    const val PREFAB_ID = "showcase.crate"
    const val PREFAB_FILE = "Prefabs/ShowcaseCrate.prefab"
    private const val PREFAB_HALF = 0.5f
    val PREFAB_OVERRIDE_COLOR: Vector4f get() = Vector4f(0.95f, 0.5f, 0.1f, 1f)

    const val ITEMS_WEARER = "[Items] Mannequin"

    /**
     * GPL-28 (GPL-24f): the Mannequin and [SURFACES_SKATER] wear the bundled skinned jacket (orange through its
     * material override); the Mannequin's [SKIN_MATERIAL] is tinted by its Appearance. GPL-24g: both have the bundled
     * star tattoo on the left cheek.
     */
    const val SKIN_MATERIAL = "Ch06_body"
    val WEARER_SKIN_TINT: Vector4f get() = Vector4f(0.8f, 0.68f, 0.6f, 1f)
    const val ITEMS_CHEST = "[Items] Chest"

    /**
     * TLG-15 (GPL-24 §8): the Items area's player, built from engine components only. In Play, T takes control of it
     * (it is the character nearest the view after the Items legend button) and WASD walks it up its lane to the
     * pickups: [ITEMS_HAT_PICKUP] waits for F (the HUD shows "Pick up" while it is in reach), [ITEMS_GLASSES_PICKUP] is
     * taken on contact. B opens the equip screen on it (the character under control, GPL-65): it carries the jacket,
     * which equips to TORSO and then shows on it, as do the picked-up hat and glasses. Within [ITEMS_CHEST_REACH] of
     * [ITEMS_CHEST], F ("Open") shows the chest's items beside the player's: one click moves a stack across.
     */
    const val ITEMS_PLAYER = "[Items] Player (T, then F picks up, B opens the equip screen)"
    const val ITEMS_PLAYER_CAMERA = "[Items] Player camera"
    const val ITEMS_HAT_PICKUP = "[Items] Pickup: hat (F)"
    const val ITEMS_GLASSES_PICKUP = "[Items] Pickup: glasses (walk into them)"
    const val ITEMS_PLAYER_CAPACITY = 6
    /** The player's lane, Items-local (m): it starts at [ITEMS_PLAYER_Z] and walks +Z to the pickups, clear of the combat demo. */
    const val ITEMS_LANE_X = -2.6f
    const val ITEMS_PLAYER_Z = -2.5f
    const val ITEMS_HAT_Z = 0.6f
    const val ITEMS_GLASSES_Z = 2.0f
    /** The glasses are taken this close (m); the hat is offered within the Interactable's default reach. */
    const val ITEMS_AUTO_REACH = 0.8f
    /** The HUD prompt's string key (game strings), shown in [com.pafoid.skate.game.ui.GameUi.PROMPT_NAME]. */
    const val PICKUP_PROMPT = "prompt.pickup"
    /** The chest's prompt ("Open") and reach (m from its centre): F opens the container screen (GPL-64, GUI-29). */
    const val OPEN_PROMPT = "prompt.open"
    const val ITEMS_CHEST_REACH = 2f

    /**
     * GPL-28 (GPL-24c): combat in the Items area, with no input: the turret shoots a fire bolt at the Mannequin every
     * [TURRET_INTERVAL] s (its Health drops), the hammer swings at the melee crate and the mine blasts the area crate
     * until they break. The Walker attacks with G (melee), H (ranged) and V (area) while you control it (Take Control);
     * [SPARRING_CRATE] stands beside it to hit.
     */
    const val COMBAT_TURRET = "[Combat] Turret (fire bolt at the Mannequin)"
    const val COMBAT_HAMMER = "[Combat] Hammer (melee)"
    const val COMBAT_MINE = "[Combat] Mine (area)"
    const val MELEE_CRATE = "[Combat] Target crate (melee)"
    const val AREA_CRATE = "[Combat] Target crate (area)"
    const val SPARRING_CRATE = "[Combat] Sparring crate (G, H, V as the Walker)"
    /** The Walker's attacks, one per child: G, H and V while you control it. */
    const val WALKER_MELEE = "[Combat] Walker melee (G)"
    const val WALKER_RANGED = "[Combat] Walker shot (H)"
    const val WALKER_AREA = "[Combat] Walker blast (V)"
    const val TURRET_INTERVAL = 2f
    const val TARGET_CRATE_HEALTH = 30f

    /** GPL-36: the project's copy of the bundled hat (`Assets/Items/`), which overrides it: edit it in Properties. */
    val ITEMS_HAT_FILE: String get() = AssetFolder.ITEMS.dirName + "/" + EngineDefaults.Items.HAT.substringAfterLast('/')

    /** Writes the project's copy of the hat item under [assetsDir] (kept when it is already there: it holds the user's edits). */
    /**
     * GPL-44: the built-in humanoid skeleton config (sockets and equip slots), as a file to open in the Properties
     * window. Characters use the built-in one unless their config names a file; this copy is there to edit and name.
     */
    val SKELETON_CONFIG_FILE: String get() = AssetFolder.DATA.dirName + "/" + "humanoid.skeleton.json"

    /** Writes [SKELETON_CONFIG_FILE] under [assetsDir], unless the project already has one. */
    fun writeSkeletonConfig(assetsDir: File) {
        val file = File(assetsDir, SKELETON_CONFIG_FILE)
        if (file.isFile) return
        file.parentFile.mkdirs()
        file.writeText(engineJson.encodeToString(SkeletonConfig.serializer(), SkeletonConfig.HUMANOID))
    }

    fun writeItems(assetsDir: File) {
        val file = File(assetsDir, ITEMS_HAT_FILE)
        if (file.isFile) return
        val text = CharacterConfigs.readText(EngineDefaults.Items.HAT) ?: return
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    /**
     * The scene's [PostProcessComponent] turns SSAO on and raises bloom, so the PostFX area's
     * corner darkens and its glow cubes bloom. Untick the overrides on the scene to compare with the project look.
     */
    val POST_PROCESS_OVERRIDES = setOf(PostProcessParam.SSAO_ENABLED, PostProcessParam.BLOOM_INTENSITY)
    fun postProcess() = PostProcessComponent(
        overrides = POST_PROCESS_OVERRIDES,
        values = PostProcessProfile(ssaoEnabled = true, bloomIntensity = 0.2f),
    )

    const val NETCODE_SERVER = "[Netcode] Server"
    const val NETCODE_PREDICTED = "[Netcode] Predicted"
    const val NETCODE_INTERPOLATED = "[Netcode] Interpolated"
    /** How a replicated object is set up (NET-08); a hosted session spawns it on clients from [NETCODE_PREFAB_ID]. */
    const val NETCODE_REPLICATED = "[Netcode] Replicated Object"
    const val NETCODE_PREFAB_ID = "player"
    /** One-way latency of the Netcode demo; edit it on `[Netcode] Session` (round trip is twice this). */
    const val NETCODE_LATENCY_MS = 120
    /** The views are boxes standing on the pad; the session's origin sits at their centre height. */
    private const val VIEW_HALF_HEIGHT = 0.7f
    const val WALKER_MASS = 80f
    /** The walker's capsule: as tall as the james model (1.82 m, origin at the feet), 0.5 m across. */
    const val WALKER_HEIGHT = 1.82f
    const val WALKER_RADIUS = 0.25f

    /**
     * The overlay label showing the random seed, and the script that fills it (copied to
     * `Assets/Scripts/` by [populate]) with the seed and five dice rolls from the `showcase.dice` stream.
     */
    const val SEED_LABEL = "SeedLabel"
    const val SEED_SCRIPT = "ShowcaseSeed.kts"

    /**
     * The overlay label counting presses of [PING_ACTION], a project action (no code defines it) declared in
     * the project's [ProjectActionSet.DEFAULT_PATH], and the script that fills the label.
     */
    const val INPUT_LABEL = "InputLabel"
    const val INPUT_SCRIPT = "ShowcaseInput.kts"
    const val PING_ACTION = "showcase.ping"
    /** GLFW gamepad button Y (north face). */
    private const val GAMEPAD_Y = 3
    private const val KEY_P = 80

    /**
     * The script that drives `[Vehicle] Car` from the project actions below and runs an overlap query ahead of
     * it; a `[Vehicle] Barrier` inside that box turns red and, with the script's `assist` parameter on, the car brakes.
     */
    const val VEHICLE_SCRIPT = "ShowcaseVehicle.kts"
    const val VEHICLE_CAR = "[Vehicle] Car"
    const val VEHICLE_BARRIER_FRONT = "[Vehicle] Barrier Front"
    const val VEHICLE_BARRIER_BACK = "[Vehicle] Barrier Back"
    /** Half the toy car's length (chassis Z) and half a barrier's depth, in metres. */
    const val VEHICLE_HALF_LENGTH = 0.8f
    const val VEHICLE_BARRIER_HALF_DEPTH = 0.2f
    /** In the Vehicle area: the car starts at z = [VEHICLE_START_Z], the barriers stand at z = ±[VEHICLE_BARRIER_Z]. */
    const val VEHICLE_START_Z = -1.5f
    const val VEHICLE_BARRIER_Z = 4.5f
    const val DRIVE_ACTION = "showcase.drive"
    const val STEER_ACTION = "showcase.steer"
    const val BRAKE_ACTION = "showcase.brake"
    /** N, not B: B opens the equip screen (GUI-18) on a player with an inventory. */
    private const val KEY_N = 78
    private const val KEY_I = 73
    private const val KEY_J = 74
    private const val KEY_K = 75
    private const val KEY_L = 76

    /** The showcase project's own input actions: [PING_ACTION] on P and gamepad Y, in `gameplay`. */
    fun inputActions(): ProjectActionSet = ProjectActionSet(
        actions = listOf(
            ProjectAction(
                id = PING_ACTION,
                name = "Ping",
                category = "Showcase",
                defaults = listOf(ActionBinding.Key(KEY_P), ActionBinding.GamepadButton(GAMEPAD_Y)),
            ),
            // Keyboard only, so they never clash with the character's stick bindings.
            ProjectAction(
                id = DRIVE_ACTION, name = "Drive", category = "Showcase", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(KEY_I), ActionBinding.Key(KEY_K, -1f)),
            ),
            ProjectAction(
                id = STEER_ACTION, name = "Steer", category = "Showcase", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(KEY_L), ActionBinding.Key(KEY_J, -1f)),
            ),
            ProjectAction(id = BRAKE_ACTION, name = "Brake", category = "Showcase", defaults = listOf(ActionBinding.Key(KEY_N))),
        ),
    )

    /** Writes the showcase's scripts into [assetsDir]`/Scripts`. */
    fun writeScripts(assetsDir: File) {
        val dir = File(assetsDir, "Scripts").also { it.mkdirs() }
        listOf(SEED_SCRIPT, INPUT_SCRIPT, VEHICLE_SCRIPT, PICKER_SCRIPT).forEach { name ->
            val resource = "/samples/showcase/$name"
            val source = FeatureShowcase::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
            source.use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
        }
    }

    /** Writes [inputActions] to [ProjectActionSet.DEFAULT_PATH] under [projectDir]. */
    fun writeInputActions(projectDir: File) {
        File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }.writeText(inputActions().toJson())
    }

    /** The minimap (bottom left), the button that opens the full map, and the full map's canvas. */
    const val MINIMAP = "[UI] Minimap"
    const val MAP_BUTTON = "MapButton"
    const val MAP_CANVAS = "[UI] Map"
    const val MAP_CLOSE = "MapClose"
    /** The map follows the scene camera (the showcase has no player character; the camera is "you"). */
    const val MAP_TARGET = "Camera"
    /** The floor ([FLOOR_HALF]) with a 2 m margin: what the full map shows. */
    val MAP_WORLD = MapBounds(-32f, -36f, 32f, 38f)
    const val MINIMAP_VIEW = 36f
    const val MINIMAP_SIZE = 240f

    /** Overlay button that cycles the scene fog (off, linear, exp, exp², height) in Play; see [FogCycle]. */
    const val FOG_TOGGLE_BUTTON = "FogToggle"
    /** Overlay button that cycles the wind (calm, breeze, storm) in Play; see `WindCycle`. */
    const val WIND_TOGGLE_BUTTON = "WindToggle"
    /** Overlay button that rerolls [ISLAND] in Play (`TerrainComponent.rerollButton`, REN-66). */
    const val REROLL_BUTTON = "RerollIsland"

    /**
     * Groups of the overlay canvas, so the Hierarchy reads by screen region. [LEGEND_PANEL] and
     * [WIDGET_PANEL] are drawn panels whose items are their children (offsets relative to the panel); the
     * other groups are invisible full-canvas containers.
     */
    const val HEADER = "Header"
    const val LEGEND_PANEL = "LegendPanel"
    const val TOOLBAR = "Toolbar"
    const val WIDGET_PANEL = "WidgetPanel"
    const val MAP_CORNER = "MapCorner"

    /** Prefab library pieces shown in the Prefabs area (all street/transition pieces except the large bowl and half pipe). */
    val PREFAB_PIECES = listOf(
        PrefabType.LEDGE, PrefabType.HUBBA, PrefabType.MANUAL_PAD, PrefabType.GRIND_BOX, PrefabType.FUNBOX,
        PrefabType.RAIL, PrefabType.HANDRAIL, PrefabType.KINKED_RAIL, PrefabType.STAIRS_3, PrefabType.STAIRS_5,
        PrefabType.EURO_GAP, PrefabType.KICKER, PrefabType.BANK, PrefabType.QUARTER_PIPE, PrefabType.CRATE, PrefabType.BARREL, PrefabType.BENCH,
    )

    /** String keys the overlay uses; they live in the bundled game and editor string tables. */
    val STRING_KEYS = listOf("showcase.title", "showcase.hint", "showcase.areas", "showcase.text", "showcase.button", "showcase.overview", "showcase.fog_toggle", "showcase.wind_toggle", "showcase.reroll", "showcase.seed", "showcase.input", "showcase.font", "showcase.city.attribution") +
        AREAS.map { "showcase.area.${it.key}" } +
        listOf("showcase.map.open", "showcase.map.title", "showcase.map.close", "showcase.map.hint") +
        AREAS.map { "showcase.map.${it.key}" }

    const val OVERVIEW = "overview"
    /** Height of a legend row; 22 rows (overview + 21 areas) stay above the minimap at 1080p (TLG-54: 30 to 27.5, font 22 to 20). */
    const val LEGEND_ROW = 27.5f
    /** Legend button text size: fits a [LEGEND_ROW] - 6 high button. */
    const val LEGEND_FONT = 20f
    private val OVERVIEW_EYE = Vector3f(0f, 40f, 72f)
    private val OVERVIEW_LOOK_AT = Vector3f(0f, 0f, 0f)

    /** Focus views look down at this angle (degrees) from the +Z side, the same side as the overview. */
    const val FOCUS_PITCH = 35f

    /** Start view: the whole floor from high on the +Z side. */
    fun overviewTarget() = focusTargetLookingAt(OVERVIEW, OVERVIEW_EYE, OVERVIEW_LOOK_AT, focusButtonName(OVERVIEW))

    /**
     * A view that frames [area]'s pad: looking at its centre (1 m up) from the +Z side at [FOCUS_PITCH], far enough
     * back that the pad (plus a margin) fits the default 45 degree vertical field of view at 16:9.
     */
    fun focusTarget(area: Area): CameraFocusTarget {
        val lookAt = Vector3f(area.center).add(0f, 1f, 0f)
        val distance = maxOf(area.size.x * 1.7f, area.size.z * 2.6f) + 3f
        val pitch = Math.toRadians(FOCUS_PITCH.toDouble())
        val eye = Vector3f(0f, sin(pitch).toFloat(), cos(pitch).toFloat()).mul(distance).add(lookAt)
        return focusTargetLookingAt(area.key, eye, lookAt, focusButtonName(area.key))
    }

    /** Name of the overlay button that focuses the view called [key] (an area key or [OVERVIEW]). */
    fun focusButtonName(key: String) = "Focus_$key"

    /**
     * Adds the scene components and every demo area to [target] (normally an empty scene named [SCENE_NAME]).
     *
     * @param prefabs spawns the prefab library pieces and the animated character; its `projectAssetsDir` is the
     *   project's `Assets` folder (with the trailing separator), where the showcase writes its scripts and material.
     *   The showcase spawns path references only ([PrefabsGenerator.referencesOnly], GPL-37): it loads no asset, so it
     *   can run on a worker; the scene loads its models, textures and clips when it opens.
     */
    fun populate(target: Scene, prefabs: PrefabsGenerator, city: City? = null): Scene =
        Builder(prefabs.referencesOnly(), city).populate(target)

    private class Builder(private val prefabs: PrefabsGenerator, private val city: City?) {
        private val assets get() = prefabs.projectAssetsDir
        private val legendRow = LEGEND_ROW
        private lateinit var scene: Scene

        fun populate(target: Scene): Scene {
            SkateGameplay.register()
            scene = target
            scene.addComponent(ScenePhysicsComponent())
                .addComponent(GridLines())
                .addComponent(postProcess())
                .addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), fogColor = Vector3f(0.75f, 0.78f, 0.82f), renderFog = false, fogCycleButton = FOG_TOGGLE_BUTTON, windCycleButton = WIND_TOGGLE_BUTTON))
            // Ambient light in the environment, a "Sun" entity linked to the day/night cycle
            SceneSun.addDefaults(scene)
            val overview = overviewTarget()
            add(GameObject("Camera")
                .addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(overview.position), rotation = Vector3f(overview.rotation)))
                .addComponent(CameraFocusComponent(mutableListOf(overview).apply { AREAS.forEach { add(focusTarget(it)) } }))
                .addComponent(FreeFlyCameraComponent())
                .addComponent(AudioListener())) // explicit listener: the audio follows this camera
            add(staticBox("Floor", Vector3f(FLOOR_CENTER), Vector3f(FLOOR_HALF), Vector4f(0.5f, 0.5f, 0.5f, 1f)))
            AREAS.forEach { area ->
                add(mesh("[${area.label}] Area", EngineDefaults.Models.CUBE, Vector3f(area.center).add(0f, 0.01f, 0f),
                    Vector3f(area.size.x, 0.01f, area.size.z), Material(baseColor = area.color), castShadow = false))
            }
            lights(); shadows(); materials(); particles()
            physics(); joints(); vehicle(); audio(); input()
            prefabLibrary(); netcode(); animation(); fog()
            nature(); terrainArea(); items(); postFx(); cityArea(); surfacesArea(); destructionArea(); swimArea(); ui()
            add(GameObject(FIRST_PERSON_CAMERA)
                .addComponent(CameraComponent(fov = 70f, nearPlane = 0.05f))
                .addComponent(Transform(at("animation", 0f, 1.75f, 0.25f)))
                .addComponent(FirstPersonCameraComponent(targetName = FIRST_PERSON_TARGET)))
            add(GameObject(CAMERA_CYCLE)
                .addComponent(Transform(at("animation", 0f, 0f, 0f)))
                .addComponent(CameraCycleComponent(cameraNames = CAMERA_CYCLE_CAMERAS.joinToString(", "), actionId = CameraCycle.ACTION)))
            takeControl()
            combat()
            // Tests build the scene without a project folder; the script reference is still there.
            if (assets.isNotBlank() && File(assets).isDirectory) {
                writeScripts(File(assets))
                writeControllers(File(assets))
                writeItems(File(assets))
                writeSkeletonConfig(File(assets))
                writeImportedModel(File(assets))
            }
            add(GameObject("[UI] SeedController").addComponent(ScriptComponent(assets + "Scripts/" + SEED_SCRIPT)))
            add(GameObject("[UI] InputController").addComponent(ScriptComponent(assets + "Scripts/" + INPUT_SCRIPT)))
            return scene
        }

        private fun add(go: GameObject): GameObject = go.also { scene.addChild(it) }

        /** GPL-28: the combat demo (see [COMBAT_TURRET]) and the Walker's attacks. */
        private fun combat() {
            scene.findFirstByName(ITEMS_WEARER)
                ?.addComponent(RigidBody3D(0f, BodyType.Static))
                ?.addComponent(CapsuleCollider3D(0.3f, 1.1f, offset = Vector3f(0f, 0.85f, 0f)))
            val dark = Material(baseColor = Vector4f(0.25f, 0.25f, 0.3f, 1f))
            add(mesh(COMBAT_TURRET, EngineDefaults.Models.CYLINDER, at("items", -1f, 0.6f, 3f), Vector3f(0.12f, 0.6f, 0.12f), dark, rotation = Vector3f(0f, 180f, 0f))
                .addComponent(AttackComponent(AttackKind.RANGED, interval = TURRET_INTERVAL, cooldown = 0f, damage = 5f, damageType = "fire", range = 6f, height = 0.6f)))
            add(targetCrate(MELEE_CRATE, at("items", 0.8f, 0.3f, -2.5f), TARGET_CRATE_HEALTH))
            add(targetCrate(AREA_CRATE, at("items", 2.4f, 0.3f, -2.5f), TARGET_CRATE_HEALTH))
            add(mesh(COMBAT_HAMMER, EngineDefaults.Models.CUBE, at("items", 0.8f, 0.3f, -1.2f), Vector3f(0.08f, 0.3f, 0.08f), dark, rotation = Vector3f(0f, 180f, 0f))
                .addComponent(AttackComponent(AttackKind.MELEE, interval = 1.5f, cooldown = 0f, damage = 12f, range = 1.2f, radius = 0.3f, height = 0f)))
            add(mesh(COMBAT_MINE, EngineDefaults.Models.CYLINDER, at("items", 2.4f, 0.03f, -1.6f), Vector3f(0.25f, 0.03f, 0.25f),
                Material(baseColor = Vector4f(0.7f, 0.15f, 0.1f, 1f)))
                .addComponent(AttackComponent(AttackKind.AREA, interval = 3f, cooldown = 0f, damage = 20f, radius = 1.5f, height = 0.3f)))

            add(targetCrate(SPARRING_CRATE, at("animation", WALKER_X + 0.9f, 0.7f, WALKER_Z), 60f, Vector3f(0.3f, 0.7f, 0.3f)))
            // One attack per child: the Walker's input fires them, and they never hurt it.
            scene.findFirstByName(WALKER)?.apply {
                listOf(
                    WALKER_MELEE to AttackComponent(AttackKind.MELEE, Combat.MELEE, damage = 20f, range = 1.2f, radius = 0.35f, height = 1f),
                    WALKER_RANGED to AttackComponent(AttackKind.RANGED, Combat.RANGED, damage = 10f, range = 15f, height = 1.1f),
                    WALKER_AREA to AttackComponent(AttackKind.AREA, Combat.AREA, cooldown = 1f, damage = 25f, radius = 2.5f, height = 0.5f),
                ).forEach { (name, attack) -> addChild(GameObject(name).addComponent(Transform()).addComponent(attack)) }
            }
        }

        /** A breakable crate with [health] hit points: it shatters when its Health reaches 0. */
        private fun targetCrate(name: String, pos: Vector3f, health: Float, half: Vector3f = Vector3f(0.3f)) =
            mesh(name, EngineDefaults.Models.CUBE, pos, half, Material(baseColor = Vector4f(0.75f, 0.55f, 0.3f, 1f)))
                .addComponent(RigidBody3D(10f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(HealthComponent(max = health))
                .addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, integrity = health, impactThreshold = 100f,
                    maxRuntimePieces = 8, breakImpulse = 1.5f, surface = "wood"))

        /** GPL-62: Take Control on the Walker and the Surfaces skater, and the Walker's follow camera (see [WALKER_CAMERA]). */
        private fun takeControl() {
            add(GameObject(WALKER_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(at("animation", WALKER_X, 2.2f, WALKER_Z + 3.9f)))
                .addComponent(FollowCameraComponent(targetName = WALKER)))
            scene.findFirstByName(WALKER)?.addComponent(TakeControlComponent(cameraName = WALKER_CAMERA))
            scene.findFirstByName(SURFACES_SKATER)?.addComponent(TakeControlComponent(cameraName = SURFACES_CAMERA))
        }

        private fun at(area: String, x: Float, y: Float, z: Float): Vector3f =
            Vector3f(AREAS.first { it.key == area }.center).add(x, y, z)

        private fun mesh(
            name: String, model: String, pos: Vector3f, scale: Vector3f = Vector3f(1f),
            material: Material = Material(), castShadow: Boolean = true, rotation: Vector3f = Vector3f(),
        ) = GameObject(name)
            .addComponent(Transform(pos, scale, rotation))
            .addComponent(RenderComponent(`3dModel`(model), material, castShadow = castShadow))

        // The unit cube spans -1..1 and Bullet scales box colliders with the transform, so the collider stays unit-sized.
        private fun staticBox(name: String, pos: Vector3f, half: Vector3f, color: Vector4f) =
            mesh(name, EngineDefaults.Models.CUBE, pos, half, Material(baseColor = color), castShadow = false)
                .addComponent(RigidBody3D(0f, BodyType.Static))
                .addComponent(BoxCollider3D(Vector3f(1f)))

        private fun node(name: String, pos: Vector3f) = GameObject(name).addComponent(Transform(pos))

        private fun lights() {
            add(mesh("[Lights] Sphere", EngineDefaults.Models.SPHERE, at("lights", 0f, 1.5f, 0f), Vector3f(1.2f)))
            add(node("[Lights] PointRed", at("lights", -4f, 2.5f, 0f))
                .addComponent(PointLightComponent(color = Vector3f(1f, 0.1f, 0.1f), intensity = 4f)))
            add(node("[Lights] PointBlue", at("lights", 4f, 2.5f, 0f))
                .addComponent(PointLightComponent(color = Vector3f(0.1f, 0.2f, 1f), intensity = 4f)))
            add(node("[Lights] SpotGreen", at("lights", 0f, 7f, 3f))
                .addComponent(SpotLightComponent(direction = Vector3f(0f, -1f, -0.4f), color = Vector3f(0.2f, 1f, 0.3f), intensity = 5f)))
        }

        private fun shadows() {
            // The sun (scene DirectionalLight) gives cascaded shadows; the spot and point lights each get a shadow map.
            add(mesh("[Shadows] Caster", EngineDefaults.Models.CUBE, at("shadows", -3f, 1f, 0f), Vector3f(0.6f, 1f, 0.6f)))
            add(mesh("[Shadows] TallPillar", EngineDefaults.Models.CUBE, at("shadows", 0f, 2.5f, -2f), Vector3f(0.3f, 2.5f, 0.3f)))
            add(mesh("[Shadows] NoCaster", EngineDefaults.Models.CUBE, at("shadows", 3.5f, 0.6f, 2f), Vector3f(0.6f), castShadow = false))
            add(mesh("[Shadows] SpotTarget", EngineDefaults.Models.SPHERE, at("shadows", 3f, 0.8f, -1f), Vector3f(0.8f)))
            add(node("[Shadows] Spot", at("shadows", 3f, 5f, -1f))
                .addComponent(SpotLightComponent(direction = Vector3f(0f, -1f, 0f), intensity = 6f, cutOff = 25f, outerCutOff = 32f)))
            add(node("[Shadows] Point", at("shadows", -1.5f, 1.5f, 2f))
                .addComponent(PointLightComponent(color = Vector3f(1f, 0.8f, 0.5f), intensity = 3f)))
            // A mesh-less parent whose child and grandchild models cast (like the skateboard's visual child).
            // Moving the parent moves both shadows.
            val group = node("[Shadows] Group", at("shadows", -4.5f, 0f, 3f))
            val child = mesh("[Shadows] GroupChild", EngineDefaults.Models.CUBE, Vector3f(0f, 0.4f, 0f), Vector3f(0.4f))
            child.addChild(mesh("[Shadows] GroupGrandchild", EngineDefaults.Models.SPHERE, Vector3f(0f, 2.5f, 0f), Vector3f(1f)))
            group.addChild(child)
            add(group)
        }

        private fun materials() {
            (0..4).forEach { i ->
                val t = i / 4f
                add(mesh("[Materials] Metal_$i", EngineDefaults.Models.SPHERE, at("materials", -4f + i * 2f, 0.8f, 2f), Vector3f(0.8f),
                    Material(baseColor = Vector4f(0.9f, 0.7f, 0.2f, 1f), metallicFactor = t, roughnessFactor = 1f - t)))
            }
            add(mesh("[Materials] Emissive", EngineDefaults.Models.CUBE, at("materials", -3f, 0.7f, -2f), Vector3f(0.7f),
                Material(emissiveFactor = Vector3f(2f, 0.5f, 0f))))
            add(mesh("[Materials] Textured", EngineDefaults.Models.CUBE, at("materials", 0f, 0.7f, -2f), Vector3f(0.7f),
                Material(baseColorTexture = Texture(filePath = EngineDefaults.Textures.ASPHALT))))
            // One colour chart imported as linear data, as sRGB colour, and as compressed sRGB colour; a low row in
            // front of the metal spheres, chart faces (+Z) toward the area's focus camera
            CHART_IMPORTS.forEachIndexed { i, (label, settings) ->
                val file = File(File(assets, CHART_DIR), "ShowcaseChart$label.png")
                if (File(assets).isDirectory) runCatching { writeChart(file, settings) }
                add(mesh("[Materials] $label Texture", EngineDefaults.Models.CUBE, at("materials", -1.5f + 1.5f * i, 0.3f, 3.8f), Vector3f(0.45f),
                    Material(baseColorTexture = Texture(filePath = file.path))))
            }
            add(mesh("[Materials] Transparent", EngineDefaults.Models.CUBE, at("materials", 3f, 0.7f, -2f), Vector3f(0.7f),
                Material(baseColor = Vector4f(0.2f, 0.6f, 1f, 0.4f), alphaMode = AlphaMode.BLEND)))
            // A polished chrome sphere mirrors the sky and its surroundings (image-based lighting)
            add(mesh("[Materials] Mirror", EngineDefaults.Models.SPHERE, at("materials", -5f, 0.95f, -2f), Vector3f(1.35f),
                Material(baseColor = Vector4f(0.95f, 0.95f, 0.95f, 1f), metallicFactor = 1f, roughnessFactor = 0.02f)))
            // Material saved as a .skmat asset and linked; loading the scene reads it back from the file
            val asset = ASSET_MATERIAL
            val file = File(File(assets, ASSET_MATERIAL_DIR), "$ASSET_MATERIAL_NAME.${MaterialAsset.EXTENSION}")
            if (File(assets).isDirectory) runCatching { file.parentFile.mkdirs(); asset.save(file) }
            add(mesh("[Materials] Asset", EngineDefaults.Models.SPHERE, at("materials", 5f, 0.8f, -2f), Vector3f(0.7f),
                asset.toMaterial { Texture(filePath = it) }).also { it.getComponent<RenderComponent>()!!.materialPath = file.path })
        }

        private fun particles() {
            add(node("[Particles] Fire", at("particles", -3.5f, 0.1f, 0f)).addComponent(ParticleEmitter(
                shape = EmissionShape.CONE, coneAngle = 15f, emissionRate = 60f, lifetimeMin = 0.6f, lifetimeMax = 1.2f,
                speedMin = 1f, speedMax = 2f, startSize = 0.5f, endSize = 0.1f, additive = true,
                startColor = Vector4f(1f, 0.6f, 0.1f, 1f), endColor = Vector4f(1f, 0.1f, 0f, 0f),
            )))
            add(node("[Particles] Smoke", at("particles", -1f, 0.1f, 0f)).addComponent(ParticleEmitter(
                shape = EmissionShape.CONE, coneAngle = 10f, emissionRate = 15f, lifetimeMin = 2.5f, lifetimeMax = 4f,
                speedMin = 0.5f, speedMax = 1f, endSpeedScale = 0.3f, startSize = 0.4f, endSize = 1.5f,
                startColor = Vector4f(0.5f, 0.5f, 0.5f, 0.6f), endColor = Vector4f(0.3f, 0.3f, 0.3f, 0f),
            )))
            add(node("[Particles] Sparks", at("particles", 1.5f, 1.5f, 0f)).addComponent(ParticleEmitter(
                shape = EmissionShape.SPHERE, shapeRadius = 0.1f, emissionRate = 0f, burstCount = 60, duration = 1.5f,
                lifetimeMin = 0.5f, lifetimeMax = 1f, speedMin = 3f, speedMax = 5f, gravity = Vector3f(0f, -9.81f, 0f),
                startSize = 0.12f, endSize = 0.02f, additive = true,
                startColor = Vector4f(1f, 0.95f, 0.5f, 1f), endColor = Vector4f(1f, 0.5f, 0.1f, 0f),
            )))
            add(node("[Particles] Fountain", at("particles", 4f, 0.1f, 0f)).addComponent(ParticleEmitter(
                shape = EmissionShape.CONE, coneAngle = 8f, emissionRate = 80f, maxParticles = 512, lifetimeMin = 1.2f,
                lifetimeMax = 1.6f, speedMin = 6f, speedMax = 7f, gravity = Vector3f(0f, -9.81f, 0f),
                startSize = 0.15f, endSize = 0.08f, startColor = Vector4f(0.4f, 0.7f, 1f, 0.9f), endColor = Vector4f(0.6f, 0.8f, 1f, 0f),
            )))
        }

        private fun physics() {
            (0 until 5).forEach { i ->
                add(mesh("[Physics] Box_$i", EngineDefaults.Models.CUBE, at("physics", -1.5f, 0.5f + i * 1.1f, 0f), Vector3f(0.5f),
                    Material(baseColor = Vector4f(0.8f, 0.5f, 0.3f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f))))
            }
            // Tall enough that Project Settings › Physics › Solver iterations shows: it stands at the default 10
            // and collapses at 1 (Bullet and Jolt alike).
            (0 until SOLVER_TOWER_BOXES).forEach { i ->
                add(mesh("$SOLVER_TOWER$i", EngineDefaults.Models.CUBE, at("physics", -4.5f, 0.5f + i * 1.1f, -3.5f), Vector3f(0.5f),
                    Material(baseColor = Vector4f(0.3f, 0.5f, 0.85f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f))))
            }
            // Capsules only take a uniform scale; sphere.obj has radius 0.7.
            add(mesh("[Physics] Ball", EngineDefaults.Models.SPHERE, at("physics", 2f, 6f, 0f), Vector3f(0.5f))
                .addComponent(RigidBody3D(2f)).addComponent(CapsuleCollider3D(0.7f, 0.01f)))
            // A convex hull given by its points (here the unit cube's corners, scaled with the transform like a box).
            val corners = listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z -> Vector3f(x, y, z) } } }
            add(mesh(CUSTOM_HULL, EngineDefaults.Models.CUBE, at("physics", -4f, 3f, 1f), Vector3f(0.4f),
                Material(baseColor = Vector4f(0.4f, 0.7f, 0.9f, 1f)))
                .addComponent(RigidBody3D(1f)).addComponent(CustomCollider3D(corners)))
            // Click-through: the viewport never selects it, so it cannot get in the way of the crate behind it.
            add(mesh(NON_PICKABLE, EngineDefaults.Models.CUBE, at("physics", 2f, 0.9f, 3.2f), Vector3f(0.9f, 0.9f, 0.02f),
                Material(baseColor = Vector4f(0.7f, 0.9f, 1f, 0.25f), alphaMode = AlphaMode.BLEND), castShadow = false)
                .addComponent(NonPickable()))
            add(prefabs.spawn(PrefabType.CRATE, at("physics", 2f, 0f, 2f)).labelled("Physics"))
            add(prefabs.spawn(PrefabType.BARREL, at("physics", -2f, 0f, -2f)).labelled("Physics"))
            add(mesh(DESTRUCTIBLE, EngineDefaults.Models.CUBE, at("physics", 0.5f, 0.4f, -2.5f), Vector3f(0.4f),
                Material(baseColor = Vector4f(0.65f, 0.45f, 0.25f, 1f)))
                .addComponent(RigidBody3D(10f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, integrity = 50f, impactThreshold = 100f,
                    maxRuntimePieces = 8, breakImpulse = 1.5f, surface = "wood")))
            add(prefabs.spawnAnimatedCharacter(RAGDOLL, at("physics", 4f, 0f, -1.5f), EngineDefaults.Animations.WALKING)
                .addComponent(RagdollComponent(ragdollAfterSeconds = RAGDOLL_AFTER_SECONDS)))
            colliderKinds()
            add(mesh(IMPORTED_MODEL_PAD, EngineDefaults.Models.CUBE, at("physics", 0f, 0.02f, 3.5f), Vector3f(1f, 0.01f, 1.05f),
                Material(baseColor = Vector4f(0.9f, 0.8f, 0.2f, 1f)), castShadow = false))
            add(mesh(IMPORTED_MODEL_BALL, EngineDefaults.Models.SPHERE, at("physics", 0f, 2.5f, 3.2f), Vector3f(0.3f),
                Material(baseColor = Vector4f(0.9f, 0.8f, 0.2f, 1f)))
                .addComponent(RigidBody3D(1f)).addComponent(CapsuleCollider3D(0.7f, 0.01f)))
        }

        /** The same bank with a compound-hull collider and with a static triangle-mesh one, a ball rolling down each. */
        private fun colliderKinds() {
            add(prefabs.spawn(PrefabType.BANK, at("physics", -4f, 0f, 3.5f)).apply { name = "[Physics] Compound hull bank" })
            val meshCollider = meshColliderFromTriangles(PrefabCatalog.shape(PrefabType.BANK)!!.mesh.triangles())
            add(prefabs.spawn(PrefabType.BANK, at("physics", 4f, 0f, 3.5f)).apply {
                name = "[Physics] Triangle mesh bank"
                components.removeAll { it is Collider3D }
            }.addComponent(meshCollider))
            listOf("hull" to -4f, "mesh" to 4f).forEach { (kind, x) ->
                add(mesh("[Physics] Ball on $kind bank", EngineDefaults.Models.SPHERE, at("physics", x, 2.5f, 3.2f), Vector3f(0.3f),
                    Material(baseColor = Vector4f(0.3f, 0.6f, 0.9f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(CapsuleCollider3D(0.7f, 0.01f)))
            }
        }

        private fun joints() {
            val red = Material(baseColor = Vector4f(0.9f, 0.3f, 0.2f, 1f))
            // Hinge anchored to the world, released 45 degrees off vertical so it swings.
            val hingePivot = at("joints", 3f, 4.5f, 0f)
            add(mesh("[Joints] HingePendulum", EngineDefaults.Models.CUBE, Vector3f(hingePivot).add(1.06f, -1.06f, 0f),
                Vector3f(0.15f, 1.5f, 0.15f), red, rotation = Vector3f(0f, 0f, 45f))
                .addComponent(RigidBody3D(2f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.HINGE, anchor = Vector3f(0f, 1.5f, 0f), connectedAnchor = hingePivot,
                    axis = Vector3f(0f, 0f, 1f), connectedAxis = Vector3f(0f, 0f, 1f), limitMin = -1.2f, limitMax = 1.2f,
                )))
            // Cone-twist anchored to the world, released 40 degrees off vertical around X.
            val conePivot = at("joints", -3f, 4.5f, 0f)
            add(mesh("[Joints] ConeTwistLamp", EngineDefaults.Models.CUBE, Vector3f(conePivot).add(0f, -0.766f, -0.643f),
                Vector3f(0.25f, 1f, 0.25f), Material(baseColor = Vector4f(0.3f, 0.6f, 0.9f, 1f)), rotation = Vector3f(40f, 0f, 0f))
                .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.CONE_TWIST, anchor = Vector3f(0f, 1f, 0f), connectedAnchor = conePivot,
                    swingSpan1 = 0.9f, swingSpan2 = 0.9f, twistSpan = 0.3f,
                )))
            // Slider anchored to the world along Y: the block drops 2 m along its rail and stops at the lower limit.
            val sliderStart = at("joints", 0f, 3.5f, 2f)
            add(mesh("[Joints] SliderBlock", EngineDefaults.Models.CUBE, sliderStart, Vector3f(0.4f), red)
                .addComponent(RigidBody3D(3f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.SLIDER, anchor = Vector3f(), connectedAnchor = sliderStart,
                    axis = Vector3f(WORLD_UP), connectedAxis = Vector3f(WORLD_UP), limitMin = -2f, limitMax = 0f,
                )))
        }

        private fun vehicle() {
            // Raycast vehicle tuned as a toy car: 0.9 x 1.6 m, 120 kg, short wheelbase so it turns tightly at low
            // speed. It starts 5 m behind the front barrier and 2 m in front of the back one, so the overlap box of
            // ShowcaseVehicle.kts (I/K drive, J/L steer, N brake) touches neither at rest.
            val car = mesh(VEHICLE_CAR, EngineDefaults.Models.CUBE, at("vehicle", 0f, 0.8f, VEHICLE_START_Z),
                Vector3f(0.45f, 0.15f, VEHICLE_HALF_LENGTH), Material(baseColor = Vector4f(0.2f, 0.4f, 0.9f, 1f)))
                .addComponent(RigidBody3D(120f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(toyCar())
            if (assets.isNotBlank()) car.addComponent(ScriptComponent(assets + "Scripts/" + VEHICLE_SCRIPT))
            add(car)
            val barrier = Vector4f(0.95f, 0.8f, 0.2f, 1f)
            val half = Vector3f(2.5f, 0.5f, VEHICLE_BARRIER_HALF_DEPTH)
            add(staticBox(VEHICLE_BARRIER_FRONT, at("vehicle", 0f, 0.5f, VEHICLE_BARRIER_Z), half, barrier))
            add(staticBox(VEHICLE_BARRIER_BACK, at("vehicle", 0f, 0.5f, -VEHICLE_BARRIER_Z), half, barrier))
        }

        /**
         * Wheels at the chassis corners on 20 cm of suspension travel, all four driven, the front pair steering. The
         * drivetrain (PHY-19c) is scaled down to the 120 kg toy: a 25 N·m engine with a light flywheel, a quick
         * clutch, light wheels and small brakes, so it reaches a few metres per second within a second and stops
         * within one.
         */
        private fun toyCar() = VehicleComponent(
            wheels = mutableListOf(
                toyWheel(Vector3f(-0.4f, -0.1f, 0.55f), front = true),
                toyWheel(Vector3f(0.4f, -0.1f, 0.55f), front = true),
                toyWheel(Vector3f(-0.4f, -0.1f, -0.55f), front = false),
                toyWheel(Vector3f(0.4f, -0.1f, -0.55f), front = false),
            ),
            engine = VehicleEngine(maxTorque = 25f, inertia = 0.02f),
            transmission = VehicleTransmission(clutchReleaseTime = 0.1f, switchTime = 0.2f, switchLatency = 0.3f),
            antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 300f), VehicleAntiRollBar(2, 3, 300f)),
            maxSteerAngle = 0.6f,
        )

        private fun toyWheel(offset: Vector3f, front: Boolean) = WheelConfig(
            offset, radius = 0.2f, steerable = front, driven = true, width = 0.1f, inertia = 0.05f,
            maxBrakeTorque = 60f, maxHandBrakeTorque = if (front) 0f else 120f,
            suspensionMinLength = 0.1f, suspensionMaxLength = 0.3f, suspensionFrequency = 2f,
        )

        private fun audio() {
            // The bundled MP3 as a positional source: streamed (music bus) and downmixed to mono so it pans; it gets
            // louder from maxDistance (25 m, where attenuation stops) down to minDistance (1 m) as the camera approaches.
            // No Doppler: music must not change pitch when the camera glides to an area.
            add(mesh("[Audio] Emitter3D", EngineDefaults.Models.SPHERE, at("audio", 0f, 1f, 0f), Vector3f(0.6f),
                Material(emissiveFactor = Vector3f(0.2f, 0.8f, 0.8f)))
                .addComponent(AudioComponent(
                    EngineDefaults.Sounds.MUSIC, is3D = true, loops = true, volume = 0.6f, bus = BusId.MUSIC,
                    maxDistance = 25f, dopplerFactor = 0f, playOnAwake = true,
                )))
            // Reverb zone: while the camera (the listener) is inside the 4 m sphere, the music gets a cave reverb.
            add(node(REVERB_ZONE, at("audio", 0f, 1f, 0f)).addComponent(ReverbZone(preset = ReverbPreset.CAVE, radius = 4f)))
        }

        /** A plain input context held while the scene plays (the project defines no context of this id). */
        private fun input() {
            add(node(INPUT_CONTEXT, at("audio", 0f, 0f, 0f)).addComponent(InputContextComponent(contextId = "showcase")))
        }

        private fun prefabLibrary() {
            // Nine per row, 3.1 m apart (the widest piece, the quarter pipe, is 3 m), centred in the area.
            PREFAB_PIECES.forEachIndexed { i, type ->
                val row = i / 9
                val col = i % 9
                val material = if (type == PrefabType.RAIL || type == PrefabType.HANDRAIL || type == PrefabType.KINKED_RAIL) null
                    else listOf(MaterialType.CONCRETE, MaterialType.WOOD_BROWN, MaterialType.WOOD_LIGHT)[i % 3]
                add(prefabs.spawn(type, at("prefabs", -12.4f + col * 3.1f, 0f, -2f + row * 4f), material).labelled("Prefabs"))
            }
            prefabInstance()
        }

        /**
         * An instance of a project `.prefab` (a grey crate) that overrides its name, colour and place. Select it:
         * the inspector lists the three overrides; Revert on the material turns it grey again, Ctrl+Z brings the orange back.
         * Without a project folder (tests) the prefab file is not written.
         */
        private fun prefabInstance() {
            val serializer = Serializer()
            val service = PrefabService(serializer)
            val asset = service.createAsset(PREFAB_ID, mesh("Crate", EngineDefaults.Models.CUBE, Vector3f(0f, PREFAB_HALF, 0f),
                Vector3f(PREFAB_HALF), Material(baseColor = Vector4f(0.55f, 0.55f, 0.55f, 1f))))
            if (assets.isNotBlank() && File(assets).isDirectory) PrefabStore(serializer).save(asset, File(assets, PREFAB_FILE))
            val instance = service.instantiate(asset)
            instance.name = PREFAB_INSTANCE
            instance.getComponent<Transform>()!!.translation.set(at("prefabs", 12.4f, PREFAB_HALF, 2f))
            instance.getComponent<RenderComponent>()!!.material!!.baseColor.set(PREFAB_OVERRIDE_COLOR)
            service.captureOverrides(instance, asset)
            add(instance)
        }

        private fun netcode() {
            // A server and two clients in-process with simulated latency, running the kinematic skater
            // step. Green ghost = server, blue = the owner's prediction (just ahead of the ghost: its newest inputs are still in
            // flight), orange = what other players see (interpolated, behind).
            val half = Vector3f(0.2f, VIEW_HALF_HEIGHT, 0.4f)
            add(mesh(NETCODE_SERVER, EngineDefaults.Models.CUBE, at("netcode", 0f, VIEW_HALF_HEIGHT, 0f), Vector3f(half).mul(1.25f),
                Material(baseColor = Vector4f(0.2f, 0.9f, 0.3f, 0.35f), alphaMode = AlphaMode.BLEND), castShadow = false))
            add(mesh(NETCODE_PREDICTED, EngineDefaults.Models.CUBE, at("netcode", 0f, VIEW_HALF_HEIGHT, 0f), half,
                Material(baseColor = Vector4f(0.2f, 0.45f, 1f, 1f))))
            add(mesh(NETCODE_INTERPOLATED, EngineDefaults.Models.CUBE, at("netcode", 0f, VIEW_HALF_HEIGHT, 0f), half,
                Material(baseColor = Vector4f(1f, 0.55f, 0.15f, 1f))))
            add(node("[Netcode] Session", at("netcode", 0f, VIEW_HALF_HEIGHT, 0f)).addComponent(LoopbackPredictionComponent(
                modelId = SKATER_PREDICTION_MODEL_ID, latencyMs = NETCODE_LATENCY_MS,
                serverView = NETCODE_SERVER, predictedView = NETCODE_PREDICTED, interpolatedView = NETCODE_INTERPOLATED,
            )))
            add(node(NETCODE_REPLICATED, at("netcode", 1.2f, VIEW_HALF_HEIGHT, 0f))
                .addComponent(NetworkIdentity(prefabId = NETCODE_PREFAB_ID))
                .addComponent(NetState()))
        }

        private fun animation() {
            add(prefabs.spawnAnimatedCharacter("[Animation] Character", at("animation", 0f, 0f, 0f), EngineDefaults.Animations.WALKING).apply {
                // A child pinned to the HEAD socket follows the head through the walk cycle.
                addChild(mesh(ATTACHED, EngineDefaults.Models.SPHERE, Vector3f(), Vector3f(0.05f), Material(baseColor = Vector4f(0.9f, 0.2f, 0.2f, 1f)))
                    .addComponent(BoneAttachment("HEAD", offset = Vector3f(0f, 0.2f, 0f))))
            })
            // The walking clip drives the legs; the skater controller (default state: idle) only the upper body.
            add(prefabs.spawnAnimatedCharacter(
                "[Animation] Upper-body mask", at("animation", 1.5f, 0f, 0f), EngineDefaults.Animations.WALKING, Skater.DEFAULT_ANIMATIONS,
            ).apply {
                getComponent<Animator>()?.apply {
                    controllerPath = Skater.CONTROLLER_PATH
                    mask = AnimatorMaskDef(MaskPreset.UPPER_BODY)
                }
            })
            add(prefabs.spawnAnimatedCharacter(
                BLEND_CHARACTER, at("animation", -1.5f, 0f, 0f), EngineDefaults.Animations.WALKING, listOf(EngineDefaults.Animations.RUNNING),
            ).apply { getComponent<Animator>()?.controllerPath = assets + "Animations/" + BLEND_CONTROLLER })
            add(prefabs.spawnAnimatedCharacter(LOD_CHARACTER, at("animation", 3f, 0f, 0f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.lod = LOD_DEMO
            })
            ikExample()
            walker()
            stairs()
        }

        /**
         * GPL-54 (ANI-33 §4.5): a flight of stairs with foot IK (debug lines on). One character stands across two treads,
         * so its pelvis drop is capped by `maxHipDrop`; one walks in place up the flight, so its swinging foot looks
         * ahead to the next tread (cyan line) and rises before it gets there.
         */
        private fun stairs() {
            val start = at("animation", STAIRS_START_X, 0f, STAIRS_Z)
            val color = Vector4f(0.6f, 0.55f, 0.5f, 1f)
            (0 until STAIRS_STEPS).forEach { i ->
                val h = (i + 1) * STAIRS_RISER
                // The last tread is the landing at the top, longer than the others.
                val depth = if (i == STAIRS_STEPS - 1) STAIRS_LANDING else STAIRS_TREAD
                add(staticBox("$STAIRS_STEP_PREFIX${i + 1}", Vector3f(start).add(i * STAIRS_TREAD + depth / 2f, h / 2f, 0f),
                    Vector3f(depth / 2f, h / 2f, STAIRS_WIDTH / 2f), color))
            }
            // Facing +Z, its legs are spread along X: the left foot on the second tread, the right one on the first.
            add(prefabs.spawnAnimatedCharacter(STAIRS_STANDING, Vector3f(start).add(STAIRS_TREAD, 2 * STAIRS_RISER, STAIRS_WIDTH / 4f), EngineDefaults.Animations.IDLE_0).apply {
                addComponent(FootIkComponent(debugDraw = true))
            })
            add(prefabs.spawnAnimatedCharacter(STAIRS_WALKING, Vector3f(start).add(STAIRS_TREAD / 2f, STAIRS_RISER, -STAIRS_WIDTH / 4f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Transform>()?.rotation?.y = 90f
                addComponent(FootIkComponent(debugDraw = true))
            })
        }

        private fun walker() {
            // ANI-51: and the traversal states' clips (their names hold the state names TraversalComponent asks for).
            val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE) +
                MixamoParkourClips.SPECS.filter { it.state != null }.map(MixamoParkourClips::reference)
            add(prefabs.spawnAnimatedCharacter(WALKER, at("animation", WALKER_X, 0.05f, WALKER_Z), EngineDefaults.Animations.WALKING, clips).apply {
                // The move places the body (kinematic): the clips' own hips movement is pinned so it does not add to it.
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                // TLG-44 (PHY-19 §5.5): a character body, not a rigid body: steps, slopes and crouching come from the
                // physics backend (Jolt's CharacterVirtual, a capsule that does not tip over on Bullet and Simple).
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = WALKER_HEIGHT - 2f * WALKER_RADIUS, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.NONE))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
                addComponent(CharacterAnimationComponent())
                addComponent(TraversalComponent())
            })
            vaultBox()
            ledgeWall()
            climbingCourse()
        }

        /** GPL-61: [STEP_BOX], [CLIMB_WALL] and [LADDER] behind the Walker, their faces at [COURSE_FACE_Z]. */
        private fun climbingCourse() {
            fun local(v: Vector3f) = at("animation", v.x, v.y, v.z)
            add(staticBox(STEP_BOX, local(STEP_CENTER), STEP_HALF, Vector4f(0.6f, 0.6f, 0.55f, 1f)))
            add(staticBox(CLIMB_WALL, local(CLIMB_WALL_CENTER), CLIMB_WALL_HALF, Vector4f(0.55f, 0.4f, 0.3f, 1f)).addComponent(ClimbableComponent(ClimbKind.WALL)))
            add(staticBox(LADDER_PLATFORM, local(LADDER_PLATFORM_CENTER), LADDER_PLATFORM_HALF, Vector4f(0.45f, 0.45f, 0.5f, 1f)))
            add(staticBox(LADDER, local(LADDER_CENTER), LADDER_HALF, Vector4f(0.8f, 0.65f, 0.2f, 1f)).addComponent(ClimbableComponent(ClimbKind.LADDER)))
        }

        /**
         * GPL-55 (ANI-33 §7 i5): a waist-high box on the Walker's line, [VAULT_BOX_DISTANCE] m ahead of it toward -Z, to
         * vault by jumping near it or running into it (Auto Vault).
         */
        private fun vaultBox() {
            val center = at("animation", WALKER_X, VAULT_BOX_HALF.y, WALKER_Z - VAULT_BOX_DISTANCE - VAULT_BOX_HALF.z)
            add(staticBox(VAULT_BOX, center, Vector3f(VAULT_BOX_HALF), Vector4f(0.75f, 0.45f, 0.2f, 1f)))
        }

        /**
         * GPL-56 (ANI-33 §7 i6): a 2 m wall [LEDGE_WALL_DISTANCE] m to the Walker's left (toward -X), 3 m long and 0.8 m
         * deep: jump near its face to grab the top edge, shimmy along it to either end, climb onto it or drop.
         */
        private fun ledgeWall() {
            val center = at("animation", WALKER_X - LEDGE_WALL_DISTANCE - LEDGE_WALL_HALF.x, LEDGE_WALL_HALF.y, LEDGE_WALL_Z)
            add(staticBox(LEDGE_WALL, center, Vector3f(LEDGE_WALL_HALF), Vector4f(0.35f, 0.55f, 0.7f, 1f)))
        }

        // An IkSetup with three chains (two feet, one look-at), so its chains editor is easy to find in the inspector.
        private fun ikExample() {
            val base = at("animation", 0f, 0f, 2.5f)
            add(prefabs.spawnAnimatedCharacter(IK_CHARACTER, base, EngineDefaults.Animations.WALKING).apply {
                addComponent(IkSetup(mutableListOf(
                    IkChainDef("Left foot", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT), target = IK_TARGET_LEFT),
                    IkChainDef("Right foot", IkChainKind.LIMB, listOf(HumanoidBone.RIGHT_UPPER_LEG, HumanoidBone.RIGHT_LOWER_LEG, HumanoidBone.RIGHT_FOOT), target = IK_TARGET_RIGHT),
                    IkChainDef("Look", IkChainKind.LOOK, listOf(HumanoidBone.HEAD), target = IK_TARGET_LOOK),
                )))
            })
            add(node(IK_TARGET_LEFT, Vector3f(base).add(-0.2f, 0.15f, 0.3f)).addComponent(IkTarget("Left foot")))
            add(node(IK_TARGET_RIGHT, Vector3f(base).add(0.2f, 0.05f, 0.1f)).addComponent(IkTarget("Right foot")))
            add(node(IK_TARGET_LOOK, Vector3f(base).add(1f, 1.6f, 1f)).addComponent(IkTarget("Look")))
            add(prefabs.spawnAnimatedCharacter(IK_PRESET_CHARACTER, at("animation", 1.8f, 0f, 2.5f), EngineDefaults.Animations.WALKING).apply {
                addComponent(IkSetup())
            })
            ikCurveExample()
            rootMotionExample()
            warpExample()
            parkourExample()
            parkourStateExample()
            swimClipExample()
            hipsChainExample()
        }

        /**
         * A clip reference for [source] (an engine `.skanim`): copied into the project's `Assets/Animations/` as [file]
         * when there is a project, so the Animation editor opens and saves it there; else the engine file itself.
         * Scene generation loads no asset (GPL-37): the Animator loads the clip when the scene opens.
         */
        private fun projectClip(source: String, file: String): Animation {
            val dir = assets.takeIf { it.isNotBlank() && File(it).isDirectory }?.let { File(it, "Animations") }
            val text = EngineDefaultResolver().resolve(source)?.takeIf { it.isFile }?.readText()
            val path = if (text != null && dir != null && (dir.isDirectory || dir.mkdirs())) {
                File(dir, file).writeText(text)
                assets + "Animations/" + file
            } else source
            return Animation(file.substringBeforeLast('.'), emptyList(), 0f, path)
        }

        /** Plays [clip] alone. */
        private fun Animator.playOnly(clip: Animation) {
            animations.clear()
            animations += clip
            currentAnimation = clip
        }

        // ANI-51: each traversal state's Mixamo clip, playing in place (root pinned), in a row from x 0 to 3.2.
        private fun parkourStateExample() {
            MixamoParkourClips.SPECS.filter { it.state in PARKOUR_STATE_ROW }.forEachIndexed { i, spec ->
                add(prefabs.spawnAnimatedCharacter(PARKOUR_STATE_PREFIX + spec.state, at("animation", 0.8f * i, 0f, PARKOUR_STATE_Z), EngineDefaults.Animations.IDLE_0).apply {
                    getComponent<Animator>()?.let { animator ->
                        animator.playOnly(Animation(MixamoParkourClips.clipName(spec), emptyList(), 0f, MixamoParkourClips.reference(spec)))
                        animator.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                    }
                })
            }
        }

        // ANI-52: the Mixamo swim clips (GPL-29), played in place on dry ground (the swim states come with GPL-29); the
        // dive-in's run and arc are pinned.
        private fun swimClipExample() {
            MixamoSwimClips.SPECS.forEachIndexed { i, spec ->
                val name = MixamoParkourClips.clipName(spec)
                add(prefabs.spawnAnimatedCharacter(SWIM_CLIP_PREFIX + name, at("animation", SWIM_CLIP_X + 0.8f * i, 0f, PARKOUR_STATE_Z), EngineDefaults.Animations.IDLE_0).apply {
                    getComponent<Animator>()?.let { animator ->
                        animator.playOnly(Animation(name, emptyList(), 0f, MixamoParkourClips.reference(spec)))
                        animator.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                    }
                })
            }
        }

        // ANI-48: the CC0 parkour clips (Quaternius), retargeted onto James, playing in place: two rows of three right of
        // the stairs (ANI-50: the first row stood on them).
        private fun parkourExample() {
            ParkourClips.SPECS.forEachIndexed { i, spec ->
                val name = PARKOUR_PREFIX + spec.source
                add(prefabs.spawnAnimatedCharacter(name, at("animation", 0.6f + 1.2f * (i % 3), 0f, -1.6f - 1.6f * (i / 3)), EngineDefaults.Animations.IDLE_0).apply {
                    getComponent<Animator>()?.playOnly(Animation(spec.file.substringBeforeLast('.'), emptyList(), 0f, ParkourClips.reference(spec)))
                })
            }
        }

        // ANI-47: a warp window bends the walk's first step onto a marker.
        private fun warpExample() {
            val base = at("animation", 9f, 0f, 2.5f)
            add(prefabs.spawnAnimatedCharacter(WARP_CHARACTER, base, EngineDefaults.Animations.WALKING).apply {
                val animator = getComponent<Animator>() ?: return@apply
                animator.rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
                animator.playOnly(projectClip(WARP_CLIP_SOURCE, WARP_CLIP))
            })
            val marker = Vector3f(base).add(WARP_LANDING.x, 0f, WARP_LANDING.z).add(WARP_TARGET_SHIFT)
            add(node(WARP_TARGET, marker).addComponent(WarpTarget(WARP_WINDOW, WARP_CHARACTER)).apply {
                getComponent<Transform>()?.rotation?.y = WARP_TARGET_TURN
            })
        }

        // ANI-46: the HIPS and CHAIN IK kinds.
        private fun hipsChainExample() {
            val base = at("animation", 10.8f, 0f, 2.5f)
            add(prefabs.spawnAnimatedCharacter(HIPS_CHAIN_CHARACTER, base, EngineDefaults.Animations.IDLE_0).apply {
                addComponent(IkSetup(mutableListOf(
                    IkChainDef(HIPS_CHAIN, IkChainKind.HIPS, listOf(HumanoidBone.HIPS), target = HIPS_TARGET, maxReach = 0.4f),
                    IkChainDef(LEAN_CHAIN, IkChainKind.CHAIN, listOf(HumanoidBone.SPINE, HumanoidBone.NECK), target = LEAN_TARGET),
                )))
            })
            add(node(HIPS_TARGET, Vector3f(base).add(0f, 0.85f, -0.25f)).addComponent(IkTarget(HIPS_CHAIN)))
            add(node(LEAN_TARGET, Vector3f(base).add(0f, 1.2f, 0.5f)).addComponent(IkTarget(LEAN_CHAIN)))
        }

        // ANI-45: root motion, kept for gameplay (on the spot) and applied to the object (walks forward).
        private fun rootMotionExample() {
            add(prefabs.spawnAnimatedCharacter(ROOT_MOTION_IN_PLACE, at("animation", 5.4f, 0f, 2.5f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true)
            })
            add(prefabs.spawnAnimatedCharacter(ROOT_MOTION_APPLIED, at("animation", 7.2f, 0f, 2.5f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
            })
        }

        // ANI-32: the walk clip plays an IK weight curve, so the foot IK only holds for part of the step.
        private fun ikCurveExample() {
            val base = at("animation", 3.6f, 0f, 2.5f)
            add(prefabs.spawnAnimatedCharacter(IK_CURVE_CHARACTER, base, EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.playOnly(projectClip(IK_CURVE_CLIP_SOURCE, IK_CURVE_CLIP))
                addComponent(IkSetup(mutableListOf(
                    IkChainDef(IK_CURVE_CHAIN, IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT), target = IK_CURVE_TARGET),
                )))
            })
            add(node(IK_CURVE_TARGET, Vector3f(base).add(-0.2f, 0.35f, 0.35f)).addComponent(IkTarget(IK_CURVE_CHAIN)))
        }

        private fun fog() {
            // Posts receding along the right edge of the floor (about 4 m to 34 m from the Fog focus view), so each
            // fog curve (Cycle fog button in Play, or the scene's EnvironmentComponent) is easy to compare.
            (0 until 8).forEach { i ->
                add(mesh("[Fog] Post_$i", EngineDefaults.Models.CUBE, Vector3f(29f, 1.5f, 17f - i * 5f), Vector3f(0.3f, 1.5f, 0.3f),
                    Material(baseColor = Vector4f(0.85f, 0.35f, 0.2f, 1f))))
            }
            add(mesh("[Fog] Tower", EngineDefaults.Models.CUBE, at("fog", 0f, 4f, 0f), Vector3f(0.5f, 4f, 0.5f)))
        }

        /**
         * A raised pool of calm, wind-driven water with steps up its -X wall and down into
         * the water, and props that float at their density: three crates, a beach ball and a log. Masses are density x
         * collider volume, so `BuoyancySystem` floats each one at its own height.
         */
        private fun nature() {
            val center = at("nature", POOL_CENTER_X, 0f, 0f)
            fun local(x: Float, y: Float, z: Float) = Vector3f(center).add(x, y, z)
            val hx = POOL_SIZE_X / 2f
            val hz = POOL_SIZE_Z / 2f
            val wallTop = POOL_DEPTH + POOL_RIM
            val tile = Vector4f(0.85f, 0.88f, 0.9f, 1f)
            add(node(NATURE_GRASS, at("nature", 0f, 0f, NATURE_GRASS_Z))
                .addComponent(FoliageComponent(areaSizeX = NATURE_GRASS_SIZE_X, areaSizeZ = NATURE_GRASS_SIZE_Z)))
            add(node(POOL, local(0f, POOL_DEPTH, 0f)).addComponent(WaterComponent(
                sizeX = POOL_SIZE_X, sizeZ = POOL_SIZE_Z, depth = POOL_DEPTH, waves = WaterPreset.CALM_POOL.waves(),
                windDrivenWaves = true, material = WaterMaterials.POOL,
                ambienceClip = WaterAudio.DEFAULT_AMBIENCE, ambienceVolume = WaterAudioConfig().ambienceVolume,
                splashClips = WaterAudio.DEFAULT_SPLASHES,
            )))
            // Walls: the long ones run past the ends to close the corners.
            val w = POOL_WALL / 2f
            listOf(-1f, 1f).forEach { side ->
                val end = if (side < 0) "West" else "East"
                val edge = if (side < 0) "North" else "South"
                add(staticBox("[Nature] Wall$end", local(side * (hx + w), wallTop / 2f, 0f), Vector3f(w, wallTop / 2f, hz), tile))
                add(staticBox("[Nature] Wall$edge", local(0f, wallTop / 2f, side * (hz + w)), Vector3f(hx + POOL_WALL, wallTop / 2f, w), tile))
            }
            // Steps: three up the outside of the west wall to its rim, three down inside it into the water (shore foam).
            // Each is a solid block from the floor up; the higher ones are shorter and sit against the wall.
            (1..3).forEach { k ->
                val top = k * STEP_RISE
                val run = (4 - k) * STEP_RUN
                add(staticBox("[Nature] StepOut_$k", local(-hx - POOL_WALL - run / 2f, top / 2f, 0f), Vector3f(run / 2f, top / 2f, STEP_HALF_WIDTH), tile))
                add(staticBox("[Nature] StepIn_$k", local(-hx + run / 2f, top / 2f, 0f), Vector3f(run / 2f, top / 2f, STEP_HALF_WIDTH), tile))
            }
            // Floating props, dropped from just above the open water (east of the inner steps).
            val drop = POOL_DEPTH + 0.7f
            CRATE_DENSITIES.forEachIndexed { i, (suffix, density) ->
                val volume = (2f * CRATE_HALF).let { it * it * it }
                val shade = 0.75f - i * 0.2f
                add(mesh(crateName(suffix), EngineDefaults.Models.CUBE, local(-1.5f + i * 2f, drop, -1.5f), Vector3f(CRATE_HALF),
                    Material(baseColor = Vector4f(shade, shade * 0.7f, shade * 0.4f, 1f)))
                    .addComponent(RigidBody3D(density * volume)).addComponent(BoxCollider3D(Vector3f(1f))))
            }
            val ballRadius = SPHERE_MODEL_RADIUS * BALL_SCALE
            add(mesh(BALL, EngineDefaults.Models.SPHERE, local(-0.5f, drop, 1.3f), Vector3f(BALL_SCALE),
                Material(baseColor = Vector4f(0.95f, 0.3f, 0.25f, 1f), roughnessFactor = 0.4f))
                .addComponent(RigidBody3D(BALL_DENSITY * (4f / 3f * PI.toFloat() * ballRadius * ballRadius * ballRadius)))
                .addComponent(CapsuleCollider3D(SPHERE_MODEL_RADIUS, 0.01f)))
            // The cylinder stands on Y; rolled 90 degrees about Z it floats lengthwise along X.
            val logRadius = LOG_SCALE.x
            val logLength = CYLINDER_MODEL_HEIGHT * LOG_SCALE.y
            add(mesh(LOG, EngineDefaults.Models.CYLINDER, local(2.5f, drop, 1.3f), Vector3f(LOG_SCALE),
                Material(baseColor = Vector4f(0.45f, 0.3f, 0.18f, 1f), roughnessFactor = 0.9f), rotation = Vector3f(0f, 0f, 90f))
                .addComponent(RigidBody3D(LOG_DENSITY * PI.toFloat() * logRadius * logRadius * logLength))
                .addComponent(CylinderCollider3D(1f, CYLINDER_MODEL_HEIGHT, axis = 1)))
        }

        /** A plinth on the City pad and, when the template generated one, the city on top of it at [CITY_SCALE]. */
        private fun cityArea() {
            val area = AREAS.first { it.key == "city" }
            add(staticBox(CITY_PLINTH, at("city", 0f, CITY_PLINTH_HEIGHT / 2f, 0f),
                Vector3f(area.size.x - 0.1f, CITY_PLINTH_HEIGHT / 2f, area.size.z - 0.1f), Vector4f(0.25f, 0.25f, 0.27f, 1f)))
            val generated = city ?: return
            generated.root.name = CITY
            val transform = generated.root.getComponent<Transform>() ?: Transform().also { generated.root.addComponent(it) }
            transform.translation.set(at("city", 0f, CITY_Y, 0f))
            transform.scale.set(CITY_SCALE)
            add(generated.root)
        }

        private fun terrainArea() {
            add(node(TERRAIN, at("terrain", 0f, TERRAIN_LIFT, 0f)).addComponent(terrain()))
            // Off centre so it rolls down the mound after landing; sphere.obj has radius 0.7 (0.3 m ball).
            add(mesh(TERRAIN_BALL, EngineDefaults.Models.SPHERE, at("terrain", 0.6f, TERRAIN_HEIGHT + 3f, 0.4f), Vector3f(0.43f),
                Material(baseColor = Vector4f(0.9f, 0.85f, 0.2f, 1f)))
                .addComponent(RigidBody3D(1f).apply { linearDamping = TERRAIN_BALL_DAMPING; angularDamping = TERRAIN_BALL_DAMPING })
                .addComponent(CapsuleCollider3D(0.7f, 0.01f))
                .addComponent(StreamingFocus()))
            // Without a project folder (tests) the prefab file is not written; the rule then spawns nothing.
            if (assets.isNotBlank() && File(assets).isDirectory) {
                val serializer = Serializer()
                PrefabStore(serializer).save(PrefabService(serializer).createAsset(TERRAIN_CRATE_PREFAB_ID, terrainCrate()),
                    File(assets, TERRAIN_CRATE_PREFAB_FILE).also { it.parentFile.mkdirs() })
            }
            add(node(CRATE_PICKER, at("terrain", -2.5f, 0f, 2.5f)).addComponent(ScriptComponent(assets + "Scripts/" + PICKER_SCRIPT)))
            add(node(ISLAND, Vector3f(ISLAND_CENTER)).addComponent(island()))
            add(node(OCEAN, Vector3f()).addComponent(ocean()))
            add(prefabs.spawn(PrefabType.KICKER, Vector3f(ISLAND_CENTER).add(ISLAND_PAD_X, ISLAND_PAD_HEIGHT, ISLAND_PAD_Z), MaterialType.WOOD_LIGHT)
                .apply { name = ISLAND_RAMP })
        }

        /** TLG-54: the swim basin (see [SWIM_WATER]). */
        private fun swimArea() {
            val wall = Vector4f(0.55f, 0.6f, 0.62f, 1f)
            val cx = (SWIM_MIN_X + SWIM_MAX_X) / 2f; val cz = (SWIM_MIN_Z + SWIM_MAX_Z) / 2f
            val hx = (SWIM_MAX_X - SWIM_MIN_X) / 2f; val hz = (SWIM_MAX_Z - SWIM_MIN_Z) / 2f
            val bottom = SWIM_BOTTOM
            val wallHalfY = (-bottom + SWIM_SLAB) / 2f; val wallY = bottom - SWIM_SLAB + wallHalfY
            add(staticBox(SWIM_FLOOR, Vector3f(cx, bottom - SWIM_SLAB / 2f, cz), Vector3f(hx + SWIM_WALL, SWIM_SLAB / 2f, hz + SWIM_WALL),
                Vector4f(0.75f, 0.85f, 0.88f, 1f)))
            add(staticBox("[Swim] West wall", Vector3f(SWIM_MIN_X - SWIM_WALL / 2f, wallY, cz), Vector3f(SWIM_WALL / 2f, wallHalfY, hz + SWIM_WALL), wall))
            // The north and south walls stop at the floor's edge, so their tops are not coplanar with the floor's.
            add(staticBox("[Swim] North wall", Vector3f(cx - SWIM_WALL / 2f, wallY, SWIM_MIN_Z - SWIM_WALL / 2f), Vector3f(hx + SWIM_WALL / 2f, wallHalfY, SWIM_WALL / 2f), wall))
            add(staticBox("[Swim] South wall", Vector3f(cx - SWIM_WALL / 2f, wallY, SWIM_MAX_Z + SWIM_WALL / 2f), Vector3f(hx + SWIM_WALL / 2f, wallHalfY, SWIM_WALL / 2f), wall))
            // Under the floor's edge, from the basin's floor up to the floor's bottom: the edge face goes straight down.
            val floorBottom = FLOOR_CENTER.y - FLOOR_HALF.y
            val edgeHalfY = (floorBottom - bottom + SWIM_SLAB) / 2f
            add(staticBox(SWIM_EDGE_WALL, Vector3f(SWIM_MAX_X + SWIM_WALL / 2f, bottom - SWIM_SLAB + edgeHalfY, cz), Vector3f(SWIM_WALL / 2f, edgeHalfY, hz), wall))
            // The wade-out slope: a 0.5 m plank whose top runs from the basin's floor at the west wall to the floor's top.
            val run = SWIM_MAX_X - SWIM_MIN_X; val rise = -bottom
            val length = kotlin.math.sqrt(run * run + rise * rise)
            val angle = SWIM_SLOPE_DEG; val rad = Math.toRadians(angle.toDouble())
            val plank = 0.25f
            val slopeCenter = Vector3f(cx + plank * kotlin.math.sin(rad).toFloat(), bottom / 2f - plank * kotlin.math.cos(rad).toFloat(), (SWIM_SLOPE_Z_MIN + SWIM_MAX_Z) / 2f)
            add(mesh(SWIM_SLOPE, EngineDefaults.Models.CUBE, slopeCenter, Vector3f(length / 2f, plank, (SWIM_MAX_Z - SWIM_SLOPE_Z_MIN) / 2f),
                Material(baseColor = Vector4f(0.8f, 0.75f, 0.6f, 1f)), castShadow = false, rotation = Vector3f(0f, 0f, angle))
                .addComponent(RigidBody3D(0f, BodyType.Static))
                .addComponent(BoxCollider3D(Vector3f(1f))))
            add(node(SWIM_WATER, Vector3f(cx, SWIM_WATER_LEVEL, cz)).addComponent(WaterComponent(
                sizeX = run, sizeZ = SWIM_MAX_Z - SWIM_MIN_Z, depth = SWIM_DEPTH, waves = WaterPreset.CALM_POOL.waves(),
                windDrivenWaves = true, material = WaterMaterials.POOL, cutsOcean = true,
            )))
        }

        /** TLG-46: the Destruction corner (see [DESTRUCTION_CRATE_WEAK]). */
        private fun destructionArea() {
            val block = assets + DESTRUCTION_BLOCK_FILE
            fun shatter(integrity: Float, threshold: Float, surface: String, pieces: Int = 12) = DestructibleComponent(
                mode = DestructionMode.SHATTER, fractureSource = FractureSource.RUNTIME, integrity = integrity,
                impactThreshold = threshold, maxRuntimePieces = pieces, breakImpulse = 1.5f, surface = surface)
            val wood = listOf(Vector4f(0.85f, 0.7f, 0.45f, 1f), Vector4f(0.6f, 0.42f, 0.25f, 1f), Vector4f(0.38f, 0.25f, 0.15f, 1f))
            DESTRUCTION_CRATE_STRENGTHS.forEachIndexed { i, (name, strength) ->
                add(mesh(name, block, at("destruction", -3f + 1.2f * i, CRATE_DROP_HEIGHT + DESTRUCTION_CRATE_HALF, 3f),
                    Vector3f(DESTRUCTION_CRATE_HALF), Material(name = "wood", baseColor = wood[i], roughnessFactor = 0.85f))
                    .addComponent(RigidBody3D(DESTRUCTION_CRATE_MASS)).addComponent(BoxCollider3D(Vector3f(1f)))
                    .addComponent(shatter(strength.first, strength.second, "crate")))
            }
            add(prefabs.spawn(PrefabType.BARREL, at("destruction", 1.8f, CYLINDER_MODEL_HEIGHT * 0.3f / 2f, 3f)).apply {
                name = DESTRUCTION_BARREL
                getComponent<RenderComponent>()?.material?.baseColor?.set(0.8f, 0.15f, 0.1f, 1f)
                // PHY-56: it goes off when it breaks; the strong crate, 2.4 m away, is pushed and dented, not broken.
                addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 40f, impactThreshold = 100f, surface = "metal",
                    explosionRadius = BARREL_EXPLOSION_RADIUS, explosionDamage = BARREL_EXPLOSION_DAMAGE, explosionImpulse = BARREL_EXPLOSION_IMPULSE))
            })
            add(mesh(DESTRUCTION_GLASS, block, at("destruction", -2.2f, 0.7f, -0.5f), Vector3f(0.8f, 0.7f, 0.03f),
                Material(name = "glass", baseColor = Vector4f(0.65f, 0.85f, 1f, 0.35f), roughnessFactor = 0.05f, alphaMode = AlphaMode.BLEND), castShadow = false)
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(shatter(5f, 10f, "glass", pieces = 16)))
            (0 until DESTRUCTION_FENCE_PANELS).forEach { i ->
                add(mesh("$DESTRUCTION_FENCE_PREFIX${i + 1}", block, at("destruction", 0.6f + 1.3f * i, 0.45f, -0.5f), Vector3f(0.6f, 0.45f, 0.04f),
                    Material(name = "wood", baseColor = Vector4f(0.55f, 0.4f, 0.25f, 1f), roughnessFactor = 0.9f))
                    .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(1f)))
                    .addComponent(shatter(30f, 60f, "wood", pieces = 8)))
            }
            add(staticBox(DESTRUCTION_PLINTH, at("destruction", 0f, DESTRUCTION_PLINTH_HEIGHT / 2f, -3.3f),
                Vector3f(0.5f, DESTRUCTION_PLINTH_HEIGHT / 2f, 0.5f), Vector4f(0.4f, 0.4f, 0.42f, 1f)))
            add(mesh(DESTRUCTION_STATUE, assets + DESTRUCTION_STATUE_FILE, at("destruction", 0f, DESTRUCTION_PLINTH_HEIGHT, -3.3f), Vector3f(1f),
                Material(name = "stone", baseColor = Vector4f(0.78f, 0.76f, 0.7f, 1f), roughnessFactor = 0.8f))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(CylinderCollider3D(0.3f, 1.8f, axis = 1, offset = Vector3f(0f, 0.9f, 0f)))
                .addComponent(shatter(150f, 300f, "stone", pieces = 16)))
            if (assets.isNotBlank() && File(assets).isDirectory) writeDestructionModels(File(assets))
        }

        /** TLG-35: sand, ice and snow terrains, the skate surface lanes, and a skater with a board (see [SURFACES_SKATER]). */
        private fun surfacesArea() {
            val patchZ = SURFACE_FAR_Z + SURFACE_PATCH_SIZE / 2f
            add(node(SAND_PIT, at("surfaces", SAND_PIT_X, SURFACE_LIFT, patchZ))
                .addComponent(surfaceTerrain(SurfaceTypes.SAND.id, 0, SURFACE_PATCH_SIZE)))
            add(node(ICE_PATCH, at("surfaces", ICE_PATCH_X, SURFACE_LIFT, patchZ))
                .addComponent(surfaceTerrain(SurfaceTypes.ICE.id, 3, SURFACE_PATCH_SIZE)))
            add(mesh(ICE_SHEEN, EngineDefaults.Models.CUBE, at("surfaces", ICE_PATCH_X, SURFACE_LIFT + 0.012f, patchZ),
                Vector3f(SURFACE_PATCH_SIZE / 2f, 0.005f, SURFACE_PATCH_SIZE / 2f),
                Material(baseColor = Vector4f(0.6f, 0.85f, 1f, 0.45f), roughnessFactor = 0.05f, alphaMode = AlphaMode.BLEND), castShadow = false))
            add(node(SNOW_SLOPE, at("surfaces", SNOW_SLOPE_X, SURFACE_LIFT, SURFACE_FAR_Z + SNOW_SLOPE_SIZE / 2f)).addComponent(snowSlope()))

            val laneHalfZ = (SURFACE_START_Z - 3f - SURFACE_FAR_Z) / 2f
            val laneZ = SURFACE_FAR_Z + laneHalfZ
            val colors = mapOf(
                SurfaceTypes.CONCRETE.id to Vector4f(0.62f, 0.62f, 0.6f, 1f),
                SurfaceTypes.PARK_CONCRETE.id to Vector4f(0.82f, 0.82f, 0.78f, 1f),
                SurfaceTypes.PLYWOOD.id to Vector4f(0.85f, 0.7f, 0.45f, 1f),
                SurfaceTypes.BRICK.id to Vector4f(0.6f, 0.25f, 0.18f, 1f),
                SurfaceTypes.TILE.id to Vector4f(0.88f, 0.88f, 0.92f, 1f),
                SurfaceTypes.CARPET.id to Vector4f(0.55f, 0.12f, 0.2f, 1f),
            )
            SURFACE_LANES.forEachIndexed { i, surface ->
                val x = SURFACE_LANES_X + (i + 0.5f) * SURFACE_LANE_WIDTH
                add(surfaced(staticBox(surfaceLane(surface), at("surfaces", x, SURFACE_LIFT / 2f, laneZ),
                    Vector3f(SURFACE_LANE_WIDTH / 2f, SURFACE_LIFT / 2f, laneHalfZ), colors.getValue(surface)), surface))
            }
            // Along the park concrete lane's right edge; tagged like the prefab ledges so the board can lock onto it
            val copingX = SURFACE_LANES_X + 2f * SURFACE_LANE_WIDTH - 0.15f
            add(surfaced(staticBox(COPING_LEDGE, at("surfaces", copingX, SURFACE_LIFT + 0.15f, laneZ), Vector3f(0.1f, 0.15f, 2.5f),
                Vector4f(0.55f, 0.58f, 0.62f, 1f)), SurfaceTypes.COPING.id).apply { tag = PrefabsGenerator.GRINDABLE_TAG })

            // The rider: in front of the lanes, facing -Z, the board a metre ahead (within mount range).
            val startX = SURFACE_LANES_X + SURFACE_LANES.size * SURFACE_LANE_WIDTH / 2f
            add(prefabs.spawn(PrefabType.SKATEBOARD, at("surfaces", startX, 0.06f, SURFACE_START_Z - 1f)).apply {
                name = SURFACES_BOARD
                getComponent<Transform>()!!.rotation.y = 180f
            })
            add(prefabs.spawn(PrefabType.SKATER, at("surfaces", startX, 0.15f, SURFACE_START_Z)).apply {
                name = SURFACES_SKATER
                getComponent<Transform>()!!.rotation.y = 180f
                getComponent<InputStateComponent>()!!.source = InputSource.NONE
                getComponent<MountRiderComponent>()!!.mountTargetName = SURFACES_BOARD
                // GPL-28: the skinned jacket over the hoodie, beside the bundled hat and glasses.
                getComponent<EquipmentComponent>()!!.equipped["TORSO"] = ItemStack(SkateItems.JACKET, 1)
                addComponent(AppearanceComponent(SKIN_MATERIAL, tattoos = mutableListOf(EngineDefaults.Tattoos.STAR)))
                // TLG-54 (GPL-29): it swims in the basin instead of bailing; the prefab's own tuning if it has one.
                getComponent<PlayerController>()!!.waterResponse = WaterResponse.SWIM
                if (getComponent<SwimComponent>() == null) addComponent(SwimComponent())
            })
            add(GameObject(SURFACES_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(at("surfaces", startX, 2.2f, SURFACE_START_Z + 3.9f)))
                .addComponent(FollowCameraComponent(targetName = SURFACES_SKATER)))
        }

        private fun surfaced(go: GameObject, surface: String) = go.apply { getComponent<RenderComponent>()!!.material!!.surface = surface }

        private fun items() {
            add(prefabs.spawnAnimatedCharacter(ITEMS_WEARER, at("items", -1f, 0f, 0f), EngineDefaults.Animations.IDLE_0)
                .addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack(SkateItems.HAT, 1), "EYES" to ItemStack(SkateItems.GLASSES, 1),
                    "TORSO" to ItemStack(SkateItems.JACKET, 1))))
                .addComponent(AppearanceComponent(SKIN_MATERIAL, Vector4f(WEARER_SKIN_TINT), mutableListOf(EngineDefaults.Tattoos.STAR)))
                .addComponent(InventoryComponent(capacity = 4).apply { inventory.put(ItemStack(SkateItems.GLASSES, 1)) })
                .addComponent(HealthComponent(max = 100f, current = 65f)))
            add(mesh(ITEMS_CHEST, EngineDefaults.Models.CUBE, at("items", 1.5f, 0.35f, 0f), Vector3f(0.6f, 0.35f, 0.4f),
                Material(baseColor = Vector4f(0.55f, 0.35f, 0.15f, 1f), roughnessFactor = 0.8f))
                .addComponent(InventoryComponent(capacity = 8).apply {
                    inventory.put(ItemStack(SkateItems.HAT, 2))
                    inventory.put(ItemStack(SkateItems.GLASSES, 1))
                })
                // TLG-15 (GPL-64, GUI-29): F within reach opens the container screen beside the player's inventory.
                .addComponent(InteractableComponent(actionId = Interaction.OPEN, promptKey = OPEN_PROMPT, radius = ITEMS_CHEST_REACH)))
            itemsPlayer()
        }

        /** TLG-15: the player that picks items up and opens the equip screen (see [ITEMS_PLAYER]), its camera and the pickups. */
        private fun itemsPlayer() {
            val clips = listOf(EngineDefaults.Animations.WALKING, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
            add(prefabs.spawnAnimatedCharacter(ITEMS_PLAYER, at("items", ITEMS_LANE_X, 0.05f, ITEMS_PLAYER_Z), EngineDefaults.Animations.IDLE_0, clips).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = WALKER_HEIGHT - 2f * WALKER_RADIUS, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.NONE))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
                addComponent(CharacterAnimationComponent())
                addComponent(InventoryComponent(capacity = ITEMS_PLAYER_CAPACITY).apply { inventory.put(ItemStack(SkateItems.JACKET, 1)) })
                addComponent(EquipmentComponent())
                addComponent(TakeControlComponent(cameraName = ITEMS_PLAYER_CAMERA))
            })
            add(GameObject(ITEMS_PLAYER_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(at("items", ITEMS_LANE_X, 2.2f, ITEMS_PLAYER_Z + 3.9f)))
                .addComponent(FollowCameraComponent(targetName = ITEMS_PLAYER)))
            add(mesh(ITEMS_HAT_PICKUP, EngineDefaults.Models.CYLINDER, at("items", ITEMS_LANE_X, 0.06f, ITEMS_HAT_Z), Vector3f(0.16f, 0.06f, 0.17f),
                Material(baseColor = Vector4f(0.75f, 0.12f, 0.1f, 1f)))
                .addComponent(PickupComponent(itemId = SkateItems.HAT))
                .addComponent(InteractableComponent(actionId = Interaction.PICKUP, promptKey = PICKUP_PROMPT)))
            add(mesh(ITEMS_GLASSES_PICKUP, EngineDefaults.Models.CUBE, at("items", ITEMS_LANE_X, 0.04f, ITEMS_GLASSES_Z), Vector3f(0.12f, 0.04f, 0.03f),
                Material(baseColor = Vector4f(0.05f, 0.05f, 0.06f, 1f), roughnessFactor = 0.3f))
                .addComponent(PickupComponent(itemId = SkateItems.GLASSES, autoPickup = true))
                .addComponent(InteractableComponent(actionId = Interaction.PICKUP, promptKey = PICKUP_PROMPT, radius = ITEMS_AUTO_REACH)))
        }

        /** A corner for SSAO, glowing cubes for bloom and thin bars for FXAA; the scene's overrides drive them. */
        private fun postFx() {
            val wall = Vector4f(0.8f, 0.8f, 0.8f, 1f)
            add(mesh("[PostFX] BackWall", EngineDefaults.Models.CUBE, at("postfx", -1f, 1f, -2f), Vector3f(2f, 1f, 0.1f), Material(baseColor = wall)))
            add(mesh("[PostFX] SideWall", EngineDefaults.Models.CUBE, at("postfx", -2.9f, 1f, -1f), Vector3f(0.1f, 1f, 1f), Material(baseColor = wall)))
            add(mesh("[PostFX] CornerSphere", EngineDefaults.Models.SPHERE, at("postfx", -2.2f, 0.5f, -1.4f), Vector3f(0.7f), Material(baseColor = wall)))
            listOf(Vector3f(3f, 1.5f, 0.3f), Vector3f(0.3f, 2.5f, 3f), Vector3f(1f, 0.4f, 2.5f)).forEachIndexed { i, glow ->
                add(mesh("[PostFX] Glow_$i", EngineDefaults.Models.CUBE, at("postfx", 0.5f + i * 0.9f, 0.3f, 1.8f), Vector3f(0.3f),
                    Material(baseColor = Vector4f(0.1f, 0.1f, 0.1f, 1f), emissiveFactor = glow)))
            }
            (0 until 4).forEach { i ->
                add(mesh("[PostFX] Bar_$i", EngineDefaults.Models.CUBE, at("postfx", 2.2f, 0.8f, -1.6f + i * 0.5f), Vector3f(0.02f, 0.8f, 0.02f),
                    Material(baseColor = Vector4f(0.05f, 0.05f, 0.05f, 1f)), rotation = Vector3f(0f, 0f, 30f)))
            }
        }

        private fun GameObject.labelled(area: String) = apply { name = "[$area] $name" }

        private fun uiNode(name: String, anchorX: Float, anchorY: Float, x: Float, y: Float, w: Float, h: Float) =
            GameObject(name).addComponent(UIElementComponent().placed(anchorX, anchorY, x, y, w, h))

        /** An invisible container filling its parent: groups UI items in the Hierarchy without moving them. */
        private fun uiGroup(name: String) = GameObject(name).addComponent(UIElementComponent().stretched())

        private fun ui() {
            val canvas = GameObject("[UI] Canvas").addComponent(UICanvasComponent())
            canvas.addChild(uiGroup(HEADER).apply {
                addChild(uiNode("Title", 0.5f, 0f, 0f, 20f, 1000f, 60f)
                    .addComponent(UITextComponent("showcase.title", fontSize = 52f, alignX = 0.5f)))
                addChild(uiNode("Hint", 0.5f, 0f, 0f, 84f, 1500f, 36f)
                    .addComponent(UITextComponent("showcase.hint", fontSize = 28f, alignX = 0.5f)))
            })
            // TLG-15: the interaction prompt ("Pick up"), written by the HUD while the controlled player faces a pickup.
            // Bottom centre, 560 wide: it clears the minimap corner and the widget panel down to 5:4 screens.
            canvas.addChild(uiNode(GameUi.PROMPT_NAME, 0.5f, 1f, 0f, -160f, 560f, 50f)
                .addComponent(UITextComponent("", color = Vector4f(1f, 0.95f, 0.6f, 1f), fontSize = 38f, alignX = 0.5f)))
            // TLG-54: the breath meter (GPL-68), filled by the HUD while the controlled swimmer is under water; under the header.
            canvas.addChild(uiNode(GameUi.BREATH_LABEL_NAME, 0.5f, 0f, 0f, 130f, 400f, 34f)
                .addComponent(UITextComponent("", fontSize = 26f, alignX = 0.5f)))
            canvas.addChild(GameObject(GameUi.BREATH_NAME)
                .addComponent(UIElementComponent(visible = false).placed(0.5f, 0f, 0f, 168f, 300f, 14f))
                .addComponent(UIProgressBarComponent(value = 1f, fillColor = Vector4f(0.35f, 0.75f, 1f, 1f))))

            // Legend: one button per area (flies the camera there in Play) plus Overview (back to the start view).
            // Its title and buttons are children of the panel, placed from the panel's top-left corner.
            val legend = listOf(OVERVIEW to "showcase.overview") + AREAS.map { it.key to "showcase.area.${it.key}" }
            canvas.addChild(uiNode(LEGEND_PANEL, 0f, 0f, 20f, 140f, 560f, 70f + legend.size * legendRow)
                .addComponent(UIImageComponent(tint = Vector4f(0.05f, 0.08f, 0.15f, 0.75f))).apply {
                    addChild(uiNode("LegendTitle", 0f, 0f, 20f, 10f, 520f, 44f)
                        .addComponent(UITextComponent("showcase.areas", fontSize = 36f)))
                    legend.forEachIndexed { i, (key, labelKey) ->
                        addChild(uiNode(focusButtonName(key), 0f, 0f, 10f, 60f + i * legendRow, 540f, legendRow - 6f)
                            .addComponent(UIButtonComponent(labelKey, fontSize = LEGEND_FONT)))
                    }
                })

            canvas.addChild(uiGroup(TOOLBAR).apply {
                addChild(uiNode(FOG_TOGGLE_BUTTON, 1f, 0f, -20f, 20f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.fog_toggle", fontSize = 26f)))
                addChild(uiNode(WIND_TOGGLE_BUTTON, 1f, 0f, -20f, 96f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.wind_toggle", fontSize = 26f)))
                // Filled in Play by the seed script; "?" until then.
                addChild(uiNode(SEED_LABEL, 1f, 0f, -20f, 172f, 520f, 36f)
                    .addComponent(UITextComponent("showcase.seed", listOf("?", "?"), Vector4f(0.8f, 0.9f, 1f, 1f), 26f, alignX = 1f)))
                // Counts presses of the project action PING_ACTION (input script).
                addChild(uiNode(INPUT_LABEL, 1f, 0f, -20f, 216f, 520f, 36f)
                    .addComponent(UITextComponent("showcase.input", listOf("0"), Vector4f(0.8f, 0.9f, 1f, 1f), 26f, alignX = 1f)))
                addChild(uiNode(REROLL_BUTTON, 1f, 0f, -20f, 260f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.reroll", fontSize = 26f)))
            })

            // Widget samples, placed from the panel's bottom-right corner: each offset is the item's BOTTOM edge, so the rows
            // stack upwards (bottom..top): Slider -54..-24, Progress -104..-74, Button -200..-124, FormattedText -264..-220,
            // FontSample -318..-278, List -444..-336 (FontSample used to sit inside the List).
            canvas.addChild(uiNode(WIDGET_PANEL, 1f, 1f, -20f, -20f, 480f, 470f)
                .addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.2f, 0.4f, 0.8f))).apply {
                    addChild(uiNode("List", 1f, 1f, -40f, -336f, 400f, 108f)
                        .addComponent(UIListComponent(List(3) { UiListItem("showcase.list.row", listOf("${it + 1}")) }, itemHeight = 36f)))
                    addChild(uiNode("FormattedText", 1f, 1f, -20f, -220f, 440f, 44f)
                        .addComponent(UITextComponent("showcase.text", listOf("42"), Vector4f(1f, 0.8f, 0.2f, 1f), 32f)))
                    addChild(uiNode("FontSample", 1f, 1f, -20f, -278f, 440f, 40f)
                        .addComponent(UITextComponent("showcase.font", color = Vector4f(0.7f, 1f, 0.8f, 1f), fontSize = 26f, fontPath = EngineDefaults.Fonts.VICTOR_MONO)))
                    addChild(uiNode("Button", 1f, 1f, -90f, -124f, 300f, 76f)
                        .addComponent(UIButtonComponent("showcase.button")))
                    addChild(uiNode("Progress", 1f, 1f, -40f, -74f, 400f, 30f)
                        .addComponent(UIProgressBarComponent(value = 0.6f)))
                    addChild(uiNode("Slider", 1f, 1f, -40f, -24f, 400f, 30f)
                        .addComponent(UISliderComponent(0f, 1f, 0.3f)))
                })

            // Minimap in the bottom-left corner (below the legend), following "you" (the camera).
            canvas.addChild(uiGroup(MAP_CORNER).apply {
                addChild(map(MINIMAP, follow = true, labels = false)
                    .addComponent(UIElementComponent().placed(0f, 1f, 20f, -20f, MINIMAP_SIZE, MINIMAP_SIZE)))
                addChild(uiNode(MAP_BUTTON, 0f, 1f, MINIMAP_SIZE + 36f, -20f, 220f, 60f)
                    .addComponent(UIButtonComponent("showcase.map.open", fontSize = 26f)))
            })
            // TLG-42: the map data's licence notice, bottom centre, whenever the city is in the scene
            city?.let { c ->
                canvas.addChild(uiNode(CITY_ATTRIBUTION, 0.5f, 1f, 0f, -20f, 1100f, 34f)
                    .addComponent(UITextComponent("showcase.city.attribution", listOf(c.place, c.attribution),
                        Vector4f(0.9f, 0.9f, 0.9f, 1f), 24f, alignX = 0.5f)))
            }
            add(canvas)
            add(fullMap())
        }

        /** The full-screen map: a hidden modal canvas, opened by [MAP_BUTTON], closed by [MAP_CLOSE] or Esc. */
        private fun fullMap(): GameObject {
            val canvas = GameObject(MAP_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 50, visible = false, modal = true))
                .addComponent(UIElementComponent().stretched())
            canvas.addChild(GameObject("Dim").addComponent(UIElementComponent().stretched())
                .addComponent(UIImageComponent(tint = Vector4f(0f, 0f, 0f, 0.6f))))
            canvas.addChild(uiGroup(HEADER).apply {
                addChild(uiNode("MapTitle", 0.5f, 0f, 0f, 30f, 1200f, 60f)
                    .addComponent(UITextComponent("showcase.map.title", fontSize = 48f, alignX = 0.5f)))
                addChild(uiNode("MapHint", 0.5f, 0f, 0f, 92f, 1400f, 34f)
                    .addComponent(UITextComponent("showcase.map.hint", fontSize = 26f, alignX = 0.5f)))
            })
            canvas.addChild(map("FullMap", follow = false, labels = true)
                .addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 30f, 1500f, 820f)))
            canvas.addChild(uiNode(MAP_CLOSE, 1f, 0f, -30f, 30f, 220f, 64f)
                .addComponent(UIButtonComponent("showcase.map.close", fontSize = 28f)))
            return canvas
        }

        /** A map widget: background, the floor, one pad per area (with its name when [labels]), and "you". */
        private fun map(name: String, follow: Boolean, labels: Boolean): GameObject {
            val map = GameObject(name)
                .addComponent(UIImageComponent(tint = Vector4f(0.05f, 0.07f, 0.1f, 0.85f)))
                .addComponent(UIMapComponent(
                    MAP_WORLD.minX, MAP_WORLD.minZ, MAP_WORLD.maxX, MAP_WORLD.maxZ,
                    follow = follow, viewSize = MINIMAP_VIEW, target = MAP_TARGET,
                    openButton = if (follow) "" else MAP_BUTTON, closeButton = if (follow) "" else MAP_CLOSE,
                ))
            map.addChild(marker("Floor", FLOOR_CENTER.x, FLOOR_CENTER.z, FLOOR_HALF.x * 2f, FLOOR_HALF.z * 2f, Vector4f(0.3f, 0.3f, 0.32f, 1f)))
            AREAS.forEach { area ->
                val pad = marker("Area_${area.key}", area.center.x, area.center.z, area.size.x * 2f, area.size.z * 2f,
                    Vector4f(area.color).also { it.w = 1f }.mul(1.4f, 1.4f, 1.4f, 1f))
                if (labels) pad.addChild(GameObject("Label").addComponent(UIElementComponent().stretched())
                    .addComponent(UITextComponent("showcase.map.${area.key}", fontSize = 26f, alignX = 0.5f)))
                map.addChild(pad)
            }
            val you = if (labels) 28f else 16f
            map.addChild(GameObject("You")
                .addComponent(UIElementComponent(width = you, height = you, zOrder = 1))
                .addComponent(UIImageComponent(tint = Vector4f(1f, 0.85f, 0.1f, 1f)))
                .addComponent(UIMapMarkerComponent(tracksTarget = true)))
            return map
        }

        private fun marker(name: String, x: Float, z: Float, width: Float, depth: Float, color: Vector4f) = GameObject(name)
            .addComponent(UIElementComponent())
            .addComponent(UIImageComponent(tint = color))
            .addComponent(UIMapMarkerComponent(x, z, width, depth))
    }
}
