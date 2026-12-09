package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

/** An enemy AI's working memory during Play, kept by `AiSystem` on the AI component; never saved. */
class AiBrain {
    /** The tuning in use (profile and component merged), and the profile version it was merged from. */
    var tuning: AiProfile = AiProfile()
    var tuningFrom: String? = null
    var tuningVersion = -1L

    /** Where the target was last seen or reported. */
    val lastKnown = Vector3f()
    var hasLastKnown = false
    var lostFor = Float.POSITIVE_INFINITY

    /** A target handed over without being seen (a hit felt from it, an ally's alert), taken on the next update. */
    var given: GameObject? = null

    /** A state asked for from outside the brain (a script), entered on the next update. */
    var forced: AiState? = null

    /** The noise being investigated. */
    val noise = Vector3f()
    var hasNoise = false

    /** Seconds until the next sight check; NaN until the first update staggers it. */
    var sightIn = Float.NaN

    var shotsLeft = 0
    var burstPauseLeft = 0f
    var aimingTime = 0f
    var strafeIn = 0f
    var strafeSide = 1

    /** The patrol route object (its children are the points), found by name once. */
    var routeName: String? = null
    var route: GameObject? = null
    val patrolPoint = Vector3f()

    val home = Vector3f()
    var hasHome = false
    var patrolIndex = -1
    var patrolDirection = 1
    var patrolWait = 0f

    val fleeTo = Vector3f()
    var fled = false
    var deadFor = 0f

    fun clear() {
        tuningFrom = null
        tuningVersion = -1L
        hasLastKnown = false
        lostFor = Float.POSITIVE_INFINITY
        given = null
        forced = null
        hasNoise = false
        sightIn = Float.NaN
        shotsLeft = 0
        burstPauseLeft = 0f
        aimingTime = 0f
        strafeIn = 0f
        hasHome = false
        routeName = null
        route = null
        patrolIndex = -1
        patrolDirection = 1
        patrolWait = 0f
        fled = false
        deadFor = 0f
    }
}
