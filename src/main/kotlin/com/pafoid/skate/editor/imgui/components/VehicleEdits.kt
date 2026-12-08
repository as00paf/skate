package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.WheelConfig
import java.lang.reflect.Field
import kotlin.math.abs

/**
 * Pure logic of the vehicle inspector's drivetrain sections (EDT-152, PHY-19d): curve points, differentials, anti-roll
 * bars, per-wheel numbers and removing a wheel. Every edit returns new objects; the inspector writes them.
 */
internal object VehicleEdits {
    /**
     * How a curve is edited: the bounds of its input ([x]) and value ([y]), and [key], the label key of the curve
     * whose `.x` and `.y` children name its axes (each curve has its own, so the engine and terrain curves never share one).
     */
    class CurveSpec(val key: String, val x: FieldRange, val y: FieldRange)

    val TORQUE = CurveSpec("component.VehicleEngine.torqueCurve", FieldRange(0.0, 1.0, 0.01), FieldRange(0.0, 1.0, 0.01))
    val LONGITUDINAL = CurveSpec("component.WheelConfig.longitudinalFriction", FieldRange(0.0, 10.0, 0.005), FieldRange(0.0, 5.0, 0.01))
    val LATERAL = CurveSpec("component.WheelConfig.lateralFriction", FieldRange(0.0, 90.0, 0.1), FieldRange(0.0, 5.0, 0.01))

    /** A curve keeps at least this many points: below it the backends would hold one value everywhere. */
    const val MIN_POINTS = 2

    /** [points] with point [index] moved to ([x], [y]): x stays between its neighbours (sorted curve, rows never reorder). */
    fun movePoint(points: List<CurvePoint>, index: Int, x: Float, y: Float, spec: CurveSpec): List<CurvePoint> {
        if (index !in points.indices) return points
        val lo = points.getOrNull(index - 1)?.x ?: spec.x.min.toFloat()
        val hi = points.getOrNull(index + 1)?.x ?: spec.x.max.toFloat()
        return LinearCurves.copyOf(points).also { it[index] = CurvePoint(spec.x.clamp(x).coerceIn(lo, hi), spec.y.clamp(y)) }
    }

    /** [points] with a point halfway between the last two (or one past the last, within the range). */
    fun addPoint(points: List<CurvePoint>, spec: CurveSpec): List<CurvePoint> {
        val out = LinearCurves.copyOf(points)
        if (points.size < 2) {
            val last = points.lastOrNull()
            out += if (last == null) CurvePoint(spec.x.min.toFloat(), spec.y.clamp(1f)) else CurvePoint(spec.x.clamp(last.x + spec.x.step.toFloat() * 10f), last.y)
            return out
        }
        val a = points[points.size - 2]
        val b = points.last()
        out.add(points.size - 1, CurvePoint((a.x + b.x) / 2f, (a.y + b.y) / 2f))
        return out
    }

    fun canRemovePoint(points: List<CurvePoint>): Boolean = points.size > MIN_POINTS

    fun removePoint(points: List<CurvePoint>, index: Int): List<CurvePoint> =
        if (!canRemovePoint(points) || index !in points.indices) LinearCurves.copyOf(points)
        else LinearCurves.copyOf(points).also { it.removeAt(index) }

    /** [count] values of the curve evenly spread over its points' x span, for the preview plot. */
    fun samples(points: List<CurvePoint>, count: Int = 48): FloatArray {
        if (points.isEmpty()) return FloatArray(count)
        val x0 = points.first().x
        val x1 = points.last().x
        return FloatArray(count) { i -> LinearCurves.value(points, x0 + (x1 - x0) * i / (count - 1).coerceAtLeast(1)) }
    }

    // --- Differentials ---

    /**
     * The differentials after Add. With none set and some derived from the driven wheels, Add sets those (what is
     * simulated now, made editable). Otherwise it adds one on the next two wheels no differential uses, and the engine
     * torque shares are spread evenly (they must add up to 1).
     */
    fun addDifferential(vehicle: VehicleComponent): List<VehicleDifferential> {
        if (vehicle.differentials.isEmpty()) {
            val derived = vehicle.effectiveDifferentials().map { it.copy() }
            if (derived.isNotEmpty()) return derived
        }
        val current = vehicle.differentials.map { it.copy() }
        val used = current.flatMap { listOf(it.leftWheel, it.rightWheel) }.toSet()
        val free = vehicle.wheels.indices.filter { it !in used }
        val added = VehicleDifferential(free.getOrElse(0) { -1 }, free.getOrElse(1) { -1 })
        return evenShares(current + added)
    }

    fun removeDifferential(list: List<VehicleDifferential>, index: Int): List<VehicleDifferential> =
        evenShares(list.filterIndexed { i, _ -> i != index }.map { it.copy() })

    /** Copies of [list] with the engine torque shared evenly. */
    fun evenShares(list: List<VehicleDifferential>): List<VehicleDifferential> =
        list.map { it.copy(engineTorqueRatio = if (list.isEmpty()) 0f else 1f / list.size) }

    /** True when the set differentials' engine torque shares do not add up to 1 (shown as a warning). */
    fun sharesOff(list: List<VehicleDifferential>): Boolean = list.isNotEmpty() && abs(list.sumOf { it.engineTorqueRatio.toDouble() } - 1.0) > 0.01

