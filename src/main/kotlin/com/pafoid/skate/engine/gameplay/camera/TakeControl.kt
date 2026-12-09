package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import org.joml.Vector3f

/** The input of a [com.pafoid.skate.engine.ecs.components.TakeControlComponent] and its choice of character (GPL-62). */
object TakeControl {

    /** Gameplay action that takes or gives back control of a character (default: T). */
    const val ACTION = "character.take_control"

    /** Adds [ACTION] to [map] when it is missing (as `CameraCycle.bindDefaults`); the user may rebind it. */
    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Camera", defaults = listOf(ActionBinding.Key('T'.code))))
    }

    /**
     * Index of the character a press takes control of, among [characters] (their positions) that share the action:
     * the one nearest the [view] position, so with several characters you take the one you are looking at. -1 if none.
     */
    fun nearest(characters: List<Vector3f>, view: Vector3f): Int =
        characters.indices.minByOrNull { characters[it].distanceSquared(view) } ?: -1

    /**
     * The input source a character gets back when control is given back (INP-25): [release] (the component's
     * `releaseSource`) during Play, unless it is None; else, and always at Stop, the [previous] source it had.
     */
    fun releasedSource(previous: InputSource?, release: InputSource, stopping: Boolean): InputSource =
        if (stopping || release == InputSource.NONE) previous ?: InputSource.NONE else release
}
