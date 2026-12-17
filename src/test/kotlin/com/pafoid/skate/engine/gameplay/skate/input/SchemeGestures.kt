package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.Keys
import org.joml.Vector2f
import kotlin.math.cos
import kotlin.math.sin
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

typealias Step = MainSceneInputRig.Controls.() -> Unit

/** The physical input of every action of each control scheme, as docs/controls.md documents it. */
class SchemeGestures(private val device: InputScheme, private val scheme: ControlScheme) {
    private val pad get() = device == InputScheme.GAMEPAD
    private val kb get() = !pad

    private fun sticks(right: Vector2f = Vector2f(), left: Vector2f = Vector2f(), extra: Step = {}): Step = {
        if (pad) { this.right.set(right); this.left.set(left) } else {
            if (left.x < -KEY_THRESHOLD) keys += Keys.A
            if (left.x > KEY_THRESHOLD) keys += Keys.D
            if (left.y > KEY_THRESHOLD) keys += Keys.W
            if (left.y < -KEY_THRESHOLD) keys += Keys.S
        }
        extra()
    }

    private fun hold(n: Int, step: Step) = List(n) { step }

    val walk: Step = sticks(left = Vector2f(0f, 0.5f).let { if (kb) Vector2f(0f, 1f) else it })
    val sprint: Step = { walk(); if (pad) leftTrigger = 1f else keys += Keys.LEFT_SHIFT; if (pad) left.set(0f, 1f) }
    val jump: Step = { if (pad) buttons += Pad.BUTTON_A else keys += Keys.SPACE }
    val mount: Step = { if (pad) buttons += Pad.BUTTON_Y else keys += Keys.E }

    private val stickPushBrake get() = pad && scheme.stickPushBrake

    val push: Step = when {
        kb -> { { keys += Keys.W } }
        scheme.stickPushBrake -> sticks(left = Vector2f(0f, 1f))
        else -> { { buttons += Pad.BUTTON_A } }
    }

    val brake: Step = when {
        kb -> { { keys += Keys.S } }
        scheme.stickPushBrake -> sticks(left = Vector2f(0f, -1f))
        else -> { { buttons += Pad.BUTTON_B } }
    }

    /** Null where the stick does push (or on the keyboard, where W is the push). */
    val stickForwardWithoutPush: Step? = if (pad && !stickPushBrake) sticks(left = Vector2f(0f, 1f)) else null

    /** Flick-it on the pad: the right stick half pulled back, held. */
    val manual: Step = when {
        kb -> { { keys += Keys.LEFT_CONTROL } }
        scheme.style == TrickStyle.FLICK_IT -> sticks(Vector2f(0f, -0.5f))
        else -> { { buttons += Pad.BUTTON_LB } }
    }

    /** +1 right, -1 left. */
    fun steer(dir: Float): Step = when {
        kb -> { { keys += if (dir > 0) Keys.D else Keys.A } }
        scheme.style == TrickStyle.FEET -> { { if (dir > 0) rightTrigger = 1f else leftTrigger = 1f } }
        else -> sticks(left = Vector2f(dir, 0f))
    }

    private fun arc(fromDeg: Float, toDeg: Float, n: Int) = List(n) { i ->
        val a = Math.toRadians((fromDeg + (toDeg - fromDeg) * i / (n - 1f)).toDouble())
        Vector2f(cos(a).toFloat(), sin(a).toFloat())
    }

    private val ollieButton: Step = { if (pad) buttons += Pad.BUTTON_A else keys += Keys.SPACE }

    /** Press, then release: the ollie pops on the release. */
    private val ollieTap: List<Step> = listOf(ollieButton, {}, {})

    /** The flip button with a direction, once airborne. */
    private fun airFlip(x: Float, y: Float): Step = {
        if (pad) { left.set(x, y); buttons += Pad.BUTTON_X } else {
            keys += 'J'.code
            if (x < 0f) keys += Keys.A
            if (x > 0f) keys += Keys.D
            if (y < 0f) keys += Keys.S
            if (y > 0f) keys += Keys.W
        }
    }

    private fun buttonTrick(trick: TrickType): List<Step> = when (trick) {
        TrickType.OLLIE -> ollieTap
        TrickType.KICKFLIP -> ollieTap + airFlip(-1f, 0f)
        TrickType.HEELFLIP -> ollieTap + airFlip(1f, 0f)
        TrickType.SHOVE_IT -> ollieTap + airFlip(0f, -1f)
        TrickType.THREE_SIXTY_SHOVE_IT -> ollieTap + airFlip(0f, 1f)
    }

    fun trick(trick: TrickType): List<Step> = if (kb) buttonTrick(trick) else when (scheme.style) {
        TrickStyle.FLICK_IT -> {
            val back = hold(6, sticks(Vector2f(0f, -1f)))
            when (trick) {
                TrickType.OLLIE -> back + sticks() + hold(3, sticks(Vector2f(0f, 1f)))
                TrickType.KICKFLIP -> back + hold(3, sticks(Vector2f(-0.75f, 0.75f)))
                TrickType.HEELFLIP -> back + hold(3, sticks(Vector2f(0.75f, 0.75f)))
                TrickType.SHOVE_IT -> back + arc(-90f, -270f, 10).map { sticks(it) } + hold(12, sticks(Vector2f(0f, 1f)))
                TrickType.THREE_SIXTY_SHOVE_IT -> back + arc(-90f, -450f, 19).map { sticks(it) } + hold(12, sticks(Vector2f(0f, -1f)))
            }
        }
        TrickStyle.FEET -> {
            val pop = hold(3, sticks(Vector2f(0f, -1f)))
            fun front(x: Float, y: Float) = hold(3, sticks(Vector2f(0f, -1f), Vector2f(x, y)))
            when (trick) {
                TrickType.OLLIE -> pop + front(0f, 1f)
                TrickType.KICKFLIP -> pop + front(-0.75f, 0.75f)
                TrickType.HEELFLIP -> pop + front(0.75f, 0.75f)
                TrickType.SHOVE_IT -> arc(-90f, -270f, 10).map { sticks(it) } + hold(12, sticks(Vector2f(0f, 1f)))
                TrickType.THREE_SIXTY_SHOVE_IT -> arc(-90f, -450f, 19).map { sticks(it) } + hold(12, sticks(Vector2f(0f, -1f)))
            }
        }
        TrickStyle.BUTTONS -> buttonTrick(trick)
    }

    /** Null where the scheme has no ollie button on this device. */
    val quickOllie: List<Step>? = if (kb || scheme.style == TrickStyle.BUTTONS) ollieTap else null

    private companion object {
        const val KEY_THRESHOLD = 0.4f
    }
}
