package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile

/** The tuning an AI uses: its profile, except where the component's own value was changed. */
object AiTuning {
    private val DEFAULT = AiProfile()

    /** [own] where it differs from the defaults, else [profile]'s value; [own] alone without a profile. */
    fun resolve(profile: AiProfile?, own: AiProfile): AiProfile {
        if (profile == null) return own.copy()
        val d = DEFAULT
        return AiProfile(
            sightRange = pick(own.sightRange, d.sightRange, profile.sightRange),
            fieldOfView = pick(own.fieldOfView, d.fieldOfView, profile.fieldOfView),
            eyeHeight = pick(own.eyeHeight, d.eyeHeight, profile.eyeHeight),
            sightLayers = pick(own.sightLayers, d.sightLayers, profile.sightLayers),
            reactionTime = pick(own.reactionTime, d.reactionTime, profile.reactionTime),
            memoryTime = pick(own.memoryTime, d.memoryTime, profile.memoryTime),
            hearing = pick(own.hearing, d.hearing, profile.hearing),
            hearingRange = pick(own.hearingRange, d.hearingRange, profile.hearingRange),
            preferredRange = pick(own.preferredRange, d.preferredRange, profile.preferredRange),
            aimError = pick(own.aimError, d.aimError, profile.aimError),
            burstShots = pick(own.burstShots, d.burstShots, profile.burstShots),
            burstPause = pick(own.burstPause, d.burstPause, profile.burstPause),
            strafe = pick(own.strafe, d.strafe, profile.strafe),
            fleeHealth = pick(own.fleeHealth, d.fleeHealth, profile.fleeHealth),
            fleeTime = pick(own.fleeTime, d.fleeTime, profile.fleeTime),
            alertAllies = pick(own.alertAllies, d.alertAllies, profile.alertAllies),
            patrolRoute = pick(own.patrolRoute, d.patrolRoute, profile.patrolRoute),
            patrolMode = pick(own.patrolMode, d.patrolMode, profile.patrolMode),
            wanderRadius = pick(own.wanderRadius, d.wanderRadius, profile.wanderRadius),
            idleTime = pick(own.idleTime, d.idleTime, profile.idleTime),
        )
    }

    private fun <T> pick(own: T, default: T, profile: T): T = if (own != default) own else profile
}
