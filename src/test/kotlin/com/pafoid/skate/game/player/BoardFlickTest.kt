package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.Flick
import com.pafoid.skate.engine.gameplay.ik.DeckFeet
import com.pafoid.skate.game.input.FakeActions
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** GPL-46: the board's pop and trick flick, their tuning, and how the mount and the feet take them. */
class BoardFlickTest {

    private val dt = 1f / 60f

    private fun input(jump: Boolean = false, grounded: Boolean = true) =
        CharacterInput(actions = FakeActions.skate(ollie = jump), grounded = grounded, horizontalSpeed = 3f)

    private fun rider(config: SkateControllerConfig = SkateControllerConfig()) =
        SkateCharacter.standalone(config).also { it.mounted = true }

    /** Pops, then flies [frames] frames; returns the highest board lift and pitch (degrees) seen. */
    private fun SkateCharacter.popAndFly(frames: Int): Pair<Float, Float> {
        update(input(jump = true), dt)
        var lift = 0f
        var pitch = 0f
        repeat(frames) {
            update(input(grounded = false), dt)
            lift = maxOf(lift, rider.mountFlickOffset.y)
            val nose = rider.mountFlickRotation.transform(Vector3f(0f, 0f, 1f))
            pitch = maxOf(pitch, Math.toDegrees(Math.asin(nose.y.toDouble())).toFloat())
        }
        return lift to pitch
    }

    @Test
    fun Pop_LiftsAndTipsTheBoardThenSettles() {
        val tricks = TrickTuning()
        val r = rider()
        val (lift, pitch) = r.popAndFly(frames = 12)
        assertEquals(tricks.popFlick.lift, lift, 0.01f, "the board rises to the pop's lift")
        assertEquals(tricks.popFlick.pitchDeg, pitch, 1f, "the nose comes up")

        repeat(30) { r.update(input(grounded = false), dt) }
        assertEquals(0f, r.rider.mountFlickOffset.length(), 1e-4f, "after the flick the board is back under the feet")
    }

    @Test
    fun Pop_StrengthAndTimingComeFromTheTuning() {
        val strong = SkateControllerConfig(tricks = TrickTuning(popFlick = TrickTuning.DEFAULT_POP_FLICK.copy(strength = 2f)))
        val (lift, _) = rider(strong).popAndFly(frames = 12)
        assertEquals(2f * TrickTuning.DEFAULT_POP_FLICK.lift, lift, 0.02f)

        val off = SkateControllerConfig(tricks = TrickTuning(popFlick = TrickTuning.DEFAULT_POP_FLICK.copy(strength = 0f)))
        val (noLift, noPitch) = rider(off).popAndFly(frames = 12)
        assertEquals(0f, noLift, 1e-6f, "strength 0 turns the flick off")
        assertEquals(0f, noPitch, 1e-6f)

        // A slower flick peaks later: after 3 frames it is still rising where the default one is already high.
        val slow = SkateControllerConfig(tricks = TrickTuning(popFlick = TrickTuning.DEFAULT_POP_FLICK.copy(durationSec = 1f)))
        val (slowLift, _) = rider(slow).popAndFly(frames = 3)
        val (fastLift, _) = rider().popAndFly(frames = 3)
        assertTrue(slowLift < fastLift, "slow $slowLift, default $fastLift")
    }

