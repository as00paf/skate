package com.pafoid.skate.engine.gameplay.skate.net
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.skate.player.PushClip
import com.pafoid.skate.engine.gameplay.skate.player.PushTuning
import com.pafoid.skate.engine.gameplay.skate.player.RideTuning
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.pushed
import com.pafoid.skate.engine.gameplay.skate.player.rolled
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.PredictionStep
import com.pafoid.skate.engine.net.Quantize
import com.pafoid.skate.engine.net.TransformReplicator
import com.pafoid.skate.engine.requireComponent

/** On the wire: `steer:i8 buttons:u8`. */
data class SkaterNetInput(
    /** -1 (left) .. 1 (right). */
    val steer: Float = 0f,
    val push: Boolean = false,
    val brake: Boolean = false,
    val ollie: Boolean = false,
    /** With the front foot; read when a push begins. */
    val mongo: Boolean = false,
) {
    fun encode(): ByteArray {
        val buttons = (if (push) PUSH else 0) or (if (brake) BRAKE else 0) or (if (ollie) OLLIE else 0) or
            (if (mongo) MONGO else 0)
        return byteArrayOf(Math.round(steer.coerceIn(-1f, 1f) * STEER_SCALE).toByte(), buttons.toByte())
    }

    companion object {
        const val PUSH = 1
        const val BRAKE = 2
        const val OLLIE = 4
        const val MONGO = 8
        private const val STEER_SCALE = 127f

        /** A short or empty payload is harmless. */
        fun decode(payload: ByteArray): SkaterNetInput {
            val buttons = payload.getOrElse(1) { 0 }.toInt()
            return SkaterNetInput(
                steer = payload.getOrElse(0) { 0 } / STEER_SCALE,
                push = buttons and PUSH != 0, brake = buttons and BRAKE != 0, ollie = buttons and OLLIE != 0,
                mongo = buttons and MONGO != 0,
            )
        }
    }
}

/**
 * No Bullet: it reads and writes only replicated state and quantizes every value it writes, so the server and a
 * client replaying snapshots compute bit-identical states. Trigonometry uses `StrictMath` for the same result on
 * every JVM. A push is timed by [PushTuning], as a server has no clips. Ground is flat; grinds, manuals and bails stay
 * local to `SkateStateSystem`.
 */
class SkaterPredictionStep(private val config: SkateControllerConfig = SkateControllerConfig()) : PredictionStep {

    /** Uses the skater's own components when it has them, else the config the model was made with. */
    override fun step(go: GameObject, input: ByteArray, dt: Float) {
        val transform = go.getComponent<Transform>() ?: return
        val values = go.getComponent<NetState>()?.values ?: return
        val cmd = SkaterNetInput.decode(input)
        val skate = go.getComponent<SkateStateComponent>()
        val tuning = skate?.prediction ?: config.prediction
        val ride = skate?.ride ?: config.ride
        val push = skate?.push ?: config.push
        val air = skate?.air ?: config.air
        val pos = transform.translation

        var speed = values[SPEED] / SPEED_SCALE
        var verticalSpeed = values[VERTICAL_SPEED] / SPEED_SCALE
        var state = SkateState.entries.getOrElse(values[STATE]) { SkateState.IDLE }
        var airTicks = values[AIR_TICKS]
        val ollieWasHeld = values[BUTTONS] and SkaterNetInput.OLLIE != 0
        val grounded = state != SkateState.AIR

        val turnRate = if (grounded) MotionMath.lerpClamped(speed, ride.slowSpeed, ride.fastSpeed, ride.turnRateSlow, ride.turnRateFast)
            else air.airTurnRate
        val yaw = Math.toRadians(heading(transform).toDouble()) - cmd.steer * turnRate * dt

        if (grounded && cmd.ollie && !ollieWasHeld) {
            verticalSpeed = air.ollieImpulse / tuning.mass
            state = SkateState.AIR
            airTicks = 0
            values[PUSH_TICKS] = 0
        } else if (grounded) {
            val pushing = pushing(cmd, values, push, dt)
            speed = when {
                pushing -> pushOn(ride.rolled(speed, dt), cmd, values, push, dt)
                cmd.brake -> MotionMath.approach(speed, 0f, ride.brakeDecel * dt)
                else -> ride.rolled(speed, dt)
            }
            state = groundState(speed, pushing, push, ride)
        } else {
            verticalSpeed -= tuning.gravity * dt
            airTicks++
        }

        var x = pos.x + (StrictMath.sin(yaw) * speed * dt).toFloat()
        var y = pos.y + verticalSpeed * dt
        var z = pos.z + (StrictMath.cos(yaw) * speed * dt).toFloat()
        if (state == SkateState.AIR && y <= tuning.groundY && verticalSpeed <= 0f) {
            y = tuning.groundY
            verticalSpeed = 0f
            state = groundState(speed, cmd.push, push, ride)
        }
        if (state != SkateState.AIR) y = tuning.groundY

        pos.set(onGrid(x), onGrid(y), onGrid(z))
        transform.setEulerDegrees(0f, onRotationGrid(wrapDegrees(Math.toDegrees(yaw))), 0f)
        values[SPEED] = Quantize.toInt(speed, SPEED_SCALE)
        values[VERTICAL_SPEED] = Quantize.toInt(verticalSpeed, SPEED_SCALE)
        values[STATE] = state.ordinal
        values[AIR_TICKS] = airTicks
        values[BUTTONS] = input.getOrElse(1) { 0 }.toInt() and 0xFF
    }

