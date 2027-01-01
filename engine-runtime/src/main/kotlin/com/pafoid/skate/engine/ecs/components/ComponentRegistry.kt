package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.ecs.components.ComponentCategory.ANIMATION
import com.pafoid.skate.engine.ecs.components.ComponentCategory.AUDIO
import com.pafoid.skate.engine.ecs.components.ComponentCategory.CAMERA
import com.pafoid.skate.engine.ecs.components.ComponentCategory.GAME
import com.pafoid.skate.engine.ecs.components.ComponentCategory.GAMEPLAY
import com.pafoid.skate.engine.ecs.components.ComponentCategory.GENERAL
import com.pafoid.skate.engine.ecs.components.ComponentCategory.INPUT
import com.pafoid.skate.engine.ecs.components.ComponentCategory.LIGHTING
import com.pafoid.skate.engine.ecs.components.ComponentCategory.NETWORK
import com.pafoid.skate.engine.ecs.components.ComponentCategory.PHYSICS
import com.pafoid.skate.engine.ecs.components.ComponentCategory.RENDERING
import com.pafoid.skate.engine.ecs.components.ComponentCategory.SCENE
import com.pafoid.skate.engine.ecs.components.ComponentCategory.SCRIPTING
import com.pafoid.skate.engine.ecs.components.ComponentCategory.UI
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.ui.ContainerScreenComponent
import com.pafoid.skate.engine.ui.InventoryScreenComponent
import com.pafoid.skate.engine.ui.PauseMenuComponent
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
import com.pafoid.skate.engine.ui.skills.SkillBarComponent
import com.pafoid.skate.engine.ui.skills.SkillTreeComponent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.serializer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * Every component class the engine knows, in one place: the `Serializer`'s polymorphic module, Add Component and
 * `component.add`, the inspector's names and the AI kit's component references all read it. The engine's own are
 * [builtIn] (a unit test fails when a concrete `Component` subclass is missing); a game's own are added at run time
 * with [register] (the engine cannot name them), which bumps [version] so the `Serializer` rebuilds its module.
 */
object ComponentRegistry {

    /**
     * [create] makes a default instance; null for components only code can build (a skeleton needs its pose).
     * [addable] is false for components the systems or code own: Add Component and the AI kit do not offer them.
     */
    class Entry<T : Component>(
        val type: KClass<T>,
        val serializer: KSerializer<T>,
        val category: ComponentCategory,
        val addable: Boolean,
        val create: (() -> T)?,
    ) {
        init {
            require(!addable || create != null) { "${type.simpleName} is addable but has no factory" }
        }

        internal fun addTo(builder: PolymorphicModuleBuilder<Component>) = builder.subclass(type, serializer)
    }

