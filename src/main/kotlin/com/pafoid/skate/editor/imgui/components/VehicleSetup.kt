package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.PhysicsOps
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import imgui.ImGui

internal object VehicleSetup {

    private val untouched = VehicleComponent()

    fun needsSetup(vehicle: VehicleComponent): Boolean = vehicle.wheels.isEmpty() || vehicle == untouched

    fun hasChassis(vehicle: VehicleComponent): Boolean = vehicle.gameObject?.let(PhysicsOps::colliderBounds) != null

    fun summary(strings: StringManager, vehicle: VehicleComponent): String = strings.getString(
        "vehicle.setup.summary",
        vehicle.wheels.size,
        vehicle.wheels.count { it.steerable },
        vehicle.wheels.count { it.driven },
    )

    fun presetKey(preset: VehiclePreset) = "vehicle.setup.preset.${preset.name.lowercase()}"

    fun imgui(vehicle: VehicleComponent, strings: StringManager) {
        if (needsSetup(vehicle)) card(vehicle, strings) else row(vehicle, strings)
        if (!hasChassis(vehicle)) wrappedHint(strings.getString("vehicle.setup.no_collider"))
    }

    private fun card(vehicle: VehicleComponent, strings: StringManager) {
        SetupCard.draw(strings, "vehicle.setup.card", helpTopic = null, choices = presetChoices(vehicle))
    }

    private fun row(vehicle: VehicleComponent, strings: StringManager) {
        ImGui.textUnformatted(summary(strings, vehicle))
        wrappedHint(strings.getString("vehicle.setup.presets"))
        SetupCard.choiceRow(strings, presetChoices(vehicle))
        if (strings.tipped(MImGui.fitButton(strings.label("vehicle.setup.fit")), "vehicle.setup.fit")) {
            fitWheels(vehicle)
        }
        ImGui.spacing()
    }

    private fun presetChoices(vehicle: VehicleComponent) = VehiclePreset.entries.map { preset ->
        SetupCard.Choice(presetKey(preset)) { applyPreset(vehicle, preset) }
    }

    fun applyPreset(vehicle: VehicleComponent, preset: VehiclePreset) = EditorViews.run(
        PhysicsOps.applyVehiclePreset,
        PhysicsOps.PresetArgs(Ref.live(vehicle), preset, mass = null, keepMass = false),
    )

    fun fitWheels(vehicle: VehicleComponent) =
        EditorViews.run(PhysicsOps.fitWheels, PhysicsOps.FitArgs(Ref.live(vehicle), PhysicsOps.DEFAULT_WHEELBASE))
}
