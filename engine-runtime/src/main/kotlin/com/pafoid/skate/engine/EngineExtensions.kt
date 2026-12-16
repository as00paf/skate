package com.pafoid.skate.engine

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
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
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.NativeScriptComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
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
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.ui.*
import kotlin.reflect.KClass

fun GameObject.getComponent(type: ComponentType) =
    when (type) {
        ComponentType.ANIMATOR -> getComponent<Animator>()
        ComponentType.AUDIO -> getComponent<AudioComponent>()
        ComponentType.AUDIO_LISTENER -> getComponent<AudioListener>()
        ComponentType.BOX_COLLIDER_3D -> getComponent<BoxCollider3D>()
        ComponentType.CAMERA -> getComponent<CameraComponent>()
        ComponentType.CAPSULE_COLLIDER -> getComponent<CapsuleCollider3D>()
        ComponentType.COMPOUND_HULL_COLLIDER -> getComponent<CompoundHullCollider3D>()
        ComponentType.CUSTOM_COLLIDER -> getComponent<CustomCollider3D>()
        ComponentType.CYLINDER_COLLIDER -> getComponent<CylinderCollider3D>()
        ComponentType.DAY_NIGHT_CYCLE -> getComponent<DayNightCycleComponent>()
        ComponentType.DESTRUCTIBLE -> getComponent<DestructibleComponent>()
        ComponentType.DIRECTIONAL_LIGHT -> getComponent<DirectionalLightComponent>()
        ComponentType.ENVIRONMENT -> getComponent<EnvironmentComponent>()
        ComponentType.FOLLOW_CAMERA -> getComponent<FollowCameraComponent>()
        ComponentType.FIRST_PERSON_CAMERA -> getComponent<FirstPersonCameraComponent>()
        ComponentType.FLICK -> getComponent<FlickComponent>()
        ComponentType.FOOT_IK -> getComponent<FootIkComponent>()
        ComponentType.CAMERA_CYCLE -> getComponent<CameraCycleComponent>()
        ComponentType.CAMERA_FOCUS -> getComponent<CameraFocusComponent>()
        ComponentType.FREE_FLY_CAMERA -> getComponent<FreeFlyCameraComponent>()
        ComponentType.INVENTORY -> getComponent<InventoryComponent>()
        ComponentType.EQUIPMENT -> getComponent<EquipmentComponent>()
        ComponentType.BONE_ATTACHMENT -> getComponent<BoneAttachment>()
        ComponentType.HEALTH -> getComponent<HealthComponent>()
        ComponentType.INTERACTABLE -> getComponent<InteractableComponent>()
        ComponentType.PICKUP -> getComponent<PickupComponent>()
        ComponentType.GRID_LINES -> getComponent<GridLines>()
        ComponentType.GROUND_STATE -> getComponent<GroundStateComponent>()
        ComponentType.IK_SETUP -> getComponent<IkSetup>()
        ComponentType.IK_TARGET -> getComponent<IkTarget>()
        ComponentType.WARP_TARGET -> getComponent<WarpTarget>()
        ComponentType.INPUT_CONTEXT -> getComponent<InputContextComponent>()
        ComponentType.INPUT_STATE -> getComponent<InputStateComponent>()
        ComponentType.JOINT -> getComponent<JointComponent>()
        ComponentType.LOCOMOTION -> getComponent<LocomotionComponent>()
        ComponentType.LOOPBACK_PREDICTION -> getComponent<LoopbackPredictionComponent>()
        ComponentType.TRAVERSAL -> getComponent<TraversalComponent>()
        ComponentType.SWIM -> getComponent<SwimComponent>()
        ComponentType.TRAIL_WRITER -> getComponent<TrailWriterComponent>()
        ComponentType.CLIMBABLE -> getComponent<ClimbableComponent>()
        ComponentType.TAKE_CONTROL -> getComponent<TakeControlComponent>()
        ComponentType.NAVIGATION -> getComponent<NavigationComponent>()
        ComponentType.NAV_AGENT -> getComponent<NavAgentComponent>()
        ComponentType.AI -> getComponent<AiComponent>()
        ComponentType.ATTACK -> getComponent<AttackComponent>()
        ComponentType.APPEARANCE -> getComponent<AppearanceComponent>()
        ComponentType.CHARACTER_ANIMATION -> getComponent<CharacterAnimationComponent>()
        ComponentType.MOTION_INTENT -> getComponent<MotionIntent>()
        ComponentType.MOUNT_RIDER -> getComponent<MountRiderComponent>()
        ComponentType.MESH_COLLIDER -> getComponent<MeshCollider3D>()
        ComponentType.POINT_LIGHT -> getComponent<PointLightComponent>()
        ComponentType.NATIVE_SCRIPT -> getComponent<NativeScriptComponent>()
        ComponentType.NETWORK_IDENTITY -> getComponent<NetworkIdentity>()
        ComponentType.NET_STATE -> getComponent<NetState>()
        ComponentType.SCRIPT -> getComponent<ScriptComponent>()
        ComponentType.NON_PICKABLE -> getComponent<NonPickable>()
        ComponentType.PARTICLE_EMITTER -> getComponent<ParticleEmitter>()
        ComponentType.PLAYER_CONTROLLER -> getComponent<PlayerController>()
        ComponentType.RAGDOLL -> getComponent<RagdollComponent>()
        ComponentType.VEHICLE -> getComponent<VehicleComponent>()
        ComponentType.VEHICLE_WHEEL -> getComponent<VehicleWheelComponent>()
        ComponentType.WATER -> getComponent<WaterComponent>()
        ComponentType.TERRAIN -> getComponent<TerrainComponent>()
        ComponentType.FOLIAGE -> getComponent<FoliageComponent>()
        ComponentType.OCEAN -> getComponent<OceanComponent>()
        ComponentType.RENDER -> getComponent<RenderComponent>()
        ComponentType.RIGID_BODY_3D -> getComponent<RigidBody3D>()
        ComponentType.CHARACTER_BODY_3D -> getComponent<CharacterBody3D>()
        ComponentType.REVERB_ZONE -> getComponent<ReverbZone>()
        ComponentType.SCENE_PHYSICS -> getComponent<ScenePhysicsComponent>()
        ComponentType.SKATE_COMBO -> getComponent<SkateComboComponent>()
        ComponentType.SKATE_STATE -> getComponent<SkateStateComponent>()
        ComponentType.SKATE_TRICK_INPUT -> getComponent<SkateTrickInputComponent>()
        ComponentType.SKELETON -> getComponent<SkeletonComponent>()
        ComponentType.SPOT_LIGHT -> getComponent<SpotLightComponent>()
        ComponentType.SPRITE_RENDERER -> getComponent<SpriteRenderer>()
        ComponentType.TRANSFORM -> getComponent<Transform>()
        ComponentType.UI_BUTTON -> getComponent<UIButtonComponent>()
        ComponentType.UI_CANVAS -> getComponent<UICanvasComponent>()
        ComponentType.UI_ELEMENT -> getComponent<UIElementComponent>()
        ComponentType.UI_IMAGE -> getComponent<UIImageComponent>()
        ComponentType.UI_LIST -> getComponent<UIListComponent>()
        ComponentType.UI_MAP -> getComponent<UIMapComponent>()
        ComponentType.UI_MAP_MARKER -> getComponent<UIMapMarkerComponent>()
        ComponentType.UI_PROGRESS_BAR -> getComponent<UIProgressBarComponent>()
        ComponentType.UI_SLIDER -> getComponent<UISliderComponent>()
        ComponentType.UI_TEXT -> getComponent<UITextComponent>()
    }

