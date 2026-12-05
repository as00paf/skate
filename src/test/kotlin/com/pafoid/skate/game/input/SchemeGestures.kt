package com.pafoid.skate.game.input

import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad
import com.pafoid.skate.game.player.TrickType
import org.joml.Vector2f
import kotlin.math.cos
import kotlin.math.sin

typealias Step = MainSceneInputRig.Controls.() -> Unit

/**
 * GPL-47: the physical input of every action of each control scheme, on the keyboard or the gamepad, as
 * docs/controls.md documents it. Each step sets the controls of one frame of a [MainSceneInputRig].
 */
class SchemeGestures(private val device: InputScheme, private val scheme: ControlScheme) {
    private val pad get() = device == InputScheme.GAMEPAD
    private val kb get() = !pad

    /** The trick stick (right stick, IJKL) and the front foot / move stick (left stick, WASD) of one frame. */
    private fun sticks(right: Vector2f = Vector2f(), left: Vector2f = Vector2f(), extra: Step = {}): Step = {
        if (pad) { this.right.set(right); this.left.set(left) } else {
            if (right.x < -KEY_THRESHOLD) keys += 'J'.code
            if (right.x > KEY_THRESHOLD) keys += 'L'.code
            if (right.y > KEY_THRESHOLD) keys += 'I'.code
            if (right.y < -KEY_THRESHOLD) keys += 'K'.code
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

    /** Push held (the scheme's push button), going straight. */
    val push: Step = {
        if (scheme == ControlSchemes.SKATER_XL) { if (pad) buttons += Pad.BUTTON_A else keys += Keys.LEFT_SHIFT }
        else if (pad) leftTrigger = 1f else keys += Keys.LEFT_SHIFT
    }
    val manual: Step = { if (pad) buttons += Pad.BUTTON_LB else keys += Keys.LEFT_CONTROL }

    /** Push by holding the move / front-foot stick forward (W, left stick up): every scheme. */
    val stickPush: Step = sticks(left = Vector2f(0f, 1f))

    /** Brake: the move / front-foot stick held back (S, left stick down). */
    val brake: Step = sticks(left = Vector2f(0f, -1f))

    /** Steer to the right (+1) or left (-1) while rolling. */
    fun steer(dir: Float): Step = if (scheme.steerWithAction) {
        { if (pad) { if (dir > 0) rightTrigger = 1f else leftTrigger = 1f } else keys += if (dir > 0) 'O'.code else 'U'.code }
    } else sticks(left = Vector2f(dir, 0f))

    private fun arc(fromDeg: Float, toDeg: Float, n: Int) = List(n) { i ->
        val a = Math.toRadians((fromDeg + (toDeg - fromDeg) * i / (n - 1f)).toDouble())
        Vector2f(cos(a).toFloat(), sin(a).toFloat())
    }

    /** The frames that input [trick] the scheme's way, starting from the centre. */
    fun trick(trick: TrickType): List<Step> = when (scheme.style) {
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
        TrickStyle.BUTTONS -> {
            val ollie: Step = { if (pad) buttons += Pad.BUTTON_A else keys += Keys.SPACE }
            fun flip(x: Float, y: Float): Step = sticks(left = Vector2f(x, y)) { if (pad) buttons += Pad.BUTTON_X else keys += 'J'.code }
            when (trick) {
                TrickType.OLLIE -> listOf(ollie)
                TrickType.KICKFLIP -> listOf(ollie, sticks()) + flip(-1f, 0f)
                TrickType.HEELFLIP -> listOf(ollie, sticks()) + flip(1f, 0f)
                TrickType.SHOVE_IT -> listOf(ollie, sticks()) + flip(0f, -1f)
                TrickType.THREE_SIXTY_SHOVE_IT -> listOf(ollie, sticks()) + flip(0f, 1f)
            }
        }
    }

    /** The quick ollie button (Space / A), where the scheme has one. */
    val quickOllie: Step? = if (scheme.bindings[SkateActions.OLLIE] != null) {
        { if (pad) buttons += Pad.BUTTON_A else keys += Keys.SPACE }
    } else null

    private companion object {
        const val KEY_THRESHOLD = 0.4f
    }
}