    @Test
    fun Trick_FlickLiftsTheBoardAndSnapsTheSpin() {
        val r = rider()
        r.skate.state = SkateState.AIR
        r.skate.trick = TrickType.KICKFLIP
        val tricks = r.skate.tricks
        r.skate.trickTime = tricks.flipSec * tricks.trickFlick.peak

        val offset = Vector3f()
        r.boardFlick(offset, Quaternionf())
        assertEquals(tricks.trickFlick.lift, offset.y, 1e-4f, "at its peak the board is lifted by the trick flick")

        // The flip turns faster than evenly at first: past a quarter turn a quarter of the way in.
        r.skate.trickTime = tricks.flipSec * 0.25f
        val side = r.mountSpin!!.transform(Vector3f(1f, 0f, 0f))
        val rolled = Math.toDegrees(Math.atan2(abs(side.y).toDouble(), side.x.toDouble())).toFloat()
        assertEquals(360f * Flick.timing(tricks.trickFlick.snap, 0.25f), rolled, 0.5f)
        assertTrue(rolled > 90f)

        // An ollie has no trick flick, and the full flip ends level.
        r.skate.trick = TrickType.OLLIE
        r.boardFlick(offset, Quaternionf())
        assertEquals(0f, offset.length(), 1e-6f)
        r.skate.trick = TrickType.KICKFLIP
        r.skate.trickTime = tricks.flipSec
        assertEquals(1f, abs(r.mountSpin!!.w), 1e-4f)
    }

    @Test
    fun Flick_IsClearedOffTheBoardAndOnRespawn() {
        val r = rider()
        r.popAndFly(frames = 5)
        assertTrue(r.rider.mountFlickOffset.y > 0f)
        r.respawn()
        assertEquals(0f, r.rider.mountFlickOffset.length())
        r.popAndFly(frames = 5)
        r.mounted = false
        r.update(input(grounded = true), dt)
        assertEquals(0f, r.rider.mountFlickOffset.length(), "walking: no board flick")
    }

    @Test
    fun Tuning_IsSavedWithTheSkaterAndCopiedNotShared() {
        SkateGameplay.register()
        val c = SkateStateComponent(tricks = TrickTuning(popFlick = TrickTuning.DEFAULT_POP_FLICK.copy(lift = 0.3f, durationSec = 0.5f)))
        val json = Serializer().json
        val back = json.decodeFromString(Component.serializer(), json.encodeToString(Component.serializer(), c)) as SkateStateComponent
        assertEquals(0.3f, back.tricks.popFlick.lift)
        assertEquals(0.5f, back.tricks.popFlick.durationSec)
        assertEquals(TrickTuning.DEFAULT_TRICK_FLICK, back.tricks.trickFlick)

        val config = SkateControllerConfig()
        val component = SkateStateComponent.of(config)
        component.tricks.popFlick.strength = 3f
        assertEquals(1f, config.tricks.popFlick.strength, "editing the component leaves the preset alone")
        assertNotSame(component.tricks.trickFlick, component.toConfig().tricks.trickFlick)
    }

    @Test
    fun MountFollow_PutsTheFlickUnderTheSpinAndTheFeetFollowOnlyTheFlick() {
        val rider = Transform(Vector3f(0f, 1f, 0f), Vector3f(1f), Vector3f(0f, 90f, 0f))
        val board = Transform()
        val lift = Vector3f(0f, 0.2f, 0.1f)
        val tilt = Quaternionf().rotationX(Math.toRadians(-20.0).toFloat())
        val spin = Quaternionf().rotationZ(1f)
        MountFollowSystem().follow(rider, board, Vector3f(), spin, lift, tilt)

        // The lift is in the heading frame: forward (+Z) of a rider facing +X is +X.
        assertEquals(0.1f, board.translation.x, 1e-4f)
        assertEquals(1.2f, board.translation.y, 1e-4f)

        val matrix = Matrix4f().translate(board.translation).rotateXYZ(
            Math.toRadians(board.rotation.x.toDouble()).toFloat(),
            Math.toRadians(board.rotation.y.toDouble()).toFloat(),
            Math.toRadians(board.rotation.z.toDouble()).toFloat(),
        )
        val feet = DeckFeet.frame(matrix, spin, followSpin = false)
        val expected = Quaternionf().rotationY(Math.toRadians(90.0).toFloat()).mul(tilt)
        assertTrue(abs(feet.dot(expected)) > 0.9999f, "the feet tip with the pop but not with the flip: $feet vs $expected")
    }
}