/** Every descendant, depth first, each before its own children. One list: renderers call it every frame. */
fun GameObject.getAllChildren(): List<GameObject> = ArrayList<GameObject>().also { addDescendants(this, it) }

private fun addDescendants(go: GameObject, out: MutableList<GameObject>) {
    val children = go.children
    for (i in children.indices) {
        val child = children[i]
        out.add(child)
        addDescendants(child, out)
    }
}

/** The first [T]; no allocation (called many times a frame). */
inline fun <reified T : Component> GameObject.getComponent(): T? {
    val components = components
    for (i in components.indices) {
        val c = components[i]
        if (c is T) return c
    }
    return null
}

/** Each descendant's [T]s, in [getAllChildren] order. */
inline fun <reified T : Component> GameObject.getAllComponents(): List<T> {
    val out = ArrayList<T>()
    for (go in getAllChildren()) {
        val components = go.components
        for (i in components.indices) {
            val c = components[i]
            if (c is T) out.add(c)
        }
    }
    return out
}

inline fun <reified T : Component> GameObject.addComponent(component: T): GameObject = addComponent(T::class, component)

fun <T : Component> GameObject.removeComponent(componentClass: KClass<T>) {
    assertSceneMutationOnMainThread("removeComponent")
    components.removeAll { componentClass.isInstance(it) }
    EcsChanges.touch()
}

inline fun <reified T : Component> GameObject.removeComponent() = removeComponent(T::class)

fun GameObject.removeComponent(cmp: Component): Boolean {
    assertSceneMutationOnMainThread("removeComponent")
    val removed = components.remove(cmp)
    if (removed) EcsChanges.touch()
    return removed
}

/** Adds [component] as-is (no replacement, no init) and notifies queries. */
fun GameObject.attachComponent(component: Component) {
    assertSceneMutationOnMainThread("attachComponent")
    components.add(component)
    EcsChanges.touch()
}

inline fun <reified T> GameObject.hasComponent(): Boolean {
    return components.filterIsInstance<T>().isNotEmpty()
}

fun <T : Component> GameObject.addComponent(componentClass: KClass<T>, component: T): GameObject {
    if ((this is Scene && component !is SceneComponent) ||
        (this !is Scene && component is SceneComponent)
    ) {
        println("Could not add component ${componentClass.simpleName} to $this gameObject")
        return this
    }

    assertSceneMutationOnMainThread("addComponent")
    components.removeAll { componentClass.isInstance(it) }
    component.generateId()
    components.add(component)
    EcsChanges.touch()
    component.init(this)
    return this
}

fun String.fileExtension(): String {
    return this.substring(this.lastIndexOf('.') + 1)
}

inline fun <K, V> Iterable<K>.associateWithNotNull(
    valueTransform: (K) -> V?,
): Map<K, V> = buildMap {
    for (key in this@associateWithNotNull) {
        val value = valueTransform(key) ?: continue
        this[key] = value
    }
}
