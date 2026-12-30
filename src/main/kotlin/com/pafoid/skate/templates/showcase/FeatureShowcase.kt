package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.animation.cutscene.CutsceneTrack
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.Blend1DChild
import com.pafoid.skate.engine.animation.graph.Blend1DDef
import com.pafoid.skate.engine.animation.graph.ClipRef
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoSwimClips
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClips
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabCatalog
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.procedural.MeshBuilder
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.OverlaySurfaces
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.audio.SurfaceZoneMode
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.audio.WeaponSounds
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.FovAxis
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.defaultTerrainLayers
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.engine.ecs.components.meshColliderFromTriangles
import com.pafoid.skate.engine.ecs.components.showcaseIslandTerrain
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestJournal
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.net.SKATER_PREDICTION_MODEL_ID
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.CurrencyWidget
import com.pafoid.skate.engine.ui.MapBounds
import com.pafoid.skate.engine.ui.QuestJournalWidget
import com.pafoid.skate.engine.ui.QuestTrackerWidget
import com.pafoid.skate.engine.ui.ShopWidget
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiListItem
import com.pafoid.skate.engine.ui.UiScreenMatch
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.templates.Instructions
import com.pafoid.skate.templates.ParkourTemplate
import com.pafoid.skate.templates.TemplateScreens
import com.pafoid.skate.templates.WeaponSamples
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f
import org.joml.Vector4f
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object FeatureShowcase {

    class Area(val key: String, val label: String, val color: Vector4f) {
        val center: Vector3f = ShowcaseLayout.center(key)
        val size: Vector3f = ShowcaseLayout.halfSize(key)
    }

    const val SCENE_NAME = "FeatureShowcase"

    val SCREENS = setOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN, UiKind.CONTAINER_SCREEN)

    const val ASSET_MATERIAL_DIR = "Materials"
    const val ASSET_MATERIAL_NAME = "ShowcaseJade"
    val ASSET_MATERIAL: MaterialAsset get() = MaterialAsset.from(
        Material(baseColor = Vector4f(0.1f, 0.75f, 0.55f, 1f), metallicFactor = 0.1f, roughnessFactor = 0.2f),
        ASSET_MATERIAL_NAME,
    )

    private const val WEAPONS_HALF_LENGTH = ShowcaseLayout.WEAPONS_HALF_LENGTH
    private const val WEAPONS_PANELS_X = -4.4f
    private const val WEAPONS_PANEL_STEP = 1.4f
    private const val WEAPONS_PANEL_Z = -1.4f
    private val WEAPONS_PANEL_HALF = Vector3f(0.65f, 1f, 0.06f)

    val AREAS = listOf(
        Area("lights", "Lights", Vector4f(0.35f, 0.3f, 0.45f, 1f)),
        Area("shadows", "Shadows", Vector4f(0.55f, 0.55f, 0.5f, 1f)),
        Area("materials", "Materials", Vector4f(0.3f, 0.4f, 0.35f, 1f)),
        Area("particles", "Particles", Vector4f(0.25f, 0.25f, 0.3f, 1f)),
        Area("physics", "Physics", Vector4f(0.45f, 0.35f, 0.3f, 1f)),
        Area("joints", "Joints", Vector4f(0.3f, 0.35f, 0.5f, 1f)),
        Area("vehicle", "Vehicle", Vector4f(0.4f, 0.4f, 0.3f, 1f)),
        Area("audio", "Audio", Vector4f(0.3f, 0.45f, 0.45f, 1f)),
        Area("prefabs", "Prefabs", Vector4f(0.45f, 0.45f, 0.45f, 1f)),
        Area("netcode", "Netcode", Vector4f(0.25f, 0.3f, 0.4f, 1f)),
        Area("animation", "Animation", Vector4f(0.4f, 0.3f, 0.4f, 1f)),
        Area("fog", "Fog", Vector4f(0.5f, 0.55f, 0.6f, 1f)),
        Area(ShowcaseClouds.AREA, "Clouds", Vector4f(0.36f, 0.5f, 0.66f, 1f)),
        Area("nature", "Nature", Vector4f(0.55f, 0.72f, 0.78f, 1f)),
        Area("terrain", "Terrain", Vector4f(0.4f, 0.45f, 0.3f, 1f)),
        Area("items", "Items", Vector4f(0.5f, 0.4f, 0.25f, 1f)),
        Area("postfx", "PostFX", Vector4f(0.2f, 0.2f, 0.25f, 1f)),
        Area(ShowcaseSigns.AREA, "World text", Vector4f(0.32f, 0.3f, 0.42f, 1f)),
        Area("city", "City", Vector4f(0.35f, 0.32f, 0.3f, 1f)),
        Area("surfaces", "Surfaces", Vector4f(0.42f, 0.42f, 0.4f, 1f)),
        Area("destruction", "Destruction", Vector4f(0.45f, 0.38f, 0.33f, 1f)),
        Area("swim", "Swim", Vector4f(0.25f, 0.42f, 0.5f, 1f)),
        Area("ai", "AI", Vector4f(0.4f, 0.3f, 0.3f, 1f)),
        Area("coop", "Co-op", Vector4f(0.35f, 0.35f, 0.45f, 1f)),
        Area("ratios", "Ratios", Vector4f(0.3f, 0.38f, 0.42f, 1f)),
        Area("online", "Online", Vector4f(0.28f, 0.34f, 0.48f, 1f)),
        Area("achievements", "Achievements", Vector4f(0.45f, 0.38f, 0.2f, 1f)),
        Area("stats", "Stats", Vector4f(0.4f, 0.28f, 0.3f, 1f)),
        Area("quests", "Quests", Vector4f(0.3f, 0.4f, 0.28f, 1f)),
        Area("currency", "Currency", Vector4f(0.42f, 0.36f, 0.2f, 1f)),
        Area(ShowcaseSkills.AREA, "Skills", Vector4f(0.34f, 0.28f, 0.46f, 1f)),
        Area(ShowcaseReplay.AREA, "Replay", Vector4f(0.32f, 0.36f, 0.48f, 1f)),
        Area("weapons", "Weapons", Vector4f(0.4f, 0.28f, 0.28f, 1f)),
    )

    class City(val root: GameObject, val place: String, val attribution: String)

    const val CITY = "[City] OSM City"
    const val CITY_ATTRIBUTION = "CityAttribution"
    const val CITY_OUTSKIRTS = "[City] Outskirts"
    const val CITY_CAUSEWAY_EAST = "[City] Causeway East"
    const val CITY_CAUSEWAY_NORTH = "[City] Causeway North"
    const val CITY_SCALE = 1f
    const val CITY_HALF_DEPTH = 133.43f
    const val CITY_OUTSKIRTS_HALF_WIDTH = 165f
    const val CITY_OUTSKIRTS_LENGTH = 36f
    const val CITY_OUTSKIRTS_OVERLAP = 0.5f
    const val CITY_ISLAND_CLEARANCE = 4f
    const val CITY_CAUSEWAY_HALF_WIDTH = 4f
    const val CITY_LAYER_GAP = 0.02f
    const val CITY_LAYER_STEP = CITY_LAYER_GAP / CITY_SCALE
    const val CITY_Y = CITY_LAYER_GAP
    const val CITY_ENTRY_X = -82f

    val FLOOR_CENTER = Vector3f(0f, -0.5f, 1f)
    val FLOOR_HALF = Vector3f(30f, 0.5f, 35f)
    val FLOOR_FAR_EDGE: Float get() = FLOOR_CENTER.z - FLOOR_HALF.z
    val FLOOR_RIGHT_EDGE: Float get() = FLOOR_CENTER.x + FLOOR_HALF.x
    val ZONE_FLOORS: List<Pair<ShowcaseLayout.Zone, ShowcaseLayout.Footprint>>
        get() = ShowcaseLayout.ZONES.map { zone -> zone to ShowcaseLayout.floor(zone) }

    fun zoneFloorName(zone: ShowcaseLayout.Zone) = "Floor ${zone.key}"

    const val FULL_MAP_OUTLINE = 0.6f
    const val MINIMAP_OUTLINE = 1.8f
    val ZONE_OUTLINE_SIDES = listOf("far", "near", "left", "right")

    fun zoneOutlineName(zone: ShowcaseLayout.Zone, side: String) = "Outline ${zone.key} $side"

    fun isOnFloor(x: Float, z: Float): Boolean =
        ZONE_FLOORS.any { (_, f) -> x in f.minX..f.maxX && z in f.minZ..f.maxZ }
    val CITY_CAUSEWAY_X: Float
        get() = ISLAND_CENTER.x + ISLAND_HALF_SIZE + CITY_ISLAND_CLEARANCE + CITY_CAUSEWAY_HALF_WIDTH
    val CITY_OUTSKIRTS_NEAR: Float get() = ISLAND_CENTER.z - ISLAND_HALF_SIZE - CITY_ISLAND_CLEARANCE
    val CITY_CENTER: Vector3f get() =
        Vector3f(CITY_CAUSEWAY_X - CITY_ENTRY_X, CITY_Y, CITY_OUTSKIRTS_NEAR - CITY_OUTSKIRTS_LENGTH - CITY_HALF_DEPTH)

    const val SWIM_WATER = "[Swim] Basin water"
    const val SWIM_SLOPE = "[Swim] Wade-out slope"
    const val SWIM_FLOOR = "[Swim] Basin floor"
    const val SWIM_EDGE_WALL = "[Swim] Climb-out edge"
    const val SWIM_DEPTH = 3.5f
    const val SWIM_FREEBOARD = 0.3f
    const val SWIM_MIN_X = -40f
    const val SWIM_MAX_X = -30f
    const val SWIM_MIN_Z = 23f
    const val SWIM_MAX_Z = 34f
    const val SWIM_EDGE_Z_MIN = SWIM_MIN_Z
    const val SWIM_SLOPE_Z_MIN = 30f
    private const val SWIM_WALL = 0.5f

    const val SWIM_DECK = 3f
    const val SWIM_DECK_NORTH = "[Swim] Deck north"
    const val SWIM_DECK_WEST = "[Swim] Deck west"
    const val SWIM_DECK_SOUTH = "[Swim] Deck south"
    private const val SWIM_SLAB = 0.5f
    const val SWIMMER = "[Swim] Swimmer"
    const val SWIMMER_BOARD = "[Swim] Skateboard"
    const val SWIMMER_CAMERA = "[Swim] Camera"
    private const val SWIMMER_X = -1f
    private const val SWIMMER_Z = -2f
    val SWIM_WATER_LEVEL get() = -SWIM_FREEBOARD
    val SWIM_BOTTOM get() = SWIM_WATER_LEVEL - SWIM_DEPTH
    val SWIM_SLOPE_DEG get() = Math.toDegrees(atan2(-SWIM_BOTTOM, SWIM_MAX_X - SWIM_MIN_X).toDouble()).toFloat()

    const val POOL = "[Nature] Pool"
    const val NATURE_GRASS = "[Nature] Grass (Foliage)"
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

    val CRATE_DENSITIES = listOf("Light" to 200f, "Medium" to 500f, "Heavy" to 850f)
    const val CRATE_HALF = 0.35f
    const val BALL = "[Nature] Ball"
    const val BALL_DENSITY = 100f
    private const val BALL_SCALE = 0.4f
    const val LOG = "[Nature] Log"
    const val LOG_DENSITY = 600f
    private val LOG_SCALE = Vector3f(0.22f, 0.7f, 0.22f)
    private const val CYLINDER_MODEL_HEIGHT = 2.85f
    private const val SPHERE_MODEL_RADIUS = 0.7f

    const val IK_CHARACTER = "[Animation] IK Setup (select me: IkSetup chains)"
    const val IK_TARGET_LEFT = "[Animation] IK target left foot"
    const val IK_TARGET_RIGHT = "[Animation] IK target right foot"
    const val IK_TARGET_LOOK = "[Animation] IK target look"

    const val IK_PRESET_CHARACTER = "[Animation] IK presets (select me: pick a preset)"

    const val IK_CURVE_CHARACTER = "[Animation] IK weight curve (Play: left foot reaches mid-step)"
    const val IK_CURVE_TARGET = "[Animation] IK curve target left foot"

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
    const val IK_CURVE_CLIP_SOURCE = "engine:Animations/Showcase/$IK_CURVE_CLIP"
    const val IK_CURVE_CHAIN = "Left foot"

    const val ROOT_MOTION_IN_PLACE = "[Animation] Root motion (walks on the spot)"
    const val ROOT_MOTION_APPLIED = "[Animation] Root motion moves the object (Play: walks forward)"

    const val WARP_CHARACTER = "[Animation] Motion warp (Play: first step lands on the marker)"
    const val WARP_TARGET = "[Animation] Warp target (the step lands here)"
    const val WARP_CLIP = "ShowcaseWarp.skanim"

    const val WARP_CLIP_SOURCE = "engine:Animations/Showcase/$WARP_CLIP"
    val WARP_LANDING = Vector3f(0.003f, 0f, 1.295f)
    const val WARP_WINDOW = "land"

    val WARP_TARGET_SHIFT = Vector3f(0.2f, 0f, 0.1f)
    const val WARP_TARGET_TURN = 25f

    const val HIPS_CHAIN_CHARACTER = "[Animation] Hips and spine IK (Play: hips back, spine leans forward)"
    const val HIPS_TARGET = "[Animation] Hips target"
    const val LEAN_TARGET = "[Animation] Spine lean target"
    const val HIPS_CHAIN = "Hips"
    const val LEAN_CHAIN = "Spine"

    const val PARKOUR_PREFIX = "[Animation] Parkour clip: "
    const val PARKOUR_STATE_PREFIX = "[Animation] Parkour state: "
    const val PARKOUR_STATE_Z = 1.25f
    const val SWIM_CLIP_PREFIX = "[Animation] Swim clip: "
    const val SWIM_CLIP_X = 4f

    fun crateName(suffix: String) = "[Nature] Crate$suffix"

    const val DESTRUCTIBLE = "[Physics] Destructible"
    const val CUSTOM_HULL = "[Physics] Custom hull"
    const val NON_PICKABLE = "[Physics] Click-through glass"

    const val IMPORTED_MODEL_NAME = "ShowcaseImportedBank"
    const val IMPORTED_MODEL_PAD = "[Physics] Drop ShowcaseImportedBank here"
    const val IMPORTED_MODEL_BALL = "[Physics] Ball over imported bank"
    val IMPORTED_MODEL_IMPORT = ModelImportSettings(collision = ModelCollision.MESH)

    fun importedModelFile(assetsDir: File): File {
        val bank = EngineDefaults.Models.BANK
        val logical = checkNotNull(EngineDefaults.logicalPath(bank)) { "$bank is no engine asset" }
        return File(File(assetsDir, logical.substringBeforeLast('/')), "$IMPORTED_MODEL_NAME.${logical.substringAfterLast('.')}")
    }

    fun writeImportedModel(assetsDir: File): File? {
        val source = EngineDefaults.logicalPath(EngineDefaults.Models.BANK)?.let { EngineDefaultResolver().engineFile(it) } ?: return null
        val target = importedModelFile(assetsDir).also { it.parentFile.mkdirs() }
        source.copyTo(target, overwrite = true)
        val meta = AssetMeta.read(target) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(target))
        AssetMeta.write(target, IMPORTED_MODEL_IMPORT.applyTo(meta))
        return target
    }
    const val REVERB_ZONE = "[Audio] Reverb zone"

    const val ASPHALT_STRIP = "[Audio] Asphalt strip"
    const val PUDDLE_ZONE = "[Audio] Puddle zone (Layer)"
    const val GLASS_ZONE = "[Audio] Glass shards zone (Layer)"
    const val GRAVEL_ZONE = "[Audio] Gravel zone (Replace)"
    const val ASPHALT_STRIP_HALF_X = 1.2f
    const val ASPHALT_STRIP_HALF_Z = 3.8f
    const val ASPHALT_STRIP_LIFT = 0.03f

    const val AUDIO_WALKER = "[Audio] Walker (T, then W across the zones)"
    const val AUDIO_WALKER_CAMERA = "[Audio] Walker camera"

    const val AUDIO_WALKER_CAMERA_BACK = 1.4f
    const val INPUT_CONTEXT = "[Input] Context"
    const val ATTACHED = "[Animation] Head attachment"

    const val RAGDOLL = "[Physics] Ragdoll"

    const val SOLVER_TOWER = "[Physics] Solver tower_"
    const val SOLVER_TOWER_BOXES = 10
    const val RAGDOLL_AFTER_SECONDS = 2f

    const val TERRAIN = "[Terrain] Hills"
    const val TERRAIN_BALL = "[Terrain] Ball"
    const val TERRAIN_SIZE = 8f
    const val TERRAIN_HEIGHT = 2.5f
    const val TERRAIN_BALL_DAMPING = 0.6f
    const val TERRAIN_ROCK_RULE = "rocks"

    const val TERRAIN_CRATE_RULE = "crates"
    const val TERRAIN_CRATE = "ScatterCrate"
    const val TERRAIN_CRATE_PREFAB_ID = "showcase.scatterCrate"
    const val TERRAIN_CRATE_PREFAB_FILE = "Prefabs/ShowcaseScatterCrate.prefab"
    const val TERRAIN_CRATE_HALF = 0.2f
    const val CRATE_PICKER = "[Terrain] Crate Picker (Backspace: take crates)"
    const val PICKER_SCRIPT = "ShowcasePicker.lua"
    const val CRATES_ACTION = "showcase.terrain.crates"

    const val CONTACTS_SCRIPT = "ShowcaseContacts.lua"

    fun terrainCrate(): GameObject = GameObject(TERRAIN_CRATE).addComponent(Transform()).also { root ->
        root.addChild(GameObject("Box")
            .addComponent(Transform(Vector3f(0f, TERRAIN_CRATE_HALF, 0f), Vector3f(TERRAIN_CRATE_HALF)))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(0.6f, 0.4f, 0.2f, 1f)))))
    }
    private const val TERRAIN_LIFT = 0.03f

    const val ISLAND = "[Terrain] Island"
    const val ISLAND_RAMP = "[Terrain] Island Ramp"
    const val ISLAND_PAD_X = -18f
    const val ISLAND_PAD_Z = 10f
    const val ISLAND_PAD_HEIGHT = 3f
    val ISLAND_CENTER = Vector3f(0f, 0f, -84f)
    const val ISLAND_HALF_SIZE = 48f

    fun island(): TerrainComponent = showcaseIslandTerrain(ISLAND_PAD_X, ISLAND_PAD_Z, ISLAND_PAD_HEIGHT).apply { rerollButton = REROLL_BUTTON }

    const val OCEAN = "[Terrain] Sea"
    const val OCEAN_SEA_LEVEL = -1f
    const val OCEAN_WAVE_SCALE = 0.25f
    const val OCEAN_CLEARANCE = 0.2f

    fun ocean(): OceanComponent = OceanComponent(
        seaLevel = OCEAN_SEA_LEVEL,
        waves = WaterPreset.OCEAN_SWELL.waves().onEach { it.amplitude *= OCEAN_WAVE_SCALE },
        windDrivenWaves = true,
        shoreMask = ShoreMask.AUTO,
    )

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
            layerRules = listOf(LayerRule(1, maxSlope = 30f, blendSlope = 8f), LayerRule(2, minSlope = 30f, blendSlope = 8f)),
            scatter = listOf(rocks, crates),
        )
        return TerrainComponent(
            sizeMetres = TERRAIN_SIZE, sampleSpacing = 0.5f, heightScaleMetres = TERRAIN_HEIGHT, chunkQuads = 8,
            recipe = TerrainPreset.ISLAND.recipe(),
            biomes = mutableListOf(hills),
            climate = BiomeClimate(grid = List(9) { 0 }),
            streaming = TerrainStreaming.ON,
            seedName = "terrain/showcase-hills",
        )
    }

    const val DESTRUCTION_CRATE_WEAK = "[Destruction] Crate: weak (breaks when it lands)"
    const val DESTRUCTION_CRATE_MEDIUM = "[Destruction] Crate: medium (cracks when it lands)"
    const val DESTRUCTION_CRATE_STRONG = "[Destruction] Crate: strong (holds)"
    const val DESTRUCTION_GLASS = "[Destruction] Glass pane"
    const val DESTRUCTION_FENCE_PREFIX = "[Destruction] Fence panel "
    const val DESTRUCTION_FENCE_PANELS = 2
    const val DESTRUCTION_BARREL = "[Destruction] Explosive barrel"
    const val DESTRUCTION_STATUE = "[Destruction] Statue (runtime fracture)"
    const val DESTRUCTION_PLINTH = "[Destruction] Plinth"
    const val BARREL_EXPLOSION_RADIUS = 3f
    const val BARREL_EXPLOSION_DAMAGE = 300f
    const val BARREL_EXPLOSION_IMPULSE = 400f
    const val CRATE_DROP_HEIGHT = 4f
    const val DESTRUCTION_CRATE_HALF = 0.4f
    const val DESTRUCTION_CRATE_MASS = 20f
    const val DESTRUCTION_MODEL_DIR = "Models"
    const val DESTRUCTION_BLOCK_NAME = "ShowcaseBlock.obj"
    const val DESTRUCTION_STATUE_NAME = "ShowcaseStatue.obj"
    const val DESTRUCTION_BLOCK_FILE = "$DESTRUCTION_MODEL_DIR/$DESTRUCTION_BLOCK_NAME"
    const val DESTRUCTION_STATUE_FILE = "$DESTRUCTION_MODEL_DIR/$DESTRUCTION_STATUE_NAME"
    const val DESTRUCTION_PLINTH_HEIGHT = 0.6f

    val DESTRUCTION_CRATE_STRENGTHS = listOf(
        DESTRUCTION_CRATE_WEAK to (25f to 40f),
        DESTRUCTION_CRATE_MEDIUM to (100f to 120f),
        DESTRUCTION_CRATE_STRONG to (400f to 300f),
    )

    private val STATUE_PROFILE = listOf(
        0.32f to 0f, 0.32f to 0.12f, 0.24f to 0.18f, 0.2f to 0.6f, 0.26f to 0.95f, 0.3f to 1.2f, 0.27f to 1.32f,
        0.1f to 1.4f, 0.09f to 1.47f, 0.13f to 1.55f, 0.14f to 1.65f, 0.11f to 1.75f, 0.05f to 1.8f,
    )
    private const val STATUE_SECTORS = 16

    fun blockObj(): String = MeshBuilder().box(Vector3f(-1f), Vector3f(1f)).toObj("ShowcaseBlock")

    fun statueObj(): String {
        val sb = StringBuilder("# ShowcaseStatue (TLG-46, generated, do not edit)\no ShowcaseStatue\n")
        fun f(v: Float) = String.format(Locale.ROOT, "%.4f", v)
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
            sb.append("f ${v(i, k)} ${v(i, k + 1)} ${v(i + 1, k + 1)}\n")
            sb.append("f ${v(i, k)} ${v(i + 1, k + 1)} ${v(i + 1, k)}\n")
        }
        for (k in 0 until STATUE_SECTORS) {
            sb.append("f $bottom ${v(0, k + 1)} ${v(0, k)}\n")
            sb.append("f $top ${v(rings - 1, k)} ${v(rings - 1, k + 1)}\n")
        }
        return sb.toString()
    }

    fun writeDestructionModels(assetsDir: File) {
        listOf(DESTRUCTION_BLOCK_FILE to blockObj(), DESTRUCTION_STATUE_FILE to statueObj()).forEach { (path, text) ->
            val file = File(assetsDir, path).also { it.parentFile.mkdirs() }
            file.writeText(text)
            if (AssetMeta.read(file) == null) AssetMeta.write(file, AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file)))
        }
    }

    const val SURFACES_SKATER = "[Surfaces] Skater"
    const val SURFACES_BOARD = "[Surfaces] Skateboard"
    const val SURFACES_CAMERA = "[Surfaces] Camera"
    const val SAND_PIT = "[Surfaces] Sand pit"
    const val ICE_PATCH = "[Surfaces] Ice patch"
    const val ICE_SHEEN = "[Surfaces] Ice sheen"
    const val SNOW_SLOPE = "[Surfaces] Snow slope"
    const val COPING_LEDGE = "[Surfaces] Coping ledge"
    const val SNOW_RIDGE_HEIGHT = 1.2f
    const val SNOW_RIDGE_Z = 1.5f
    const val SURFACE_PATCH_SIZE = 8f
    const val SNOW_SLOPE_SIZE = 12f
    const val SURFACE_LIFT = 0.03f
    val SURFACE_LANES = listOf(
        SurfaceTypes.CONCRETE, SurfaceTypes.PARK_CONCRETE, SurfaceTypes.PLYWOOD,
        SurfaceTypes.BRICK, SurfaceTypes.TILE, SurfaceTypes.CARPET,
    ).map { it.id }
    fun surfaceLane(surface: String) = "[Surfaces] Lane: $surface"
    const val SAND_PIT_X = -15.5f
    const val ICE_PATCH_X = -7f
    const val SNOW_SLOPE_X = 3.5f
    const val SURFACE_LANES_X = 10f
    const val SURFACE_LANE_WIDTH = 1.5f
    const val SURFACE_FAR_Z = -6.5f
    const val SURFACE_START_Z = 5f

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

    fun snowSlope(): TerrainComponent = surfaceTerrain(SurfaceTypes.SNOW.id, 3, SNOW_SLOPE_SIZE, listOf(
        TerrainStamp(z = SNOW_RIDGE_Z, y = SNOW_RIDGE_HEIGHT, width = SNOW_SLOPE_SIZE + 2f, depth = 1.5f, mode = StampMode.RAISE_TO, falloff = 4f),
    ))

    const val FIRST_PERSON_CAMERA = "[Camera] FirstPerson"
    const val FIRST_PERSON_TARGET = "[Animation] Character"

    const val CAMERA_CYCLE = "[Camera] Cycle"
    const val CUTSCENE = "[Cutscene] Fly-by"
    const val CUTSCENE_CAMERA = "[Cutscene] Camera"
    const val CUTSCENE_ACTION = "showcase.cutscene"
    val CAMERA_CYCLE_CAMERAS = listOf("Camera", FIRST_PERSON_CAMERA, SURFACES_CAMERA, RATIOS_CAMERA)

    const val BLEND_CHARACTER = "[Animation] Blend tree"

    const val LOD_CHARACTER = "[Animation] LOD (back away: choppier)"
    val LOD_DEMO = AnimationLodSettings(nearDistance = 4f, farDistance = 8f, midRate = 8f, farRate = 2f, offscreenRate = 1f)

    const val WALKER = "[Gameplay] Walker (engine components only)"
    const val WALKER_CAMERA = "[Gameplay] Walker camera"
    const val VAULT_BOX = "[Animation] Vault box (run into it, or jump near it)"
    const val WALKER_X = -1.8f
    const val WALKER_Z = 2.5f
    const val VAULT_BOX_DISTANCE = 2.6f
    const val WALKER_VAULT_LANDING = 0.9f
    val VAULT_BOX_HALF: Vector3f get() = Vector3f(0.6f, 0.5f, 0.2f)
    const val LEDGE_WALL = "[Animation] Ledge wall (jump near it: hang, shimmy, climb up, drop)"
    const val LEDGE_WALL_DISTANCE = 0.9f
    const val LEDGE_WALL_Z = 2.5f
    val LEDGE_WALL_HALF: Vector3f get() = Vector3f(0.4f, 1f, 1.5f)
    const val STEP_BOX = "[Animation] Step (walk into it: step up)"
    const val CLIMB_WALL = "[Animation] Climbing wall (jump at it: climb up, down, onto the top)"
    const val LADDER = "[Animation] Ladder (walk into it: climb)"
    const val LADDER_PLATFORM = "[Animation] Ladder platform"
    const val COURSE_FACE_Z = 4.6f
    val STEP_CENTER: Vector3f get() = Vector3f(WALKER_X, 0.175f, COURSE_FACE_Z + 0.4f)
    val STEP_HALF: Vector3f get() = Vector3f(0.6f, 0.175f, 0.4f)
    val CLIMB_WALL_CENTER: Vector3f get() = Vector3f(0f, 1.6f, COURSE_FACE_Z + 0.5f)
    val CLIMB_WALL_HALF: Vector3f get() = Vector3f(0.6f, 1.6f, 0.5f)
    val LADDER_CENTER: Vector3f get() = Vector3f(1.9f, 1.3f, COURSE_FACE_Z + 0.05f)
    val LADDER_HALF: Vector3f get() = Vector3f(0.3f, 1.3f, 0.05f)
    val LADDER_PLATFORM_CENTER: Vector3f get() = Vector3f(1.9f, 1.3f, COURSE_FACE_Z + 0.6f)
    val LADDER_PLATFORM_HALF: Vector3f get() = Vector3f(0.7f, 1.3f, 0.5f)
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

    private fun clipName(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    fun writeControllers(assetsDir: File) {
        File(File(assetsDir, "Animations").also { it.mkdirs() }, BLEND_CONTROLLER).writeText(blendController().toJson())
    }

    val MUSIC_IMPORT = SoundImportSettings(streamMode = StreamMode.ALWAYS)

    const val CHART_DIR = "Textures"
    val CHART_IMPORTS = listOf(
        "Linear" to TextureImportSettings(),
        "sRGB" to TextureImportSettings(srgb = true),
        "Compressed" to TextureImportSettings(srgb = true, compression = TextureCompression.COMPRESSED),
    )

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

    fun writeChart(file: File, settings: TextureImportSettings) {
        file.parentFile.mkdirs()
        ImageIO.write(colorChart(), "png", file)
        val meta = AssetMeta.read(file) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file))
        AssetMeta.write(file, settings.applyTo(meta))
    }

    fun writeMusicSettings(music: File) {
        val meta = AssetMeta.read(music) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(music))
        AssetMeta.write(music, MUSIC_IMPORT.applyTo(meta))
    }

    const val PREFAB_INSTANCE = "[Prefabs] Instance"
    const val PREFAB_ID = "showcase.crate"
    const val PREFAB_FILE = "Prefabs/ShowcaseCrate.prefab"
    private const val PREFAB_HALF = 0.5f
    val PREFAB_OVERRIDE_COLOR: Vector4f get() = Vector4f(0.95f, 0.5f, 0.1f, 1f)

    const val ITEMS_WEARER = "[Items] Mannequin"

    const val SKIN_MATERIAL = "Ch06_body"
    val WEARER_SKIN_TINT: Vector4f get() = Vector4f(0.8f, 0.68f, 0.6f, 1f)
    const val ITEMS_CHEST = "[Items] Chest"

    const val ITEMS_PLAYER = "[Items] Player (T, then F picks up, B opens the equip screen)"
    const val ITEMS_PLAYER_CAMERA = "[Items] Player camera"
    const val ITEMS_HAT_PICKUP = "[Items] Pickup: hat (F)"
    const val ITEMS_GLASSES_PICKUP = "[Items] Pickup: glasses (walk into them)"
    const val ITEMS_PLAYER_CAPACITY = 6
    const val ITEMS_LANE_X = -2.6f
    const val ITEMS_PLAYER_Z = -2.5f
    const val ITEMS_HAT_Z = 0.6f
    const val ITEMS_GLASSES_Z = 2.0f
    const val ITEMS_AUTO_REACH = 0.8f
    const val PICKUP_PROMPT = "prompt.pickup"
    const val OPEN_PROMPT = "prompt.open"
    const val ITEMS_CHEST_REACH = 2f

    const val COMBAT_TURRET = "[Combat] Turret (fire bolt at the Mannequin)"
    const val COMBAT_HAMMER = "[Combat] Hammer (melee)"
    const val COMBAT_MINE = "[Combat] Mine (area)"
    const val MELEE_CRATE = "[Combat] Target crate (melee)"
    const val AREA_CRATE = "[Combat] Target crate (area)"
    const val SPARRING_CRATE = "[Combat] Sparring crate (G, H, V as the Walker)"
    const val WALKER_MELEE = "[Combat] Walker melee (G)"
    const val WALKER_RANGED = "[Combat] Walker shot (H)"
    const val WALKER_AREA = "[Combat] Walker blast (V)"
    const val TURRET_INTERVAL = 2f
    const val TARGET_CRATE_HEALTH = 30f

    const val AI_NAVIGATION = "[AI] Navigation (select me: Bake)"
    const val AI_WALL = "[AI] Wall"
    const val AI_PEN_PREFIX = "[AI] Pen "
    const val AI_GUARD = "[AI] Patrol guard (Shooter)"
    const val AI_GUARD_GUN = "[AI] Guard pistol"
    const val AI_GUARD_ROUTE = "[AI] Guard route"
    const val AI_RUSHER = "[AI] Rusher (in its pen)"
    const val AI_RUSHER_FISTS = "[AI] Rusher fists"
    const val AI_FOLLOWER = "[AI] Follower (Nav Agent: follows the Walker)"
    const val WALKER_HEALTH = 200f
    const val AI_ENEMY_HEALTH = 60f
    val AI_NAVIGATION_SIZE: Vector3f get() = Vector3f(11f, 4f, 6.6f)
    val AI_WALL_CENTER: Vector3f get() = Vector3f(-1f, 0.9f, 0f)
    val AI_WALL_HALF: Vector3f get() = Vector3f(0.25f, 0.9f, 1.3f)
    const val AI_PEN_MIN_X = 2f
    const val AI_PEN_MAX_X = 4.2f
    const val AI_PEN_HALF_Z = 1.5f
    const val AI_PEN_HEIGHT = 1f
    const val AI_PEN_WALL = 0.5f
    val AI_ROUTE: List<Vector3f>
        get() = listOf(
            Vector3f(-3.5f, 0f, -1.9f),
            Vector3f(0.6f, 0f, -1.9f),
            Vector3f(0.6f, 0f, 1.9f),
            Vector3f(-3.5f, 0f, 1.9f),
        )
    const val AI_GUARD_SIGHT = 8f
    const val AI_RUSHER_SIGHT = 10f
    const val AI_GUARD_DAMAGE = 2f
    const val AI_GUARD_COOLDOWN = 1.5f
    val AI_GUARD_TINT: Vector4f get() = Vector4f(0.45f, 0.55f, 0.85f, 1f)
    val AI_RUSHER_TINT: Vector4f get() = Vector4f(0.85f, 0.35f, 0.3f, 1f)
    val AI_FOLLOWER_TINT: Vector4f get() = Vector4f(0.4f, 0.8f, 0.45f, 1f)

    fun guardProfile(): AiProfile = AiProfile(
        sightRange = AI_GUARD_SIGHT, reactionTime = 0.6f, preferredRange = 6f, aimError = 4f, burstShots = 1,
        burstPause = 1f, strafe = true, fleeHealth = 0.25f, patrolRoute = AI_GUARD_ROUTE, idleTime = 1f,
    )

    fun rusherProfile(): AiProfile = AiProfile(
        sightRange = AI_RUSHER_SIGHT, reactionTime = 0.3f, preferredRange = 0f, fleeHealth = 0f, wanderRadius = 0f,
    )

    val ITEMS_HAT_FILE: String
        get() = AssetFolder.ITEMS.dirName + "/" + EngineDefaults.Items.HAT.substringAfterLast('/')

    val SKELETON_CONFIG_FILE: String get() = AssetFolder.DATA.dirName + "/" + "humanoid.skeleton.json"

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

    val POST_PROCESS_OVERRIDES = setOf(PostProcessParam.SSAO_ENABLED, PostProcessParam.BLOOM_INTENSITY)
    fun postProcess() = PostProcessComponent(
        overrides = POST_PROCESS_OVERRIDES,
        values = PostProcessProfile(ssaoEnabled = true, bloomIntensity = 0.2f),
    )

    const val NETCODE_SERVER = "[Netcode] Server"
    const val NETCODE_PREDICTED = "[Netcode] Predicted"
    const val NETCODE_INTERPOLATED = "[Netcode] Interpolated"
    const val NETCODE_REPLICATED = "[Netcode] Replicated Object"
    const val NETCODE_PREFAB_ID = "player"
    const val NETCODE_LATENCY_MS = 120
    private const val VIEW_HALF_HEIGHT = 0.7f
    const val WALKER_MASS = 80f
    const val WALKER_HEIGHT = 1.82f
    const val WALKER_RADIUS = 0.25f

    const val SEED_LABEL = "SeedLabel"
    const val SEED_SCRIPT = "ShowcaseSeed.kts"

    const val INPUT_LABEL = "InputLabel"
    const val INPUT_SCRIPT = "ShowcaseInput.kts"
    const val PING_ACTION = "showcase.ping"
    private const val GAMEPAD_Y = 3
    private const val KEY_P = 80

    const val VEHICLE_SCRIPT = "ShowcaseVehicle.kts"

    const val COOP_SCRIPT = "ShowcaseCoop.kts"
    const val COOP_STATION = "[Co-op] Station"
    val COOP_CUBES = listOf("[Co-op] Cube: player 1 (red)", "[Co-op] Cube: player 2 (blue)")
    const val COOP_SIGN = "[Co-op] Sign: needs two gamepads (one cube each)"
    const val COOP_LABEL = "CoopLabel"
    const val COOP_X_ACTION = "showcase.coop.x"
    const val COOP_Y_ACTION = "showcase.coop.y"
    const val COOP_CUBE_HALF = 0.4f

    val COOP_START_X = listOf(-1.5f, 1.5f)

    const val RATIOS_SCRIPT = "ShowcaseRatios.kts"
    const val RATIOS_STATION = "[Ratios] Station"
    const val RATIOS_CAMERA = "[Ratios] Camera (FIT)"
    const val RATIOS_BOARD = "[Ratios] Board"
    const val RATIOS_SIGN = "[Ratios] Sign: cycle the viewport aspect presets"
    const val RATIOS_BUTTON = "RatiosToggle"
    const val RATIOS_HUD_CANVAS = "[Ratios] HUD canvas"
    const val RATIOS_PANEL_CANVAS = "[Ratios] Panel canvas"
    const val RATIOS_PANEL = "RatiosPanel"

    val RATIOS_CORNERS = listOf("RatiosCornerTL", "RatiosCornerTR", "RatiosCornerBL", "RatiosCornerBR")
    const val RATIOS_MAX_ASPECT = 21f / 9f
    const val RATIOS_CORNER_WIDTH = 300f
    const val RATIOS_CORNER_HEIGHT = 56f

    const val RATIOS_PANEL_WIDTH = 1400f
    const val RATIOS_PANEL_HEIGHT = 260f

    val RATIOS_BOARD_HALF = Vector3f(1.6f, 0.9f, 0.03f)
    val RATIOS_BOARD_AT = Vector3f(0f, 1.2f, -1.2f)
    val RATIOS_CAMERA_AT = Vector3f(0f, 1.2f, 1.8f)

    const val ONLINE_SCRIPT = "ShowcaseOnline.kts"

    const val ACHIEVEMENTS_SCRIPT = "ShowcaseAchievements.kts"
    const val ACHIEVEMENTS_STATION = "[Achievements] Station"
    val ACHIEVEMENTS_STARS_NAMES = (1..3).map { "[Achievements] Star $it" }
    const val ACHIEVEMENTS_TROPHY_CASE = "[Achievements] Trophy case"
    const val ACHIEVEMENTS_SIGN = "[Achievements] Sign: press ; for a star, ' for the trophy case"
    const val ACHIEVEMENTS_STAR_ACTION = "showcase.achievements.star"
    const val ACHIEVEMENTS_TROPHY_ACTION = "showcase.achievements.trophy"
    const val ACHIEVEMENTS_STARS = "showcase.stars"
    const val ACHIEVEMENTS_STAR_GOAL = 3
    const val ACHIEVEMENTS_TROPHY = "showcase.trophy"
    const val ACHIEVEMENTS_CANVAS = "[Achievements] Panel canvas"
    const val ACHIEVEMENTS_CLOSE = "AchievementsClose"
    val ACHIEVEMENTS_ROWS = listOf("AchievementsRow1", "AchievementsRow2")
    const val ACHIEVEMENTS_LAST = "AchievementsLast"

    fun achievementSet() = AchievementSet(
        listOf(
            AchievementDefinition(
                id = ACHIEVEMENTS_STARS, titleKey = "showcase.achievements.stars.title",
                descriptionKey = "showcase.achievements.stars.description", goal = ACHIEVEMENTS_STAR_GOAL, points = 10,
            ),
            AchievementDefinition(
                id = ACHIEVEMENTS_TROPHY, titleKey = "showcase.achievements.trophy.title",
                descriptionKey = "showcase.achievements.trophy.description", points = 5,
            ),
        ),
    )

    const val STATS_SCRIPT = "ShowcaseStats.kts"
    const val STATS_STATION = "[Stats] Station"
    const val STATS_SPEED_PAD = "[Stats] Speed pad"
    const val STATS_STRENGTH_PAD = "[Stats] Strength pad"
    const val STATS_CLEAR_PAD = "[Stats] Clear pad"
    const val STATS_SIGN = "[Stats] Sign: Z speed, / strength, \\ clear"
    const val STATS_SPEED_ACTION = "showcase.stats.speed"
    const val STATS_STRENGTH_ACTION = "showcase.stats.strength"
    const val STATS_CLEAR_ACTION = "showcase.stats.clear"
    const val STATS_SPEED = "speed"
    const val STATS_STRENGTH = "strength"
    const val STATS_DAMAGE = "damage"
    const val STATS_SPEED_SECONDS = 5f
    const val STATS_STRENGTH_STACKS = 3
    val STATS_LINES = listOf("$STATS_SPEED=4:0:12", "$STATS_STRENGTH=1:0:10", "$STATS_DAMAGE=$STATS_STRENGTH*2")
    const val STATS_CANVAS = "[Stats] Panel canvas"
    const val STATS_CLOSE = "StatsClose"
    val STATS_ROWS = listOf("StatsSpeedRow", "StatsStrengthRow", "StatsDamageRow")
    const val STATS_PAD_UP = 0.15f

    const val QUESTS_SCRIPT = "ShowcaseQuests.kts"
    const val QUESTS_STATION = "[Quests] Station"
    val QUESTS_ORB_NAMES = (1..3).map { "[Quests] Orb $it" }
    const val QUESTS_DELIVERY_PAD = "[Quests] Delivery pad"
    const val QUESTS_FINALE_PAD = "[Quests] Finale pad"
    const val QUESTS_SIGN = "[Quests] Sign: F6 start, F7 orb, F8 deliver / celebrate"
    const val QUESTS_START_ACTION = "showcase.quests.start"
    const val QUESTS_REPORT_ACTION = "showcase.quests.report"
    const val QUESTS_FINISH_ACTION = "showcase.quests.finish"
    const val QUESTS_ORBS = "showcase.orbs"
    const val QUESTS_COLLECT = "collect"
    const val QUESTS_DELIVER = "deliver"
    const val QUESTS_ORB_GOAL = 3
    const val QUESTS_FINALE = "showcase.finale"
    const val QUESTS_CELEBRATE = "celebrate"
    const val QUESTS_CANVAS = "[Quests] Panel canvas"
    const val QUESTS_TRACKER_CANVAS = "[Quests] Tracker canvas"
    const val QUESTS_CLOSE = "QuestsClose"
    const val QUESTS_LAST = "QuestsLast"
    val QUESTS_STRING_SUFFIXES = listOf(
        "title", "close", "last", "none", "orbs.title", "orbs.description", "orbs.collect", "orbs.deliver",
        "finale.title", "finale.description", "finale.celebrate",
    )

    const val CURRENCIES_FILE = "game.${CurrencySet.EXTENSION}"
    const val SHOPS_FILE = "game.${ShopSet.EXTENSION}"

    fun questSet() = QuestSet(
        listOf(
            QuestDefinition(
                id = QUESTS_ORBS, titleKey = "showcase.quests.orbs.title",
                descriptionKey = "showcase.quests.orbs.description",
                objectives = listOf(
                    ObjectiveDefinition(
                        QUESTS_COLLECT, "showcase.quests.orbs.collect", goal = QUESTS_ORB_GOAL,
                    ),
                    ObjectiveDefinition(QUESTS_DELIVER, "showcase.quests.orbs.deliver"),
                ),
                rewards = listOf(ShowcaseSkills.QUEST_REWARD),
            ),
            QuestDefinition(
                id = QUESTS_FINALE, titleKey = "showcase.quests.finale.title",
                descriptionKey = "showcase.quests.finale.description",
                objectives = listOf(ObjectiveDefinition(QUESTS_CELEBRATE, "showcase.quests.finale.celebrate")),
                requires = listOf(QUESTS_ORBS), autoStart = true,
            ),
        ),
    )

    const val CURRENCY_SCRIPT = "ShowcaseCurrency.kts"
    const val CURRENCY_STATION = "[Currency] Station"
    val CURRENCY_COIN_NAMES = (1..3).map { "[Currency] Coin $it" }
    const val CURRENCY_MERCHANT = "[Currency] Merchant"
    const val CURRENCY_SIGN = "[Currency] Sign: F3 coin, F4 buy a hat"
    const val CURRENCY_COIN_ACTION = "showcase.currency.coin"
    const val CURRENCY_BUY_ACTION = "showcase.currency.buy"
    const val CURRENCY_COINS = "showcase.coins"
    const val CURRENCY_SHOP = "showcase.shop"
    const val CURRENCY_COIN_VALUE = 2L
    const val CURRENCY_HAT_PRICE = 5L
    const val CURRENCY_HAT_STOCK = 2
    const val CURRENCY_CANVAS = "[Currency] Panel canvas"
    const val CURRENCY_HUD_CANVAS = "[Currency] HUD canvas"
    const val CURRENCY_CLOSE = "CurrencyClose"
    const val CURRENCY_LAST = "CurrencyLast"
    val CURRENCY_STRING_SUFFIXES = listOf("title", "close", "coins", "none", "bought", "broke")

    fun currencySet() = CurrencySet(
        listOf(CurrencyDefinition(id = CURRENCY_COINS, nameKey = "showcase.currency.coins")),
    )

    fun shopSet() = ShopSet(
        listOf(
            ShopDefinition(
                id = CURRENCY_SHOP, nameKey = "showcase.currency.title",
                entries = listOf(
                    ShopEntry(SkateItems.HAT, mapOf(CURRENCY_COINS to CURRENCY_HAT_PRICE), stock = CURRENCY_HAT_STOCK),
                ),
            ),
        ),
    )

    const val ONLINE_RACER_SCRIPT = "OnlineRacer.lua"
    const val ONLINE_STATION = "[Online] Station"
    val ONLINE_RACERS = listOf("[Online] Racer 1 (host)", "[Online] Racer 2 (player 2 or pacer)")
    const val ONLINE_RACER_TYPE = "Racer"
    const val ONLINE_SIGN = "[Online] Sign: open Online in the area list (Host, Join, Start race)"
    const val ONLINE_START_ACTION = "showcase.online.start"
    const val ONLINE_RUN_ACTION = "showcase.online.run"
    const val ONLINE_BOARD = "showcase.online.race"

    const val ONLINE_TRACK_HALF = 4f
    val ONLINE_LANE_Z = listOf(-0.8f, 0.8f)
    const val ONLINE_RACER_HALF = 0.3f
    const val ONLINE_CANVAS = "[Online] Panel canvas"
    const val ONLINE_PANEL = "OnlinePanel"
    const val ONLINE_HOST = "OnlineHost"
    const val ONLINE_JOIN = "OnlineJoin"
    const val ONLINE_LEAVE = "OnlineLeave"
    const val ONLINE_START = "OnlineStart"
    const val ONLINE_CLOSE = "OnlineClose"
    const val ONLINE_NAME = "OnlineName"
    const val ONLINE_NAME_LENGTH = 24
    const val ONLINE_ADDRESS = "OnlineAddress"
    const val ONLINE_STATUS = "OnlineStatus"
    const val ONLINE_PHASE = "OnlinePhase"
    const val ONLINE_BOARD_TITLE = "OnlineBoardTitle"
    val ONLINE_PLAYERS = (1..2).map { "OnlinePlayer$it" }
    val ONLINE_ROWS = (1..5).map { "OnlineRow$it" }

    const val ONLINE_PANEL_WIDTH = 720f
    const val ONLINE_PANEL_HEIGHT = 400f

    val ONLINE_STRING_SUFFIXES = listOf(
        "title", "name", "address", "host", "join", "leave", "start", "close",
        "status.offline", "status.hosting", "status.joining", "status.connected", "status.failed", "status.ended",
        "phase.lobby", "phase.countdown", "phase.race", "phase.done",
        "players", "player", "player.pacer",
        "board.local", "board.online", "row", "row.empty",
    ) + NetCause.entries.map { "cause.${it.wireName}" }

    const val HUD_SCRIPT = "ShowcaseHud.kts"
    const val HUD_CONTROLLER = "[UI] HudController"
    const val HUD_GROUP = "Hud"
    const val BREATH_LABEL = "BreathLabel"
    const val PROMPT_LABEL = "PromptLabel"

    const val TRICK_LABEL = "TrickLabel"

    const val COIN_LABEL = "CoinLabel"
    const val HUD_LABEL_WIDTH = 480f
    const val VEHICLE_CAR = "[Vehicle] Car"
    const val VEHICLE_BARRIER_FRONT = "[Vehicle] Barrier Front"
    const val VEHICLE_BARRIER_BACK = "[Vehicle] Barrier Back"
    const val VEHICLE_HALF_LENGTH = 0.8f
    const val VEHICLE_BARRIER_HALF_DEPTH = 0.2f
    const val VEHICLE_START_Z = -1.5f
    const val VEHICLE_BARRIER_Z = 4.5f
    const val DRIVE_ACTION = "showcase.drive"
    const val STEER_ACTION = "showcase.steer"
    const val BRAKE_ACTION = "showcase.brake"
    private const val KEY_N = 78
    private const val KEY_I = 73
    private const val KEY_J = 74
    private const val KEY_K = 75
    private const val KEY_L = 76
    private const val KEY_O = 79
    private const val KEY_U = 85
    private const val KEY_Z = 90
    private const val KEY_APOSTROPHE = 39
    private const val KEY_SLASH = 47
    private const val KEY_SEMICOLON = 59
    private const val KEY_BACKSLASH = 92
    private const val KEY_BACKSPACE = 259
    private const val KEY_PAGE_UP = 266
    private const val KEY_PAGE_DOWN = 267
    private const val KEY_F3 = 292
    private const val KEY_F4 = 293
    private const val KEY_F6 = 295
    private const val KEY_F7 = 296
    private const val KEY_F8 = 297

    private fun coopAction(id: String, name: String, plus: Int, minus: Int) = ProjectAction(
        id = id, name = name, category = "Showcase", kind = ActionKind.AXIS,
        defaults = listOf(ActionBinding.GamepadButton(plus), ActionBinding.GamepadButton(minus, -1f)),
    )

    fun inputActions(): ProjectActionSet = ProjectActionSet(
        contexts = listOf(ShowcaseSettings.INPUT_CONTEXT),
        actions = listOf(
            ProjectAction(
                id = PING_ACTION,
                name = "Ping",
                category = "Showcase",
                defaults = listOf(ActionBinding.Key(KEY_P), ActionBinding.GamepadButton(GAMEPAD_Y)),
            ),
            ProjectAction(
                id = DRIVE_ACTION, name = "Drive", category = "Showcase", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(KEY_I), ActionBinding.Key(KEY_K, -1f)),
            ),
            ProjectAction(
                id = STEER_ACTION, name = "Steer", category = "Showcase", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(KEY_L), ActionBinding.Key(KEY_J, -1f)),
            ),
            ProjectAction(id = BRAKE_ACTION, name = "Brake", category = "Showcase", defaults = listOf(ActionBinding.Key(KEY_N))),
            coopAction(
                COOP_X_ACTION, "Co-op move X", GamepadConstants.BUTTON_DPAD_RIGHT, GamepadConstants.BUTTON_DPAD_LEFT,
            ),
            coopAction(
                COOP_Y_ACTION, "Co-op move Y", GamepadConstants.BUTTON_DPAD_UP, GamepadConstants.BUTTON_DPAD_DOWN,
            ),
            ProjectAction(
                id = ONLINE_START_ACTION, name = "Online: start race", category = "Showcase",
                defaults = listOf(ActionBinding.Key(KEY_O)),
            ),
            ProjectAction(
                id = ONLINE_RUN_ACTION, name = "Online: run", category = "Showcase",
                defaults = listOf(ActionBinding.Key(KEY_U)),
            ),
        ) + stationActions() + questActions() + currencyActions() + ShowcaseSettings.inputActions() +
            ShowcaseSkills.inputActions() + ShowcaseReplay.inputActions(),
    )

    private fun stationActions() = listOf(
        ProjectAction(
            id = ACHIEVEMENTS_STAR_ACTION, name = "Achievements: take a star", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_SEMICOLON)),
        ),
        ProjectAction(
            id = ACHIEVEMENTS_TROPHY_ACTION, name = "Achievements: open the trophy case", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_APOSTROPHE)),
        ),
        ProjectAction(
            id = STATS_SPEED_ACTION, name = "Stats: speed boost", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_Z)),
        ),
        ProjectAction(
            id = STATS_STRENGTH_ACTION, name = "Stats: strength stack", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_SLASH)),
        ),
        ProjectAction(
            id = STATS_CLEAR_ACTION, name = "Stats: clear the buffs", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_BACKSLASH)),
        ),
        ProjectAction(
            id = CRATES_ACTION, name = "Terrain: take the crates", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_BACKSPACE)),
        ),
        ProjectAction(
            id = CUTSCENE_ACTION, name = "Animation: play the cutscene", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_PAGE_UP)),
        ),
        Instructions.TOGGLE.copy(
            defaults = listOf(ActionBinding.Key(KEY_PAGE_DOWN)) +
                Instructions.TOGGLE.defaults.filter { it !is ActionBinding.Key },
        ),
    )

    private fun currencyActions() = listOf(
        ProjectAction(
            id = CURRENCY_COIN_ACTION, name = "Currency: pick up a coin", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_F3)),
        ),
        ProjectAction(
            id = CURRENCY_BUY_ACTION, name = "Currency: buy a hat", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_F4)),
        ),
    )

    private fun questActions() = listOf(
        ProjectAction(
            id = QUESTS_START_ACTION, name = "Quests: start the orb hunt", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_F6)),
        ),
        ProjectAction(
            id = QUESTS_REPORT_ACTION, name = "Quests: collect an orb", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_F7)),
        ),
        ProjectAction(
            id = QUESTS_FINISH_ACTION, name = "Quests: deliver or celebrate", category = "Showcase",
            defaults = listOf(ActionBinding.Key(KEY_F8)),
        ),
    )

    fun writeScripts(assetsDir: File) {
        val dir = File(assetsDir, "Scripts").also { it.mkdirs() }
        listOf(
            SEED_SCRIPT, INPUT_SCRIPT, VEHICLE_SCRIPT, PICKER_SCRIPT, HUD_SCRIPT, CONTACTS_SCRIPT, COOP_SCRIPT,
            RATIOS_SCRIPT, ONLINE_SCRIPT, ACHIEVEMENTS_SCRIPT, STATS_SCRIPT,
            QUESTS_SCRIPT, CURRENCY_SCRIPT, ShowcaseSkills.SCRIPT, ShowcaseSigns.SCRIPT,
            ShowcaseSettings.SCRIPT, ShowcaseClouds.SCRIPT, ShowcaseReplay.SCRIPT,
        ).forEach { name ->
            val resource = "/templates/showcase/$name"
            val source = FeatureShowcase::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
            source.use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
        }
        val data = File(assetsDir, "Data").also { it.mkdirs() }
        File(data, AchievementSet.FILE_NAME).writeText(achievementSet().encode())
        File(data, QuestSet.FILE_NAME).writeText(questSet().encode())
        File(data, SkillSet.FILE_NAME).writeText(ShowcaseSkills.skillSet().encode())
        File(data, CURRENCIES_FILE).writeText(currencySet().encode())
        File(data, SHOPS_FILE).writeText(shopSet().encode())
    }

    val CODE_MODULE_FILES = listOf("Spinner.kt", "ZoneLegend.kt", "ShowcaseGame.kt")
    const val COINS_SCRIPT = "Coins.lua"
    val CODE_FILES = CODE_MODULE_FILES + COINS_SCRIPT + ONLINE_RACER_SCRIPT

    const val SPINNER_TYPE = "showcase.Spinner"
    const val COIN_TYPE = "Coin"
    const val COIN_PREFIX = "[Surfaces] Coin "
    const val COIN_COUNT = 3
    const val COIN_DEGREES_PER_SECOND = 180f
    const val COIN_RADIUS = 0.9

    const val COIN_START_Z = 1.5f
    const val COIN_SPACING = 2.5f
    const val COIN_HEIGHT = 0.6f
    const val SPIN_OPTION = "showcase.spin"

    fun writeCode(projectDir: File) {
        val dir = File(projectDir, CODE_DIR).also { it.mkdirs() }
        CODE_FILES.forEach { name ->
            val resource = "/templates/showcase/code/$name"
            val source = FeatureShowcase::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
            source.use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
        }
    }

    fun coinName(index: Int) = COIN_PREFIX + (index + 1)

    fun writeInputActions(projectDir: File) {
        File(projectDir, ProjectActionSet.DEFAULT_PATH).apply { parentFile.mkdirs() }.writeText(inputActions().toJson())
    }

    const val MINIMAP = "[UI] Minimap"
    const val MAP_BUTTON = "MapButton"
    const val MAP_CANVAS = "[UI] Map"

    const val OVERLAY_CANVAS = "[UI] Canvas"
    const val MAP_CLOSE = "MapClose"
    const val MAP_TARGET = "Camera"

    val MAP_CHARACTERS: List<Pair<String, Vector4f>> get() = listOf(
        AI_GUARD to Vector4f(0.3f, 0.6f, 1f, 1f),
        AI_RUSHER to Vector4f(1f, 0.25f, 0.2f, 1f),
        AI_FOLLOWER to Vector4f(0.3f, 1f, 0.4f, 1f),
    )

    fun mapMarkerName(character: String) = "Marker $character"

    val MAP_WORLD = MapBounds(
        ZONE_FLOORS.minOf { it.second.minX } - 2f,
        ZONE_FLOORS.minOf { it.second.minZ } - 2f,
        ZONE_FLOORS.maxOf { it.second.maxX } + 2f,
        ZONE_FLOORS.maxOf { it.second.maxZ } + 2f,
    )
    const val MINIMAP_VIEW = 200f
    const val MINIMAP_SIZE = 240f

    const val FOG_TOGGLE_BUTTON = "FogToggle"
    const val WIND_TOGGLE_BUTTON = "WindToggle"
    const val REROLL_BUTTON = "RerollIsland"

    const val HEADER = "Header"
    const val LEGEND_PANEL = ShowcaseLegend.PANEL
    const val TOOLBAR = "Toolbar"
    const val WIDGET_PANEL = "WidgetPanel"
    const val MAP_CORNER = "MapCorner"

    val PREFAB_PIECES = listOf(
        PrefabType.LEDGE, PrefabType.HUBBA, PrefabType.MANUAL_PAD, PrefabType.GRIND_BOX, PrefabType.FUNBOX,
        PrefabType.RAIL, PrefabType.HANDRAIL, PrefabType.KINKED_RAIL, PrefabType.STAIRS_3, PrefabType.STAIRS_5,
        PrefabType.EURO_GAP, PrefabType.KICKER, PrefabType.BANK, PrefabType.QUARTER_PIPE, PrefabType.CRATE, PrefabType.BARREL, PrefabType.BENCH,
    )

    val STRING_KEYS = listOf("showcase.title", "showcase.hint", "showcase.areas", "showcase.text", "showcase.button", "showcase.overview", "showcase.fog_toggle", "showcase.wind_toggle", "showcase.reroll", "showcase.seed", "showcase.input", "showcase.coop", "showcase.font", "showcase.city.attribution") +
        listOf("toggle", "panel", "hint", "tl", "tr", "bl", "br").map { "showcase.ratios.$it" } +
        ONLINE_STRING_SUFFIXES.map { "showcase.online.$it" } +
        listOf(
            "title", "close", "stars.title", "stars.description", "trophy.title", "trophy.description",
            "row.locked", "row.unlocked", "none", "last",
        ).map { "showcase.achievements.$it" } +
        listOf("title", "close", "speed", "strength", "damage").map { "showcase.stats.$it" } +
        QUESTS_STRING_SUFFIXES.map { "showcase.quests.$it" } +
        CURRENCY_STRING_SUFFIXES.map { "showcase.currency.$it" } +
        ShowcaseSkills.STRING_KEYS +
        ShowcaseClouds.STRING_KEYS +
        ShowcaseReplay.STRING_KEYS +
        AREAS.map { "showcase.area.${it.key}" } +
        ShowcaseLegend.STRING_KEYS +
        listOf("showcase.map.open", "showcase.map.title", "showcase.map.close", "showcase.map.hint") +
        AREAS.map { "showcase.map.${it.key}" } +
        AREAS.map { ShowcaseSigns.key(it.key) } +
        ShowcaseSigns.STRING_KEYS +
        ShowcaseSettings.STRING_KEYS

    const val OVERVIEW = "overview"

    const val WEAPONS_PLAYER = "[Weapons] Player"
    const val WEAPONS_CAMERA = "[Weapons] Camera"
    val WEAPONS_GUARDS = linkedMapOf(
        "[Weapons] Pistol guard" to WeaponSamples.PISTOL, "[Weapons] Rifle guard" to WeaponSamples.RIFLE,
    )
    private const val WEAPONS_GUARD_OFFSET = 1.25f
    private const val WEAPONS_ASSETS = "Assets/"
    const val WEAPONS_BACKSTOP = "[Weapons] Backstop"
    val WEAPONS_PICKUP_NAMES = listOf(
        "[Weapons] Rifle", "[Weapons] Shotgun", "[Weapons] Launcher",
        "[Weapons] Pistol ammo", "[Weapons] Rifle ammo", "[Weapons] Shells", "[Weapons] Grenades",
    )

    val WEAPONS_MORE_PICKUPS = linkedMapOf(
        WeaponSamples.SMG to "[Weapons] SMG", WeaponSamples.SNIPER to "[Weapons] Sniper",
        WeaponSamples.ROCKET to "[Weapons] Rocket launcher", WeaponSamples.FRAG to "[Weapons] Frag",
        WeaponSamples.FLASH to "[Weapons] Flash", WeaponSamples.SMOKE to "[Weapons] Smoke",
        WeaponSamples.MOLOTOV to "[Weapons] Molotov", WeaponSamples.C4 to "[Weapons] C4",
    )
    val WEAPONS_CRATE_NAMES = listOf("[Weapons] Crate 1", "[Weapons] Crate 2", "[Weapons] Crate 3")
    val WEAPONS_DUMMY_NAMES = listOf("[Weapons] Dummy 1", "[Weapons] Dummy 2", "[Weapons] Dummy 3", "[Weapons] Dummy 4")
    private const val WEAPONS_PER_SIDE = 6
    const val WEAPONS_DUMMY_HEALTH = 500f
    const val WEAPONS_CRATE_STRENGTH = 60f
    const val WEAPONS_BARE_CRATE_STRENGTH = 40f
    const val WEAPONS_BARREL = "[Weapons] Barrel"
    const val WEAPONS_COVER = "[Weapons] Cover"
    val WEAPONS_PANEL_SURFACES = listOf(SurfaceTypes.WOOD.id, SurfaceTypes.METAL.id, SurfaceTypes.CONCRETE.id)
    fun weaponsPanel(surface: String) = "[Weapons] Panel: $surface"
    const val WEAPONS_BLAST_RADIUS = 4f
    const val WEAPONS_BLAST_DAMAGE = 120f
    const val WEAPONS_BLAST_IMPULSE = 100f

    const val OVERVIEW_PITCH = 29f

    const val FOCUS_PITCH = 35f
    const val ZONE_PITCH = 45f

    fun overviewTarget(): CameraFocusTarget {
        val pads = ShowcaseLayout.PLACEMENTS.map { it.padFootprint }
        val all = ShowcaseLayout.Footprint(
            pads.minOf { it.minX }, pads.maxOf { it.maxX }, pads.minOf { it.minZ }, pads.maxOf { it.maxZ },
        )
        val lookAt = ShowcaseFraming.lookAt(all)
        val distance = ShowcaseFraming.distanceToFit(all, OVERVIEW_PITCH)
        val eye = ShowcaseFraming.backDirection(OVERVIEW_PITCH).mul(distance).add(lookAt)
        return focusTargetLookingAt(OVERVIEW, eye, lookAt, focusButtonName(OVERVIEW))
    }

    fun focusTarget(area: Area): CameraFocusTarget = when (area.key) {
        "city" -> cityFocusTarget(area)
        "weapons" -> weaponsFocusTarget(area)
        ShowcaseClouds.AREA -> ShowcaseClouds.focusTarget(area.center)
        else -> footprintTarget(area)
    }

    private fun footprintTarget(area: Area): CameraFocusTarget {
        val footprint = ShowcaseLayout.footprint(area.key)
        val lookAt = ShowcaseFraming.lookAt(footprint)
        val distance = ShowcaseFraming.distanceToFit(footprint, FOCUS_PITCH)
        val eye = ShowcaseFraming.backDirection(FOCUS_PITCH).mul(distance).add(lookAt)
        return focusTargetLookingAt(area.key, eye, lookAt, focusButtonName(area.key))
    }

    fun zoneTarget(zone: ShowcaseLayout.Zone): CameraFocusTarget {
        val extent = ShowcaseLayout.extent(zone)
        val lookAt = ShowcaseFraming.lookAt(extent)
        val distance = ShowcaseFraming.distanceToFit(extent, ZONE_PITCH)
        val eye = ShowcaseFraming.backDirection(ZONE_PITCH).mul(distance).add(lookAt)
        val key = zoneFocusKey(zone)
        return focusTargetLookingAt(key, eye, lookAt, focusButtonName(key))
    }

    fun zoneFocusKey(zone: ShowcaseLayout.Zone) = "zone_${zone.key}"

    private fun cityFocusTarget(area: Area): CameraFocusTarget {
        val lookAt = Vector3f(CITY_CENTER).add(0f, 5f, 0f)
        val pitch = Math.toRadians(FOCUS_PITCH.toDouble())
        val eye = Vector3f(0f, sin(pitch).toFloat(), cos(pitch).toFloat()).mul(CITY_FOCUS_DISTANCE).add(lookAt)
        return focusTargetLookingAt(area.key, eye, lookAt, focusButtonName(area.key))
    }

    const val CITY_FOCUS_DISTANCE = 340f

    private fun weaponsFocusTarget(area: Area): CameraFocusTarget {
        val eye = Vector3f(area.center).add(WEAPONS_EYE)
        val lookAt = Vector3f(area.center).add(WEAPONS_LOOK_AT)
        return focusTargetLookingAt(area.key, eye, lookAt, focusButtonName(area.key))
    }

    private val WEAPONS_EYE = Vector3f(-20.5f, 6f, 4f)
    private val WEAPONS_LOOK_AT = Vector3f(-4.5f, 0.5f, 0f)

    fun focusButtonName(key: String) = "Focus_$key"

    fun areaName(area: Area) = "[${area.label}] Area"

    fun padName(area: Area) = "[${area.label}] Pad"

    private val AREA_OF_PREFIX =
        mapOf("Combat" to "Items", "Gameplay" to "Animation", "Camera" to "Animation", "Input" to "Audio")

    fun areaLabelOf(name: String): String? {
        val end = name.indexOf(']')
        if (!name.startsWith("[") || end < 1) return null
        val prefix = name.substring(1, end)
        val label = AREA_OF_PREFIX[prefix] ?: prefix
        return label.takeIf { AREAS.any { it.label == label } }
    }

    fun populate(target: Scene, prefabs: PrefabsGenerator, city: City? = null): Scene =
        Builder(prefabs.referencesOnly(), city).populate(target)

    private class Builder(private val prefabs: PrefabsGenerator, private val city: City?) {
        private val assets get() = prefabs.projectAssetsDir
        private lateinit var scene: Scene

        fun populate(target: Scene): Scene {
            scene = target
            scene.addComponent(ScenePhysicsComponent())
                .addComponent(GridLines())
                .addComponent(postProcess())
                .addComponent(EnvironmentComponent(skyTexture = ShowcaseSky.texture(assets), fogColor = Vector3f(0.75f, 0.78f, 0.82f), renderFog = false, fogCycleButton = FOG_TOGGLE_BUTTON, windCycleButton = WIND_TOGGLE_BUTTON))
            SceneSun.addDefaults(scene)
            val overview = overviewTarget()
            add(GameObject("Camera")
                .addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(overview.position), rotation = Vector3f(overview.rotation)))
                .addComponent(CameraFocusComponent((listOf(overview) + ShowcaseLayout.ZONES.map(::zoneTarget) + AREAS.map(::focusTarget)).toMutableList()))
                .addComponent(FreeFlyCameraComponent())
                .addComponent(AudioListener()))
            ZONE_FLOORS.forEach { (zone, f) ->
                add(staticBox(zoneFloorName(zone), Vector3f(f.centerX, FLOOR_CENTER.y, f.centerZ),
                    Vector3f((f.maxX - f.minX) / 2f, FLOOR_HALF.y, (f.maxZ - f.minZ) / 2f), Vector4f(zone.color)))
            }
            AREAS.forEach(::areaGroup)
            lights(); shadows(); materials(); particles()
            physics(); joints(); vehicle(); audio(); input()
            prefabLibrary(); netcode(); animation(); fog(); clouds(); replay()
            nature(); terrainArea(); items(); postFx(); cityArea(); surfacesArea(); destructionArea(); swimArea(); aiArea(); coopArea(); ui()
            ratiosArea(); ratiosUi()
            onlineArea(); onlineUi()
            achievementsArea(); achievementsUi()
            statsArea(); statsUi()
            questsArea(); questsUi()
            currencyArea(); currencyUi()
            ShowcaseSkills.station(at(ShowcaseSkills.AREA, 0f, 0f, 0f), assets).forEach(::add)
            add(ShowcaseSkills.panel())
            add(ShowcaseSkills.treeScreen())
            weaponsArea()
            val signScript = if (assets.isBlank()) null else assets + "Scripts/" + ShowcaseSigns.SCRIPT
            ShowcaseSigns.demo(at(ShowcaseSigns.AREA, 0f, 0f, 0f), signScript).forEach(::add)
            add(GameObject(FIRST_PERSON_CAMERA)
                .addComponent(CameraComponent(fov = 70f, nearPlane = 0.05f))
                .addComponent(Transform(at("animation", 0f, 1.75f, 0.25f)))
                .addComponent(FirstPersonCameraComponent(targetName = FIRST_PERSON_TARGET)))
            add(GameObject(CAMERA_CYCLE)
                .addComponent(Transform(at("animation", 0f, 0f, 0f)))
                .addComponent(CameraCycleComponent(cameraNames = CAMERA_CYCLE_CAMERAS.joinToString(", "), actionId = CameraCycle.ACTION)))
            takeControl()
            combat()
            if (assets.isNotBlank() && File(assets).isDirectory) {
                writeScripts(File(assets))
                writeControllers(File(assets))
                writeItems(File(assets))
                writeSkeletonConfig(File(assets))
                writeImportedModel(File(assets))
            }
            add(GameObject("[UI] SeedController").addComponent(ScriptComponent(assets + "Scripts/" + SEED_SCRIPT)))
            add(GameObject("[UI] InputController").addComponent(ScriptComponent(assets + "Scripts/" + INPUT_SCRIPT)))
            add(GameObject(HUD_CONTROLLER).addComponent(ScriptComponent(assets + "Scripts/" + HUD_SCRIPT)))
            add(ShowcaseSettings.controller(assets))
            TemplateScreens.addTo(scene, SCREENS, prefix = "[UI] ")
            groupByArea()
            return scene
        }

        private fun groupByArea() {
            val groups = AREAS.associate { it.label to scene.children.single { go -> go.name == areaName(it) } }
            scene.children.toList().forEach { go ->
                if (go in groups.values) return@forEach
                val label = areaLabelOf(go.name) ?: return@forEach
                groups[label]?.addChild(go)
            }
        }

        private fun areaGroup(area: Area) {
            val pad = mesh(
                padName(area), EngineDefaults.Models.CUBE, Vector3f(area.center).add(0f, 0.01f, 0f),
                Vector3f(area.size.x, 0.01f, area.size.z), Material(baseColor = area.color), castShadow = false,
            )
            val group = add(GameObject(areaName(area)).addComponent(Transform()))
            group.addChild(pad)
            group.addChild(ShowcaseSigns.floorLabel(area))
        }

        private fun add(go: GameObject): GameObject = go.also { scene.addChild(it) }

        private fun combat() {
            scene.findFirstByName(ITEMS_WEARER)
                ?.addComponent(RigidBody3D(0f, BodyType.Static))
                ?.addComponent(CapsuleCollider3D(0.3f, 1.1f, offset = Vector3f(0f, 0.85f, 0f)))
            val dark = Material(baseColor = Vector4f(0.25f, 0.25f, 0.3f, 1f))
            add(mesh(COMBAT_TURRET, EngineDefaults.Models.CYLINDER, at("items", -1f, 0.6f, 3f), Vector3f(0.12f, 0.6f, 0.12f), dark, rotation = Vector3f(0f, 180f, 0f))
                .addComponent(AttackComponent(
                    AttackKind.RANGED, interval = TURRET_INTERVAL, cooldown = 0f, damage = 5f, damageType = "fire",
                    range = 6f, height = 0.6f, attackClip = WeaponSounds.MUTED, hitClip = WeaponSounds.MUTED,
                )))
            add(targetCrate(MELEE_CRATE, at("items", 0.8f, 0.3f, -2.5f), TARGET_CRATE_HEALTH))
            add(targetCrate(AREA_CRATE, at("items", 2.4f, 0.3f, -2.5f), TARGET_CRATE_HEALTH))
            add(mesh(COMBAT_HAMMER, EngineDefaults.Models.CUBE, at("items", 0.8f, 0.3f, -1.2f), Vector3f(0.08f, 0.3f, 0.08f), dark, rotation = Vector3f(0f, 180f, 0f))
                .addComponent(AttackComponent(AttackKind.MELEE, interval = 1.5f, cooldown = 0f, damage = 12f, range = 1.2f, radius = 0.3f, height = 0f)))
            add(mesh(COMBAT_MINE, EngineDefaults.Models.CYLINDER, at("items", 2.4f, 0.03f, -1.6f), Vector3f(0.25f, 0.03f, 0.25f),
                Material(baseColor = Vector4f(0.7f, 0.15f, 0.1f, 1f)))
                .addComponent(AttackComponent(AttackKind.AREA, interval = 3f, cooldown = 0f, damage = 20f, radius = 1.5f, height = 0.3f)))

            add(targetCrate(SPARRING_CRATE, at("animation", WALKER_X + 0.9f, 0.7f, WALKER_Z), 60f, Vector3f(0.3f, 0.7f, 0.3f)))
            scene.findFirstByName(WALKER)?.apply {
                listOf(
                    WALKER_MELEE to AttackComponent(AttackKind.MELEE, Combat.MELEE, damage = 20f, range = 1.2f, radius = 0.35f, height = 1f),
                    WALKER_RANGED to AttackComponent(AttackKind.RANGED, Combat.RANGED, damage = 10f, range = 15f, height = 1.1f),
                    WALKER_AREA to AttackComponent(AttackKind.AREA, Combat.AREA, cooldown = 1f, damage = 25f, radius = 2.5f, height = 0.5f),
                ).forEach { (name, attack) -> addChild(GameObject(name).addComponent(Transform()).addComponent(attack)) }
            }
        }

        private fun weaponsArea() {
            add(GameObject(WEAPONS_PLAYER).apply {
                val start = at("weapons", -WEAPONS_HALF_LENGTH + 1.5f, 0.05f, 0f)
                addComponent(Transform(start, Vector3f(1f), Vector3f(0f, 90f, 0f)))
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = WALKER_HEIGHT - 2f * WALKER_RADIUS, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.NONE))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent())
                addComponent(HealthComponent(max = WALKER_HEALTH))
                WeaponSamples.arm(this, listOf(WeaponSamples.PISTOL), mapOf(WeaponSamples.AMMO_PISTOL to 36))
                addComponent(TakeControlComponent(cameraName = WEAPONS_CAMERA))
                addChild(WeaponSamples.firstPersonArms(prefabs, WEAPONS_ASSETS))
            })
            WEAPONS_GUARDS.entries.forEachIndexed { i, (name, weapon) ->
                val side = if (i == 0) 1f else -1f
                val spot = at("weapons", -WEAPONS_HALF_LENGTH + 3f, 0f, side * WEAPONS_GUARD_OFFSET)
                add(prefabs.spawnAnimatedCharacter(name, spot, EngineDefaults.Animations.IDLE_0).apply {
                    getComponent<Transform>()?.rotation?.set(0f, -90f - side * 45f, 0f)
                    WeaponSamples.giveWeapon(this, WEAPONS_ASSETS, weapon)
                })
            }
            add(GameObject(WEAPONS_CAMERA)
                .addComponent(CameraComponent(fov = 70f, nearPlane = 0.05f))
                .addComponent(Transform(at("weapons", -WEAPONS_HALF_LENGTH + 1.5f, 1.65f, 0f)))
                .addComponent(FirstPersonCameraComponent(targetName = WEAPONS_PLAYER, eyeHeight = 1.6f, forwardOffset = 0.1f, pitch = 0f)))
            val x = -WEAPONS_HALF_LENGTH + 4f
            val offers = listOf(
                Triple(WeaponSamples.RIFLE, WeaponSamples.AMMO_RIFLE, 60),
                Triple(WeaponSamples.SHOTGUN, WeaponSamples.AMMO_SHELLS, 12),
                Triple(WeaponSamples.LAUNCHER, WeaponSamples.AMMO_GRENADES, 4),
            )
            offers.forEachIndexed { i, (weapon, ammo, count) ->
                val offer = WeaponSamples.Offer(weapon, ammo, count)
                add(WeaponSamples.pickup(WEAPONS_PICKUP_NAMES[i], at("weapons", x + i * 0.8f, 0.1f, 1f), offer))
            }
            listOf(
                WeaponSamples.AMMO_PISTOL to 24, WeaponSamples.AMMO_RIFLE to 60, WeaponSamples.AMMO_SHELLS to 12,
                WeaponSamples.AMMO_GRENADES to 4,
            ).forEachIndexed { i, (ammo, count) ->
                val spot = at("weapons", x + i * 0.8f, 0.1f, -1f)
                val offer = WeaponSamples.Offer(ammoItem = ammo, ammoCount = count)
                add(WeaponSamples.pickup(WEAPONS_PICKUP_NAMES[offers.size + i], spot, offer))
            }
            WeaponSamples.weaponSet().weapons.filter { it.id in WEAPONS_MORE_PICKUPS }.forEachIndexed { i, weapon ->
                val side = i / WEAPONS_PER_SIDE
                val along = -7.6f + (i % WEAPONS_PER_SIDE + side * 4) * 0.8f
                val spot = at("weapons", along, 0.1f, if (side == 0) 1f else -1f)
                val offer = WeaponSamples.Offer(weapon.id, weapon.ammoType, if (weapon.magazineSize > 1) 30 else 5)
                add(WeaponSamples.pickup(WEAPONS_MORE_PICKUPS.getValue(weapon.id), spot, offer))
            }
            weaponsTargets()
        }

        private fun weaponsTargets() {
            listOf(-2f to 0.6f, 3f to -0.6f, 8f to 0.6f).forEachIndexed { i, (dx, dz) ->
                val spot = at("weapons", dx, 0.5f, dz)
                add(
                    if (i == 0) {
                        bareCrate(WEAPONS_CRATE_NAMES[i], spot, WEAPONS_BARE_CRATE_STRENGTH, Vector3f(0.5f))
                    } else {
                        targetCrate(WEAPONS_CRATE_NAMES[i], spot, WEAPONS_CRATE_STRENGTH, Vector3f(0.5f))
                    },
                )
            }
            listOf(-6f to -0.8f, 0f to 0.8f, 6f to -0.8f, 11f to 0.8f).forEachIndexed { i, (dx, dz) ->
                add(mesh(WEAPONS_DUMMY_NAMES[i], EngineDefaults.Models.CYLINDER, at("weapons", dx, 0.9f, dz), Vector3f(0.35f, 0.9f, 0.35f),
                    Material(baseColor = Vector4f(0.85f, 0.3f, 0.25f, 1f)))
                    .addComponent(RigidBody3D(0f, BodyType.Static))
                    .addComponent(BoxCollider3D(Vector3f(1f)))
                    .addComponent(HealthComponent(max = WEAPONS_DUMMY_HEALTH)))
            }
            add(prefabs.spawn(PrefabType.BARREL, at("weapons", 9.6f, CYLINDER_MODEL_HEIGHT * 0.3f / 2f, -0.9f)).apply {
                name = WEAPONS_BARREL
                getComponent<RenderComponent>()?.material?.baseColor?.set(0.8f, 0.15f, 0.1f, 1f)
                addComponent(
                    DestructibleComponent(
                        mode = DestructionMode.REMOVE, integrity = WEAPONS_BARE_CRATE_STRENGTH, surface = "metal",
                        explosionRadius = WEAPONS_BLAST_RADIUS, explosionDamage = WEAPONS_BLAST_DAMAGE,
                        explosionImpulse = WEAPONS_BLAST_IMPULSE,
                    ),
                )
            })
            val cover = Vector3f(1.4f, 1f, 0.08f)
            add(staticBox(WEAPONS_COVER, at("weapons", 11f, 1f, 0f), cover, Vector4f(0.3f, 0.3f, 0.32f, 1f)))
            val wall = at("weapons", WEAPONS_HALF_LENGTH + 0.3f, 1.5f, 0f)
            weaponsPanels()
            add(staticBox(WEAPONS_BACKSTOP, wall, Vector3f(0.3f, 1.5f, 1.5f), Vector4f(0.3f, 0.3f, 0.32f, 1f)))
        }

        private fun weaponsPanels() {
            val textures = listOf(
                EngineDefaults.Textures.WOOD_TAN, EngineDefaults.Textures.METAL,
                EngineDefaults.Textures.CONCRETE_SIMPLE,
            )
            WEAPONS_PANEL_SURFACES.forEachIndexed { i, surface ->
                val x = WEAPONS_PANELS_X + i * WEAPONS_PANEL_STEP
                val spot = at("weapons", x, WEAPONS_PANEL_HALF.y, WEAPONS_PANEL_Z)
                val material = Material(baseColorTexture = Texture(filePath = textures[i]), surface = surface)
                add(
                    mesh(weaponsPanel(surface), EngineDefaults.Models.CUBE, spot, WEAPONS_PANEL_HALF, material)
                        .addComponent(RigidBody3D(0f, BodyType.Static))
                        .addComponent(BoxCollider3D(Vector3f(1f))),
                )
            }
        }

        private fun targetCrate(name: String, pos: Vector3f, health: Float, half: Vector3f = Vector3f(0.3f)) =
            bareCrate(name, pos, health, half).addComponent(HealthComponent(max = health))

        private fun bareCrate(name: String, pos: Vector3f, integrity: Float, half: Vector3f) =
            mesh(name, EngineDefaults.Models.CUBE, pos, half,
                Material(baseColor = Vector4f(0.75f, 0.55f, 0.3f, 1f), surface = SurfaceTypes.WOOD.id))
                .addComponent(RigidBody3D(10f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, integrity = integrity, impactThreshold = 100f,
                    maxRuntimePieces = 8, breakImpulse = 1.5f, surface = "wood"))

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
            add(mesh("[Shadows] Caster", EngineDefaults.Models.CUBE, at("shadows", -3f, 1f, 0f), Vector3f(0.6f, 1f, 0.6f)))
            add(mesh("[Shadows] TallPillar", EngineDefaults.Models.CUBE, at("shadows", 0f, 2.5f, -2f), Vector3f(0.3f, 2.5f, 0.3f)))
            add(mesh("[Shadows] NoCaster", EngineDefaults.Models.CUBE, at("shadows", 3.5f, 0.6f, 2f), Vector3f(0.6f), castShadow = false))
            add(mesh("[Shadows] SpotTarget", EngineDefaults.Models.SPHERE, at("shadows", 3f, 0.8f, -1f), Vector3f(0.8f)))
            add(node("[Shadows] Spot", at("shadows", 3f, 5f, -1f))
                .addComponent(SpotLightComponent(direction = Vector3f(0f, -1f, 0f), intensity = 6f, cutOff = 25f, outerCutOff = 32f)))
            add(node("[Shadows] Point", at("shadows", -1.5f, 1.5f, 2f))
                .addComponent(PointLightComponent(color = Vector3f(1f, 0.8f, 0.5f), intensity = 3f)))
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
            CHART_IMPORTS.forEachIndexed { i, (label, settings) ->
                val file = File(File(assets, CHART_DIR), "ShowcaseChart$label.png")
                if (File(assets).isDirectory) runCatching { writeChart(file, settings) }
                add(mesh("[Materials] $label Texture", EngineDefaults.Models.CUBE, at("materials", -1.5f + 1.5f * i, 0.3f, 3.8f), Vector3f(0.45f),
                    Material(baseColorTexture = Texture(filePath = file.path))))
            }
            add(mesh("[Materials] Transparent", EngineDefaults.Models.CUBE, at("materials", 3f, 0.7f, -2f), Vector3f(0.7f),
                Material(baseColor = Vector4f(0.2f, 0.6f, 1f, 0.4f), alphaMode = AlphaMode.BLEND)))
            add(mesh("[Materials] Mirror", EngineDefaults.Models.SPHERE, at("materials", -5f, 0.95f, -2f), Vector3f(1.35f),
                Material(baseColor = Vector4f(0.95f, 0.95f, 0.95f, 1f), metallicFactor = 1f, roughnessFactor = 0.02f)))
            val asset = ASSET_MATERIAL
            val file = File(File(assets, ASSET_MATERIAL_DIR), "$ASSET_MATERIAL_NAME.${MaterialAsset.EXTENSION}")
            if (File(assets).isDirectory) runCatching { file.parentFile.mkdirs(); asset.save(file) }
            add(mesh("[Materials] Asset", EngineDefaults.Models.SPHERE, at("materials", 5f, 0.8f, -2f), Vector3f(0.7f),
                asset.toMaterial { Texture(filePath = it) }).also { it.requireComponent<RenderComponent>().materialPath = file.path })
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
                startSize = 0.12f, endSize = 0.02f, additive = true, softness = 0f,
                startColor = Vector4f(1f, 0.95f, 0.5f, 1f), endColor = Vector4f(1f, 0.5f, 0.1f, 0f),
            )))
            add(node("[Particles] Fountain", at("particles", 4f, 0.1f, 0f)).addComponent(ParticleEmitter(
                shape = EmissionShape.CONE, coneAngle = 8f, emissionRate = 80f, maxParticles = 512, lifetimeMin = 1.2f,
                lifetimeMax = 1.6f, speedMin = 6f, speedMax = 7f, gravity = Vector3f(0f, -9.81f, 0f),
                startSize = 0.15f, endSize = 0.08f, softness = 0f,
                startColor = Vector4f(0.4f, 0.7f, 1f, 0.9f), endColor = Vector4f(0.6f, 0.8f, 1f, 0f),
            )))
            add(node("[Particles] Powder (lit)", at("particles", -1.6f, 0.4f, 3.2f)).addComponent(powder(lit = true)))
            add(node("[Particles] Powder (own colour)", at("particles", 1.6f, 0.4f, 3.2f))
                .addComponent(powder(lit = false)))
            add(node("[Particles] Powder lamp", at("particles", 0f, 1f, 3.2f)).addComponent(
                PointLightComponent(color = Vector3f(1f, 0.45f, 0.1f), intensity = 5f, linear = 0.7f, quadratic = 1.8f),
            ))
        }

        private fun powder(lit: Boolean) = ParticleEmitter(
            shape = EmissionShape.SPHERE, shapeRadius = 0.4f, emissionRate = 30f, lifetimeMin = 1f, lifetimeMax = 2f,
            speedMin = 0.1f, speedMax = 0.4f, startSize = 0.3f, endSize = 0.9f, lit = lit,
            startColor = Vector4f(1f, 1f, 1f, 0.8f), endColor = Vector4f(1f, 1f, 1f, 0f),
        )

        private fun physics() {
            (0 until 5).forEach { i ->
                add(mesh("[Physics] Box_$i", EngineDefaults.Models.CUBE, at("physics", -1.5f, 0.5f + i * 1.1f, 0f), Vector3f(0.5f),
                    Material(baseColor = Vector4f(0.8f, 0.5f, 0.3f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f))))
            }
            (0 until SOLVER_TOWER_BOXES).forEach { i ->
                add(mesh("$SOLVER_TOWER$i", EngineDefaults.Models.CUBE, at("physics", -4.5f, 0.5f + i * 1.1f, -3.5f), Vector3f(0.5f),
                    Material(baseColor = Vector4f(0.3f, 0.5f, 0.85f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f))))
            }
            val ball = mesh("[Physics] Ball", EngineDefaults.Models.SPHERE, at("physics", 2f, 6f, 0f), Vector3f(0.5f))
                .addComponent(RigidBody3D(2f)).addComponent(CapsuleCollider3D(0.7f, 0.01f))
            if (assets.isNotBlank()) ball.addComponent(ScriptComponent(assets + "Scripts/" + CONTACTS_SCRIPT))
            add(ball)
            val corners = listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z -> Vector3f(x, y, z) } } }
            add(mesh(CUSTOM_HULL, EngineDefaults.Models.CUBE, at("physics", -4f, 3f, 1f), Vector3f(0.4f),
                Material(baseColor = Vector4f(0.4f, 0.7f, 0.9f, 1f)))
                .addComponent(RigidBody3D(1f)).addComponent(CustomCollider3D(corners)))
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

        private fun colliderKinds() {
            add(prefabs.spawn(PrefabType.BANK, at("physics", -4f, 0f, 3.5f)).apply { name = "[Physics] Compound hull bank" })
            val bank = checkNotNull(PrefabCatalog.shape(PrefabType.BANK)) { "The bank prefab has no shape" }
            val meshCollider = meshColliderFromTriangles(bank.mesh.triangles())
            add(prefabs.spawn(PrefabType.BANK, at("physics", 4f, 0f, 3.5f)).apply {
                name = "[Physics] Triangle mesh bank"
                components.filter { it is Collider3D }.forEach { removeComponent(it) }
            }.addComponent(meshCollider))
            listOf("hull" to -4f, "mesh" to 4f).forEach { (kind, x) ->
                add(mesh("[Physics] Ball on $kind bank", EngineDefaults.Models.SPHERE, at("physics", x, 2.5f, 3.2f), Vector3f(0.3f),
                    Material(baseColor = Vector4f(0.3f, 0.6f, 0.9f, 1f)))
                    .addComponent(RigidBody3D(1f)).addComponent(CapsuleCollider3D(0.7f, 0.01f)))
            }
        }

        private fun joints() {
            val red = Material(baseColor = Vector4f(0.9f, 0.3f, 0.2f, 1f))
            val hingePivot = at("joints", 3f, 4.5f, 0f)
            add(mesh("[Joints] HingePendulum", EngineDefaults.Models.CUBE, Vector3f(hingePivot).add(1.06f, -1.06f, 0f),
                Vector3f(0.15f, 1.5f, 0.15f), red, rotation = Vector3f(0f, 0f, 45f))
                .addComponent(RigidBody3D(2f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.HINGE, anchor = Vector3f(0f, 1.5f, 0f), connectedAnchor = hingePivot,
                    axis = Vector3f(0f, 0f, 1f), connectedAxis = Vector3f(0f, 0f, 1f), limitMin = -1.2f, limitMax = 1.2f,
                )))
            val conePivot = at("joints", -3f, 4.5f, 0f)
            add(mesh("[Joints] ConeTwistLamp", EngineDefaults.Models.CUBE, Vector3f(conePivot).add(0f, -0.766f, -0.643f),
                Vector3f(0.25f, 1f, 0.25f), Material(baseColor = Vector4f(0.3f, 0.6f, 0.9f, 1f)), rotation = Vector3f(40f, 0f, 0f))
                .addComponent(RigidBody3D(1f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.CONE_TWIST, anchor = Vector3f(0f, 1f, 0f), connectedAnchor = conePivot,
                    swingSpan1 = 0.9f, swingSpan2 = 0.9f, twistSpan = 0.3f,
                )))
            val sliderStart = at("joints", 0f, 3.5f, 2f)
            add(mesh("[Joints] SliderBlock", EngineDefaults.Models.CUBE, sliderStart, Vector3f(0.4f), red)
                .addComponent(RigidBody3D(3f)).addComponent(BoxCollider3D(Vector3f(1f)))
                .addComponent(JointComponent(
                    jointType = JointType.SLIDER, anchor = Vector3f(), connectedAnchor = sliderStart,
                    axis = Vector3f(WORLD_UP), connectedAxis = Vector3f(WORLD_UP), limitMin = -2f, limitMax = 0f,
                )))
        }

        private fun vehicle() {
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
            add(mesh("[Audio] Emitter3D", EngineDefaults.Models.SPHERE, at("audio", 0f, 1f, 0f), Vector3f(0.6f),
                Material(emissiveFactor = Vector3f(0.2f, 0.8f, 0.8f)))
                .addComponent(AudioComponent(
                    EngineDefaults.Sounds.MUSIC, is3D = true, loops = true, volume = 0.6f, bus = BusId.MUSIC,
                    maxDistance = 25f, dopplerFactor = 0f, playOnAwake = true,
                )))
            add(node(REVERB_ZONE, at("audio", 0f, 1f, 0f)).addComponent(ReverbZone(preset = ReverbPreset.CAVE, radius = 4f)))
            surfaceZones()
        }

        private fun surfaceZones() {
            val slot = ShowcaseLayout.AUDIO_PUDDLE_SLOT
            val centerX = (slot.minX + slot.maxX) / 2f
            val centerZ = (slot.minZ + slot.maxZ) / 2f
            val strip = staticBox(
                ASPHALT_STRIP, at("audio", centerX, ASPHALT_STRIP_LIFT / 2f, centerZ),
                Vector3f(ASPHALT_STRIP_HALF_X, ASPHALT_STRIP_LIFT / 2f, ASPHALT_STRIP_HALF_Z),
                Vector4f(0.24f, 0.24f, 0.27f, 1f),
            )
            add(surfaced(strip, SurfaceTypes.ASPHALT.id))
            fun zone(name: String, z: Float, half: Float, component: SurfaceZone, color: Vector4f) {
                val size = Vector3f(ASPHALT_STRIP_HALF_X - 0.1f, 1f, half)
                val pos = at("audio", centerX, ASPHALT_STRIP_LIFT, centerZ + z)
                add(GameObject(name).addComponent(Transform(pos, size)).addComponent(component))
                val decal = Material(baseColor = color, roughnessFactor = 0.1f, alphaMode = AlphaMode.BLEND)
                val decalPos = Vector3f(pos).add(0f, 0.004f, 0f)
                val decalSize = Vector3f(size.x, 0.003f, size.z)
                add(mesh("$name decal", EngineDefaults.Models.CUBE, decalPos, decalSize, decal, castShadow = false))
            }
            val falloff = 0.2f
            val glass = SurfaceZone(OverlaySurfaces.GLASS_SHARDS.id, SurfaceZoneMode.LAYER, falloff = falloff)
            zone(GLASS_ZONE, 2.6f, 0.9f, glass, Vector4f(0.8f, 0.95f, 0.9f, 0.5f))
            val puddle = SurfaceZone(OverlaySurfaces.PUDDLE.id, SurfaceZoneMode.LAYER, falloff = falloff)
            zone(PUDDLE_ZONE, 0f, 1f, puddle, Vector4f(0.25f, 0.4f, 0.6f, 0.6f))
            val gravel = SurfaceZone(SurfaceTypes.GRAVEL.id, SurfaceZoneMode.REPLACE, falloff = falloff)
            zone(GRAVEL_ZONE, -2.6f, 0.9f, gravel, Vector4f(0.7f, 0.63f, 0.55f, 0.9f))
            audioWalker(centerX, slot.maxZ + 0.6f)
        }

        private fun audioWalker(x: Float, z: Float) {
            val clips = with(EngineDefaults.Animations) { listOf(WALKING, RUNNING, JUMP, FALLING_IDLE) }
            val start = at("audio", x, 0.05f, z)
            add(prefabs.spawnAnimatedCharacter(AUDIO_WALKER, start, EngineDefaults.Animations.IDLE_0, clips).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                val height = WALKER_HEIGHT - 2f * WALKER_RADIUS
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = height, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.NONE))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
                addComponent(CharacterAnimationComponent())
                addComponent(TakeControlComponent(cameraName = AUDIO_WALKER_CAMERA))
            })
            add(GameObject(AUDIO_WALKER_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(at("audio", x, 2.2f, z + AUDIO_WALKER_CAMERA_BACK)))
                .addComponent(FollowCameraComponent(targetName = AUDIO_WALKER)))
        }

        private fun input() {
            add(node(INPUT_CONTEXT, at("audio", 0f, 0f, 0f)).addComponent(InputContextComponent(contextId = "showcase")))
        }

        private fun prefabLibrary() {
            PREFAB_PIECES.forEachIndexed { i, type ->
                val row = i / 9
                val col = i % 9
                val material = if (type == PrefabType.RAIL || type == PrefabType.HANDRAIL || type == PrefabType.KINKED_RAIL) null
                    else listOf(MaterialType.CONCRETE, MaterialType.WOOD_BROWN, MaterialType.WOOD_LIGHT)[i % 3]
                add(prefabs.spawn(type, at("prefabs", -12.4f + col * 3.1f, 0f, -2f + row * 4f), material).labelled("Prefabs"))
            }
            prefabInstance()
        }

        private fun prefabInstance() {
            val serializer = Serializer()
            val service = PrefabService(serializer)
            val asset = service.createAsset(PREFAB_ID, mesh("Crate", EngineDefaults.Models.CUBE, Vector3f(0f, PREFAB_HALF, 0f),
                Vector3f(PREFAB_HALF), Material(baseColor = Vector4f(0.55f, 0.55f, 0.55f, 1f))))
            if (assets.isNotBlank() && File(assets).isDirectory) PrefabStore(serializer).save(asset, File(assets, PREFAB_FILE))
            val instance = service.instantiate(asset)
            instance.name = PREFAB_INSTANCE
            instance.requireComponent<Transform>().translation.set(at("prefabs", 12.4f, PREFAB_HALF, 2f))
            instance.requireMaterial().baseColor.set(PREFAB_OVERRIDE_COLOR)
            service.captureOverrides(instance, asset)
            add(instance)
        }

        private fun netcode() {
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
                addChild(mesh(ATTACHED, EngineDefaults.Models.SPHERE, Vector3f(), Vector3f(0.05f), Material(baseColor = Vector4f(0.9f, 0.2f, 0.2f, 1f)))
                    .addComponent(BoneAttachment("HEAD", offset = Vector3f(0f, 0.2f, 0f))))
            })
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
            cutscene()
        }

        private fun cutscene() {
            val o = at("animation", 0f, 0f, 0f)
            add(GameObject(CUTSCENE_CAMERA)
                .addComponent(CameraComponent(fov = 50f))
                .addComponent(Transform(Vector3f(o).add(-4f, 1.8f, 5f), rotation = Vector3f(-8f, -30f, 0f))))
            val camera = CutsceneTrack("Camera", listOf(
                CutsceneKey.Camera(0f, o.x - 4f, o.y + 1.8f, o.z + 5f, -8f, -30f, 0f, 50f),
                CutsceneKey.Camera(3f, o.x, o.y + 1.2f, o.z + 4f, -5f, 0f, 0f, 40f),
                CutsceneKey.Camera(6f, o.x + 4f, o.y + 1.8f, o.z + 5f, -8f, 30f, 0f, 50f),
            ))
            val walk = CutsceneKey.Animation(0.5f, "[Animation] Character", EngineDefaults.Animations.WALKING)
            val end = CutsceneKey.Event(6f, "showcase.cutscene.end")
            val tracks = listOf(camera, CutsceneTrack("Animation", listOf(walk)), CutsceneTrack("Events", listOf(end)))
            val timeline = Cutscene("Fly-by", 6f, tracks)
            add(GameObject(CUTSCENE)
                .addComponent(Transform(Vector3f(o)))
                .addComponent(CutsceneComponent(
                    timeline, cameraName = CUTSCENE_CAMERA, playActionId = CUTSCENE_ACTION,
                )))
        }

        private fun stairs() {
            val start = at("animation", STAIRS_START_X, 0f, STAIRS_Z)
            val color = Vector4f(0.6f, 0.55f, 0.5f, 1f)
            (0 until STAIRS_STEPS).forEach { i ->
                val h = (i + 1) * STAIRS_RISER
                val depth = if (i == STAIRS_STEPS - 1) STAIRS_LANDING else STAIRS_TREAD
                add(staticBox("$STAIRS_STEP_PREFIX${i + 1}", Vector3f(start).add(i * STAIRS_TREAD + depth / 2f, h / 2f, 0f),
                    Vector3f(depth / 2f, h / 2f, STAIRS_WIDTH / 2f), color))
            }
            add(prefabs.spawnAnimatedCharacter(STAIRS_STANDING, Vector3f(start).add(STAIRS_TREAD, 2 * STAIRS_RISER, STAIRS_WIDTH / 4f), EngineDefaults.Animations.IDLE_0).apply {
                addComponent(FootIkComponent(debugDraw = true))
            })
            add(prefabs.spawnAnimatedCharacter(STAIRS_WALKING, Vector3f(start).add(STAIRS_TREAD / 2f, STAIRS_RISER, -STAIRS_WIDTH / 4f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Transform>()?.rotation?.y = 90f
                addComponent(FootIkComponent(debugDraw = true))
            })
        }

        private fun walker() {
            val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE) +
                MixamoParkourClips.SPECS.filter { it.state != null }.map(MixamoParkourClips::reference)
            add(prefabs.spawnAnimatedCharacter(WALKER, at("animation", WALKER_X, 0.05f, WALKER_Z), EngineDefaults.Animations.WALKING, clips).apply {
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = WALKER_HEIGHT - 2f * WALKER_RADIUS, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.NONE))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
                addComponent(CharacterAnimationComponent())
                addComponent(TraversalComponent().apply {
                    vaultTuning.maxRate = ParkourTemplate.VAULT_MAX_RATE
                    bands.vaultLandingDistance = WALKER_VAULT_LANDING
                    ledgeTuning.climbDurationSec = ParkourTemplate.CLIMB_UP_SECONDS
                })
            })
            vaultBox()
            ledgeWall()
            climbingCourse()
        }

        private fun climbingCourse() {
            fun local(v: Vector3f) = at("animation", v.x, v.y, v.z)
            add(staticBox(STEP_BOX, local(STEP_CENTER), STEP_HALF, Vector4f(0.6f, 0.6f, 0.55f, 1f)))
            add(staticBox(CLIMB_WALL, local(CLIMB_WALL_CENTER), CLIMB_WALL_HALF, Vector4f(0.55f, 0.4f, 0.3f, 1f)).addComponent(ClimbableComponent(ClimbKind.WALL)))
            add(staticBox(LADDER_PLATFORM, local(LADDER_PLATFORM_CENTER), LADDER_PLATFORM_HALF, Vector4f(0.45f, 0.45f, 0.5f, 1f)))
            add(staticBox(LADDER, local(LADDER_CENTER), LADDER_HALF, Vector4f(0.8f, 0.65f, 0.2f, 1f)).addComponent(ClimbableComponent(ClimbKind.LADDER)))
        }

        private fun vaultBox() {
            val center = at("animation", WALKER_X, VAULT_BOX_HALF.y, WALKER_Z - VAULT_BOX_DISTANCE - VAULT_BOX_HALF.z)
            add(staticBox(VAULT_BOX, center, Vector3f(VAULT_BOX_HALF), Vector4f(0.75f, 0.45f, 0.2f, 1f)))
        }

        private fun ledgeWall() {
            val center = at("animation", WALKER_X - LEDGE_WALL_DISTANCE - LEDGE_WALL_HALF.x, LEDGE_WALL_HALF.y, LEDGE_WALL_Z)
            add(staticBox(LEDGE_WALL, center, Vector3f(LEDGE_WALL_HALF), Vector4f(0.35f, 0.55f, 0.7f, 1f)))
        }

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

        private fun projectClip(source: String, file: String): Animation {
            val dir = assets.takeIf { it.isNotBlank() && File(it).isDirectory }?.let { File(it, "Animations") }
            val text = EngineDefaultResolver().resolve(source)?.takeIf { it.isFile }?.readText()
            val path = if (text != null && dir != null && (dir.isDirectory || dir.mkdirs())) {
                File(dir, file).writeText(text)
                assets + "Animations/" + file
            } else source
            return Animation(file.substringBeforeLast('.'), emptyList(), 0f, path)
        }

        private fun Animator.playOnly(clip: Animation) {
            animations.clear()
            animations += clip
            currentAnimation = clip
        }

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

        private fun parkourExample() {
            ParkourClips.SPECS.forEachIndexed { i, spec ->
                val name = PARKOUR_PREFIX + spec.source
                add(prefabs.spawnAnimatedCharacter(name, at("animation", 0.6f + 1.2f * (i % 3), 0f, -1.6f - 1.6f * (i / 3)), EngineDefaults.Animations.IDLE_0).apply {
                    getComponent<Animator>()?.playOnly(Animation(spec.file.substringBeforeLast('.'), emptyList(), 0f, ParkourClips.reference(spec)))
                })
            }
        }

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

        private fun rootMotionExample() {
            add(prefabs.spawnAnimatedCharacter(ROOT_MOTION_IN_PLACE, at("animation", 5.4f, 0f, 2.5f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true)
            })
            add(prefabs.spawnAnimatedCharacter(ROOT_MOTION_APPLIED, at("animation", 7.2f, 0f, 2.5f), EngineDefaults.Animations.WALKING).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
            })
        }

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

        private fun clouds() {
            scene.addComponent(ShowcaseClouds.layer())
            ShowcaseClouds.station(at(ShowcaseClouds.AREA, 0f, 0f, 0f), assets).forEach(::add)
            add(ShowcaseClouds.panel())
        }

        private fun replay() {
            scene.addComponent(ShowcaseReplay.recorder())
            ShowcaseReplay.station(at(ShowcaseReplay.AREA, 0f, 0f, 0f), assets).forEach(::add)
            add(ShowcaseReplay.panel())
        }

        private fun fog() {
            (0 until 8).forEach { i ->
                add(mesh("[Fog] Post_$i", EngineDefaults.Models.CUBE, at("fog", 5f, 1.5f, 2.5f - i * 5f), Vector3f(0.3f, 1.5f, 0.3f),
                    Material(baseColor = Vector4f(0.85f, 0.35f, 0.2f, 1f))))
            }
            add(mesh("[Fog] Tower", EngineDefaults.Models.CUBE, at("fog", 0f, 4f, 0f), Vector3f(0.5f, 4f, 0.5f)))
        }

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
            val w = POOL_WALL / 2f
            listOf(-1f, 1f).forEach { side ->
                val end = if (side < 0) "West" else "East"
                val edge = if (side < 0) "North" else "South"
                add(staticBox("[Nature] Wall$end", local(side * (hx + w), wallTop / 2f, 0f), Vector3f(w, wallTop / 2f, hz), tile))
                add(staticBox("[Nature] Wall$edge", local(0f, wallTop / 2f, side * (hz + w)), Vector3f(hx + POOL_WALL, wallTop / 2f, w), tile))
            }
            (1..3).forEach { k ->
                val top = k * STEP_RISE
                val run = (4 - k) * STEP_RUN
                add(staticBox("[Nature] StepOut_$k", local(-hx - POOL_WALL - run / 2f, top / 2f, 0f), Vector3f(run / 2f, top / 2f, STEP_HALF_WIDTH), tile))
                add(staticBox("[Nature] StepIn_$k", local(-hx + run / 2f, top / 2f, 0f), Vector3f(run / 2f, top / 2f, STEP_HALF_WIDTH), tile))
            }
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
            val logRadius = LOG_SCALE.x
            val logLength = CYLINDER_MODEL_HEIGHT * LOG_SCALE.y
            add(mesh(LOG, EngineDefaults.Models.CYLINDER, local(2.5f, drop, 1.3f), Vector3f(LOG_SCALE),
                Material(baseColor = Vector4f(0.45f, 0.3f, 0.18f, 1f), roughnessFactor = 0.9f), rotation = Vector3f(0f, 0f, 90f))
                .addComponent(RigidBody3D(LOG_DENSITY * PI.toFloat() * logRadius * logRadius * logLength))
                .addComponent(CylinderCollider3D(1f, CYLINDER_MODEL_HEIGHT, axis = 1)))
            add(ShowcaseCloth.flagPole(assets, at("nature", ShowcaseCloth.FLAG_X, 0f, ShowcaseCloth.FLAG_Z)))
            add(ShowcaseCloth.capedFigure(prefabs, at("nature", ShowcaseCloth.FIGURE_X, 0f, ShowcaseCloth.FIGURE_Z)))
            add(ShowcaseCloth.banner(at("nature", ShowcaseCloth.BANNER_X, 0f, ShowcaseCloth.BANNER_Z)))
        }

        private fun cityArea() {
            val road = Vector4f(0.22f, 0.22f, 0.24f, 1f)
            val top = -FLOOR_HALF.y
            val near = CITY_OUTSKIRTS_NEAR
            val far = FLOOR_FAR_EDGE
            val x = CITY_CAUSEWAY_X
            val w = CITY_CAUSEWAY_HALF_WIDTH
            add(staticBox(CITY_CAUSEWAY_EAST, Vector3f((FLOOR_RIGHT_EDGE + x + w) / 2f, top, far + w),
                Vector3f((x + w - FLOOR_RIGHT_EDGE) / 2f, FLOOR_HALF.y, w), road))
            add(staticBox(CITY_CAUSEWAY_NORTH, Vector3f(x, top, (near + far) / 2f), Vector3f(w, FLOOR_HALF.y, (far - near) / 2f), road))
            val length = CITY_OUTSKIRTS_LENGTH + CITY_OUTSKIRTS_OVERLAP
            add(staticBox(CITY_OUTSKIRTS, Vector3f(CITY_CENTER.x, top, near - length / 2f),
                Vector3f(CITY_OUTSKIRTS_HALF_WIDTH, FLOOR_HALF.y, length / 2f), Vector4f(0.5f, 0.5f, 0.48f, 1f)))
            val generated = city ?: return
            generated.root.name = CITY
            val transform = generated.root.getComponent<Transform>() ?: Transform().also { generated.root.addComponent(it) }
            transform.translation.set(CITY_CENTER)
            transform.scale.set(CITY_SCALE)
            add(generated.root)
        }

        private fun terrainArea() {
            add(node(TERRAIN, at("terrain", 0f, TERRAIN_LIFT, 0f)).addComponent(terrain()))
            add(mesh(TERRAIN_BALL, EngineDefaults.Models.SPHERE, at("terrain", 0.6f, TERRAIN_HEIGHT + 3f, 0.4f), Vector3f(0.43f),
                Material(baseColor = Vector4f(0.9f, 0.85f, 0.2f, 1f)))
                .addComponent(RigidBody3D(1f).apply { linearDamping = TERRAIN_BALL_DAMPING; angularDamping = TERRAIN_BALL_DAMPING })
                .addComponent(CapsuleCollider3D(0.7f, 0.01f))
                .addComponent(StreamingFocus()))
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

        private fun coopArea() {
            val station = add(node(COOP_STATION, at("coop", 0f, 0f, 0f)))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + COOP_SCRIPT))
            val colors = listOf(Vector4f(0.9f, 0.25f, 0.2f, 1f), Vector4f(0.2f, 0.45f, 0.95f, 1f))
            COOP_CUBES.forEachIndexed { player, name ->
                add(mesh(name, EngineDefaults.Models.CUBE, at("coop", COOP_START_X[player], COOP_CUBE_HALF, 0f), Vector3f(COOP_CUBE_HALF),
                    Material(baseColor = Vector4f(colors[player])))
                    .addComponent(InputStateComponent(source = InputSource.LOCAL, player = player)))
            }
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Co-op] Sign post", EngineDefaults.Models.CUBE, at("coop", 0f, 0.6f, -1.8f), Vector3f(0.05f, 0.6f, 0.05f),
                Material(baseColor = post)))
            add(mesh(COOP_SIGN, EngineDefaults.Models.CUBE, at("coop", 0f, 1.35f, -1.8f), Vector3f(0.7f, 0.25f, 0.03f),
                Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun ratiosArea() {
            val station = add(node(RATIOS_STATION, at("ratios", 0f, 0f, 0f)))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + RATIOS_SCRIPT))
            val b = RATIOS_BOARD_AT
            val half = RATIOS_BOARD_HALF
            add(mesh(RATIOS_BOARD, EngineDefaults.Models.CUBE, at("ratios", b.x, b.y, b.z), Vector3f(half),
                Material(baseColor = Vector4f(0.92f, 0.92f, 0.88f, 1f))))
            val marks = listOf(
                Triple("top left", -1f, 1f) to Vector4f(0.9f, 0.25f, 0.2f, 1f),
                Triple("top right", 1f, 1f) to Vector4f(0.2f, 0.45f, 0.95f, 1f),
                Triple("bottom left", -1f, -1f) to Vector4f(0.25f, 0.75f, 0.3f, 1f),
                Triple("bottom right", 1f, -1f) to Vector4f(0.95f, 0.8f, 0.15f, 1f),
            )
            val mark = 0.15f
            marks.forEach { (corner, color) ->
                val (label, sx, sy) = corner
                add(mesh("[Ratios] Board mark: $label", EngineDefaults.Models.CUBE,
                    at("ratios", b.x + sx * (half.x - mark), b.y + sy * (half.y - mark), b.z + half.z + 0.01f),
                    Vector3f(mark, mark, 0.01f), Material(baseColor = color), castShadow = false))
            }
            listOf("left" to -1f, "right" to 1f).forEach { (leg, side) ->
                val legHalf = (b.y - half.y) / 2f
                val legAt = at("ratios", b.x + side * (half.x - 0.2f), legHalf, b.z)
                add(mesh("[Ratios] Board leg: $leg", EngineDefaults.Models.CUBE, legAt,
                    Vector3f(0.04f, legHalf, 0.04f), Material(baseColor = Vector4f(0.35f, 0.3f, 0.25f, 1f))))
            }
            val c = RATIOS_CAMERA_AT
            add(GameObject(RATIOS_CAMERA)
                .addComponent(CameraComponent(fovAxis = FovAxis.FIT))
                .addComponent(Transform(at("ratios", c.x, c.y, c.z))))
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Ratios] Sign post", EngineDefaults.Models.CUBE, at("ratios", 2.5f, 0.6f, 1f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(RATIOS_SIGN, EngineDefaults.Models.CUBE, at("ratios", 2.5f, 1.35f, 1f),
                Vector3f(0.45f, 0.25f, 0.03f),
                Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun ratiosUi() {
            val hud = GameObject(RATIOS_HUD_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    useSafeArea = true
                    maxAspect = RATIOS_MAX_ASPECT
                })
            val tint = Vector4f(0.55f, 0.15f, 0.45f, 0.85f)
            listOf("tl", "tr", "bl", "br").zip(RATIOS_CORNERS).forEach { (suffix, name) ->
                val ax = if (suffix.endsWith("l")) 0f else 1f
                val ay = if (suffix.startsWith("t")) 0f else 1f
                hud.addChild(uiNode(name, ax, ay, 0f, 0f, RATIOS_CORNER_WIDTH, RATIOS_CORNER_HEIGHT)
                    .addComponent(UIImageComponent(tint = Vector4f(tint)))
                    .addComponent(UITextComponent("showcase.ratios.$suffix", fontSize = 28f, alignX = 0.5f)))
            }
            add(hud)
            val panelCanvas = GameObject(RATIOS_PANEL_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            panelCanvas.addChild(uiNode(RATIOS_PANEL, 0.5f, 0.5f, 0f, 0f, RATIOS_PANEL_WIDTH, RATIOS_PANEL_HEIGHT)
                .addComponent(UIImageComponent(tint = Vector4f(0.08f, 0.12f, 0.2f, 0.9f))).apply {
                    addChild(uiNode("RatiosPanelTitle", 0.5f, 0f, 0f, 20f, RATIOS_PANEL_WIDTH - 40f, 60f)
                        .addComponent(UITextComponent("showcase.ratios.panel", fontSize = 40f, alignX = 0.5f)))
                    addChild(uiNode("RatiosPanelHint", 0.5f, 0f, 0f, 95f, RATIOS_PANEL_WIDTH - 40f, 130f)
                        .addComponent(UITextComponent("showcase.ratios.hint", color = Vector4f(0.85f, 0.9f, 1f, 1f),
                            fontSize = 26f, alignX = 0.5f)))
                })
            add(panelCanvas)
        }

        private fun onlineArea() {
            val station = add(node(ONLINE_STATION, at("online", 0f, 0f, 0f)))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + ONLINE_SCRIPT))
            val half = ONLINE_TRACK_HALF
            val laneColor = Vector4f(0.2f, 0.22f, 0.28f, 1f)
            val racerColors = listOf(Vector4f(0.95f, 0.55f, 0.15f, 1f), Vector4f(0.3f, 0.8f, 0.85f, 1f))
            ONLINE_LANE_Z.forEachIndexed { lane, z ->
                add(mesh("[Online] Lane ${lane + 1}", EngineDefaults.Models.CUBE, at("online", 0f, 0.02f, z),
                    Vector3f(half + 0.4f, 0.01f, 0.55f), Material(baseColor = laneColor), castShadow = false))
                add(mesh(ONLINE_RACERS[lane], EngineDefaults.Models.CUBE,
                    at("online", -half, ONLINE_RACER_HALF + 0.03f, z), Vector3f(ONLINE_RACER_HALF),
                    Material(baseColor = racerColors[lane]))
                    .addComponent(NetworkIdentity())
                    .addComponent(ScriptDataComponent(ONLINE_RACER_TYPE,
                        mapOf("lane" to (lane + 1).toDouble(), "progress" to 0.0, "finishMs" to 0.0))))
            }
            listOf("Start line" to -half, "Finish line" to half).forEach { (line, x) ->
                add(mesh("[Online] $line", EngineDefaults.Models.CUBE, at("online", x, 0.035f, 0f),
                    Vector3f(0.06f, 0.01f, 1.4f), Material(baseColor = Vector4f(0.95f, 0.95f, 0.95f, 1f)),
                    castShadow = false))
            }
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Online] Sign post", EngineDefaults.Models.CUBE, at("online", half + 0.6f, 0.6f, -1.6f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(ONLINE_SIGN, EngineDefaults.Models.CUBE, at("online", half + 0.6f, 1.35f, -1.6f),
                Vector3f(0.5f, 0.25f, 0.03f), Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun achievementsArea() {
            val station = add(node(ACHIEVEMENTS_STATION, at("achievements", 0f, 0f, 0f)))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + ACHIEVEMENTS_SCRIPT))
            ACHIEVEMENTS_STARS_NAMES.forEachIndexed { i, name ->
                add(mesh(name, EngineDefaults.Models.CUBE, at("achievements", -1.5f + i * 0.9f, 0.7f, 0.5f),
                    Vector3f(0.25f), Material(baseColor = Vector4f(1f, 0.85f, 0.2f, 1f))))
            }
            add(mesh(ACHIEVEMENTS_TROPHY_CASE, EngineDefaults.Models.CUBE, at("achievements", 1.6f, 0.5f, 0.5f),
                Vector3f(0.5f), Material(baseColor = Vector4f(0.4f, 0.4f, 0.45f, 1f))))
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Achievements] Sign post", EngineDefaults.Models.CUBE, at("achievements", 0f, 0.6f, -1.6f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(ACHIEVEMENTS_SIGN, EngineDefaults.Models.CUBE, at("achievements", 0f, 1.35f, -1.6f),
                Vector3f(0.7f, 0.25f, 0.03f), Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun statsArea() {
            val station = add(node(STATS_STATION, at("stats", 0f, 0f, 0f))
                .addComponent(StatsComponent(STATS_LINES.toMutableList())))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + STATS_SCRIPT))
            listOf(
                Triple(STATS_SPEED_PAD, -1.6f, Vector4f(0.2f, 0.8f, 0.3f, 1f)),
                Triple(STATS_STRENGTH_PAD, 0f, Vector4f(0.85f, 0.25f, 0.2f, 1f)),
                Triple(STATS_CLEAR_PAD, 1.6f, Vector4f(0.5f, 0.5f, 0.55f, 1f)),
            ).forEach { (name, x, color) ->
                add(mesh(name, EngineDefaults.Models.CUBE, at("stats", x, STATS_PAD_UP, 0.5f),
                    Vector3f(0.6f, 0.1f, 0.6f), Material(baseColor = color)))
            }
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Stats] Sign post", EngineDefaults.Models.CUBE, at("stats", 0f, 0.6f, -1.6f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(STATS_SIGN, EngineDefaults.Models.CUBE, at("stats", 0f, 1.35f, -1.6f),
                Vector3f(0.7f, 0.25f, 0.03f), Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun questsArea() {
            val station = add(node(QUESTS_STATION, at("quests", 0f, 0f, 0f)))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + QUESTS_SCRIPT))
            QUESTS_ORB_NAMES.forEachIndexed { i, name ->
                add(mesh(name, EngineDefaults.Models.CUBE, at("quests", -1.5f + i * 0.9f, 0.7f, 0.5f),
                    Vector3f(0.25f), Material(baseColor = Vector4f(0.3f, 0.75f, 1f, 1f))))
            }
            add(mesh(QUESTS_DELIVERY_PAD, EngineDefaults.Models.CUBE, at("quests", 0.9f, 0.05f, 0.5f),
                Vector3f(0.5f, 0.05f, 0.5f), Material(baseColor = Vector4f(0.5f, 0.5f, 0.55f, 1f))))
            add(mesh(QUESTS_FINALE_PAD, EngineDefaults.Models.CUBE, at("quests", 1.9f, 0.05f, 0.5f),
                Vector3f(0.5f, 0.05f, 0.5f), Material(baseColor = Vector4f(0.5f, 0.5f, 0.55f, 1f))))
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Quests] Sign post", EngineDefaults.Models.CUBE, at("quests", 0f, 0.6f, -1.6f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(QUESTS_SIGN, EngineDefaults.Models.CUBE, at("quests", 0f, 1.35f, -1.6f),
                Vector3f(0.7f, 0.25f, 0.03f), Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun questsUi() {
            val journal = QuestJournal(QuestService())
            val canvas = GameObject(QUESTS_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            val list = QuestJournalWidget.create(journal).apply {
                requireComponent<UIElementComponent>().placed(0f, 0f, 20f, 70f, 660f, 250f)
            }
            canvas.addChild(uiNode("QuestsPanel", 0.5f, 0f, 0f, 140f, 700f, 380f)
                .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f))).apply {
                    addChild(uiNode("QuestsTitle", 0f, 0f, 20f, 12f, 400f, 42f)
                        .addComponent(UITextComponent("showcase.quests.title", fontSize = 34f)))
                    addChild(uiNode(QUESTS_CLOSE, 0f, 0f, 560f, 12f, 120f, 56f)
                        .addComponent(UIButtonComponent("showcase.quests.close", fontSize = 24f)))
                    addChild(list)
                    addChild(uiNode(QUESTS_LAST, 0f, 0f, 20f, 330f, 660f, 34f)
                        .addComponent(UITextComponent("showcase.quests.none", color = Vector4f(1f, 0.85f, 0.35f, 1f),
                            fontSize = 26f)))
                })
            add(canvas)
            add(QuestTrackerWidget.create(journal).apply {
                name = QUESTS_TRACKER_CANVAS
                requireComponent<UICanvasComponent>().visible = false
            })
        }

        private fun currencyArea() {
            val station = add(node(CURRENCY_STATION, at("currency", 0f, 0f, 0f)))
                .addComponent(InventoryComponent(capacity = CURRENCY_HAT_STOCK + 2))
            if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + CURRENCY_SCRIPT))
            CURRENCY_COIN_NAMES.forEachIndexed { i, name ->
                add(mesh(name, EngineDefaults.Models.CYLINDER, at("currency", -1.5f + i * 0.9f, 0.5f, 0.5f),
                    Vector3f(0.22f, 0.04f, 0.22f),
                    Material(baseColor = Vector4f(1f, 0.82f, 0.2f, 1f), metallicFactor = 0.8f)))
            }
            add(mesh(CURRENCY_MERCHANT, EngineDefaults.Models.CUBE, at("currency", 1.7f, 0.4f, 0.5f),
                Vector3f(0.45f, 0.4f, 0.3f), Material(baseColor = Vector4f(0.5f, 0.5f, 0.55f, 1f))))
            val post = Vector4f(0.35f, 0.3f, 0.25f, 1f)
            add(mesh("[Currency] Sign post", EngineDefaults.Models.CUBE, at("currency", 0f, 0.6f, -1.6f),
                Vector3f(0.05f, 0.6f, 0.05f), Material(baseColor = post)))
            add(mesh(CURRENCY_SIGN, EngineDefaults.Models.CUBE, at("currency", 0f, 1.35f, -1.6f),
                Vector3f(0.7f, 0.25f, 0.03f), Material(baseColor = Vector4f(0.95f, 0.9f, 0.7f, 1f))))
        }

        private fun currencyUi() {
            val canvas = GameObject(CURRENCY_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            val shop = ShopWidget.create(CURRENCY_SHOP).apply {
                requireComponent<UIElementComponent>().placed(0f, 0f, 20f, 70f, 660f, 80f)
            }
            canvas.addChild(uiNode("CurrencyPanel", 0.5f, 0f, 0f, 140f, 700f, 240f)
                .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f))).apply {
                    addChild(uiNode("CurrencyTitle", 0f, 0f, 20f, 12f, 400f, 42f)
                        .addComponent(UITextComponent("showcase.currency.title", fontSize = 34f)))
                    addChild(uiNode(CURRENCY_CLOSE, 0f, 0f, 560f, 12f, 120f, 56f)
                        .addComponent(UIButtonComponent("showcase.currency.close", fontSize = 24f)))
                    addChild(shop)
                    addChild(uiNode(CURRENCY_LAST, 0f, 0f, 20f, 170f, 660f, 50f)
                        .addComponent(UITextComponent("showcase.currency.none", color = Vector4f(1f, 0.85f, 0.35f, 1f),
                            fontSize = 24f)))
                })
            add(canvas)
            add(CurrencyWidget.create(CurrencyService()).apply {
                name = CURRENCY_HUD_CANVAS
                requireComponent<UICanvasComponent>().visible = false
            })
        }

        private fun statsUi() {
            val canvas = GameObject(STATS_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            val textColor = Vector4f(0.85f, 0.9f, 1f, 1f)
            canvas.addChild(uiNode("StatsPanel", 0.5f, 0f, 0f, 140f, 700f, 230f)
                .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f))).apply {
                    addChild(uiNode("StatsTitle", 0f, 0f, 20f, 12f, 400f, 42f)
                        .addComponent(UITextComponent("showcase.stats.title", fontSize = 34f)))
                    addChild(uiNode(STATS_CLOSE, 0f, 0f, 560f, 12f, 120f, 56f)
                        .addComponent(UIButtonComponent("showcase.stats.close", fontSize = 24f)))
                    STATS_ROWS.forEachIndexed { i, row ->
                        addChild(uiNode(row, 0f, 0f, 20f, 84f + i * 44f, 660f, 34f)
                            .addComponent(UITextComponent("showcase.stats.${listOf(STATS_SPEED, STATS_STRENGTH, STATS_DAMAGE)[i]}",
                                listOf("", ""), textColor, 26f)))
                    }
                })
            add(canvas)
        }

        private fun achievementsUi() {
            val canvas = GameObject(ACHIEVEMENTS_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            val textColor = Vector4f(0.85f, 0.9f, 1f, 1f)
            canvas.addChild(uiNode("AchievementsPanel", 0.5f, 0f, 0f, 140f, 700f, 250f)
                .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f))).apply {
                    addChild(uiNode("AchievementsTitle", 0f, 0f, 20f, 12f, 400f, 42f)
                        .addComponent(UITextComponent("showcase.achievements.title", fontSize = 34f)))
                    addChild(uiNode(ACHIEVEMENTS_CLOSE, 0f, 0f, 560f, 12f, 120f, 56f)
                        .addComponent(UIButtonComponent("showcase.achievements.close", fontSize = 24f)))
                    ACHIEVEMENTS_ROWS.forEachIndexed { i, row ->
                        addChild(uiNode(row, 0f, 0f, 20f, 84f + i * 44f, 660f, 34f)
                            .addComponent(UITextComponent("showcase.achievements.row.locked", listOf("", "0", "1"),
                                textColor, 26f)))
                    }
                    addChild(uiNode(ACHIEVEMENTS_LAST, 0f, 0f, 20f, 190f, 660f, 34f)
                        .addComponent(UITextComponent("showcase.achievements.none", color = Vector4f(1f, 0.85f, 0.35f, 1f),
                            fontSize = 26f)))
                })
            add(canvas)
        }

        private fun onlineUi() {
            val canvas = GameObject(ONLINE_CANVAS)
                .addComponent(UICanvasComponent(sortOrder = 40, visible = false).apply {
                    screenMatch = UiScreenMatch.EXPAND
                })
            val w = ONLINE_PANEL_WIDTH
            val textColor = Vector4f(0.85f, 0.9f, 1f, 1f)
            fun text(
                name: String, key: String, x: Float, y: Float, width: Float, size: Float, color: Vector4f = textColor,
            ) =
                uiNode(name, 0f, 0f, x, y, width, size + 8f)
                    .addComponent(UITextComponent(key, color = color, fontSize = size))
            fun button(name: String, key: String, x: Float, y: Float, width: Float) =
                uiNode(name, 0f, 0f, x, y, width, 56f).addComponent(UIButtonComponent(key, fontSize = 24f))
            fun field(name: String, placeholder: String, x: Float, y: Float, length: Int) =
                uiNode(name, 0f, 0f, x, y, 330f, 54f)
                    .addComponent(UITextInputComponent(placeholderKey = placeholder, maxLength = length, fontSize = 22f))
            canvas.addChild(uiNode(ONLINE_PANEL, 0.5f, 0f, 0f, 140f, w, ONLINE_PANEL_HEIGHT)
                .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f))).apply {
                    addChild(text("OnlineTitle", "showcase.online.title", 20f, 12f, 400f, 34f, Vector4f(1f)))
                    addChild(button(ONLINE_CLOSE, "showcase.online.close", w - 140f, 12f, 120f))
                    addChild(text(ONLINE_STATUS, "showcase.online.status.offline", 20f, 62f, w - 40f, 22f)
                        .apply { requireComponent<UITextComponent>().args = listOf("1") })
                    addChild(field(ONLINE_NAME, "showcase.online.name", 20f, 96f, ONLINE_NAME_LENGTH))
                    addChild(field(ONLINE_ADDRESS, "showcase.online.address", 370f, 96f, 46))
                    addChild(button(ONLINE_HOST, "showcase.online.host", 20f, 156f, 130f))
                    addChild(button(ONLINE_JOIN, "showcase.online.join", 160f, 156f, 130f))
                    addChild(button(ONLINE_LEAVE, "showcase.online.leave", 300f, 156f, 130f))
                    addChild(button(ONLINE_START, "showcase.online.start", 440f, 156f, 260f))
                    addChild(text(ONLINE_PHASE, "showcase.online.phase.lobby", 20f, 216f, w - 40f, 24f,
                        Vector4f(1f, 0.85f, 0.35f, 1f)))
                    addChild(text(ONLINE_BOARD_TITLE, "showcase.online.board.local", 20f, 250f, 330f, 24f,
                        Vector4f(1f)))
                    ONLINE_ROWS.forEachIndexed { i, row ->
                        addChild(text(row, "showcase.online.row.empty", 40f, 282f + i * 22f, 310f, 18f))
                    }
                    addChild(text("OnlinePlayersTitle", "showcase.online.players", 370f, 250f, 330f, 24f,
                        Vector4f(1f)))
                    ONLINE_PLAYERS.forEachIndexed { i, player ->
                        addChild(text(player, "showcase.online.player.pacer", 390f, 282f + i * 22f, 310f, 18f)
                            .apply { getComponent<UITextComponent>()?.args = listOf("${i + 1}") })
                    }
                })
            add(canvas)
        }

        private fun aiArea() {
            fun local(x: Float, y: Float, z: Float) = at("ai", x, y, z)
            add(node(AI_NAVIGATION, local(0f, 1f, 0f)).addComponent(NavigationComponent(size = AI_NAVIGATION_SIZE, debugDraw = true)))
            val grey = Vector4f(0.55f, 0.5f, 0.5f, 1f)
            add(staticBox(AI_WALL, local(AI_WALL_CENTER.x, AI_WALL_CENTER.y, AI_WALL_CENTER.z), AI_WALL_HALF, grey))
            val w = AI_PEN_WALL / 2f
            val h = AI_PEN_HEIGHT / 2f
            val midX = (AI_PEN_MIN_X + AI_PEN_MAX_X) / 2f
            val halfX = (AI_PEN_MAX_X - AI_PEN_MIN_X) / 2f + AI_PEN_WALL
            val fence = Vector4f(0.6f, 0.45f, 0.3f, 1f)
            add(staticBox(AI_PEN_PREFIX + "west", local(AI_PEN_MIN_X - w, h, 0f), Vector3f(w, h, AI_PEN_HALF_Z), fence))
            add(staticBox(AI_PEN_PREFIX + "east", local(AI_PEN_MAX_X + w, h, 0f), Vector3f(w, h, AI_PEN_HALF_Z), fence))
            add(staticBox(AI_PEN_PREFIX + "north", local(midX, h, -AI_PEN_HALF_Z - w), Vector3f(halfX, h, w), fence))
            add(staticBox(AI_PEN_PREFIX + "south", local(midX, h, AI_PEN_HALF_Z + w), Vector3f(halfX, h, w), fence))
            val route = add(node(AI_GUARD_ROUTE, local(0f, 0f, 0f)))
            AI_ROUTE.forEachIndexed { i, p -> route.addChild(node("$AI_GUARD_ROUTE ${i + 1}", p)) }

            val first = AI_ROUTE.first()
            add(aiCharacter(AI_GUARD, local(first.x, 0.05f, first.z), AI_GUARD_TINT).apply {
                getComponent<Transform>()?.rotation?.y = 90f
                getComponent<Animator>()?.controllerPath = HUMANOID_CONTROLLER
                addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, debugDraw = true))
                addComponent(HealthComponent(max = AI_ENEMY_HEALTH))
                addComponent(AiComponent(tuning = guardProfile(), debugDraw = true))
                addComponent(RagdollComponent())
                addChild(node(AI_GUARD_GUN, Vector3f()).addComponent(AttackComponent(AttackKind.RANGED, cooldown = AI_GUARD_COOLDOWN,
                    damage = AI_GUARD_DAMAGE, range = 12f, height = 1.4f)))
            })
            add(aiCharacter(AI_RUSHER, local(midX, 0.05f, 0f), AI_RUSHER_TINT).apply {
                getComponent<Transform>()?.rotation?.y = -90f
                getComponent<Animator>()?.controllerPath = HUMANOID_CONTROLLER
                addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, run = true, debugDraw = true))
                addComponent(HealthComponent(max = AI_ENEMY_HEALTH))
                addComponent(AiComponent(tuning = rusherProfile(), debugDraw = true))
                addComponent(RagdollComponent())
                addChild(node(AI_RUSHER_FISTS, Vector3f()).addComponent(AttackComponent(AttackKind.MELEE, cooldown = 1f, damage = 3f,
                    range = 1.2f, radius = 0.4f, height = 1.2f)))
            })
            add(aiCharacter(AI_FOLLOWER, local(-3.5f, 0.05f, 0f), AI_FOLLOWER_TINT).apply {
                addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, targetName = WALKER, stoppingDistance = 1.5f, debugDraw = true))
            })
            scene.findFirstByName(WALKER)?.addComponent(HealthComponent(max = WALKER_HEALTH))
        }

        private fun aiCharacter(name: String, pos: Vector3f, tint: Vector4f): GameObject {
            val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
            return prefabs.spawnAnimatedCharacter(name, pos, EngineDefaults.Animations.WALKING, clips).apply {
                getComponent<Animator>()?.rootMotion = RootMotionSettings(enabled = true, vertical = true)
                addComponent(CharacterBody3D(radius = WALKER_RADIUS, height = WALKER_HEIGHT - 2f * WALKER_RADIUS, mass = WALKER_MASS))
                addComponent(InputStateComponent(source = InputSource.AI))
                addComponent(PlayerController())
                addComponent(GroundStateComponent())
                addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
                addComponent(CharacterAnimationComponent())
                addComponent(AppearanceComponent(SKIN_MATERIAL, Vector4f(tint)))
            }
        }

        private fun swimArea() {
            val wall = Vector4f(0.55f, 0.6f, 0.62f, 1f)
            val cx = (SWIM_MIN_X + SWIM_MAX_X) / 2f; val cz = (SWIM_MIN_Z + SWIM_MAX_Z) / 2f
            val hx = (SWIM_MAX_X - SWIM_MIN_X) / 2f; val hz = (SWIM_MAX_Z - SWIM_MIN_Z) / 2f
            val bottom = SWIM_BOTTOM
            val wallHalfY = (-bottom + SWIM_SLAB) / 2f; val wallY = bottom - SWIM_SLAB + wallHalfY
            add(staticBox(SWIM_FLOOR, Vector3f(cx, bottom - SWIM_SLAB / 2f, cz), Vector3f(hx + SWIM_WALL, SWIM_SLAB / 2f, hz + SWIM_WALL),
                Vector4f(0.75f, 0.85f, 0.88f, 1f)))
            add(staticBox("[Swim] West wall", Vector3f(SWIM_MIN_X - SWIM_WALL / 2f, wallY, cz), Vector3f(SWIM_WALL / 2f, wallHalfY, hz + SWIM_WALL), wall))
            add(staticBox("[Swim] North wall", Vector3f(cx - SWIM_WALL / 2f, wallY, SWIM_MIN_Z - SWIM_WALL / 2f), Vector3f(hx + SWIM_WALL / 2f, wallHalfY, SWIM_WALL / 2f), wall))
            add(staticBox("[Swim] South wall", Vector3f(cx - SWIM_WALL / 2f, wallY, SWIM_MAX_Z + SWIM_WALL / 2f), Vector3f(hx + SWIM_WALL / 2f, wallHalfY, SWIM_WALL / 2f), wall))
            val floorBottom = FLOOR_CENTER.y - FLOOR_HALF.y
            val edgeHalfY = (floorBottom - bottom + SWIM_SLAB) / 2f
            add(staticBox(SWIM_EDGE_WALL, Vector3f(SWIM_MAX_X + SWIM_WALL / 2f, bottom - SWIM_SLAB + edgeHalfY, cz), Vector3f(SWIM_WALL / 2f, edgeHalfY, hz), wall))
            val run = SWIM_MAX_X - SWIM_MIN_X; val rise = -bottom
            val length = sqrt(run * run + rise * rise)
            val angle = SWIM_SLOPE_DEG; val rad = Math.toRadians(angle.toDouble())
            val plank = 0.25f
            val slopeCenter = Vector3f(cx + plank * sin(rad).toFloat(), bottom / 2f - plank * cos(rad).toFloat(), (SWIM_SLOPE_Z_MIN + SWIM_MAX_Z) / 2f)
            add(mesh(SWIM_SLOPE, EngineDefaults.Models.CUBE, slopeCenter, Vector3f(length / 2f, plank, (SWIM_MAX_Z - SWIM_SLOPE_Z_MIN) / 2f),
                Material(baseColor = Vector4f(0.8f, 0.75f, 0.6f, 1f)), castShadow = false, rotation = Vector3f(0f, 0f, angle))
                .addComponent(RigidBody3D(0f, BodyType.Static))
                .addComponent(BoxCollider3D(Vector3f(1f))))
            add(node(SWIM_WATER, Vector3f(cx, SWIM_WATER_LEVEL, cz)).addComponent(WaterComponent(
                sizeX = run, sizeZ = SWIM_MAX_Z - SWIM_MIN_Z, depth = SWIM_DEPTH, waves = WaterPreset.CALM_POOL.waves(),
                windDrivenWaves = true, material = WaterMaterials.POOL, cutsOcean = true,
            )))
            swimDeck()
            swimmer()
        }

        private fun swimmer() {
            val start = at("swim", SWIMMER_X, 0.15f, SWIMMER_Z)
            val beside = Vector3f(start.x, 0.06f, start.z - 1f)
            add(prefabs.spawn(PrefabType.SKATEBOARD, beside).apply { name = SWIMMER_BOARD })
            add(swimmingSkater(SWIMMER, SWIMMER_BOARD, start, yaw = -90f)
                .addComponent(TakeControlComponent(cameraName = SWIMMER_CAMERA)))
            add(GameObject(SWIMMER_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(Vector3f(start.x + 3.9f, 2.2f, start.z)))
                .addComponent(FollowCameraComponent(targetName = SWIMMER)))
        }

        private fun swimmingSkater(name: String, board: String, position: Vector3f, yaw: Float): GameObject =
            prefabs.spawn(PrefabType.SKATER, position).also { skater ->
                skater.name = name
                skater.requireComponent<Transform>().rotation.y = yaw
                skater.requireComponent<InputStateComponent>().source = InputSource.NONE
                skater.requireComponent<MountRiderComponent>().mountTargetName = board
                skater.requireComponent<PlayerController>().waterResponse = WaterResponse.SWIM
                if (skater.getComponent<SwimComponent>() == null) skater.addComponent(SwimComponent())
            }

        private fun swimDeck() {
            val color = Vector4f(ShowcaseLayout.WORLD.color)
            val west = SWIM_MIN_X - SWIM_WALL - SWIM_DECK
            val north = SWIM_MIN_Z - SWIM_WALL
            val south = SWIM_MAX_Z + SWIM_WALL
            fun deck(name: String, minX: Float, maxX: Float, minZ: Float, maxZ: Float) =
                add(staticBox(name, Vector3f((minX + maxX) / 2f, FLOOR_CENTER.y, (minZ + maxZ) / 2f),
                    Vector3f((maxX - minX) / 2f, FLOOR_HALF.y, (maxZ - minZ) / 2f), color))
            deck(SWIM_DECK_NORTH, west, SWIM_MAX_X, north - SWIM_DECK, north)
            deck(SWIM_DECK_WEST, west, SWIM_MIN_X - SWIM_WALL, north, south)
            deck(SWIM_DECK_SOUTH, west, SWIM_MAX_X, south, ShowcaseLayout.LEGACY_FLOOR_NEAR_EDGE)
        }

        private fun destructionArea() {
            fun add(go: GameObject): GameObject {
                go.guid = UUID.nameUUIDFromBytes("showcase:${go.name}".toByteArray()).toString().replace("-", "")
                return this.add(go)
            }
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
            val copingX = SURFACE_LANES_X + 2f * SURFACE_LANE_WIDTH - 0.15f
            add(surfaced(staticBox(COPING_LEDGE, at("surfaces", copingX, SURFACE_LIFT + 0.15f, laneZ), Vector3f(0.1f, 0.15f, 2.5f),
                Vector4f(0.55f, 0.58f, 0.62f, 1f)), SurfaceTypes.COPING.id).apply { tag = PrefabsGenerator.GRINDABLE_TAG })

            val startX = SURFACE_LANES_X + SURFACE_LANES.size * SURFACE_LANE_WIDTH / 2f
            add(prefabs.spawn(PrefabType.SKATEBOARD, at("surfaces", startX, 0.06f, SURFACE_START_Z - 1f)).apply {
                name = SURFACES_BOARD
                requireComponent<Transform>().rotation.y = 180f
            })
            val start = at("surfaces", startX, 0.15f, SURFACE_START_Z)
            add(swimmingSkater(SURFACES_SKATER, SURFACES_BOARD, start, yaw = 180f).apply {
                requireComponent<EquipmentComponent>().equipped["TORSO"] = ItemStack(SkateItems.JACKET, 1)
                addComponent(AppearanceComponent(SKIN_MATERIAL, tattoos = mutableListOf(EngineDefaults.Tattoos.STAR)))
            })
            add(GameObject(SURFACES_CAMERA)
                .addComponent(CameraComponent())
                .addComponent(Transform(at("surfaces", startX, 2.2f, SURFACE_START_Z + 3.9f)))
                .addComponent(FollowCameraComponent(targetName = SURFACES_SKATER)))
            coins(startX)
        }

        private fun coins(x: Float) {
            val gold = Material(
                baseColor = Vector4f(1f, 0.78f, 0.2f, 1f), metallicFactor = 0.9f, roughnessFactor = 0.3f,
            )
            repeat(COIN_COUNT) { i ->
                val coin = node(coinName(i), at("surfaces", x, COIN_HEIGHT, COIN_START_Z - i * COIN_SPACING))
                    .addComponent(MissingComponent(SPINNER_TYPE, JsonObject(mapOf(
                        "degreesPerSecond" to JsonPrimitive(COIN_DEGREES_PER_SECOND),
                    ))))
                    .addComponent(ScriptDataComponent(COIN_TYPE, mapOf("value" to 1.0, "radius" to COIN_RADIUS)))
                val disc = Vector3f(0.3f, 0.03f, 0.3f)
                coin.addChild(
                    mesh(
                        coinName(i) + " disc", EngineDefaults.Models.CYLINDER, Vector3f(), disc, gold,
                        rotation = Vector3f(90f, 0f, 0f),
                    ),
                )
                add(coin)
            }
        }

        private fun GameObject.requireMaterial(): Material =
            checkNotNull(requireComponent<RenderComponent>().material) { "'$name' has no material" }

        private fun surfaced(go: GameObject, surface: String) = go.apply { requireMaterial().surface = surface }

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
                .addComponent(InteractableComponent(actionId = Interaction.OPEN, promptKey = OPEN_PROMPT, radius = ITEMS_CHEST_REACH)))
            itemsPlayer()
        }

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

        private fun GameObject.hidden() = apply { requireComponent<UIElementComponent>().visible = false }

        private fun uiGroup(name: String) = GameObject(name).addComponent(UIElementComponent().stretched())

        private fun ui() {
            val canvas = GameObject(OVERLAY_CANVAS).addComponent(UICanvasComponent())
            canvas.addChild(uiGroup(HEADER).apply {
                addChild(uiNode("Title", 0.5f, 0f, 0f, 20f, 1000f, 60f)
                    .addComponent(UITextComponent("showcase.title", fontSize = 52f, alignX = 0.5f).outlined()))
                addChild(uiNode("Hint", 0.5f, 0f, 0f, 84f, 1000f, 52f)
                    .addComponent(UITextComponent("showcase.hint", fontSize = 26f, alignX = 0.5f).outlined()))
            })
            canvas.addChild(ShowcaseLegend.build())

            canvas.addChild(uiGroup(TOOLBAR).apply {
                addChild(uiNode(FOG_TOGGLE_BUTTON, 1f, 0f, -20f, 20f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.fog_toggle", fontSize = 26f)))
                addChild(uiNode(WIND_TOGGLE_BUTTON, 1f, 0f, -20f, 96f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.wind_toggle", fontSize = 26f)))
                addChild(uiNode(SEED_LABEL, 1f, 0f, -20f, 172f, 520f, 36f)
                    .addComponent(UITextComponent("showcase.seed", listOf("?", "?"), Vector4f(0.8f, 0.9f, 1f, 1f), 26f, alignX = 1f).outlined()))
                addChild(uiNode(INPUT_LABEL, 1f, 0f, -20f, 216f, 620f, 36f)
                    .addComponent(UITextComponent("showcase.input", listOf("0"), Vector4f(0.8f, 0.9f, 1f, 1f), 26f, alignX = 1f).outlined()))
                addChild(uiNode(REROLL_BUTTON, 1f, 0f, -20f, 260f, 320f, 64f)
                    .addComponent(UIButtonComponent("showcase.reroll", fontSize = 26f)))
                addChild(uiNode(COOP_LABEL, 1f, 0f, -20f, 336f, 620f, 36f)
                    .addComponent(UITextComponent("showcase.coop", listOf("0"), Vector4f(0.8f, 0.9f, 1f, 1f), 26f, alignX = 1f).outlined()))
                addChild(uiNode(RATIOS_BUTTON, 1f, 0f, -350f, 260f, 200f, 64f)
                    .addComponent(UIButtonComponent("showcase.ratios.toggle", fontSize = 22f)))
            })

            canvas.addChild(uiNode(WIDGET_PANEL, 1f, 1f, -20f, -20f, 480f, 530f)
                .addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.2f, 0.4f, 0.8f))).apply {
                    addChild(uiNode("TextInput", 1f, 1f, -40f, -456f, 400f, 50f)
                        .addComponent(UITextInputComponent(placeholderKey = UiFactory.DEFAULT_TEXT_INPUT_KEY, fontSize = 28f)))
                    addChild(uiNode("List", 1f, 1f, -40f, -336f, 400f, 108f)
                        .addComponent(UIListComponent(List(3) { UiListItem("showcase.list.row", listOf("${it + 1}")) }, itemHeight = 36f)))
                    addChild(uiNode("FormattedText", 1f, 1f, -20f, -234f, 440f, 44f)
                        .addComponent(UITextComponent("showcase.text", listOf("42"), Vector4f(1f, 0.8f, 0.2f, 1f), 32f)))
                    addChild(uiNode("FontSample", 1f, 1f, -20f, -282f, 440f, 40f)
                        .addComponent(UITextComponent("showcase.font", color = Vector4f(0.7f, 1f, 0.8f, 1f), fontSize = 26f, fontPath = EngineDefaults.Fonts.VICTOR_MONO)))
                    addChild(outlinedText())
                    addChild(uiNode("Button", 1f, 1f, -90f, -108f, 300f, 56f)
                        .addComponent(UIButtonComponent("showcase.button")))
                    addChild(uiNode("Progress", 1f, 1f, -40f, -66f, 400f, 30f)
                        .addComponent(UIProgressBarComponent(value = 0.6f)))
                    addChild(uiNode("Slider", 1f, 1f, -40f, -24f, 400f, 30f)
                        .addComponent(UISliderComponent(0f, 1f, 0.3f)))
                })

            canvas.addChild(uiGroup(MAP_CORNER).apply {
                addChild(map(MINIMAP, follow = true, labels = false)
                    .addComponent(UIElementComponent().placed(0f, 1f, 20f, -20f, MINIMAP_SIZE, MINIMAP_SIZE)))
                addChild(uiNode(MAP_BUTTON, 0f, 1f, MINIMAP_SIZE + 36f, -20f, 220f, 60f)
                    .addComponent(UIButtonComponent("showcase.map.open", fontSize = 26f)))
                addChild(uiNode(ShowcaseSettings.OPEN_BUTTON, 0f, 1f, MINIMAP_SIZE + 36f, -92f, 220f, 60f)
                    .addComponent(UIButtonComponent("showcase.settings.open", fontSize = 26f)))
            })
            canvas.addChild(uiGroup(HUD_GROUP).apply {
                addChild(uiNode(PROMPT_LABEL, 0.5f, 1f, 0f, -120f, HUD_LABEL_WIDTH, 44f).hidden()
                    .addComponent(UITextComponent("showcase.prompt.pickup", color = Vector4f(1f, 1f, 1f, 1f), fontSize = 34f, alignX = 0.5f)))
                addChild(uiNode(BREATH_LABEL, 0.5f, 1f, 0f, -170f, HUD_LABEL_WIDTH, 40f).hidden()
                    .addComponent(UITextComponent("showcase.breath", listOf("100"), Vector4f(0.8f, 0.95f, 1f, 1f), 30f, alignX = 0.5f)))
                addChild(uiNode(TRICK_LABEL, 0.5f, 1f, 0f, -215f, HUD_LABEL_WIDTH, 40f).hidden()
                    .addComponent(UITextComponent("trick.ollie", color = Vector4f(1f, 0.85f, 0.3f, 1f), fontSize = 32f, alignX = 0.5f)))
                addChild(uiNode(COIN_LABEL, 0.5f, 1f, 0f, -260f, HUD_LABEL_WIDTH, 40f).hidden()
                    .addComponent(UITextComponent("showcase.coins", listOf("0", COIN_COUNT.toString()), Vector4f(1f, 0.78f, 0.2f, 1f), 30f, alignX = 0.5f)))
            })
            city?.let { c ->
                canvas.addChild(uiNode(CITY_ATTRIBUTION, 0.5f, 1f, 0f, -20f, 1100f, 34f)
                    .addComponent(UITextComponent("showcase.city.attribution", listOf(c.place, c.attribution),
                        Vector4f(0.9f, 0.9f, 0.9f, 1f), 24f, alignX = 0.5f)))
            }
            add(canvas)
            add(fullMap())
            add(ShowcaseSettings.screen())
        }

        private fun UITextComponent.outlined() = apply {
            outlineColor.set(0.05f, 0.08f, 0.15f, 1f)
            outlineWidth = 2f
        }

        private fun outlinedText(): GameObject {
            fun half(name: String, x: Float, shade: Float) = uiNode(name, 0f, 0f, x, 0f, 200f, 48f)
                .addComponent(UIImageComponent(tint = Vector4f(shade, shade, shade, 1f)))
            val text = UITextComponent("showcase.text_edge", fontSize = 40f, alignX = 0.5f)
            text.outlineColor.set(0.05f, 0.2f, 0.75f, 1f)
            text.outlineWidth = 3f
            text.shadowX = 4f
            text.shadowY = 4f
            return uiNode("OutlinedText", 1f, 1f, -40f, -176f, 400f, 48f).apply {
                addChild(half("OnWhite", 0f, 1f))
                addChild(half("OnBlack", 200f, 0f))
                addChild(uiNode("OutlinedLabel", 0f, 0f, 0f, 0f, 400f, 48f).addComponent(text))
            }
        }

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

        private fun map(name: String, follow: Boolean, labels: Boolean): GameObject {
            val map = GameObject(name)
                .addComponent(UIImageComponent(tint = Vector4f(0.05f, 0.07f, 0.1f, 0.85f)))
                .addComponent(UIMapComponent(
                    MAP_WORLD.minX, MAP_WORLD.minZ, MAP_WORLD.maxX, MAP_WORLD.maxZ,
                    follow = follow, viewSize = MINIMAP_VIEW, target = MAP_TARGET,
                    openButton = if (follow) "" else MAP_BUTTON, closeButton = if (follow) "" else MAP_CLOSE,
                ))
            ZONE_FLOORS.forEach { (zone, f) ->
                val color = Vector4f(zone.color).mul(0.55f, 0.55f, 0.55f, 1f)
                map.addChild(marker(zoneFloorName(zone), f.centerX, f.centerZ, f.maxX - f.minX, f.maxZ - f.minZ, color))
            }
            val line = if (follow) MINIMAP_OUTLINE else FULL_MAP_OUTLINE
            ZONE_FLOORS.forEach { (zone, f) -> zoneOutline(zone, f, line).forEach(map::addChild) }
            AREAS.forEach { area ->
                val pad = marker("Area_${area.key}", area.center.x, area.center.z, area.size.x * 2f, area.size.z * 2f,
                    Vector4f(area.color).also { it.w = 1f }.mul(1.4f, 1.4f, 1.4f, 1f))
                if (labels) pad.addChild(GameObject("Label").addComponent(UIElementComponent().stretched())
                    .addComponent(UITextComponent("showcase.map.${area.key}", fontSize = 26f, alignX = 0.5f)))
                map.addChild(pad)
            }
            val dot = if (labels) 20f else 10f
            MAP_CHARACTERS.forEach { (character, tint) ->
                map.addChild(GameObject(mapMarkerName(character))
                    .addComponent(UIElementComponent(width = dot, height = dot, zOrder = 1))
                    .addComponent(UIImageComponent(tint = tint))
                    .addComponent(UIMapMarkerComponent(follows = character)))
            }
            val you = if (labels) 28f else 16f
            map.addChild(GameObject("You")
                .addComponent(UIElementComponent(width = you, height = you, zOrder = 1))
                .addComponent(UIImageComponent(tint = Vector4f(1f, 0.85f, 0.1f, 1f)))
                .addComponent(UIMapMarkerComponent(tracksTarget = true)))
            return map
        }

        private fun zoneOutline(
            zone: ShowcaseLayout.Zone, f: ShowcaseLayout.Footprint, line: Float,
        ): List<GameObject> {
            val color = Vector4f(zone.color).mul(1.6f, 1.6f, 1.6f, 1f)
            val width = f.maxX - f.minX
            val depth = f.maxZ - f.minZ
            fun edge(side: String, x: Float, z: Float, w: Float, d: Float) =
                marker(zoneOutlineName(zone, side), x, z, w, d, color)
            return listOf(
                edge("far", f.centerX, f.minZ + line / 2f, width, line),
                edge("near", f.centerX, f.maxZ - line / 2f, width, line),
                edge("left", f.minX + line / 2f, f.centerZ, line, depth),
                edge("right", f.maxX - line / 2f, f.centerZ, line, depth),
            )
        }

        private fun marker(name: String, x: Float, z: Float, width: Float, depth: Float, color: Vector4f) = GameObject(name)
            .addComponent(UIElementComponent())
            .addComponent(UIImageComponent(tint = color))
            .addComponent(UIMapMarkerComponent(x, z, width, depth))
    }
}
