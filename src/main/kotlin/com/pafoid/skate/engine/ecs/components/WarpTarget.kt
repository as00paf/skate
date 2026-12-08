package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/**
 * A motion warp target in the scene (ANI-47): when a character's clip plays its warp window [window] (with root motion
 * on), the character's root lands where this object stands, facing its yaw, when the window ends. [character] limits it
 * to the object of that name; blank means any character. Used once per window and character; gameplay sets targets
 * itself with `Animator.setWarpTarget`.
 */
@Serializable
data class WarpTarget(
    var window: String = "",
    var character: String = "",
) : Component()
