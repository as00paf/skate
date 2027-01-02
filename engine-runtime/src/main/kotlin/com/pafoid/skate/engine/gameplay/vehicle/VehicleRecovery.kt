package com.pafoid.skate.engine.gameplay.vehicle

import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.floor

/** What a driver does about a vehicle that no longer gets on: nothing, reverse, or be put back on the road. */
internal class VehicleRecovery {
    enum class Step { NONE, REVERSE, PUT_BACK }

    private val mark = Vector3f()
    private val stuckAt = Vector3f()
    private var stuckFor = 0f
    private var reversing = 0f
    private var tries = 0
    private var lostFor = 0f
    private var asked = false
    private var waited = 0f

    /** Where the vehicle was last on the road, in metres along the line; null before it was. */
    var lastPlace: Float? = null
        private set

    /** The lap it was in at [lastPlace]. */
    var lastLap = 0
        private set

    /** Height of the vehicle's origin over the line while it drives on its wheels; null before it did. */
    var rideHeight: Float? = null
        private set

    fun reset() {
        arrivedBack()
        lastPlace = null
        rideHeight = null
    }

    /** Starts afresh after the vehicle was put back. */
    fun arrivedBack() {
        stuckFor = 0f
        reversing = 0f
        tries = 0
        lostFor = 0f
        asked = false
        waited = 0f
    }

    fun askToBePutBack() {
        asked = true
    }

    /** Metres further back to try while the place stays taken: none at first, so that passing traffic can clear it. */
    fun backOff(dt: Float): Float {
        waited += dt
        return BACK_OFF_STEP * floor(waited / BACK_OFF_EVERY)
    }

    /** The vehicle stands on its wheels on the road at [place]. */
    fun onRoad(place: Float, lap: Int, height: Float) {
        lastPlace = place
        lastLap = lap
        rideHeight = height
    }

    /** [lost]: on its side or roof, or far off the road. A driver that [waits] stands still on purpose. */
    fun update(position: Vector3fc, lost: Boolean, waits: Boolean, dt: Float): Step {
        lostFor = if (lost) lostFor + dt else 0f
        if (waits || reversing > 0f || mark.distance(position.x(), position.y(), position.z()) > PROGRESS) {
            mark.set(position)
            stuckFor = 0f
        } else {
            stuckFor += dt
        }
        reversing -= dt
        if (stuckAt.distance(mark) > FREE_AGAIN) tries = 0
        if (stuckFor > STUCK_AFTER && tries < MOST_TRIES) {
            if (tries == 0) stuckAt.set(mark)
            tries++
            stuckFor = 0f
            reversing = REVERSE_FOR
        }
        return when {
            asked || lostFor > LOST_AFTER || stuckFor > STUCK_AFTER -> Step.PUT_BACK
            reversing > 0f -> Step.REVERSE
            else -> Step.NONE
        }
    }

    private companion object {
        /** Seconds. */
        const val STUCK_AFTER = 2f
        const val REVERSE_FOR = 1.5f
        const val LOST_AFTER = 1.5f
        const val MOST_TRIES = 2
        const val BACK_OFF_EVERY = 3f

        /** Metres moved from where it stood, and from where it first got stuck. */
        const val PROGRESS = 1f
        const val FREE_AGAIN = 10f
        const val BACK_OFF_STEP = 6f
    }
}
