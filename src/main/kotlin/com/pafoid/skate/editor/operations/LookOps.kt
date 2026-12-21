package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeyedSetValueCommand
import com.pafoid.skate.editor.commands.objects.EditWaterWavesCommand
import com.pafoid.skate.editor.commands.objects.WaterWaveSettings
import com.pafoid.skate.editor.commands.render.ApplyEnvironmentPresetCommand
import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.commands.render.RaiseFarPlaneCommand
import com.pafoid.skate.editor.commands.render.SetPostProcessDefaultsCommand
import com.pafoid.skate.editor.commands.render.SetScenePostProcessCommand
import com.pafoid.skate.editor.operations.QueryOps.EntityRef
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.textOrNull
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessOverrides
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import org.joml.Vector2f
import org.joml.Vector3f

private val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")

private fun EditorSession.run(command: Command): OpResult {
    execute(command)
    return edited(true)
}

private fun <T> decodeJson(name: String, value: JsonElement?, serializer: KSerializer<T>): T = try {
    Json.decodeFromJsonElement(serializer, value ?: throw OpFailure("Missing '$name'"))
} catch (e: IllegalArgumentException) {
    throw OpFailure("'$name' is not valid: ${e.message}")
}

private fun vector(name: String, value: JsonElement?, size: Int): FloatArray {
    val list = (value as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: throw OpFailure("'$name' holds numbers") }
    if (list == null || list.size != size) throw OpFailure("'$name' must be an array of $size numbers")
    return list.toFloatArray()
}

/** The first [T] on the scene itself or on any of its entities. */
private inline fun <reified T : Component> Scene.find(): T? = getComponent<T>() ?: getAllComponents<T>().firstOrNull()

/** Scene lighting and sky, post-processing, water waves and the draw distance: what a scene looks like. */
object LookOps {

    /** Where a property lives: the scene's day/night cycle, its sun (directional light) or its environment. */
    enum class Holder { DAY_NIGHT, SUN, ENVIRONMENT }

    enum class ValueType { FLOAT, BOOL, VEC3 }

    enum class EnvironmentProperty(val id: String, val labelKey: String, val holder: Holder, val type: ValueType) {
        TIME_OF_DAY("timeOfDay", "command.environment.set_time_of_day", Holder.DAY_NIGHT, ValueType.FLOAT),
        AUTO_AMBIENT("autoAmbient", "command.environment.toggle_auto_ambient", Holder.DAY_NIGHT, ValueType.BOOL),
        SUN_DIRECTION("sunDirection", "command.environment.set_sun_direction", Holder.SUN, ValueType.VEC3),
        SUN_COLOR("sunColor", "command.environment.set_sun_color", Holder.SUN, ValueType.VEC3),
        SUN_INTENSITY("sunIntensity", "command.environment.set_sun_intensity", Holder.SUN, ValueType.FLOAT),
        SHADOW_DISTANCE("shadowDistance", "command.environment.set_shadow_distance", Holder.SUN, ValueType.FLOAT),
        AUTO_CALCULATE_BOUNDS("autoCalculateBounds", "command.environment.toggle_auto_calculate_bounds", Holder.SUN, ValueType.BOOL),
        STABILIZE_PROJECTION("stabilizeProjection", "command.environment.toggle_stabilize_projection", Holder.SUN, ValueType.BOOL),
        DEPTH_BIAS("depthBias", "command.environment.set_depth_bias", Holder.SUN, ValueType.FLOAT),
        SLOPE_SCALED_BIAS("slopeScaledBias", "command.environment.set_slope_scaled_bias", Holder.SUN, ValueType.FLOAT),
        AMBIENT_LIGHT("ambientLight", "command.environment.set_ambient_light", Holder.ENVIRONMENT, ValueType.VEC3),
        AMBIENT_INTENSITY("ambientIntensity", "command.environment.set_ambient_intensity", Holder.ENVIRONMENT, ValueType.FLOAT),
    }

    /**
     * [value] is a Float, Boolean or Vector3f per [EnvironmentProperty.type]. The editor passes the component it
     * edits ([target]) and the value before its live preview ([before]); tools name the [scene].
     */
    data class EnvironmentEdit(
        val property: EnvironmentProperty,
        val value: Any,
        val scene: String? = null,
        val target: Component? = null,
        val before: Any? = null,
    )