    // --- Anti-roll bars ---

    /** The bars after Add: a bar on the next pair of wheels (0-1, 2-3, ...) without one, else on wheels 0 and 1. */
    fun addAntiRollBar(vehicle: VehicleComponent): List<VehicleAntiRollBar> {
        val bars = vehicle.antiRollBars.map { it.copy() }
        val taken = bars.map { it.leftWheel to it.rightWheel }.toSet()
        val pair = (0 until vehicle.wheels.size - 1 step 2).map { it to it + 1 }.firstOrNull { it !in taken } ?: (0 to 1)
        return bars + VehicleAntiRollBar(pair.first, pair.second)
    }

    // --- Wheel choices ---

    /** The wheel indices a picker offers: every wheel, and -1 (none) when [allowNone]. */
    fun wheelChoices(wheelCount: Int, allowNone: Boolean): List<Int> = (if (allowNone) listOf(-1) else emptyList()) + (0 until wheelCount)

    // --- Wheels ---

    /** Number fields of a wheel drawn in its groups (radius, offset and the flags have their own rows). */
    val SUSPENSION = listOf("suspensionMinLength", "suspensionMaxLength", "suspensionFrequency", "suspensionDampingRatio")
    val BRAKES = listOf("maxBrakeTorque", "maxHandBrakeTorque")
    val TYRE = listOf("width", "inertia", "angularDamping")

    private val wheelFields: Map<String, Field> = (SUSPENSION + BRAKES + TYRE).associateWith {
        WheelConfig::class.java.getDeclaredField(it).also { f -> f.isAccessible = true }
    }

    fun wheelRange(name: String): FieldRange = FieldRange.of(wheelFields.getValue(name))

    fun wheelValue(wheel: WheelConfig, name: String): Float = wheelFields.getValue(name).getFloat(wheel)

    /**
     * A copy of [wheel] with field [name] set to [value] within its range; the suspension's min length never passes
     * its max length (moving one past the other stops at it).
     */
    fun withWheelValue(wheel: WheelConfig, name: String, value: Float): WheelConfig {
        var v = wheelRange(name).clamp(value)
        if (name == "suspensionMinLength") v = v.coerceAtMost(wheel.suspensionMaxLength)
        if (name == "suspensionMaxLength") v = v.coerceAtLeast(wheel.suspensionMinLength)
        return wheel.deepCopy().also { wheelFields.getValue(name).setFloat(it, v) }
    }

    /** A copy of [wheel] with one of its friction curves replaced by [points]. */
    fun withCurve(wheel: WheelConfig, lateral: Boolean, points: List<CurvePoint>): WheelConfig = wheel.deepCopy().also {
        val target = if (lateral) it.lateralFriction else it.longitudinalFriction
        target.clear()
        target.addAll(LinearCurves.copyOf(points))
    }

    private fun field(name: String): Field = VehicleComponent::class.java.getDeclaredField(name).also { it.isAccessible = true }

    private val differentialsField = field("differentials")
    private val antiRollBarsField = field("antiRollBars")

    /**
     * The one-command edit removing wheel [index] (EDT-151): the wheel goes, and the differentials and anti-roll bars,
     * which name wheels by position, follow. A bar on the removed wheel goes; a differential loses that side, and goes
     * when it has no wheel left (the others keep their share of the torque in proportion). Higher indices move down.
     */
    fun removeWheel(vehicle: VehicleComponent, index: Int): Map<Field, Change> {
        val changes = LinkedHashMap(VehicleWheels.changes(vehicle, VehicleWheels.removed(vehicle.wheels, index)))
        fun shift(i: Int) = when {
            i == index -> -1
            i > index -> i - 1
            else -> i
        }

        val diffs = vehicle.differentials.map { it.copy(leftWheel = shift(it.leftWheel), rightWheel = shift(it.rightWheel)) }
            .filter { it.leftWheel >= 0 || it.rightWheel >= 0 }
        val kept = if (diffs.size < vehicle.differentials.size) {
            val before = vehicle.differentials.sumOf { it.engineTorqueRatio.toDouble() }.toFloat()
            val now = diffs.sumOf { it.engineTorqueRatio.toDouble() }.toFloat()
            if (now > 0f) diffs.map { it.copy(engineTorqueRatio = it.engineTorqueRatio * before / now) } else diffs
        } else diffs
        val bars = vehicle.antiRollBars.filter { it.leftWheel != index && it.rightWheel != index }
            .map { it.copy(leftWheel = shift(it.leftWheel), rightWheel = shift(it.rightWheel)) }

        val after = VehicleComponent(differentials = kept.toMutableList(), antiRollBars = bars.toMutableList())
        if (kept != vehicle.differentials) changes[differentialsField] = structureChange(vehicle, after, differentialsField)
        if (bars != vehicle.antiRollBars) changes[antiRollBarsField] = structureChange(vehicle, after, antiRollBarsField)
        return changes
    }

    /**
     * Saved forms, not objects: the inspector edits these lists in place, so an undo step holding the objects
     * themselves would change with them.
     */
    private fun structureChange(before: VehicleComponent, after: VehicleComponent, field: Field) =
        Change(ComponentValues.capture(before, field), ComponentValues.capture(after, field))
}