    /** A push once begun goes on to its toe-off, unless he brakes. */
    private fun pushing(cmd: SkaterNetInput, values: IntArray, push: PushTuning, dt: Float): Boolean {
        val toeOff = PushClip.of(push, 0f).toeOff
        val unfinished = values[STATE] == SkateState.PUSH.ordinal && values[PUSH_TICKS] * dt < toeOff
        return cmd.push || (unfinished && !cmd.brake)
    }

    private fun pushOn(speed: Float, cmd: SkaterNetInput, values: IntArray, push: PushTuning, dt: Float): Float {
        val ticks = if (values[STATE] == SkateState.PUSH.ordinal) values[PUSH_TICKS] else 0
        if (ticks == 0) values[PUSH_MONGO] = if (cmd.mongo) 1 else 0
        val clip = PushClip.of(push, 0f)
        values[PUSH_TICKS] = if ((ticks + 1) * dt < clip.duration) ticks + 1 else 0
        return push.pushed(speed, clip.share(ticks * dt, (ticks + 1) * dt), values[PUSH_MONGO] != 0)
    }

    private fun groundState(speed: Float, pushing: Boolean, push: PushTuning, ride: RideTuning) = when {
        pushing && speed < push.noGainSpeed -> SkateState.PUSH
        speed >= ride.idleSpeed -> SkateState.RIDE
        else -> SkateState.IDLE
    }

    /**
     * The yaw in degrees snapped to [YAW_SCALE]: the grid value the last step wrote comes back exactly after a
     * snapshot's quaternion, so server and replaying client start each step from the same bits.
     */
    private fun heading(transform: Transform): Float = onRotationGrid(transform.rotation.y)

    private fun onRotationGrid(degrees: Float) = Quantize.toFloat(Quantize.toInt(degrees, YAW_SCALE), YAW_SCALE)

    private fun onGrid(v: Float) = Quantize.toFloat(Quantize.toInt(v, TransformReplicator.POS_SCALE), TransformReplicator.POS_SCALE)

    private fun wrapDegrees(deg: Double): Float {
        val wrapped = deg % 360.0
        return (if (wrapped > 180.0) wrapped - 360.0 else if (wrapped <= -180.0) wrapped + 360.0 else wrapped).toFloat()
    }

    companion object {
        /**
         * [NetState] slots: speeds in 1/1024 m/s, state = [SkateState] ordinal, air time in ticks, last buttons, ticks
         * since the push began and 1 when it is with the front foot.
         */
        const val SPEED = 0
        const val VERTICAL_SPEED = 1
        const val STATE = 2
        const val AIR_TICKS = 3
        const val BUTTONS = 4
        const val PUSH_TICKS = 5
        const val PUSH_MONGO = 6
        const val SPEED_SCALE = 1024f

        /** The yaw grid, in 1/128 degree. */
        const val YAW_SCALE = 128f

        fun state(go: GameObject): SkateState = SkateState.entries[go.requireComponent<NetState>().values[STATE]]
        fun speed(go: GameObject): Float = go.requireComponent<NetState>().values[SPEED] / SPEED_SCALE
    }
}
