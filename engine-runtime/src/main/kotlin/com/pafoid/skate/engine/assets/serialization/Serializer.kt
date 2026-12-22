package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.audio.SurfaceZone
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
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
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
import com.pafoid.skate.engine.ecs.components.GameComponents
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
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponentSerializer
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.ecs.components.WarpTarget
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.replay.ReplayIgnored
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.render.post.PostProcessComponent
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/** [assetPaths] makes asset references project-relative on save and absolute on load while a project is open. */
class Serializer(val assetPaths: AssetPaths = AssetPaths()) {
    /** Rebuilt when a game registers more components. */
    val engineModule: SerializersModule get() = current().first

    private fun buildModule() = SerializersModule {
        contextual(Vector2iSerializer)
        contextual(Vector2fSerializer)
        contextual(Vector3fSerializer)
        contextual(Vector4fSerializer)
        contextual(QuaternionfSerializer)
        contextual(Matrix4fSerializer)

        polymorphic(Component::class) {
            subclass(Transform::class)
            subclass(RenderComponent::class)
            subclass(AudioComponent::class)
            subclass(AudioListener::class)
            subclass(ReverbZone::class)
            subclass(SurfaceZone::class)
            subclass(NetworkIdentity::class)
            subclass(NetState::class)
            subclass(CameraComponent::class)
            subclass(CameraFocusComponent::class)
            subclass(FreeFlyCameraComponent::class)
            subclass(FollowCameraComponent::class)
            subclass(FirstPersonCameraComponent::class)
            subclass(CameraCycleComponent::class)
            subclass(CutsceneComponent::class)
            subclass(InventoryComponent::class)
            subclass(EquipmentComponent::class)
            subclass(BoneAttachment::class)
            subclass(HealthComponent::class)
            subclass(StatsComponent::class)
            subclass(WalletComponent::class)
            subclass(WeaponHolderComponent::class)
            subclass(WeaponPickupComponent::class)
            subclass(ProjectileComponent::class)
            subclass(InteractableComponent::class)
            subclass(PickupComponent::class)

            subclass(RigidBody3D::class)
            subclass(CharacterBody3D::class)
            subclass(BoxCollider3D::class)
            subclass(CylinderCollider3D::class)
            subclass(CustomCollider3D::class)
            subclass(CompoundHullCollider3D::class)
            subclass(MeshCollider3D::class)
            subclass(CapsuleCollider3D::class)
            subclass(JointComponent::class)
            subclass(DestructibleComponent::class)

            subclass(IkSetup::class)
            subclass(GroundStateComponent::class)
            subclass(LocomotionComponent::class)
            subclass(TraversalComponent::class)
            subclass(SwimComponent::class)
            subclass(SkateStateComponent::class)
            subclass(SkateComboComponent::class)
            subclass(SkateTrickInputComponent::class)
            subclass(TrailWriterComponent::class)
            subclass(ClimbableComponent::class)
            subclass(TakeControlComponent::class)
            subclass(NavigationComponent::class)
            subclass(NavAgentComponent::class)
            subclass(AiComponent::class)
            subclass(AttackComponent::class)
            subclass(AppearanceComponent::class)
            subclass(CharacterAnimationComponent::class)
            subclass(FlickComponent::class)
            subclass(FootIkComponent::class)
            subclass(MotionIntent::class)
            subclass(MountRiderComponent::class)
            subclass(IkTarget::class)
            subclass(WarpTarget::class)
            subclass(SkeletonComponent::class)
            subclass(Animator::class)
            subclass(SpriteRenderer::class)
            subclass(RagdollComponent::class)
            subclass(ParticleEmitter::class)
            subclass(WaterComponent::class)
            subclass(OceanComponent::class)
            subclass(TerrainComponent::class)
            subclass(FoliageComponent::class)
            subclass(StreamingFocus::class)
            subclass(ScatterItem::class)
            subclass(VehicleComponent::class)
            subclass(VehicleWheelComponent::class)
            subclass(LoopbackPredictionComponent::class)

            subclass(DirectionalLightComponent::class)
            subclass(PointLightComponent::class)
            subclass(SpotLightComponent::class)

            subclass(NativeScriptComponent::class)
            subclass(ScriptComponent::class)

            subclass(NonPickable::class)

            subclass(GridLines::class)
            subclass(ScenePhysicsComponent::class)
            subclass(ReplayComponent::class)
            subclass(ReplayIgnored::class)
            subclass(EnvironmentComponent::class)
            subclass(DayNightCycleComponent::class)
            subclass(PostProcessComponent::class)

            subclass(UICanvasComponent::class)
            subclass(UIElementComponent::class)
            subclass(UITextComponent::class)
            subclass(UIImageComponent::class)
            subclass(UIButtonComponent::class)
            subclass(UISliderComponent::class)
            subclass(UITextInputComponent::class)
            subclass(UIProgressBarComponent::class)
            subclass(UIListComponent::class)
            subclass(UIMapComponent::class)
            subclass(UIMapMarkerComponent::class)
            subclass(PauseMenuComponent::class)
            subclass(InventoryScreenComponent::class)
            subclass(ContainerScreenComponent::class)

            subclass(PlayerController::class)
            subclass(InputStateComponent::class)
            subclass(InputContextComponent::class)
            subclass(PrefabInstance::class)
            subclass(ScriptDataComponent::class, ScriptDataComponentSerializer)

            GameComponents.all.forEach { it.addTo(this) }
            defaultDeserializer(::missingComponentDeserializer)
        }
        polymorphicDefaultSerializer(Component::class, ::missingComponentSerializer)
    }

    @Volatile
    private var cache: Triple<SerializersModule, Json, Int>? = null

    private fun current(): Triple<SerializersModule, Json, Int> {
        val version = GameComponents.version
        cache?.takeIf { it.third == version }?.let { return it }
        val module = buildModule()
        val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            serializersModule = module
        }
        return Triple(module, json, version).also { cache = it }
    }

    val json: Json get() = current().second

    inline fun <reified T> encode(value:T):String {
        return json.encodeToString<T>(value)
    }

    inline fun <reified T> decode(value: String): T {
        return json.decodeFromString<T>(value)
    }

    val migrations = SchemaMigrations()

    inline fun <reified T> encodeFile(kind: FileKind, value: T): String {
        val root = json.encodeToJsonElement(kotlinx.serialization.serializer<T>(), value) as JsonObject
        val saved = if (kind.savesGuids) assetPaths.referenceJson(root) else assetPaths.relativizeJson(root)
        val relative = saved as JsonObject
        return json.encodeToString(JsonObject.serializer(), migrations.stamp(kind, relative))
    }

    /** Runs migrations on old or unversioned files first. */
    inline fun <reified T> decodeFile(kind: FileKind, text: String): T {
        val element = json.parseToJsonElement(text)
        val upgraded = if (element is JsonObject) migrations.upgrade(kind, element) else element
        return json.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), assetPaths.absoluteJson(upgraded))
    }
}
