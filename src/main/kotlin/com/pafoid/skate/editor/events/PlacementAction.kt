package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.Event
import org.joml.Vector3f

/** The placement tools: Placement window and viewport menu requests, run by PlacementActionHandler. */
sealed class PlacementAction(eventName: String) : Event(eventName) {
    data class Array(val targets: List<GameObject>, val step: ArrayStep) : PlacementAction("placement.array")

    data class DropToSurface(val targets: List<GameObject>) : PlacementAction("placement.drop_to_surface")

    /** [points] are world positions, in path order. */
    data class AlignAlongPath(val targets: List<GameObject>, val points: List<Vector3f>, val faceAlong: Boolean) :
        PlacementAction("placement.align_along_path")
}

/** What the last placement tool did, shown under its buttons in the Placement window. */
data class PlacementResult(val message: String, val warning: Boolean = false) : Event("placement.result")
