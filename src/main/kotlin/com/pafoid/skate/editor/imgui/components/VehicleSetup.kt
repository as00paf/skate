package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.VehicleAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.PhysicsOps
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import imgui.ImGui

/**
 * The simple part of the Vehicle inspector: presets and "Fit wheels to chassis" above the raw fields.
 *
 * A vehicle that was never set up (no wheels, or still the default component) gets a card that asks for a preset;
 * any other vehicle gets the same presets as a compact row. Both run [VehicleAction]s, so every click is one undo step
 * through the `physics.*` operations the CLI uses.
 */
internal object VehicleSetup {

    private val untouched = VehicleComponent()

    /** True when [vehicle] has no wheels or is still the component as added: the inspector leads with the card. */
    fun needsSetup(vehicle: VehicleComponent): Boolean = vehicle.wheels.isEmpty() || vehicle == untouched

    /** True when the vehicle's entity has a collider with a size, so presets and fitting follow the chassis. */
    fun hasChassis(vehicle: VehicleComponent): Boolean = vehicle.gameObject?.let(PhysicsOps::colliderBounds) != null

    /** "4 wheels: 2 steer, 2 drive" for the summary line. */
    fun summary(strings: StringManager, vehicle: VehicleComponent): String = strings.getString(
        "vehicle.setup.summary",
        vehicle.wheels.size,
        vehicle.wheels.count { it.steerable },
        vehicle.wheels.count { it.driven },
    )

    fun presetKey(preset: VehiclePreset) = "vehicle.setup.preset.${preset.name.lowercase()}"

    fun imgui(vehicle: VehicleComponent, strings: StringManager, events: EventSystem) {
        if (needsSetup(vehicle)) card(vehicle, strings, events) else row(vehicle, strings, events)
        if (!hasChassis(vehicle)) wrappedHint(strings.getString("vehicle.setup.no_collider"))
    }

    private fun card(vehicle: VehicleComponent, strings: StringManager, events: EventSystem) {
        sectionHeader(strings.getString("vehicle.setup.card.title"))
        wrappedHint(strings.getString("vehicle.setup.card.hint"))
        presetButtons(vehicle, strings, events)
        ImGui.spacing()
    }

    private fun row(vehicle: VehicleComponent, strings: StringManager, events: EventSystem) {
        ImGui.textUnformatted(summary(strings, vehicle))
        wrappedHint(strings.getString("vehicle.setup.presets"))
        presetButtons(vehicle, strings, events)
        if (strings.tipped(MImGui.fitButton(strings.label("vehicle.setup.fit")), "vehicle.setup.fit")) {
            events.publish(VehicleAction.FitWheels(vehicle))
        }
        ImGui.spacing()
    }

    /** One button per preset, side by side while they fit the dock, else wrapped to the next line. */
    private fun presetButtons(vehicle: VehicleComponent, strings: StringManager, events: EventSystem) {
        val right = ImGui.getCursorScreenPosX() + ImGui.getContentRegionAvailX()
        VehiclePreset.entries.forEachIndexed { i, preset ->
            val label = strings.label(presetKey(preset))
            if (i > 0) {
                val width = ImGui.calcTextSize(label.substringBefore("##")).x + ImGui.getStyle().framePaddingX * 2
                ImGui.sameLine()
                if (ImGui.getCursorScreenPosX() + width > right) ImGui.newLine()
            }
            if (strings.tipped(MImGui.fitButton(label), presetKey(preset))) {
                events.publish(VehicleAction.ApplyPreset(vehicle, preset))
            }
        }
    }
}
