package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.CameraPreset
import com.pafoid.skate.engine.gameplay.MountFlight
import com.pafoid.skate.engine.gameplay.MountHandling
import com.pafoid.skate.engine.gameplay.MountLaunch
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.MountTilt
import com.pafoid.skate.engine.gameplay.SurfaceRide
import com.pafoid.skate.engine.gameplay.ThrowTiming
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

@Suppress("LongParameterList") // the saved format: one property per field
@Serializable
class MountRiderComponent(
    @GameObjectRef var mountTargetName: String = "",
    /** Max distance in meters between the character and the mount to get on. */
    @Range(min = 0.0) var range: Float = 1.5f,
    /**
     * Mount centre relative to the rider's feet, in the rider's heading frame (+Z forward, the board's nose).
     * Mounting snaps the rider onto the mount with this offset; while ridden the mount follows it.
     */
    @Contextual var mountOffset: Vector3f = Vector3f(),
    /** Height in meters the feet stand above the ground while mounted (the mount's thickness). */
    @Range(min = 0.0) var rideHeight: Float = 0f,
    var startMounted: Boolean = false,
    var cameraPresets: Boolean = false,
    @Range(min = 0.0) var walkCameraDistance: Float = 4f,
    var walkCameraHeight: Float = 1.4f,
    @Range(min = 0.0) var rideCameraDistance: Float = 6f,
    var rideCameraHeight: Float = 1.0f,
    /**
     * In leftHand or rightHand the mount hangs at that side, held by its edge; a skater uses the hand of its stance
     * instead. Any other socket holds it as it is.
     */
    var carrySocket: String = "rightHand",
    /** Metres, in the socket's frame; in a hand, in the frame of the held mount (X toward its lower edge). */
    @Contextual var carryOffset: Vector3f = Vector3f(),
    /** Rotation of the carried mount on [carrySocket], Euler XYZ in degrees. */
    @Contextual var carryRotation: Vector3f = Vector3f(),
    var handling: MountHandling = MountHandling(),
) : Component() {

    /**
     * Recalled, not ridden: the mount is kinematic, collides with nothing and follows [carrySocket]; getting on throws
     * it down under the feet, a bail drops it where the rider is.
     */
    @Transient
    var carried: Boolean = false

    /** The mount's way to the hand after a recall, or from it to the feet. */
    @Transient
    val flight = MountFlight()

    /** When the next throw does what; null: as [handling] says. */
    @Transient
    var throwTiming: ThrowTiming? = null

    @Transient
    var mounted: Boolean = startMounted

    /** How much of the mount's height the feet have, 0 to 1, for who gets on or off in his own time. */
    @Transient
    var raised: Float = 1f

    /** No longer mounted, but still on the way down. */
    @Transient
    var steppingOff: Boolean = false

    /** The feet are [hoverHeight] above the ground. */
    val raisedByMount: Boolean get() = mounted || steppingOff

    /**
     * A mount or dismount asked by gameplay code (a script) for the next update, whatever the [range]: the skate
     * controller takes it as a press of the mount button, [com.pafoid.skate.engine.ecs.systems.MountSystem] applies it
     * for other riders. NONE: no request.
     */
    @Transient
    var requested: MountRequest = MountRequest.NONE

    /** Distance in meters to the mount this frame (NaN: no mount object in the scene). */
    @Transient
    var mountDistance: Float = Float.NaN

    /** Extra rotation of the ridden mount in its own frame (a board spinning through a trick), or null. Visual only. */
    @Transient
    var mountSpin: Quaternionf? = null

    /**
     * Meters in the mount's heading frame (+Y up, +Z forward), then [mountFlickRotation] in its own frame, under
     * [mountSpin]. The rider's feet follow it, not the spin. Visual only.
     */
    @Transient
    val mountFlickOffset: Vector3f = Vector3f()

    @Transient
    val mountFlickRotation: Quaternionf = Quaternionf()

    /**
     * How far the rider and mount sit into a soft ground (sand, snow) now, in meters: the feet hover this much lower,
     * never under [MIN_HOVER] (the collider is not changed).
     */
    @Transient
    var sinkDepth: Float = 0f

    /** Going off a rail: for now what is left of it under the mount does not carry it. */
    @Transient
    var letsGo: Boolean = false

    /** For the next time it is let go of, from where it is drawn; null: it rolls on with the speed of the ride. */
    @Transient
    var launch: MountLaunch? = null

    /** Share of its speed that the mount loses per second since the last [launch], until it is called or ridden. */
    @Transient
    internal var slowing: Float = 0f

    /** Lies on the ground, or is on the way there: the mount can not be called. */
    @Transient
    var down: Boolean = false

    /** How the ridden mount follows the slope under it. */
    @Transient
    val surface = SurfaceRide()

    /** How the ridden mount leans with the ground. */
    @Transient
    val tilt = MountTilt()

    /** World space: takes the rider's pose from level ground onto the mount as it lies now. Identity on the flat. */
    @Transient
    val lean = Matrix4f()

    /** Of the feet while mounted, and on the way down from there. */
    val hoverHeight: Float
        get() = (rideHeight - sinkDepth.coerceAtLeast(0f)).coerceAtLeast(minOf(rideHeight, MIN_HOVER)) * raised

    val cameraPreset: CameraPreset?
        get() = when {
            !cameraPresets -> null
            mounted -> CameraPreset(rideCameraDistance, rideCameraHeight)
            else -> CameraPreset(walkCameraDistance, walkCameraHeight)
        }

    override fun reset() {
        mounted = startMounted
        requested = MountRequest.NONE
        carried = false
        flight.stop()
        throwTiming = null
        raised = 1f
        steppingOff = false
        mountDistance = Float.NaN
        mountSpin = null
        mountFlickOffset.zero()
        mountFlickRotation.identity()
        sinkDepth = 0f
        letsGo = false
        launch = null
        slowing = 0f
        down = false
        surface.release()
        tilt.level()
        lean.identity()
    }

    companion object {
        /** The lowest the feet hover above a soft ground however deep it is (m): the body never rests in it. */
        const val MIN_HOVER = 0.02f
    }
}