    /**
     * The engine's components. Code-only ones pass `addable = false`: the input system writes the input state every
     * frame, a native script's callbacks are code and never saved, and the weapon system spawns projectiles.
     */
    val builtIn: List<Entry<*>> = listOf(
        component<Transform>(GENERAL) { Transform() },
        component<NonPickable>(GENERAL) { NonPickable() },
        component<ReplayIgnored>(GENERAL) { ReplayIgnored() },
        component<PrefabInstance>(GENERAL, addable = false) { PrefabInstance() },
        component<StreamingFocus>(GENERAL, addable = false) { StreamingFocus() },

        component<RenderComponent>(RENDERING) { RenderComponent() },
        component<SpriteRenderer>(RENDERING) { SpriteRenderer() },
        component<ParticleEmitter>(RENDERING) { ParticleEmitter() },
        component<WorldTextComponent>(RENDERING) { WorldTextComponent() },
        component<GridLines>(RENDERING) { GridLines() },
        component<WaterComponent>(RENDERING) { WaterComponent() },
        component<TerrainComponent>(RENDERING) { TerrainComponent() },
        component<FoliageComponent>(RENDERING) { FoliageComponent() },
        component<OceanComponent>(RENDERING) { OceanComponent() },
        component<ScatterItem>(RENDERING, addable = false) { ScatterItem() },
        component<PostProcessComponent>(RENDERING, addable = false) { PostProcessComponent() },

        component<DirectionalLightComponent>(LIGHTING) { DirectionalLightComponent() },
        component<PointLightComponent>(LIGHTING) { PointLightComponent() },
        component<SpotLightComponent>(LIGHTING) { SpotLightComponent() },
        component<DayNightCycleComponent>(LIGHTING) { DayNightCycleComponent() },

        component<CameraComponent>(CAMERA) { CameraComponent.editorDefault() },
        component<CameraCycleComponent>(CAMERA) { CameraCycleComponent() },
        component<CameraFocusComponent>(CAMERA) { CameraFocusComponent() },
        component<FirstPersonCameraComponent>(CAMERA) { FirstPersonCameraComponent() },
        component<FollowCameraComponent>(CAMERA) { FollowCameraComponent() },
        component<FreeFlyCameraComponent>(CAMERA) { FreeFlyCameraComponent() },

        component<BoxCollider3D>(PHYSICS) { BoxCollider3D() },
        component<CapsuleCollider3D>(PHYSICS) { CapsuleCollider3D() },
        component<CompoundHullCollider3D>(PHYSICS) { CompoundHullCollider3D() },
        component<CustomCollider3D>(PHYSICS) { CustomCollider3D() },
        component<CylinderCollider3D>(PHYSICS) { CylinderCollider3D() },
        component<MeshCollider3D>(PHYSICS) { MeshCollider3D() },
        component<RigidBody3D>(PHYSICS) { RigidBody3D() },
        component<CharacterBody3D>(PHYSICS) { CharacterBody3D() },
        component<JointComponent>(PHYSICS) { JointComponent() },
        component<RagdollComponent>(PHYSICS) { RagdollComponent() },
        component<ClothComponent>(PHYSICS) { ClothComponent() },
        component<DestructibleComponent>(PHYSICS) { DestructibleComponent() },
        component<VehicleComponent>(PHYSICS) { VehicleComponent() },
        component<VehicleDriveComponent>(PHYSICS) { VehicleDriveComponent() },
        component<VehicleDriverComponent>(PHYSICS) { VehicleDriverComponent() },
        component<DrivingPathComponent>(PHYSICS) { DrivingPathComponent() },
        component<TyreEffectsComponent>(PHYSICS) { TyreEffectsComponent() },
        component<VehicleWheelComponent>(PHYSICS) { VehicleWheelComponent() },

        component<Animator>(ANIMATION) { Animator() },
        component<CharacterAnimationComponent>(ANIMATION) { CharacterAnimationComponent() },
        component<BoneAttachment>(ANIMATION) { BoneAttachment() },
        component<FootIkComponent>(ANIMATION) { FootIkComponent() },
        component<IkSetup>(ANIMATION) { IkSetup() },
        component<IkTarget>(ANIMATION) { IkTarget() },
        component<WarpTarget>(ANIMATION) { WarpTarget() },
        component<WeaponPoseComponent>(ANIMATION) { WeaponPoseComponent() },
        component<HeldWeaponComponent>(ANIMATION) { HeldWeaponComponent() },
        component<CutsceneComponent>(ANIMATION) { CutsceneComponent() },
        component<SkeletonComponent>(ANIMATION, addable = false, create = null),

        component<AudioComponent>(AUDIO) { AudioComponent() },
        component<AudioListener>(AUDIO) { AudioListener() },
        component<ReverbZone>(AUDIO) { ReverbZone() },
        component<SurfaceZone>(AUDIO) { SurfaceZone() },

        component<InputContextComponent>(INPUT) { InputContextComponent() },
        component<InputStateComponent>(INPUT, addable = false) { InputStateComponent() },

        component<PlayerController>(GAMEPLAY) { PlayerController() },
        component<LocomotionComponent>(GAMEPLAY) { LocomotionComponent() },
        component<MotionIntent>(GAMEPLAY) { MotionIntent() },
        component<MountRiderComponent>(GAMEPLAY) { MountRiderComponent() },
        component<GroundStateComponent>(GAMEPLAY) { GroundStateComponent() },
        component<FlickComponent>(GAMEPLAY) { FlickComponent() },
        component<TraversalComponent>(GAMEPLAY) { TraversalComponent() },
        component<SwimComponent>(GAMEPLAY) { SwimComponent() },
        component<TrailWriterComponent>(GAMEPLAY) { TrailWriterComponent() },
        component<ClimbableComponent>(GAMEPLAY) { ClimbableComponent() },
        component<TakeControlComponent>(GAMEPLAY) { TakeControlComponent() },
        component<NavigationComponent>(GAMEPLAY) { NavigationComponent() },
        component<NavAgentComponent>(GAMEPLAY) { NavAgentComponent() },
        component<AiComponent>(GAMEPLAY) { AiComponent() },
        component<HealthComponent>(GAMEPLAY) { HealthComponent() },
        component<StatsComponent>(GAMEPLAY) { StatsComponent() },
        component<SkillsComponent>(GAMEPLAY) { SkillsComponent() },
        component<WalletComponent>(GAMEPLAY) { WalletComponent() },
        component<WeaponHolderComponent>(GAMEPLAY) { WeaponHolderComponent() },
        component<WeaponPickupComponent>(GAMEPLAY) { WeaponPickupComponent() },
        component<ProjectileComponent>(GAMEPLAY, addable = false) { ProjectileComponent() },
        component<AreaEffectComponent>(GAMEPLAY) { AreaEffectComponent() },
        component<AttackComponent>(GAMEPLAY) { AttackComponent() },
        component<InventoryComponent>(GAMEPLAY) { InventoryComponent() },
        component<InteractableComponent>(GAMEPLAY) { InteractableComponent() },
        component<PickupComponent>(GAMEPLAY) { PickupComponent() },
        component<EquipmentComponent>(GAMEPLAY) { EquipmentComponent() },
        component<AppearanceComponent>(GAMEPLAY) { AppearanceComponent() },
        component<SkateStateComponent>(GAMEPLAY) { SkateStateComponent() },
        component<SkateComboComponent>(GAMEPLAY) { SkateComboComponent() },
        component<SkateTrickInputComponent>(GAMEPLAY) { SkateTrickInputComponent() },

        component<UIButtonComponent>(UI) { UIButtonComponent() },
        component<UICanvasComponent>(UI) { UICanvasComponent() },
        component<UIElementComponent>(UI) { UIElementComponent() },
        component<UIImageComponent>(UI) { UIImageComponent() },
        component<UIListComponent>(UI) { UIListComponent() },
        component<UIMapComponent>(UI) { UIMapComponent() },
        component<UIMapMarkerComponent>(UI) { UIMapMarkerComponent() },
        component<UIProgressBarComponent>(UI) { UIProgressBarComponent() },
        component<UISliderComponent>(UI) { UISliderComponent() },
        component<UITextComponent>(UI) { UITextComponent() },
        component<UITextInputComponent>(UI) { UITextInputComponent() },
        component<PauseMenuComponent>(UI) { PauseMenuComponent() },
        component<InventoryScreenComponent>(UI) { InventoryScreenComponent() },
        component<ContainerScreenComponent>(UI) { ContainerScreenComponent() },
        component<SkillTreeComponent>(UI) { SkillTreeComponent() },
        component<SkillBarComponent>(UI) { SkillBarComponent() },

        component<ScriptComponent>(SCRIPTING) { ScriptComponent() },
        component<NativeScriptComponent>(SCRIPTING, addable = false) { NativeScriptComponent() },
        Entry(ScriptDataComponent::class, ScriptDataComponentSerializer, SCRIPTING, addable = false) {
            ScriptDataComponent()
        },

        component<NetworkIdentity>(NETWORK) { NetworkIdentity() },
        component<NetState>(NETWORK) { NetState() },
        component<LoopbackPredictionComponent>(NETWORK) { LoopbackPredictionComponent() },

        component<EnvironmentComponent>(SCENE) { EnvironmentComponent() },
        component<ScenePhysicsComponent>(SCENE) { ScenePhysicsComponent() },
        component<CloudLayerComponent>(SCENE) { CloudLayerComponent() },
        component<ReplayComponent>(SCENE) { ReplayComponent() },
    )

