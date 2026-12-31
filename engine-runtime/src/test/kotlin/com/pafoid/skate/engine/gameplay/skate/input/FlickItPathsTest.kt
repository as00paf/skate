package com.pafoid.skate.engine.gameplay.skate.input

import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The path a thumb takes for each trick, clean and sloppy, slow and fast, at several frame rates, by a regular and a
 * goofy rider: it is that trick and no other one. A path is a function of its progress 0..1, for a regular rider.
 */
class FlickItPathsTest {
    private val scheme = ControlSchemes.FLICK_IT

    private class Path(val trick: TrickType, val name: String, val seconds: List<Float>, val at: (Float) -> Vector2f)

    private fun rim(fromDeg: Float, toDeg: Float, radius: Float = 1f) = { p: Float ->
        val a = (fromDeg + (toDeg - fromDeg) * p) / 180f * PI.toFloat()
        Vector2f(cos(a), sin(a)).mul(radius)
    }

    /** From straight back to [toDeg] on the rim, [bow] to the right of the straight line half way. */
    private fun line(toDeg: Float, bow: Float = 0f) = { p: Float ->
        Vector2f(0f, -1f).lerp(rim(toDeg, toDeg)(0f), p).add(bow * sin(p * PI.toFloat()), 0f)
    }

    private val quarter = listOf(0.08f, 0.15f, 0.25f, 0.4f)
    private val flick = listOf(0.04f, 0.08f, 0.15f, 0.25f, 0.4f)
    private val half = listOf(0.15f, 0.3f, 0.6f)

    private val rightHand = listOf(
        Path(TrickType.OLLIE, "straight", flick, line(90f)),
        Path(TrickType.OLLIE, "bowed", flick, line(85f, bow = 0.25f)),
        Path(TrickType.OLLIE, "tilted", flick, line(75f)),
        Path(TrickType.KICKFLIP, "straight", flick, line(45f)),
        Path(TrickType.KICKFLIP, "steep", flick, line(60f)),
        Path(TrickType.KICKFLIP, "flat", flick, line(32f)),
        Path(TrickType.KICKFLIP, "bowed out", flick, line(45f, bow = 0.2f)),
        Path(TrickType.KICKFLIP, "bowed in", flick, line(45f, bow = -0.3f)),
        Path(TrickType.SHOVE_IT, "quarter", quarter, rim(-90f, 0f)),
        Path(TrickType.SHOVE_IT, "short", quarter, rim(-90f, -20f)),
        Path(TrickType.SHOVE_IT, "too far", quarter, rim(-90f, 60f)),
        Path(TrickType.SHOVE_IT, "off the rim", quarter, rim(-90f, 0f, radius = 0.85f)),
        Path(TrickType.THREE_SIXTY_SHOVE_IT, "half", half, rim(-180f, 0f)),
        Path(TrickType.THREE_SIXTY_SHOVE_IT, "too far", half, rim(-190f, 30f)),
    )

    private val mirrored = mapOf(
        TrickType.OLLIE to TrickType.OLLIE,
        TrickType.KICKFLIP to TrickType.HEELFLIP,
        TrickType.SHOVE_IT to TrickType.FRONTSIDE_SHOVE_IT,
        TrickType.THREE_SIXTY_SHOVE_IT to TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT,
    )

    private val paths = rightHand + rightHand.map { p ->
        Path(mirrored.getValue(p.trick), p.name, p.seconds) { t -> p.at(t).mul(-1f, 1f) }
    }

    /** Pulls to the path's start, waits, follows it, waits and lets go. */
    private fun play(path: Path, seconds: Float, fps: Int, goofy: Boolean): List<SkateTrickInput.Frame> {
        val input = SkateTrickInput()
        val start = path.at(0f)
        val end = path.at(1f)
        fun part(from: Float, length: Float, t: Float) = ((t - from) / length).coerceIn(0f, 1f)
        val total = PULL + WAIT + seconds + WAIT + PULL
        return (0..(total * fps).toInt()).map { frame ->
            val t = frame / fps.toFloat()
            val stick = when {
                t < PULL + WAIT -> Vector2f(start).mul(part(0f, PULL, t))
                t < PULL + WAIT + seconds -> path.at(part(PULL + WAIT, seconds, t))
                else -> Vector2f(end).mul(1f - part(PULL + WAIT + seconds + WAIT, PULL, t))
            }
            val actions = FakeActions.sticks(if (goofy) -stick.x else stick.x, stick.y)
            input.update(actions, Vector2f(), scheme, 1f / fps, goofy)
        }
    }

    private fun misread(path: Path, seconds: Float, fps: Int, goofy: Boolean): String? {
        val tricks = play(path, seconds, fps, goofy).mapNotNull { it.trick }
        if (tricks == listOf(path.trick)) return null
        return "${path.trick} ${path.name} in $seconds s at $fps fps, goofy $goofy: $tricks"
    }

    @Test
    fun everyPath_IsItsOwnTrick_SlowAndFast_RegularAndGoofy() {
        val riders = listOf(30, 60, 144).flatMap { fps -> listOf(fps to false, fps to true) }
        val wrong = paths.flatMap { path ->
            path.seconds.flatMap { seconds -> riders.mapNotNull { (fps, goofy) -> misread(path, seconds, fps, goofy) } }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test
    fun lettingGo_PullingSlowlyOut_OrStartingAtTheTop_IsNoTrick() {
        val back = rim(-90f, -90f)(0f)
        val none = listOf(
            Path(TrickType.OLLIE, "let go", listOf(0.05f, 0.3f)) { p -> Vector2f(back).mul(1f - p) },
            Path(TrickType.OLLIE, "slow", listOf(2.5f), line(90f)),
            Path(TrickType.OLLIE, "never back", listOf(0.1f)) { p -> Vector2f(0f, p) },
            Path(TrickType.OLLIE, "side to side", listOf(0.1f)) { p -> Vector2f(2f * p - 1f, 0f) },
        )
        for (path in none) for (seconds in path.seconds) {
            assertEquals(emptyList<TrickType>(), play(path, seconds, 60, false).mapNotNull { it.trick }, path.name)
        }
    }

    @Test
    fun aNormalThumbFlick_PopsCloseToFull_ASlowOneLower() {
        fun pop(path: Path, seconds: Float, fps: Int) =
            play(path, seconds, fps, goofy = false).single { it.trick != null }.popStrength
        for (path in paths) for (fps in listOf(30, 60, 144)) {
            val label = "${path.trick} ${path.name} at $fps fps"
            val turns = if (path.seconds == half) 2 else 1
            assertTrue(pop(path, 0.13f * turns, fps) >= 0.95f, "$label: ${pop(path, 0.13f * turns, fps)}")
            if (turns == 1 && path.name != "short") {
                assertTrue(pop(path, 0.45f, fps) in 0.75f..0.85f, "$label slow: ${pop(path, 0.45f, fps)}")
            }
        }
    }

    @Test
    fun pullingBack_CrouchesUntilTheFlick() {
        val frames = play(paths.first(), 0.1f, 60, goofy = false)
        val pop = frames.indexOfFirst { it.trick != null }
        assertEquals(1f, frames[((PULL + WAIT) * 60).toInt() - 1].crouch)
        assertEquals(0f, frames[pop].crouch)
        assertTrue(frames.drop(pop).all { it.crouch == 0f })
    }

    private companion object {
        const val PULL = 0.08f
        const val WAIT = 0.2f
    }
}
