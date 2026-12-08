package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** What a climbable surface is: a wall climbed hand over hand, or a ladder. */
enum class ClimbKind { WALL, LADDER }

/**
 * Marks a wall or a ladder that player characters climb (GPL-61, ANI-33): a character with a `TraversalComponent`
 * facing it climbs with a jump (and, on a ladder, also by walking into it). The stick toward it climbs up, away from it
 * climbs down; crouch lets go. At the top the character climbs onto it when there is room to stand.
 */
@Serializable
class ClimbableComponent(
    /** Wall (free climbing) or ladder. */
    var kind: ClimbKind = ClimbKind.WALL,
) : Component()
