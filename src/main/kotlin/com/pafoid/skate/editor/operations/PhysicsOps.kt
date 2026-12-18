package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.EditJointCommand
import com.pafoid.skate.editor.commands.objects.JointSettings
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.editor.operations.OpTargets.patch
import com.pafoid.skate.editor.operations.OpTargets.patched
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import com.pafoid.skate.engine.physics3d.WorldPose
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.joml.Vector3f
import java.lang.reflect.Field
import kotlin.math.abs

/**
 * The Joint inspector and the vehicle presets (the Vehicle inspector's preset row and "Fit wheels to chassis"). The
 * project's physics settings are project settings operations.
 */
object PhysicsOps {
    val editJoint = object : Operation<ComponentEdit<JointComponent, JointSettings>>(
        "physics.editJoint", "A joint's type, connected body, anchors, axes and limits, as one undo step", OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("joint", OpParamType.STRING, required = false, doc = "The joint's component name, when the entity has several (default: the first)"),
            OpParam("fields", OpParamType.JSON, required = true, doc = "Field values to change, as entity.get shows them; other fields keep their value"),
        ),
    ) {
        override fun parse(args: OpArgs): ComponentEdit<JointComponent, JointSettings> {
            val fields = patch(args, "fields")
            return ComponentEdit(componentRef(args, args.optString("joint"))) { s, j -> JointSettings.of(patched(s, j, JointComponent.serializer(), fields)) }
        }
        override fun run(session: EditorSession, args: ComponentEdit<JointComponent, JointSettings>): OpResult {
            val joint = args.target.resolve(session)
            val command = EditJointCommand(joint, args.settings(session, joint))
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    /** A preset applied to a vehicle: [mass] null keeps the body's mass. */
    data class PresetArgs(
        val vehicle: Ref<VehicleComponent>,
        val preset: VehiclePreset,
        val mass: Float?,
        val keepMass: Boolean,
    )

    val applyVehiclePreset = object : Operation<PresetArgs>(
        "physics.applyVehiclePreset",
        "Sets a vehicle to a preset (Car, Kart, Sled on runners): wheels fitted to the chassis collider, engine, " +
            "gears, differentials and anti-roll bars, and the body's mass, as one undo step",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("preset", OpParamType.STRING, required = true, doc = VehiclePreset.entries.joinToString("|")),
            OpParam("mass", OpParamType.FLOAT, required = false, doc = "Rigid Body mass in kg (default: the preset's)"),
            OpParam("keepMass", OpParamType.BOOL, required = false, doc = "Leave the Rigid Body mass as it is"),
        ),
    ) {
        override fun parse(args: OpArgs): PresetArgs {
            val mass = args.optFloat("mass")
            if (mass != null && mass <= 0f) throw OpFailure("'mass' must be greater than 0")
            return PresetArgs(componentRef(args), args.enum("preset"), mass, args.bool("keepMass", false))
        }
        override fun run(session: EditorSession, args: PresetArgs): OpResult {
            val vehicle = args.vehicle.resolve(session)
            val go = vehicle.gameObject ?: throw OpFailure("The vehicle is not on an entity")
            val body = go.getComponent<RigidBody3D>()
            val bounds = chassisBounds(go)
            val mass = if (args.keepMass) null else args.mass ?: VehiclePresets.spec(args.preset).mass
            val command = presetCommand(vehicle, body, args.preset, bounds, mass)
            command?.let { session.execute(it) }
            return OpResult.Ok(
                result(command != null, vehicle, bounds) {
                    put("preset", args.preset.name)
                    body?.let { put("mass", it.mass) }
                },
            )
        }
    }

    data class FitArgs(val vehicle: Ref<VehicleComponent>, val wheelbaseFraction: Float)

    val fitWheels = object : Operation<FitArgs>(
        "physics.fitWheels",
        "Lays out a vehicle's wheels on its chassis collider: axles of two (front first), at the chassis bottom, " +
            "inset one wheel width from its sides; radii and every other wheel setting are kept. One undo step",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam(
                "wheelbaseFraction", OpParamType.FLOAT, required = false,
                doc = "Front to rear axle distance over the chassis length, 0 to 1 (default $DEFAULT_WHEELBASE)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): FitArgs {
            val fraction = args.float("wheelbaseFraction", DEFAULT_WHEELBASE)
            if (fraction !in 0f..1f) throw OpFailure("'wheelbaseFraction' must be between 0 and 1")
            return FitArgs(componentRef(args), fraction)
        }
        override fun run(session: EditorSession, args: FitArgs): OpResult {
            val vehicle = args.vehicle.resolve(session)
            val go = vehicle.gameObject ?: throw OpFailure("The vehicle is not on an entity")
            if (vehicle.wheels.isEmpty()) throw OpFailure("'${go.name}' has a VehicleComponent with no wheels")
            val bounds = chassisBounds(go)
            val command = fitWheelsCommand(vehicle, bounds, args.wheelbaseFraction)
            command?.let { session.execute(it) }
            return OpResult.Ok(result(command != null, vehicle, bounds) {})
        }
    }

    private const val DEFAULT_WHEELBASE = 0.65f
    private const val COMPOSITE_KEY = "command.CompositeCommand.edit"

    /** The chassis bounds a vehicle's wheels are fitted to, in chassis space; [fromColliders] false: none found. */
    data class ChassisBounds(val min: Vector3f, val max: Vector3f, val fromColliders: Boolean)

    /**
     * The union of [go]'s collider bounds in chassis space (offsets and the body scale applied), or null when it has
     * no collider with a size (none, or only height fields and unloaded meshes).
     */
    fun colliderBounds(go: GameObject): ChassisBounds? {
        val scale = WorldPose.of(go).scale.let { Vector3f(abs(it.x), abs(it.y), abs(it.z)) }
        val boxes = go.components.filterIsInstance<Collider3D>().mapNotNull { collider ->
            collider.toShapeOrNull()?.let(::shapeBounds)?.let { (lo, hi) ->
                lo.add(collider.offset).mul(scale) to hi.add(collider.offset).mul(scale)
            }
        }
        if (boxes.isEmpty()) return null
        val min = Vector3f(Float.MAX_VALUE)
        val max = Vector3f(-Float.MAX_VALUE)
        boxes.forEach { (lo, hi) -> min.min(lo); max.max(hi) }
        return ChassisBounds(min, max, fromColliders = true)
    }

    private fun chassisBounds(go: GameObject): ChassisBounds =
        colliderBounds(go) ?: ChassisBounds(Vector3f(DEFAULT_HALF).negate(), Vector3f(DEFAULT_HALF), false)

    /** The car preset's chassis, for a vehicle with no collider yet: fitting needs a size. */
    private val DEFAULT_HALF = VehiclePresets.spec(VehiclePreset.CAR).chassisHalfExtents

    /** A shape's bounds around its own centre, or null for shapes with no fixed size (height fields). */
    private fun shapeBounds(shape: ColliderShape): Pair<Vector3f, Vector3f>? = when (shape) {
        is ColliderShape.Box -> centred(Vector3f(shape.halfExtents))
        is ColliderShape.Capsule -> centred(along(shape.axis, shape.height * 0.5f + shape.radius, shape.radius))
        is ColliderShape.Cylinder -> centred(along(shape.axis, shape.height * 0.5f, shape.radius))
        is ColliderShape.ConvexHull -> pointBounds(shape.points)
        is ColliderShape.CompoundHull -> pointBounds(shape.hulls.flatten())
        is ColliderShape.TriangleMesh -> pointBounds(shape.vertices)
        else -> null
    }

    private fun centred(half: Vector3f) = Vector3f(half).negate() to half

    private fun along(axis: Int, axial: Float, radial: Float) =
        Vector3f(radial).setComponent(axis.coerceIn(0, 2), axial)

    private fun pointBounds(points: List<Vector3f>): Pair<Vector3f, Vector3f>? {
        if (points.isEmpty()) return null
        val lo = Vector3f(Float.MAX_VALUE)
        val hi = Vector3f(-Float.MAX_VALUE)
        points.forEach { lo.min(it); hi.max(it) }
        return lo to hi
    }

    private val vehicleFields: List<Field> by lazy {
        val type = VehicleComponent::class.java
        ComponentValues.fields(type).filter { it.declaringClass == type }
    }
    private val wheelsField: Field by lazy { vehicleFields.first { it.name == "wheels" } }
    private val massField: Field by lazy { ComponentValues.fields(RigidBody3D::class.java).first { it.name == "mass" } }

    /**
     * One undo step setting [vehicle] to [preset] on [bounds] and, unless [mass] is null, [body]'s mass. Null when
     * nothing would change. The editor's preset row runs the same command.
     */
    fun presetCommand(
        vehicle: VehicleComponent,
        body: RigidBody3D?,
        preset: VehiclePreset,
        bounds: ChassisBounds,
        mass: Float?,
    ): Command? {
        val after = VehiclePresets.create(preset, bounds.min, bounds.max)
        val changes = vehicleFields
            .associateWith { Change(ComponentValues.capture(vehicle, it), ComponentValues.capture(after, it)) }
            .filterValues { it.before != it.after }
        val steps = buildList<Command> {
            if (changes.isNotEmpty()) add(EditComponentFieldsCommand(vehicle, changes))
            if (body != null && mass != null && body.mass != mass) {
                add(EditComponentFieldsCommand(body, mapOf(massField to Change(body.mass, mass))))
            }
        }
        return when (steps.size) {
            0 -> null
            1 -> steps.single()
            else -> CompositeCommand(COMPOSITE_KEY, "Apply vehicle preset", steps.map { step -> { step } })
        }
    }

    /**
     * One undo step laying out [vehicle]'s wheels on [bounds] (the editor's "Fit wheels to chassis"); null when they
     * already are.
     */
    fun fitWheelsCommand(
        vehicle: VehicleComponent,
        bounds: ChassisBounds,
        wheelbaseFraction: Float = DEFAULT_WHEELBASE,
    ): Command? {
        val probe = VehicleComponent(wheels = vehicle.wheels.mapTo(ArrayList()) { it.deepCopy() })
        VehiclePresets.fitWheels(probe, bounds.min, bounds.max, wheelbaseFraction)
        val change = Change(ComponentValues.capture(vehicle, wheelsField), ComponentValues.capture(probe, wheelsField))
        if (change.before == change.after) return null
        return EditComponentFieldsCommand(vehicle, mapOf(wheelsField to change))
    }

    private fun result(
        changed: Boolean,
        vehicle: VehicleComponent,
        bounds: ChassisBounds,
        extra: JsonObjectBuilder.() -> Unit,
    ): JsonObject = buildJsonObject {
        put("changed", changed)
        extra()
        put("chassisFromColliders", bounds.fromColliders)
        putJsonArray("chassisMin") { add(bounds.min) }
        putJsonArray("chassisMax") { add(bounds.max) }
        putJsonArray("wheels") {
            vehicle.wheels.forEach { w ->
                add(
                    buildJsonObject {
                        putJsonArray("offset") { add(w.offset) }
                        put("radius", w.radius)
                        put("steerable", w.steerable)
                        put("driven", w.driven)
                        put("runner", w.runner)
                    },
                )
            }
        }
    }

    private fun JsonArrayBuilder.add(v: Vector3f) {
        add(JsonPrimitive(v.x))
        add(JsonPrimitive(v.y))
        add(JsonPrimitive(v.z))
    }

    val all: List<Operation<*>> = listOf(editJoint, applyVehiclePreset, fitWheels)
}