    private fun read(property: EnvironmentProperty, target: Component): Any = when (property) {
        EnvironmentProperty.TIME_OF_DAY -> (target as DayNightCycleComponent).timeOfDay
        EnvironmentProperty.AUTO_AMBIENT -> (target as DayNightCycleComponent).autoAmbient
        EnvironmentProperty.SUN_DIRECTION -> Vector3f((target as DirectionalLightComponent).direction)
        EnvironmentProperty.SUN_COLOR -> Vector3f((target as DirectionalLightComponent).color)
        EnvironmentProperty.SUN_INTENSITY -> (target as DirectionalLightComponent).intensity
        EnvironmentProperty.SHADOW_DISTANCE -> (target as DirectionalLightComponent).shadowDistance
        EnvironmentProperty.AUTO_CALCULATE_BOUNDS -> (target as DirectionalLightComponent).autoCalculateBounds
        EnvironmentProperty.STABILIZE_PROJECTION -> (target as DirectionalLightComponent).stabilizeProjection
        EnvironmentProperty.DEPTH_BIAS -> (target as DirectionalLightComponent).depthBias
        EnvironmentProperty.SLOPE_SCALED_BIAS -> (target as DirectionalLightComponent).slopeScaledBias
        EnvironmentProperty.AMBIENT_LIGHT -> Vector3f((target as EnvironmentComponent).ambientColor)
        EnvironmentProperty.AMBIENT_INTENSITY -> (target as EnvironmentComponent).ambientIntensity
    }

    private fun write(property: EnvironmentProperty, target: Component, value: Any) {
        when (property) {
            EnvironmentProperty.TIME_OF_DAY -> (target as DayNightCycleComponent).timeOfDay = value as Float
            EnvironmentProperty.AUTO_AMBIENT -> (target as DayNightCycleComponent).autoAmbient = value as Boolean
            EnvironmentProperty.SUN_DIRECTION -> (target as DirectionalLightComponent).direction.set(value as Vector3f).normalize()
            EnvironmentProperty.SUN_COLOR -> (target as DirectionalLightComponent).color.set(value as Vector3f)
            EnvironmentProperty.SUN_INTENSITY -> (target as DirectionalLightComponent).intensity = value as Float
            EnvironmentProperty.SHADOW_DISTANCE -> (target as DirectionalLightComponent).shadowDistance = value as Float
            EnvironmentProperty.AUTO_CALCULATE_BOUNDS -> (target as DirectionalLightComponent).autoCalculateBounds = value as Boolean
            EnvironmentProperty.STABILIZE_PROJECTION -> (target as DirectionalLightComponent).stabilizeProjection = value as Boolean
            EnvironmentProperty.DEPTH_BIAS -> (target as DirectionalLightComponent).depthBias = value as Float
            EnvironmentProperty.SLOPE_SCALED_BIAS -> (target as DirectionalLightComponent).slopeScaledBias = value as Float
            EnvironmentProperty.AMBIENT_LIGHT -> (target as EnvironmentComponent).ambientColor.set(value as Vector3f)
            EnvironmentProperty.AMBIENT_INTENSITY -> (target as EnvironmentComponent).ambientIntensity = value as Float
        }
    }

