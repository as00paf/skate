package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import imgui.ImGui
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImInt
import java.lang.reflect.Field
import java.util.WeakHashMap

/** Pure logic of the vehicle inspector's wheel list (PHY-39): every edit returns a new list of new wheels. */
internal object VehicleWheels {
    val wheelsField: Field = VehicleComponent::class.java.getDeclaredField("wheels").also { it.isAccessible = true }
    val radiusRange: FieldRange = FieldRange.of(WheelConfig::class.java.getDeclaredField("radius"))

    /** Space between a new wheel and the last one, in metres along -Z (towards the back). */
    const val NEW_WHEEL_SPACING = 1f

    /** A copy sharing nothing with [wheel] (offset and friction curves included), so undo states stay apart. */
    fun copyOf(wheel: WheelConfig) = wheel.deepCopy()

    fun copyOf(wheels: List<WheelConfig>) = wheels.map(::copyOf)

    /** [wheels] with wheel [index] replaced by [wheel], its radius clamped to the allowed range. */
    fun replaced(wheels: List<WheelConfig>, index: Int, wheel: WheelConfig): List<WheelConfig> =
        copyOf(wheels).toMutableList().also { it[index] = copyOf(wheel).apply { radius = radiusRange.clamp(radius) } }

    /** [wheels] plus one wheel behind the last (same side, radius and flags), or a default wheel when empty. */
    fun added(wheels: List<WheelConfig>): List<WheelConfig> {
        val last = wheels.lastOrNull()
        val wheel = last?.let { copyOf(it).apply { offset.z -= NEW_WHEEL_SPACING } } ?: WheelConfig()
        return copyOf(wheels) + wheel
    }

    fun removed(wheels: List<WheelConfig>, index: Int): List<WheelConfig> = copyOf(wheels).filterIndexed { i, _ -> i != index }

    /** The one-command edit replacing [vehicle]'s wheels with [after]. */
    fun changes(vehicle: VehicleComponent, after: List<WheelConfig>): Map<Field, Change> =
        mapOf(wheelsField to Change(copyOf(vehicle.wheels), copyOf(after)))
}

/** Wheels being dragged: edits stay here while a drag is held and are committed as one command on release. */
private val working = WeakHashMap<VehicleComponent, List<WheelConfig>>()

/** Every saved field of [VehicleComponent], for drawing a chosen few through the generic inspector. */
private val vehicleFieldNames: Set<String> by lazy { FieldKind.savedFields(VehicleComponent::class.java).map { it.name }.toSet() }

/**
 * VehicleComponent inspector (PHY-39, PHY-19d / EDT-152), in sections:
 *
 * - steering and body limits, through the generic inspector (with their ranges);
 * - Engine: torque, RPM range, inertia and damping, and the torque curve;
 * - Transmission: the generic nested editor (mode, gear ratio lists, shift and clutch timings);
 * - Differentials: the limited-slip ratio between them, then each differential's wheels, ratio, split and torque share;
 *   with none set, a hint names the ones derived from the driven wheels;
 * - Anti-roll bars: each bar's wheels and stiffness;
 * - Wheels: offset, radius, steers and driven, then Suspension, Brakes and Tyre groups with the friction curves.
 *
 * Engine, differential and anti-roll bar edits are written straight into the component and become undo steps through
 * [InspectorEditTracker] (the vehicle is one of its structured components). Wheel edits replace wheels and are
 * committed as one command per gesture, as the wheel gizmo's are; removing a wheel renumbers the differentials and
 * anti-roll bars in the same command ([VehicleEdits.removeWheel]).
 */
fun VehicleComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    reflectedOnly(engine, "maxSteerAngle", "maxPitchRollAngle")
    engineSection(strings)
    reflectedOnly(engine, "transmission")
    differentialsSection(engine, strings)
    antiRollBarsSection(strings)
    wheelsSection(engine, strings)
    ImGui.popID()
}

private fun key(k: String) = "component.VehicleComponent.$k"

/** The generic inspector for [names] alone. */
private fun VehicleComponent.reflectedOnly(engine: Engine, vararg names: String) =
    reflectedImgui(engine, vehicleFieldNames - names.toSet())

/** A collapsible section titled by [labelKey] (with its tooltip); call `ImGui.treePop()` when it returns true. */
private fun section(strings: StringManager, labelKey: String, id: String, title: String = strings.getString(labelKey), open: Boolean = true): Boolean {
    val shown = MImGui.treeHeader(title, id, if (open) ImGuiTreeNodeFlags.DefaultOpen else 0)
    Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
    return shown
}

private val floatFields = HashMap<Pair<Class<*>, String>, Field>()

