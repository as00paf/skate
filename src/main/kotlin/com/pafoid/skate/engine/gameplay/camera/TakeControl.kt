package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import org.joml.Vector3f

object TakeControl {

    /** Default: T. */
    const val ACTION = "character.take_control"

    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Camera", defaults = listOf(ActionBinding.Key('T'.code))))
    }

    /** The one nearest the [view] position, so with several characters you take the one you look at. -1 if none. */
    fun nearest(characters: List<Vector3f>, view: Vector3f): Int =
        characters.indices.minByOrNull { characters[it].distanceSquared(view) } ?: -1

    /** [release] during Play unless it is None; else, and always at Stop, the [previous] source. */
    fun releasedSource(previous: InputSource?, release: InputSource, stopping: Boolean): InputSource =
        if (stopping || release == InputSource.NONE) previous ?: InputSource.NONE else release
}
