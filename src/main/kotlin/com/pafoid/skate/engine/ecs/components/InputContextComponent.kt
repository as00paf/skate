package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/**
 * Holds one input context on the input stack while its object is enabled and the scene plays (INP-15), for games
 * without scripts: a pause menu object that is shown or hidden, a vehicle seat, a dialog. The context's priority and
 * blocking come from the project's input contexts (INP-11); an id the project does not define is a plain context.
 * Written by `InputContextSystem`.
 */
@Serializable
class InputContextComponent(
    /** Id of the input context to hold, such as `ui` or a project context. Empty holds nothing. */
    var contextId: String = "",
) : Component()
