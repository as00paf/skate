package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.ui.actions.ComponentEdits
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

internal object VehicleWheels {
    val wheelsField: Field = VehicleComponent::class.java.getDeclaredField("wheels").also { it.isAccessible = true }
    val radiusRange: FieldRange = FieldRange.of(WheelConfig::class.java.getDeclaredField("radius"))

    const val NEW_WHEEL_SPACING = 1f

    fun copyOf(wheel: WheelConfig) = wheel.deepCopy()

    fun copyOf(wheels: List<WheelConfig>) = wheels.map(::copyOf)

    fun replaced(wheels: List<WheelConfig>, index: Int, wheel: WheelConfig): List<WheelConfig> =
        copyOf(wheels).toMutableList().also { it[index] = copyOf(wheel).apply { radius = radiusRange.clamp(radius) } }

    fun added(wheels: List<WheelConfig>): List<WheelConfig> {
        val last = wheels.lastOrNull()
        val wheel = last?.let { copyOf(it).apply { offset.z -= NEW_WHEEL_SPACING } } ?: WheelConfig()
        return copyOf(wheels) + wheel
    }

    fun removed(wheels: List<WheelConfig>, index: Int): List<WheelConfig> = copyOf(wheels).filterIndexed { i, _ -> i != index }

    fun changes(vehicle: VehicleComponent, after: List<WheelConfig>): Map<Field, Change> =
        mapOf(wheelsField to Change(copyOf(vehicle.wheels), copyOf(after)))
}

private val working = WeakHashMap<VehicleComponent, List<WheelConfig>>()

internal val vehicleFieldNames: Set<String> by lazy {
    VehicleComponent::class.java.declaredFields.map { it.name }.toSet()
}

fun VehicleComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    VehicleSetup.imgui(this, strings)
    reflectedOnly(engine, "maxSteerAngle", "maxPitchRollAngle", "airDrag", "downforce", "surfaceGrip")
    SetupCard.advanced(strings, "vehicle", "vehicle.setup.advanced") {
        engineSection(strings)
        reflectedOnly(engine, "transmission")
        differentialsSection(engine, strings)
        antiRollBarsSection(strings)
        wheelsSection(strings)
    }
    ImGui.popID()
}

private fun key(k: String) = "component.VehicleComponent.$k"

private fun VehicleComponent.reflectedOnly(engine: Engine, vararg names: String) =
    reflectedImgui(engine, vehicleFieldNames - names.toSet())

private fun section(strings: StringManager, labelKey: String, id: String, title: String = strings.getString(labelKey), open: Boolean = true): Boolean {
    val shown = MImGui.treeHeader(title, id, if (open) ImGuiTreeNodeFlags.DefaultOpen else 0)
    Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
    return shown
}

private val floatFields = HashMap<Pair<Class<*>, String>, Field>()

private fun floatField(type: Class<*>, name: String): Field =
    floatFields.getOrPut(type to name) { type.getDeclaredField(name).also { it.isAccessible = true } }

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

internal class CurveEdit(val points: List<CurvePoint>, val done: Boolean)

private fun curveEditor(strings: StringManager, id: String, spec: VehicleEdits.CurveSpec, points: List<CurvePoint>): CurveEdit? {
    if (!section(strings, spec.key, id, open = false)) return null
    var result: CurveEdit? = null
    val samples = VehicleEdits.samples(points)
    val top = spec.plotTop(samples)
    val width = ImGui.getContentRegionAvailX()
    ImGui.plotLines("##plot", samples, samples.size, 0, "", spec.y.min.toFloat(), top, width, 60f)
    Tooltips.showIfPresent(strings, spec.key + Tooltips.SUFFIX)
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

@Suppress("LongMethod", "CyclomaticComplexMethod")
private fun VehicleComponent.wheelsSection(strings: StringManager) {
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
        val open = MImGui.treeHeader(strings.getString(key("wheel.title"), i + 1, wheelRole(strings, wheel)), "wheel", ImGuiTreeNodeFlags.DefaultOpen)
        if (open) {
            val offset = floatArrayOf(wheel.offset.x, wheel.offset.y, wheel.offset.z)
            inspectorRow(strings, "offset", key("wheel.offset")) {
                if (NumberFields.dragFloat3("##offset", offset, 0.01f)) {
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
            inspectorRow(strings, "runner", "vehicle.wheel.runner") {
                if (ImGui.checkbox("##runner", wheel.runner)) {
                    commitWheels(VehicleWheels.replaced(shown, i, wheel.copy(runner = !wheel.runner)))
                }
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
        ComponentEdits.edit(this, done)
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
