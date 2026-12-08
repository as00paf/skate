package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import imgui.ImGui
import imgui.flag.ImGuiTreeNodeFlags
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

/**
 * VehicleComponent inspector (PHY-39): the drivetrain fields through the generic inspector (with their ranges): engine,
 * transmission, differentialLimitedSlipRatio, maxSteerAngle and maxPitchRollAngle; then the wheel list: offset,
 * radius, steers and driven per wheel, add and remove. The differentials and antiRollBars lists, and the wheels'
 * suspension, brake and tyre-curve fields (PHY-19c), get their own sections in PHY-19d; until then they are set in
 * code or in the scene file.
 */
fun VehicleComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    fun key(k: String) = "component.VehicleComponent.$k"
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("wheels"))

    sectionHeader(strings.getString(key("wheels.count"), wheels.size))
    if (wheels.isEmpty()) wrappedHint(strings.getString(key("wheels.empty")))
    val shown = working[this] ?: VehicleWheels.copyOf(wheels)
    var dragged: List<WheelConfig>? = null
    var commit: List<WheelConfig>? = null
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
                if (ImGui.isItemDeactivatedAfterEdit()) commit = commit ?: dragged ?: working[this]
            }
            val radius = floatArrayOf(wheel.radius)
            inspectorRow(strings, "radius", key("wheel.radius")) {
                if (MImGui.dragFloatRanged("##radius", radius, 0.01f, VehicleWheels.radiusRange)) {
                    dragged = VehicleWheels.replaced(shown, i, wheel.copy(radius = radius[0]))
                }
                if (ImGui.isItemDeactivatedAfterEdit()) commit = commit ?: dragged ?: working[this]
            }
            inspectorRow(strings, "steerable", key("wheel.steerable")) {
                if (ImGui.checkbox("##steerable", wheel.steerable)) commit = VehicleWheels.replaced(shown, i, wheel.copy(steerable = !wheel.steerable))
            }
            inspectorRow(strings, "driven", key("wheel.driven")) {
                if (ImGui.checkbox("##driven", wheel.driven)) commit = VehicleWheels.replaced(shown, i, wheel.copy(driven = !wheel.driven))
            }
            if (strings.tippedWith(MImGui.fitButton(strings.label(key("wheel.remove"))), key("wheel.remove.tooltip"))) {
                commit = VehicleWheels.removed(shown, i)
            }
            ImGui.treePop()
        }
        ImGui.popID()
    }
    if (strings.tipped(MImGui.fitButton(strings.label(key("wheel.add"))), key("wheel.add"))) commit = VehicleWheels.added(shown)

    dragged?.let { working[this] = it }
    val done = commit
    if (done != null) {
        working.remove(this)
        engine.eventSystem.publish(ComponentFieldAction.Edited(this, VehicleWheels.changes(this, done)))
    } else if (dragged == null && !ImGui.isAnyItemActive()) {
        working.remove(this)
    }
    ImGui.popID()
}

private fun wheelRole(strings: StringManager, wheel: WheelConfig): String = strings.getString(
    when {
        wheel.steerable && wheel.driven -> "component.VehicleComponent.wheel.role.both"
        wheel.steerable -> "component.VehicleComponent.wheel.role.steer"
        wheel.driven -> "component.VehicleComponent.wheel.role.drive"
        else -> "component.VehicleComponent.wheel.role.free"
    },
)
