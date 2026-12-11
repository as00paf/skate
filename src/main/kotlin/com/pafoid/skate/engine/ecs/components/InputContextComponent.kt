package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/**
 * Holds one input context on the input stack while its object is enabled and the scene plays, for games without
 * scripts: a pause menu object that is shown or hidden, a vehicle seat, a dialog. The context's priority and blocking
 * come from the project's input contexts; an id the project does not define is a plain context.
 * Written by `InputContextSystem`.
 */
@Serializable
class InputContextComponent(
    /** Empty holds nothing. */
    var contextId: String = "",
) : Component()