private fun floatField(type: Class<*>, name: String): Field =
    floatFields.getOrPut(type to name) { type.getDeclaredField(name).also { it.isAccessible = true } }

/** Ranged drag rows for the Float fields [names] of [target], written in place (the edit tracker records them). */
private fun floatRows(strings: StringManager, target: Any, names: List<String>) {
    val typeName = target.javaClass.simpleName
    for (name in names) {
        val f = floatField(target.javaClass, name)
        val range = FieldRange.of(f)
        val v = floatArrayOf(f.getFloat(target))
        inspectorRow(strings, name, "component.$typeName.$name") {
            if (MImGui.dragFloatRanged("##$name", v, 0.1f, range)) f.setFloat(target, range.clamp(v[0]))
        }
    }
}

private fun VehicleComponent.engineSection(strings: StringManager) {
    if (!section(strings, key("engine"), "engine")) return
    floatRows(strings, engine, listOf("maxTorque", "minRpm", "maxRpm", "inertia", "angularDamping"))
    curveEditor(strings, "torqueCurve", VehicleEdits.TORQUE, engine.torqueCurve)?.let { edit ->
        engine.torqueCurve.clear()
        engine.torqueCurve.addAll(edit.points)
    }
    ImGui.treePop()
}

/** A curve change: the new [points], and whether the gesture ended ([done]: a button, or a drag released). */
internal class CurveEdit(val points: List<CurvePoint>, val done: Boolean)

/**
 * A curve as a preview plot and one (x, y) row per point, with add and remove; x stays between its neighbours.
 * Returns the edit, or null when nothing changed.
 */
private fun curveEditor(strings: StringManager, id: String, spec: VehicleEdits.CurveSpec, points: List<CurvePoint>): CurveEdit? {
    if (!section(strings, spec.key, id, open = false)) return null
    var result: CurveEdit? = null
    val samples = VehicleEdits.samples(points)
    ImGui.plotLines("##plot", samples, samples.size, 0, "", spec.y.min.toFloat(), spec.y.max.toFloat(), ImGui.getContentRegionAvailX(), 60f)
    Tooltips.showIfPresent(strings, spec.key + Tooltips.SUFFIX)
    // The axes over the two columns of point rows
    ImGui.textDisabled(strings.getString(spec.key + ".x") + "  |  " + strings.getString(spec.key + ".y"))
    var out = points
    var remove = -1
    points.forEachIndexed { i, p ->
        ImGui.pushID(i)
        val canRemove = VehicleEdits.canRemovePoint(points)
        if (!canRemove) ImGui.beginDisabled()
        if (strings.tippedWith(ImGui.button("-##remove"), key("curve.remove.tooltip"))) remove = i
        if (!canRemove) ImGui.endDisabled()
        ImGui.sameLine()
        // x and y side by side, each with its own drag speed (a slip angle spans 90, a grip factor 5)
        val half = ((ImGui.getContentRegionAvailX() - ImGui.getStyle().itemSpacingX) / 2f).coerceAtLeast(1f)
        for ((axis, range) in listOf("x" to spec.x, "y" to spec.y)) {
            val v = floatArrayOf(if (axis == "x") p.x else p.y)
            ImGui.setNextItemWidth(half)
            if (MImGui.dragFloatRanged("##$axis", v, 0.01f, range)) {
                out = VehicleEdits.movePoint(out, i, if (axis == "x") v[0] else p.x, if (axis == "y") v[0] else p.y, spec)
                result = CurveEdit(out, false)
            }
            if (ImGui.isItemDeactivatedAfterEdit()) result = CurveEdit(out, true)
            Tooltips.showIfPresent(strings, spec.key + ".$axis" + Tooltips.SUFFIX)
            if (axis == "x") ImGui.sameLine()
        }
        ImGui.popID()
    }
    if (remove >= 0) result = CurveEdit(VehicleEdits.removePoint(out, remove), true)
    if (strings.tippedWith(MImGui.fitButton(strings.getString(key("curve.add")) + "##addPoint"), key("curve.add.tooltip"))) {
        result = CurveEdit(VehicleEdits.addPoint(out, spec), true)
    }
    ImGui.treePop()
    return result
}

