package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

enum class ClimbKind { WALL, LADDER }

@Serializable
class ClimbableComponent(
    var kind: ClimbKind = ClimbKind.WALL,
) : Component()
