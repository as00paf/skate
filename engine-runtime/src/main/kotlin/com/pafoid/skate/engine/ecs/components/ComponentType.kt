package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.ui.*

enum class ComponentType {
    ANIMATOR,
    AUDIO,
    AUDIO_LISTENER,
    BONE_ATTACHMENT,
    BOX_COLLIDER_3D,
    CAMERA,
    CAMERA_CYCLE,
    CUTSCENE,
    CAMERA_FOCUS,
    CAPSULE_COLLIDER,
    CHARACTER_ANIMATION,
    CHARACTER_BODY_3D,
    COMPOUND_HULL_COLLIDER,
    CUSTOM_COLLIDER,
    CYLINDER_COLLIDER,
    DAY_NIGHT_CYCLE,
    DESTRUCTIBLE,
    DIRECTIONAL_LIGHT,
    ENVIRONMENT,
    EQUIPMENT,
    FIRST_PERSON_CAMERA,
    FLICK,
    FOLIAGE,
    FOLLOW_CAMERA,
    FREE_FLY_CAMERA,
    FOOT_IK,
    GRID_LINES,
    GROUND_STATE,
    HEALTH,
    STATS,
    IK_SETUP,
    IK_TARGET,
    WARP_TARGET,
    INPUT_CONTEXT,
    INPUT_STATE,
    INTERACTABLE,
    INVENTORY,
    JOINT,
    LOCOMOTION,
    LOOPBACK_PREDICTION,
    TRAVERSAL,
    SWIM,
    TRAIL_WRITER,
    CLIMBABLE,
    TAKE_CONTROL,
    NAVIGATION,
    NAV_AGENT,
    AI,
    ATTACK,
    APPEARANCE,
    MESH_COLLIDER,
    MOTION_INTENT,
    MOUNT_RIDER,
    NATIVE_SCRIPT,
    NETWORK_IDENTITY,
    NET_STATE,
    NON_PICKABLE,
    OCEAN,
    PARTICLE_EMITTER,
    PICKUP,
    PLAYER_CONTROLLER,
    POINT_LIGHT,
    RENDER,
    RIGID_BODY_3D,
    REVERB_ZONE,
    SURFACE_ZONE,
    RAGDOLL,
    REPLAY,
    REPLAY_IGNORED,
    SCENE_PHYSICS,
    SCRIPT,
    SKATE_COMBO,
    SKATE_STATE,
    SKATE_TRICK_INPUT,
    SKELETON,
    SPOT_LIGHT,
    SPRITE_RENDERER,
    TERRAIN,
    TRANSFORM,
    UI_BUTTON,
    UI_CANVAS,
    UI_ELEMENT,
    UI_IMAGE,
    UI_LIST,
    UI_MAP,
    UI_MAP_MARKER,
    UI_PROGRESS_BAR,
    UI_SLIDER,
    UI_TEXT,
    UI_TEXT_INPUT,
    PAUSE_MENU,
    INVENTORY_SCREEN,
    CONTAINER_SCREEN,
    VEHICLE,
    VEHICLE_WHEEL,
    WALLET,
    WEAPON_HOLDER,
    WEAPON_PICKUP,
    PROJECTILE,
    WATER;

    /** False for code-only components: the systems own them, so the editor never offers them in Add Component. */
    val addable: Boolean get() = this !in CODE_ONLY_COMPONENT_TYPES