/** A combo of wheel indices (and "None" for -1 when [allowNone]); returns the picked index when it changed. */
private fun VehicleComponent.wheelPicker(strings: StringManager, id: String, labelKey: String, current: Int, allowNone: Boolean): Int? {
    val choices = VehicleEdits.wheelChoices(wheels.size, allowNone)
    val labels = choices.map { i ->
        if (i < 0) strings.getString(key("wheel.none")) else strings.getString(key("wheel.title"), i + 1, wheelRole(strings, wheels[i]))
    }.toTypedArray()
    val index = ImInt(choices.indexOf(current).coerceAtLeast(0))
    var picked: Int? = null
    inspectorRow(strings, id, labelKey) {
        if (ImGui.combo("##$id", index, labels, labels.size)) picked = choices[index.get()]
    }
    // An index past the list (wheels removed outside the inspector) shows as the first choice; flag it
    if (current !in choices) MImGui.warningText(strings.getString(key("wheel.missing"), current + 1))
    return picked
}

private fun VehicleComponent.differentialsSection(engine: Engine, strings: StringManager) {
    if (!section(strings, key("differentials"), "differentials", strings.getString(key("differentials.count"), differentials.size))) return
    reflectedOnly(engine, "differentialLimitedSlipRatio")
    if (differentials.isEmpty()) {
        val derived = effectiveDifferentials()
        wrappedHint(strings.getString(key("differentials.auto"), derived.size))
    }
    var remove = -1
    differentials.forEachIndexed { i, d ->
        ImGui.pushID("differential$i")
        if (MImGui.treeHeader(strings.getString(key("differential.title"), i + 1), "differential", ImGuiTreeNodeFlags.DefaultOpen)) {
            wheelPicker(strings, "leftWheel", "component.VehicleDifferential.leftWheel", d.leftWheel, allowNone = true)?.let { d.leftWheel = it }
            wheelPicker(strings, "rightWheel", "component.VehicleDifferential.rightWheel", d.rightWheel, allowNone = true)?.let { d.rightWheel = it }
            floatRows(strings, d, listOf("differentialRatio", "leftRightSplit", "limitedSlipRatio", "engineTorqueRatio"))
            if (strings.tippedWith(MImGui.fitButton(strings.label(key("differential.remove"))), key("differential.remove.tooltip"))) remove = i
            ImGui.treePop()
        }
        ImGui.popID()
    }
    if (VehicleEdits.sharesOff(differentials)) MImGui.warningText(strings.getString(key("differentials.shares_off")))
    val next = when {
        remove >= 0 -> VehicleEdits.removeDifferential(differentials, remove)
        strings.tippedWith(MImGui.fitButton(strings.label(key("differential.add"))), key("differential.add.tooltip")) -> VehicleEdits.addDifferential(this)
        else -> null
    }
    next?.let { differentials.clear(); differentials.addAll(it) }
    ImGui.treePop()
}

private fun VehicleComponent.antiRollBarsSection(strings: StringManager) {
    if (!section(strings, key("antiRollBars"), "antiRollBars", strings.getString(key("antiRollBars.count"), antiRollBars.size))) return
    if (antiRollBars.isEmpty()) wrappedHint(strings.getString(key("antiRollBars.empty")))
    var remove = -1
    antiRollBars.forEachIndexed { i, bar ->
        ImGui.pushID("antiRollBar$i")
        if (MImGui.treeHeader(strings.getString(key("antiRollBar.title"), i + 1), "antiRollBar", ImGuiTreeNodeFlags.DefaultOpen)) {
            wheelPicker(strings, "leftWheel", "component.VehicleAntiRollBar.leftWheel", bar.leftWheel, allowNone = false)?.let { bar.leftWheel = it }
            wheelPicker(strings, "rightWheel", "component.VehicleAntiRollBar.rightWheel", bar.rightWheel, allowNone = false)?.let { bar.rightWheel = it }
            floatRows(strings, bar, listOf("stiffness"))
            if (strings.tippedWith(MImGui.fitButton(strings.label(key("antiRollBar.remove"))), key("antiRollBar.remove.tooltip"))) remove = i
            ImGui.treePop()
        }
        ImGui.popID()
    }
    if (remove >= 0) antiRollBars.removeAt(remove)
    if (wheels.size >= 2 && strings.tippedWith(MImGui.fitButton(strings.label(key("antiRollBar.add"))), key("antiRollBar.add.tooltip"))) {
        val next = VehicleEdits.addAntiRollBar(this)
        antiRollBars.clear()
        antiRollBars.addAll(next)
    }
    ImGui.treePop()
}

