package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.getCachedFields
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import imgui.ImGui
import imgui.type.ImDouble
import imgui.type.ImInt
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.reflect.Modifier

fun Component.imgui(engine: Engine) {
    PlayChangeMarkers.within(this) { InspectorEditTracker.shared.track(this) { dispatchInspector(engine) } }
}

private fun Component.dispatchInspector(engine: Engine) {
    when (this) {
        is DirectionalLightComponent -> this.imgui(engine)
        is PointLightComponent -> this.imgui(engine)
        is SpotLightComponent -> this.imgui(engine)

        is Transform -> this.imgui()
        is RenderComponent -> this.imgui(engine)
        is SpriteRenderer -> this.imgui(engine)
        is CameraComponent -> this.imgui(engine)
        is ScriptComponent -> this.imgui(engine)
        is JointComponent -> this.imgui(engine)
        is VehicleComponent -> this.imgui(engine)
        is ReverbZone -> this.imgui(engine)
        is AudioComponent -> this.imgui(engine)
        is Animator -> this.imgui(engine)
        is SkeletonComponent -> this.imgui(engine)
        is ParticleEmitter -> this.imgui(engine)
        is TerrainComponent -> this.imgui(engine)
        is WaterComponent -> this.imgui(engine)
        is OceanComponent -> this.imgui(engine)
        is EnvironmentComponent -> this.imgui(engine)
        is CloudLayerComponent -> this.imgui(engine)
        is PostProcessComponent -> this.imgui(engine)
        is PlayerController -> this.imgui(engine)
        is LocomotionComponent -> this.imgui(engine)
        is CharacterAnimationComponent -> this.imgui(engine)
        is FootIkComponent -> this.imgui(engine)
        is MountRiderComponent -> this.imgui(engine)
        is SkateStateComponent -> this.imgui(engine)
        is PrefabInstance -> this.imgui(engine)
        is InputStateComponent -> this.imgui(engine)
        is IkSetup -> this.imgui(engine)
        is CameraFocusComponent -> this.imgui(engine)
        is CameraCycleComponent -> this.imgui(engine)
        is CutsceneComponent -> this.imgui(engine)
        is StatsComponent -> this.imgui(engine)
        is SkillsComponent -> this.imgui(engine)
        is WalletComponent -> this.imgui(engine)
        is WeaponHolderComponent -> this.imgui(engine)
        is FollowCameraComponent -> this.imgui(engine)
        is TraversalComponent -> this.imgui(engine)
        is SwimComponent -> this.imgui(engine)
        is NavigationComponent -> this.imgui(engine)
        is AiComponent -> this.imgui(engine)
        is MeshCollider3D -> this.imgui(engine)
        is CustomCollider3D -> this.imgui(engine)
        is CompoundHullCollider3D -> this.imgui(engine)
        is RagdollComponent -> this.imgui(engine)
        is DestructibleComponent -> this.imgui(engine)
        is FoliageComponent -> this.imgui(engine)
        is HealthComponent -> this.imgui(engine)
        is InventoryComponent -> this.imgui(engine)
        is EquipmentComponent -> this.imgui(engine)
        is WorldTextComponent -> this.imgui(engine)
        is ClothComponent -> this.imgui(engine)

        is MissingComponent -> this.imgui(engine)

        else -> genericInspector(engine)
    }
}

private fun Component.genericInspector(engine: Engine) = when (this) {
    is DrivingPathComponent -> this.imgui(engine)
    else -> sharedInspector(engine)
}

private fun Component.sharedInspector(engine: Engine) = when {
    isUiComponent() -> uiImgui(engine)
    ModuleComponents.isModule(javaClass) -> moduleImgui(engine)
    else -> reflectedImgui(engine)
}

