package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile

/** What an AI perceives this frame, and its tuning: the input of [AiStep]. Filled by `AiSystem`. */
class AiSenses(
    /** The target is in sight now. */
    var targetSeen: Boolean = false,
    /** A target became known this frame without being seen: a hit from it, or an ally's alert. */
    var targetGiven: Boolean = false,
    /** Seconds since the target was last seen or given; infinite without a target. */
    var lostFor: Float = Float.POSITIVE_INFINITY,
    /** A noise was heard this frame. */
    var heardNoise: Boolean = false,
    /** One of its attacks reaches the target, and the target is in sight. */
    var inAttackRange: Boolean = false,
    /** Health left, as a share of the maximum (1 without health). */
    var healthShare: Float = 1f,
    var dead: Boolean = false,
    /** It has a patrol route or a wander radius. */
    var hasPatrol: Boolean = false,
    /** It has not fled yet in this life. */
    var mayFlee: Boolean = true,
    var tuning: AiProfile = AiProfile(),
) {
    /** It knows where a target is now: it sees it, or was just told. */
    val aware: Boolean get() = targetSeen || targetGiven
}