private fun VehicleComponent.wheelsSection(engine: Engine, strings: StringManager) {
    sectionHeader(strings.getString(key("wheels.count"), wheels.size))
    if (wheels.isEmpty()) wrappedHint(strings.getString(key("wheels.empty")))
    val shown = working[this] ?: VehicleWheels.copyOf(wheels)
    var dragged: List<WheelConfig>? = null
    var commit: Map<Field, Change>? = null
    fun commitWheels(list: List<WheelConfig>?) {
        if (commit == null && list != null) commit = VehicleWheels.changes(this, list)
    }
    shown.forEachIndexed { i, wheel ->
        ImGui.pushID(i)
        // Title and Remove are not on one line: together they made the narrowest right dock wider than itself
        val open = MImGui.treeHeader(strings.getString(key("wheel.title"), i + 1, wheelRole(strings, wheel)), "wheel", ImGuiTreeNodeFlags.DefaultOpen)
        if (open) {
            val offset = floatArrayOf(wheel.offset.x, wheel.offset.y, wheel.offset.z)
            inspectorRow(strings, "offset", key("wheel.offset")) {
                if (ImGui.dragFloat3("##offset", offset, 0.01f)) {
                    dragged = VehicleWheels.replaced(shown, i, VehicleWheels.copyOf(wheel).apply { this.offset.set(offset[0], offset[1], offset[2]) })
                }
                if (ImGui.isItemDeactivatedAfterEdit()) commitWheels(dragged ?: working[this])
            }
            val radius = floatArrayOf(wheel.radius)
            inspectorRow(strings, "radius", key("wheel.radius")) {
                if (MImGui.dragFloatRanged("##radius", radius, 0.01f, VehicleWheels.radiusRange)) {
                    dragged = VehicleWheels.replaced(shown, i, wheel.copy(radius = radius[0]))
                }
                if (ImGui.isItemDeactivatedAfterEdit()) commitWheels(dragged ?: working[this])
            }
            inspectorRow(strings, "steerable", key("wheel.steerable")) {
                if (ImGui.checkbox("##steerable", wheel.steerable)) commitWheels(VehicleWheels.replaced(shown, i, wheel.copy(steerable = !wheel.steerable)))
            }
            inspectorRow(strings, "driven", key("wheel.driven")) {
                if (ImGui.checkbox("##driven", wheel.driven)) commitWheels(VehicleWheels.replaced(shown, i, wheel.copy(driven = !wheel.driven)))
            }
            for ((group, names) in listOf("suspension" to VehicleEdits.SUSPENSION, "brakes" to VehicleEdits.BRAKES, "tyre" to VehicleEdits.TYRE)) {
                if (!section(strings, key("wheel.group.$group"), group, open = false)) continue
                for (name in names) {
                    val v = floatArrayOf(VehicleEdits.wheelValue(wheel, name))
                    inspectorRow(strings, name, "component.WheelConfig.$name") {
                        if (MImGui.dragFloatRanged("##$name", v, 0.01f, VehicleEdits.wheelRange(name))) {
                            dragged = VehicleWheels.replaced(shown, i, VehicleEdits.withWheelValue(wheel, name, v[0]))
                        }
                        if (ImGui.isItemDeactivatedAfterEdit()) commitWheels(dragged ?: working[this])
                    }
                }
                if (group == "tyre") {
                    for ((id, lateral) in listOf("longitudinalFriction" to false, "lateralFriction" to true)) {
                        val spec = if (lateral) VehicleEdits.LATERAL else VehicleEdits.LONGITUDINAL
                        val edit = curveEditor(strings, id, spec, if (lateral) wheel.lateralFriction else wheel.longitudinalFriction) ?: continue
                        val next = VehicleWheels.replaced(shown, i, VehicleEdits.withCurve(wheel, lateral, edit.points))
                        if (edit.done) commitWheels(next) else dragged = next
                    }
                }
                ImGui.treePop()
            }
            if (strings.tippedWith(MImGui.fitButton(strings.label(key("wheel.remove"))), key("wheel.remove.tooltip"))) {
                if (commit == null) commit = VehicleEdits.removeWheel(this, i)
            }
            ImGui.treePop()
        }
        ImGui.popID()
    }
    if (strings.tipped(MImGui.fitButton(strings.label(key("wheel.add"))), key("wheel.add"))) commitWheels(VehicleWheels.added(shown))

    dragged?.let { working[this] = it }
    val done = commit
    if (done != null) {
        working.remove(this)
        engine.eventSystem.publish(ComponentFieldAction.Edited(this, done))
    } else if (dragged == null && !ImGui.isAnyItemActive()) {
        working.remove(this)
    }
}

private fun wheelRole(strings: StringManager, wheel: WheelConfig): String = strings.getString(
    when {
        wheel.steerable && wheel.driven -> "component.VehicleComponent.wheel.role.both"
        wheel.steerable -> "component.VehicleComponent.wheel.role.steer"
        wheel.driven -> "component.VehicleComponent.wheel.role.drive"
        else -> "component.VehicleComponent.wheel.role.free"
    },
)
