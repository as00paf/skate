package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** WALL, LADDER and POLE are climbed facing them; BARS (monkey bars) and SWING (a bar to swing on) hang overhead. */
enum class ClimbKind { WALL, LADDER, POLE, BARS, SWING }

@Serializable
class ClimbableComponent(
    var kind: ClimbKind = ClimbKind.WALL,
) : Component()
