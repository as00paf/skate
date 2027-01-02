package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

/** Never saved. */
class AiBrain {
    /** Profile and component merged, and the profile version it was merged from. */
    var tuning: AiProfile = AiProfile()
    var tuningFrom: String? = null
    var tuningVersion = -1L

    val lastKnown = Vector3f()
    var hasLastKnown = false
    var lostFor = Float.POSITIVE_INFINITY

    /** No ally stands between it and the target it sees. */
    var clearShot = false

    /** Taken on the next update. */
    var given: GameObject? = null

    /** Set from outside (a script), entered on the next update. */
    var forced: AiState? = null

    val noise = Vector3f()
    var hasNoise = false

    /** NaN until the first update staggers it. */
    var sightIn = Float.NaN

    /** Seconds. */
    var blindFor = 0f

    var shotsLeft = 0
    var burstPauseLeft = 0f
    var aimingTime = 0f
    var strafeIn = 0f
    var strafeSide = 1

    /** Its children are the points; found by name once. */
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
        clearShot = false
        given = null
        forced = null
        hasNoise = false
        sightIn = Float.NaN
        blindFor = 0f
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