private val CUSTOM_INSPECTORS: List<Class<*>> = listOf(
    DirectionalLightComponent::class.java, PointLightComponent::class.java, SpotLightComponent::class.java,
    Transform::class.java, RenderComponent::class.java, SpriteRenderer::class.java, CameraComponent::class.java,
    ScriptComponent::class.java, JointComponent::class.java, VehicleComponent::class.java, ReverbZone::class.java, AudioComponent::class.java,
    Animator::class.java, SkeletonComponent::class.java, ParticleEmitter::class.java, TerrainComponent::class.java, WaterComponent::class.java, OceanComponent::class.java,
    EnvironmentComponent::class.java, CloudLayerComponent::class.java, PostProcessComponent::class.java,
    PlayerController::class.java, LocomotionComponent::class.java, CharacterAnimationComponent::class.java, FootIkComponent::class.java,
    MountRiderComponent::class.java, SkateStateComponent::class.java, PrefabInstance::class.java,
    InputStateComponent::class.java, IkSetup::class.java, CameraFocusComponent::class.java, CameraCycleComponent::class.java, CutsceneComponent::class.java, StatsComponent::class.java, SkillsComponent::class.java, WalletComponent::class.java, WeaponHolderComponent::class.java, FollowCameraComponent::class.java, TraversalComponent::class.java, SwimComponent::class.java, MeshCollider3D::class.java, CustomCollider3D::class.java, CompoundHullCollider3D::class.java,
    RagdollComponent::class.java, DestructibleComponent::class.java, FoliageComponent::class.java,
    HealthComponent::class.java, InventoryComponent::class.java, EquipmentComponent::class.java,
    NavigationComponent::class.java, AiComponent::class.java,
    WorldTextComponent::class.java, MissingComponent::class.java, ClothComponent::class.java,
    DrivingPathComponent::class.java,
)

fun usesReflectedInspector(type: Class<*>): Boolean =
    CUSTOM_INSPECTORS.none { it.isAssignableFrom(type) } && !type.name.startsWith(UI_COMPONENT_PACKAGE)