    val setEnvironment = object : Operation<EnvironmentEdit>(
        "environment.set", "Sets one scene lighting value: time of day, sun, shadows or ambient light", OpKind.EDIT,
        listOf(
            SCENE,
            OpParam("property", OpParamType.STRING, required = true, doc = EnvironmentProperty.entries.joinToString("|") { it.id }),
            OpParam("value", OpParamType.JSON, required = true, doc = "A number, true/false, or [x,y,z] for sunDirection, sunColor and ambientLight"),
        ),
    ) {
        override fun parse(args: OpArgs): EnvironmentEdit {
            val name = args.string("property")
            val property = EnvironmentProperty.entries.firstOrNull { it.id.equals(name, ignoreCase = true) }
                ?: throw OpFailure("'property' must be one of ${EnvironmentProperty.entries.joinToString { it.id }}")
            val raw = args.json("value")
            val value: Any = when (property.type) {
                ValueType.FLOAT -> (raw as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: throw OpFailure("'value' must be a number")
                ValueType.BOOL -> (raw as? JsonPrimitive)?.booleanOrNull ?: throw OpFailure("'value' must be true or false")
                ValueType.VEC3 -> vector("value", raw, 3).let { Vector3f(it[0], it[1], it[2]) }
            }
            return EnvironmentEdit(property, value, args.string("scene"))
        }

        override fun run(session: EditorSession, args: EnvironmentEdit): OpResult {
            val property = args.property
            val target = args.target ?: args.scene?.let { name ->
                val scene = session.scene(name)
                when (property.holder) {
                    Holder.DAY_NIGHT -> scene.find<DayNightCycleComponent>()
                    Holder.SUN -> scene.find<DirectionalLightComponent>()
                    Holder.ENVIRONMENT -> scene.find<EnvironmentComponent>()
                } ?: throw OpFailure("Scene '$name' has no ${property.holder.name.lowercase().replace('_', ' ')} component for '${property.id}'")
            } ?: return edited(false)
            val before = args.before ?: read(property, target)
            if (before == args.value && args.before == null) return edited(false)
            return session.run(KeyedSetValueCommand(property.labelKey, null, before, args.value) { v: Any -> write(property, target, v) })
        }
    }

    /** A weather preset for a scene's environment; the editor passes the inspected [target], tools name the [scene]. */
    data class WeatherPreset(val preset: EnvironmentPreset, val scene: String? = null, val target: EnvironmentComponent? = null)

    val applyEnvironmentPreset = object : Operation<WeatherPreset>(
        "environment.applyPreset", "Sets a scene's sky colour and fog from a weather preset", OpKind.EDIT,
        listOf(SCENE, OpParam("preset", OpParamType.STRING, required = true, doc = EnvironmentPreset.entries.joinToString("|") { it.name })),
    ) {
        override fun parse(args: OpArgs) = WeatherPreset(args.enum("preset"), args.string("scene"))

        override fun run(session: EditorSession, args: WeatherPreset): OpResult {
            val scene = if (args.target == null) args.scene?.let(session::scene) else null
            val environment = args.target ?: scene?.let { it.find<EnvironmentComponent>() ?: throw OpFailure("Scene '${it.name}' has no environment component") }
                ?: throw OpFailure("No scene given")
            val command = ApplyEnvironmentPresetCommand(environment, args.preset)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            scene?.isDirty = true
            return edited(true)
        }
    }

    data class Defaults(val after: PostProcessProfile, val before: PostProcessProfile? = null, val config: PostProcessConfig = PostProcessConfig.shared)

    val setPostProcessDefaults = object : Operation<Defaults>(
        "postprocess.setDefaults", "The project's default post-processing profile (the whole profile)", OpKind.EDIT,
        listOf(OpParam("profile", OpParamType.JSON, required = true, doc = "The whole post-processing profile")),
    ) {
        override fun parse(args: OpArgs) = Defaults(args.decode("profile", PostProcessProfile.serializer()))

        override fun run(session: EditorSession, args: Defaults): OpResult {
            val command = SetPostProcessDefaultsCommand(args.config, args.before ?: args.config.projectDefaults, args.after)
            if (command.isNoOp) return edited(false)
            return session.run(command)
        }
    }

    /** [after] null removes the scene's post-processing; [before] is what the editor's inspector started from. */
    data class SceneOverrides(val after: PostProcessOverrides?, val sceneName: String? = null, val scene: Scene? = null, val before: PostProcessOverrides? = null, val hasBefore: Boolean = false)

    val setScenePostProcess = object : Operation<SceneOverrides>(
        "postprocess.setScene", "A scene's post-processing overrides of the project defaults; null removes them", OpKind.EDIT,
        listOf(
            SCENE,
            OpParam("overrides", OpParamType.JSON, required = false, doc = "{\"overrides\": [param names], \"values\": profile}; omitted or null removes the scene's post-processing"),
        ),
    ) {
        override fun parse(args: OpArgs): SceneOverrides {
            val raw = args.json("overrides")
            if (raw == null) return SceneOverrides(null, args.string("scene"))
            val obj = raw as? JsonObject ?: throw OpFailure("'overrides' must be an object or null")
            val params = obj.array("overrides").orEmpty().map { e ->
                val n = e.textOrNull()
                PostProcessParam.entries.firstOrNull { it.name.equals(n, ignoreCase = true) }
                    ?: throw OpFailure("Unknown post-processing param '$n' (${PostProcessParam.entries.joinToString()})")
            }.toSet()
            val values = obj["values"]?.takeUnless { it is JsonNull }?.let { decodeJson("values", it, PostProcessProfile.serializer()) } ?: PostProcessProfile()
            return SceneOverrides(PostProcessOverrides(params, values), args.string("scene"))
        }

        override fun run(session: EditorSession, args: SceneOverrides): OpResult {
            val scene = args.scene ?: session.scene(args.sceneName ?: throw OpFailure("No scene given"))
            val before = if (args.hasBefore) args.before else scene.getComponent<PostProcessComponent>()?.state()
            val command = SetScenePostProcessCommand(scene, before, args.after)
            if (command.isNoOp) return edited(false)
            return session.run(command)
        }
    }

    /** The editor passes the drag's [before] and [after]; tools give any of waves, flow and material. */
    data class Waves(
        val ref: EntityRef? = null,
        val waves: List<GerstnerWave>? = null,
        val flow: Vector2f? = null,
        val material: String? = null,
        val water: WaterComponent? = null,
        val before: WaterWaveSettings? = null,
        val after: WaterWaveSettings? = null,
        val scene: Scene? = null,
    )

    val editWaterWaves = object : Operation<Waves>(
        "water.editWaves", "A water body's waves, flow and material", OpKind.EDIT,
        listOf(
            SCENE,
            OpParam("entity", OpParamType.ENTITY, required = true, doc = "Entity path of the WaterComponent, Parent/Child"),
            OpParam("waves", OpParamType.JSON, required = false, doc = "The whole wave list, as in the scene file"),
            OpParam("flow", OpParamType.JSON, required = false, doc = "[x, z] in m/s"),
            OpParam("material", OpParamType.STRING, required = false, doc = "Water material preset"),
        ),
    ) {
        override fun parse(args: OpArgs) = Waves(
            EntityRef(args.string("scene"), args.string("entity")),
            args.json("waves")?.let { args.decode("waves", ListSerializer(GerstnerWave.serializer())) },
            args.json("flow")?.let { f -> vector("flow", f, 2).let { Vector2f(it[0], it[1]) } },
            args.optString("material"),
        )

        override fun run(session: EditorSession, args: Waves): OpResult {
            val scene = args.scene ?: args.ref?.let { session.scene(it.scene) }
            val water = args.water ?: args.ref?.let { ref ->
                session.entity(scene!!, ref.path).getComponent<WaterComponent>() ?: throw OpFailure("'${ref.path}' has no WaterComponent")
            } ?: throw OpFailure("No water given")
            val before = args.before ?: WaterWaveSettings.of(water)
            val after = args.after ?: before.copy(
                waves = args.waves ?: before.waves,
                flow = args.flow ?: before.flow,
                material = args.material ?: before.material,
            )
            val command = EditWaterWavesCommand(water, before, after)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            scene?.isDirty = true
            return edited(true)
        }
    }

    /** The editor adds its viewport camera to [extraCameras], so the far field shows while editing. */
    data class FarPlane(val sceneName: String? = null, val scene: Scene? = null, val extraCameras: List<CameraComponent?> = emptyList())

    val raiseFarPlane = object : Operation<FarPlane>(
        "render.raiseFarPlane", "Raises the scene camera's far plane to ${DrawDistance.FAR_PLANE.toInt()} m (ocean, streamed terrain)", OpKind.EDIT,
        listOf(SCENE),
    ) {
        override fun parse(args: OpArgs) = FarPlane(args.string("scene"))

        override fun run(session: EditorSession, args: FarPlane): OpResult {
            val scene = args.scene ?: args.sceneName?.let(session::scene)
            val low = (listOf(DrawDistance.sceneCamera(scene)) + args.extraCameras).filterNotNull().distinct().filter { it.farPlane < DrawDistance.FAR_PLANE }
            if (low.isEmpty()) return edited(false)
            val command = RaiseFarPlaneCommand(low)
            session.execute(command)
            if (command.cameras.any { it.gameObject != null }) scene?.isDirty = true
            return edited(true)
        }
    }

    val all: List<Operation<*>> = listOf(setEnvironment, applyEnvironmentPreset, setPostProcessDefaults, setScenePostProcess, editWaterWaves, raiseFarPlane)
}