    fun instantiate(): Component? {
        return when (this) {
            ANIMATOR -> Animator()
            AUDIO -> AudioComponent()
            AUDIO_LISTENER -> AudioListener()
            BOX_COLLIDER_3D -> BoxCollider3D()
            CAMERA -> CameraComponent.editorDefault()
            CAMERA_CYCLE -> CameraCycleComponent()
            CUTSCENE -> CutsceneComponent()
            CAMERA_FOCUS -> CameraFocusComponent()
            INVENTORY -> InventoryComponent()
            BONE_ATTACHMENT -> BoneAttachment()
            HEALTH -> HealthComponent()
            STATS -> StatsComponent()
            WALLET -> WalletComponent()
            WEAPON_HOLDER -> WeaponHolderComponent()
            WEAPON_PICKUP -> WeaponPickupComponent()
            PROJECTILE -> ProjectileComponent()
            INTERACTABLE -> InteractableComponent()
            PICKUP -> PickupComponent()
            EQUIPMENT -> EquipmentComponent()
            CAPSULE_COLLIDER -> CapsuleCollider3D()
            CHARACTER_ANIMATION -> CharacterAnimationComponent()
            CHARACTER_BODY_3D -> CharacterBody3D()
            COMPOUND_HULL_COLLIDER -> CompoundHullCollider3D()
            CUSTOM_COLLIDER -> CustomCollider3D()
            CYLINDER_COLLIDER -> CylinderCollider3D()
            DAY_NIGHT_CYCLE -> DayNightCycleComponent()
            DESTRUCTIBLE -> DestructibleComponent()
            DIRECTIONAL_LIGHT -> DirectionalLightComponent()
            ENVIRONMENT -> EnvironmentComponent()
            FIRST_PERSON_CAMERA -> FirstPersonCameraComponent()
            FOLLOW_CAMERA -> FollowCameraComponent()
            FREE_FLY_CAMERA -> FreeFlyCameraComponent()
            FLICK -> FlickComponent()
            FOLIAGE -> FoliageComponent()
            FOOT_IK -> FootIkComponent()
            GRID_LINES -> GridLines()
            GROUND_STATE -> GroundStateComponent()
            IK_SETUP -> IkSetup()
            IK_TARGET -> IkTarget()
            WARP_TARGET -> WarpTarget()
            INPUT_CONTEXT -> InputContextComponent()
            INPUT_STATE -> InputStateComponent()
            JOINT -> JointComponent()
            LOCOMOTION -> LocomotionComponent()
            LOOPBACK_PREDICTION -> LoopbackPredictionComponent()
            TRAVERSAL -> TraversalComponent()
            SWIM -> SwimComponent()
            TRAIL_WRITER -> TrailWriterComponent()
            CLIMBABLE -> ClimbableComponent()
            TAKE_CONTROL -> TakeControlComponent()
            NAVIGATION -> NavigationComponent()
            NAV_AGENT -> NavAgentComponent()
            AI -> AiComponent()
            ATTACK -> AttackComponent()
            APPEARANCE -> AppearanceComponent()
            MESH_COLLIDER -> MeshCollider3D()
            MOTION_INTENT -> MotionIntent()
            MOUNT_RIDER -> MountRiderComponent()
            NATIVE_SCRIPT -> NativeScriptComponent()
            NETWORK_IDENTITY -> NetworkIdentity()
            NET_STATE -> NetState()
            NON_PICKABLE -> NonPickable()
            OCEAN -> OceanComponent()
            PARTICLE_EMITTER -> ParticleEmitter()
            PLAYER_CONTROLLER -> PlayerController()
            POINT_LIGHT -> PointLightComponent()
            RENDER -> RenderComponent()
            RIGID_BODY_3D -> RigidBody3D()
            REVERB_ZONE -> ReverbZone()
            SURFACE_ZONE -> SurfaceZone()
            RAGDOLL -> RagdollComponent()
            VEHICLE -> VehicleComponent()
            VEHICLE_WHEEL -> VehicleWheelComponent()
            WATER -> WaterComponent()
            SCENE_PHYSICS -> ScenePhysicsComponent()
            REPLAY -> ReplayComponent()
            REPLAY_IGNORED -> ReplayIgnored()
            SCRIPT -> ScriptComponent()
            SKATE_COMBO -> SkateComboComponent()
            SKATE_STATE -> SkateStateComponent()
            SKATE_TRICK_INPUT -> SkateTrickInputComponent()
            SKELETON -> null
            SPOT_LIGHT -> SpotLightComponent()
            SPRITE_RENDERER -> SpriteRenderer()
            TERRAIN -> TerrainComponent()
            TRANSFORM -> Transform()
            UI_BUTTON -> UIButtonComponent()
            UI_CANVAS -> UICanvasComponent()
            UI_ELEMENT -> UIElementComponent()
            UI_IMAGE -> UIImageComponent()
            UI_LIST -> UIListComponent()
            UI_MAP -> UIMapComponent()
            UI_MAP_MARKER -> UIMapMarkerComponent()
            UI_PROGRESS_BAR -> UIProgressBarComponent()
            UI_SLIDER -> UISliderComponent()
            UI_TEXT -> UITextComponent()
            UI_TEXT_INPUT -> UITextInputComponent()
            PAUSE_MENU -> PauseMenuComponent()
            INVENTORY_SCREEN -> InventoryScreenComponent()
            CONTAINER_SCREEN -> ContainerScreenComponent()
        }
    }
}

/**
 * The input state is written by the input system every frame, and a native script's callbacks are code, never saved.
 * Stats get an inspector with the editor slice.
 */
val CODE_ONLY_COMPONENT_TYPES: Set<ComponentType> = setOf(
    ComponentType.INPUT_STATE,
    ComponentType.NATIVE_SCRIPT,
    ComponentType.STATS,
    ComponentType.PROJECTILE,
)