fun Component.reflectedImgui(engine: Engine, skip: Set<String> = emptySet()) {
    try {
        ImGui.pushID(this.javaClass.simpleName + this.name)

        val fields = getCachedFields(this.javaClass)
        val savedFields = FieldKind.savedFields(this.javaClass)
        fields.forEach { field ->
            val modifiers = field.modifiers
            val drawn = if (Readouts.isReadout(field)) !Modifier.isTransient(modifiers) else field in savedFields
            if (!drawn) return@forEach
            if (field.name in skip || FieldKind.isHidden(this.javaClass, field)) return@forEach

            if (Modifier.isPrivate(modifiers)) field.isAccessible = true

            val type = field.type
            val value = field.get(this)
            val name = field.name
            val localizedName = ModuleComponents.fieldLabel(engine.stringManager, this.javaClass, name)
            val isFinal = Modifier.isFinal(modifiers)
            MImGui.nextLabelShares(InspectorLabels.sharedPrefix(engine.stringManager, this.javaClass, name))

            if (Readouts.isReadout(field)) {
                MImGui.row(localizedName, name, key = name) {
                    ImGui.pushTextWrapPos(0f)
                    ImGui.textDisabled(Readouts.shown(engine.stringManager, value))
                    ImGui.popTextWrapPos()
                    Tooltips.showIfPresent(engine.stringManager, "inspector.readout.readonly")
                }
                Tooltips.showIfPresent(engine.stringManager, "component.${this.javaClass.simpleName}.$name${Tooltips.SUFFIX}")
                if (Modifier.isPrivate(modifiers)) field.isAccessible = false
                return@forEach
            }

            when (type) {
                Int::class.java -> {
                    if (isFinal) {
                        readOnlyRow(engine, localizedName, name, value)
                    } else {
                        val typedValue = value as Int
                        if (field.isAnnotationPresent(LayerMask::class.java)) {
                            val single = field.getAnnotation(LayerMask::class.java).single
                            val strings = engine.stringManager
                            val mask = LayerMaskField.draw(strings, localizedName, name, typedValue, single)
                            field.set(this, mask)
                        } else if (InspectorLabels.isAxis(this.javaClass, field)) {
                            val index = ImInt(typedValue.coerceIn(InspectorLabels.AXES.indices))
                            var changed = false
                            MImGui.row(localizedName, name, key = name) {
                                changed = ImGui.combo("##value", index, InspectorLabels.AXES, InspectorLabels.AXES.size)
                                if (UiProbe.active) UiProbe.rowValue(InspectorLabels.AXES[index.get()])
                            }
                            if (changed) field.set(this, index.get())
                        } else {
                            val range = FieldRange.of(field)
                            field.set(this, range.clamp(MImGui.dragInt(localizedName, typedValue, range, key = name)))
                        }
                    }
                }

                Float::class.java -> {
                    if (isFinal) {
                        readOnlyRow(engine, localizedName, name, value)
                    } else {
                        val typedValue = value as Float
                        val range = FieldRange.of(field)
                        field.set(this, range.clamp(MImGui.dragFloat(localizedName, typedValue, range, key = name)))
                    }
                }

                Boolean::class.java -> {
                    if (isFinal) {
                        readOnlyRow(engine, localizedName, name, value)
                    } else {
                        val typedValue = value as Boolean
                        var toggled = false
                        MImGui.row(localizedName, name, key = name) {
                            toggled = ImGui.checkbox("##value", typedValue)
                            if (UiProbe.active) UiProbe.rowValue((typedValue != toggled).toString())
                        }
                        if (toggled) field.set(this, !typedValue)
                    }
                }

                Double::class.java -> {
                    if (isFinal) {
                        readOnlyRow(engine, localizedName, name, value)
                    } else {
                        val range = FieldRange.of(field)
                        val v = ImDouble(value as Double)
                        var changed = false
                        MImGui.row(localizedName, name, key = name) {
                            changed = NumberFields.inputDouble("##value", v, range)
                        }
                        if (changed) field.set(this, range.clamp(v.get()))
                    }
                }

                String::class.java -> {
                    if (isFinal) {
                        readOnlyRow(engine, localizedName, name, value)
                    } else {
                        StringFields.imgui(engine, this, field, localizedName)
                    }
                }

                Vector2f::class.java -> {
                    val typedValue = value as Vector2f
                    MImGui.drawVec2Control(localizedName, typedValue, key = name, range = FieldRange.of(field))
                }

                Vector3f::class.java -> {
                    val typedValue = value as Vector3f
                    if (FieldKind.isColorName(name)) {
                        MImGui.colorPicker3(localizedName, typedValue)
                    } else {
                        MImGui.drawVec3Control(localizedName, typedValue, key = name, range = FieldRange.of(field))
                    }
                }

                Vector4f::class.java -> {
                    val typedValue = value as Vector4f
                    if (FieldKind.isColorName(name)) MImGui.colorPicker4(localizedName, typedValue) else {
                        val imVec = floatArrayOf(typedValue.x, typedValue.y, typedValue.z, typedValue.w)
                        val range = FieldRange.of(field)
                        var changed = false
                        MImGui.row(localizedName, name, key = name) {
                            changed = NumberFields.floats("##value", imVec, range) {
                                ImGui.dragFloat4("##value", imVec)
                            }
                        }
                        if (changed) typedValue.set(imVec[0], imVec[1], imVec[2], imVec[3])
                    }
                }

                else -> {
                    val kind = FieldKind.of(field.genericType)
                    val structured = kind is FieldKind.ListOf || kind is FieldKind.MapOf || kind is FieldKind.Nested ||
                        kind == FieldKind.LongField || kind == FieldKind.DoubleField || kind is FieldKind.JsonValue ||
                        kind is FieldKind.ArrayOf || kind is FieldKind.Unsupported
                    if (structured) {
                        StructuredFields.field(engine, this, field, localizedName, "component.${this.javaClass.simpleName}.$name${Tooltips.SUFFIX}")
                    } else if (type.isEnum && isFinal) {
                        readOnlyRow(engine, localizedName, name, EnumLabels.of(engine.stringManager, value as Enum<*>))
                    } else if (type.isEnum) {
                        val labels = EnumLabels.all(engine.stringManager, type.enumConstants.map { it as Enum<*> })
                        val index = ImInt((value as Enum<*>).ordinal)
                        var changed = false
                        MImGui.row(localizedName, "component.${this.javaClass.simpleName}.$name", key = name) {
                            changed = ImGui.combo("##value", index, labels, labels.size)
                        }
                        if (changed) field.set(this, type.enumConstants[index.get()])
                    }
                }
            }
            Tooltips.showIfPresent(engine.stringManager, "component.${this.javaClass.simpleName}.$name${Tooltips.SUFFIX}")

            if (Modifier.isPrivate(modifiers)) field.isAccessible = false
        }
    } catch (e: Exception) {
        engine.logger.logEditor("Inspector failed to draw ${this.javaClass.simpleName}: ${e.message}", LogLevel.ERROR)
    } finally {
        MImGui.nextLabelShares(0)
        ImGui.popID()
    }
}

private fun readOnlyRow(engine: Engine, label: String, id: String, value: Any?) {
    MImGui.row(label, id, key = id) {
        ImGui.textDisabled(value.toString())
        Tooltips.showIfPresent(engine.stringManager, "inspector.final.readonly")
    }
}


fun indexOf(str: String, arr: Array<String>): Int {
    for (i in arr.indices) {
        if (str == arr[i]) {
            return i
        }
    }
    return -1
}

