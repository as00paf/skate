package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Where the right palm is, seen from the eyes: metres to the [right], [down] and [ahead], and which way the object
 * points in degrees: [yaw] to the left, [pitch] up, [roll] leaning left.
 */
data class HoldSpot(
    val right: Float,
    val down: Float,
    val ahead: Float,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val roll: Float = 0f,
) {
    val position: Vector3f get() = Vector3f(-right, -down, ahead)

    val rotation: Quaternionf
        get() = Quaternionf().rotationY(radians(yaw)).rotateX(radians(-pitch)).rotateZ(radians(-roll))

    fun toward(other: HoldSpot, t: Float): HoldSpot = HoldSpot(
        mix(right, other.right, t), mix(down, other.down, t), mix(ahead, other.ahead, t),
        mix(yaw, other.yaw, t), mix(pitch, other.pitch, t), mix(roll, other.roll, t),
    )

    operator fun plus(other: HoldSpot): HoldSpot = HoldSpot(
        right + other.right, down + other.down, ahead + other.ahead,
        yaw + other.yaw, pitch + other.pitch, roll + other.roll,
    )

    operator fun times(amount: Float): HoldSpot = REST.toward(this, amount)

    companion object {
        /** No offset at all. */
        val REST = HoldSpot(0f, 0f, 0f)

        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

        private fun radians(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
    }
}

/**
 * How one sort of weapon is carried: [ready] at the hip, in view of a first-person camera; [lowered] by a character
 * seen from outside while nothing happens. Aiming brings the sight [sightAhead] metres in front of the eye.
 */
data class HoldStyle(
    val ready: HoldSpot,
    val lowered: HoldSpot,
    val sightAhead: Float,
    /** Degrees the chest turns side-on. */
    val blade: Float,
    /** Added while reloading. */
    val reload: HoldSpot,
    val twoHanded: Boolean = true,
    val mainShape: HandShape = HandShape.TRIGGER,
    val supportShape: HandShape = HandShape.GRIP,
    val thrown: Boolean = false,
    val grips: HeldGrips = HeldGrips(),
) {
    companion object {
        private val LONG_GUN = HoldStyle(
            ready = HoldSpot(0.13f, 0.17f, 0.17f, yaw = 4f, pitch = 1f),
            lowered = HoldSpot(0.1f, 0.42f, 0.16f, yaw = 40f, pitch = -32f, roll = 10f),
            sightAhead = 0.3f,
            blade = 28f,
            reload = HoldSpot(-0.02f, -0.02f, 0.02f, yaw = 10f, pitch = 14f, roll = 22f),
            supportShape = HandShape.CUP,
        )

        private val PISTOL = HoldStyle(
            ready = HoldSpot(0.1f, 0.16f, 0.37f, yaw = 3f),
            lowered = HoldSpot(0.04f, 0.47f, 0.24f, yaw = 8f, pitch = -48f),
            sightAhead = 0.4f,
            blade = 0f,
            reload = HoldSpot(-0.02f, -0.03f, -0.06f, yaw = 8f, pitch = 22f, roll = 14f),
        )

        private val THROWN = HoldStyle(
            ready = HoldSpot(0.17f, 0.17f, 0.33f, pitch = 45f),
            lowered = HoldSpot(0.22f, 0.4f, 0.18f, pitch = 15f),
            sightAhead = 0.33f,
            blade = 0f,
            reload = HoldSpot.REST,
            twoHanded = false,
            mainShape = HandShape.GRIP,
            thrown = true,
        )

        /** Empty hands up in guard, for a first-person view; seen from outside the animation's own arms show. */
        val UNARMED = HoldStyle(
            ready = HoldSpot(0.15f, 0.15f, 0.34f, yaw = 12f, pitch = 48f),
            lowered = HoldSpot(0.15f, 0.15f, 0.34f, yaw = 12f, pitch = 48f),
            sightAhead = 0.33f,
            blade = 0f,
            reload = HoldSpot.REST,
            mainShape = HandShape.FIST,
            supportShape = HandShape.FIST,
        )

        fun of(weapon: WeaponClass): HoldStyle = when (weapon) {
            WeaponClass.PISTOL -> PISTOL
            WeaponClass.SMG -> LONG_GUN.copy(
                ready = HoldSpot(0.12f, 0.17f, 0.24f, yaw = 4f, pitch = 1f), blade = 15f,
            )
            WeaponClass.RIFLE -> LONG_GUN
            WeaponClass.SHOTGUN -> LONG_GUN.copy(ready = HoldSpot(0.14f, 0.2f, 0.18f, yaw = 5f, pitch = 3f))
            WeaponClass.SNIPER -> LONG_GUN.copy(ready = HoldSpot(0.12f, 0.19f, 0.15f, yaw = 7f, pitch = 4f, roll = 6f))
            WeaponClass.LAUNCHER -> LONG_GUN.copy(
                ready = HoldSpot(0.17f, 0.23f, 0.24f, yaw = 5f, pitch = 3f),
                lowered = HoldSpot(0.15f, 0.47f, 0.2f, yaw = 28f, pitch = -22f), blade = 18f,
            )
            WeaponClass.THROWN -> THROWN
        }
    }
}