    private val byType: Map<KClass<out Component>, Entry<*>> = builtIn.associateBy { it.type }

    private val game = CopyOnWriteArrayList<Entry<*>>()

    /** Bumped by every [register] and [unregister] of a game component. */
    @Volatile
    var version: Int = 0
        get() {
            BuiltInFeatures.register()
            return field
        }
        private set

    /** The engine's components, then the game's. */
    val all: List<Entry<*>> get() = builtIn + games

    /** The components a game registered, in registration order. */
    val games: List<Entry<*>> get() = game.also { BuiltInFeatures.register() }

    fun entry(type: KClass<out Component>): Entry<*>? = byType[type] ?: games.firstOrNull { it.type == type }

    fun isRegistered(type: KClass<out Component>): Boolean = entry(type) != null

    /** A new component of the type of [component], with its default values; null when only code can build one. */
    fun newLike(component: Component): Component? = when (component) {
        is ScriptDataComponent -> component.dataType?.create()
        else -> entry(component::class)?.create?.invoke()
    }

    /** The translation key of [type]'s display name (Add Component, inspector headers). */
    fun nameKey(type: KClass<out Component>): String = "component.${type.java.simpleName}"

    /** Adds a game's component, listed under [ComponentCategory.GAME]. No-op when [type] is already known. */
    @Synchronized
    fun <T : Component> register(type: KClass<T>, serializer: KSerializer<T>, create: () -> T) {
        if (isRegistered(type)) return
        game += Entry(type, serializer, GAME, addable = true, create = create)
        version++
    }

    inline fun <reified T : Component> register(noinline create: () -> T) = register(T::class, serializer<T>(), create)

    @Synchronized
    internal fun unregister(type: KClass<out Component>) {
        if (game.removeIf { it.type == type }) version++
    }

    private inline fun <reified T : Component> component(
        category: ComponentCategory,
        addable: Boolean = true,
        noinline create: (() -> T)?,
    ): Entry<T> = Entry(T::class, serializer<T>(), category, addable, create)
}
