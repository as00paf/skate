package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.VehicleAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.PhysicsOps
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem

/** The Vehicle inspector's preset row and "Fit wheels to chassis", through the same operations as the CLI and MCP. */
class VehicleActionHandler(eventSystem: EventSystem, session: EditorSession) {
    init {
        eventSystem.subscribe<VehicleAction.ApplyPreset> { event ->
            PhysicsOps.applyVehiclePreset.runInEditor(
                session, PhysicsOps.PresetArgs(Ref.live(event.vehicle), event.preset, mass = null, keepMass = false),
            )
        }
        eventSystem.subscribe<VehicleAction.FitWheels> { event ->
            val args = PhysicsOps.FitArgs(Ref.live(event.vehicle), PhysicsOps.DEFAULT_WHEELBASE)
            PhysicsOps.fitWheels.runInEditor(session, args)
        }
    }
}
