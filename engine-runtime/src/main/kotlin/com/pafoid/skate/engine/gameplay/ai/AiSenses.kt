package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile

class AiSenses(
    var targetSeen: Boolean = false,
    /** Known without being seen: a hit from it, or an ally's alert. */
    var targetGiven: Boolean = false,
    /** Infinite without a target. */
    var lostFor: Float = Float.POSITIVE_INFINITY,
    var heardNoise: Boolean = false,
    var inAttackRange: Boolean = false,
    /** 1 without health. */
    var healthShare: Float = 1f,
    var dead: Boolean = false,
    var hasPatrol: Boolean = false,
    /** Once per life. */
    var mayFlee: Boolean = true,
    var tuning: AiProfile = AiProfile(),
) {
    val aware: Boolean get() = targetSeen || targetGiven
}
