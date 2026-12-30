package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.WHEEL_GRIP_MAX
import com.pafoid.skate.engine.ecs.components.WheelConfig
import java.lang.reflect.Field
import kotlin.math.abs

internal object VehicleEdits {
    class CurveSpec(val key: String, val x: FieldRange, val y: FieldRange, private val plotTop: Float) {
        fun plotTop(samples: FloatArray): Float = maxOf(plotTop, samples.maxOrNull() ?: 0f)
    }

    private val GRIP = FieldRange(0.0, WHEEL_GRIP_MAX, 0.01)
    private const val GRIP_PLOT_TOP = 5f

    private val UNIT = FieldRange(0.0, 1.0, 0.01)
    val TORQUE = CurveSpec("component.VehicleEngine.torqueCurve", UNIT, UNIT, 1f)
    val LONGITUDINAL =
        CurveSpec("component.WheelConfig.longitudinalFriction", FieldRange(0.0, 10.0, 0.005), GRIP, GRIP_PLOT_TOP)
    val LATERAL = CurveSpec("component.WheelConfig.lateralFriction", FieldRange(0.0, 90.0, 0.1), GRIP, GRIP_PLOT_TOP)

    private val curves: Map<Field, CurveSpec> = mapOf(
        VehicleEngine::class.java.getDeclaredField("torqueCurve") to TORQUE,
        WheelConfig::class.java.getDeclaredField("longitudinalFriction") to LONGITUDINAL,
        WheelConfig::class.java.getDeclaredField("lateralFriction") to LATERAL,
    )

    fun curveOf(field: Field): CurveSpec? = curves[field]

    const val MIN_POINTS = 2

    fun movePoint(points: List<CurvePoint>, index: Int, x: Float, y: Float, spec: CurveSpec): List<CurvePoint> {
        if (index !in points.indices) return points
        val lo = points.getOrNull(index - 1)?.x ?: spec.x.min.toFloat()
        val hi = points.getOrNull(index + 1)?.x ?: spec.x.max.toFloat()
        return LinearCurves.copyOf(points).also { it[index] = CurvePoint(spec.x.clamp(x).coerceIn(lo, hi), spec.y.clamp(y)) }
    }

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

    fun samples(points: List<CurvePoint>, count: Int = 48): FloatArray {
        if (points.isEmpty()) return FloatArray(count)
        val x0 = points.first().x
        val x1 = points.last().x
        return FloatArray(count) { i -> LinearCurves.value(points, x0 + (x1 - x0) * i / (count - 1).coerceAtLeast(1)) }
    }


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

    fun evenShares(list: List<VehicleDifferential>): List<VehicleDifferential> =
        list.map { it.copy(engineTorqueRatio = if (list.isEmpty()) 0f else 1f / list.size) }

    fun sharesOff(list: List<VehicleDifferential>): Boolean = list.isNotEmpty() && abs(list.sumOf { it.engineTorqueRatio.toDouble() } - 1.0) > 0.01


    fun addAntiRollBar(vehicle: VehicleComponent): List<VehicleAntiRollBar> {
        val bars = vehicle.antiRollBars.map { it.copy() }
        val taken = bars.map { it.leftWheel to it.rightWheel }.toSet()
        val pair = (0 until vehicle.wheels.size - 1 step 2).map { it to it + 1 }.firstOrNull { it !in taken } ?: (0 to 1)
        return bars + VehicleAntiRollBar(pair.first, pair.second)
    }


    fun wheelChoices(wheelCount: Int, allowNone: Boolean): List<Int> = (if (allowNone) listOf(-1) else emptyList()) + (0 until wheelCount)


    val SUSPENSION = listOf("suspensionMinLength", "suspensionMaxLength", "suspensionFrequency", "suspensionDampingRatio")
    val BRAKES = listOf("maxBrakeTorque", "maxHandBrakeTorque")
    val TYRE = listOf("width", "inertia", "angularDamping")

    private val wheelFields: Map<String, Field> = (SUSPENSION + BRAKES + TYRE).associateWith {
        WheelConfig::class.java.getDeclaredField(it).also { f -> f.isAccessible = true }
    }

    fun wheelRange(name: String): FieldRange = FieldRange.of(wheelFields.getValue(name))

    fun wheelValue(wheel: WheelConfig, name: String): Float = wheelFields.getValue(name).getFloat(wheel)

    fun withWheelValue(wheel: WheelConfig, name: String, value: Float): WheelConfig {
        var v = wheelRange(name).clamp(value)
        if (name == "suspensionMinLength") v = v.coerceAtMost(wheel.suspensionMaxLength)
        if (name == "suspensionMaxLength") v = v.coerceAtLeast(wheel.suspensionMinLength)
        return wheel.deepCopy().also { wheelFields.getValue(name).setFloat(it, v) }
    }

    fun withCurve(wheel: WheelConfig, lateral: Boolean, points: List<CurvePoint>): WheelConfig = wheel.deepCopy().also {
        val target = if (lateral) it.lateralFriction else it.longitudinalFriction
        target.clear()
        target.addAll(LinearCurves.copyOf(points))
    }

    private fun field(name: String): Field = VehicleComponent::class.java.getDeclaredField(name).also { it.isAccessible = true }

    private val differentialsField = field("differentials")
    private val antiRollBarsField = field("antiRollBars")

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

    private fun structureChange(before: VehicleComponent, after: VehicleComponent, field: Field) =
        Change(ComponentValues.capture(before, field), ComponentValues.capture(after, field))
}
