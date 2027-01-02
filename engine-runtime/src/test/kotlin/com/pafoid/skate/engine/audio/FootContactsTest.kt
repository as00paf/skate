package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.animation.PoseFade
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.gameplay.gait.FootContacts
import com.pafoid.skate.engine.gameplay.gait.StepIn
import com.pafoid.skate.engine.gameplay.gait.StrideFit
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.Sole
import com.pafoid.skate.engine.gameplay.ik.SolePoint
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs

class FootContactsTest {
    private val config = SurfaceAudioConfig()

    private fun rig(model: String): Skeleton {
        val vao = mockk<VAOLoader>()
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
        val path = if (model == "james") EngineDefaults.Models.JAMES else EngineDefaults.Models.JIMBO
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(AssetPaths().localPath(path)).skeleton.orFail()
    }

    private fun clip(name: String): Animation {
        val path = if (name == "walking") EngineDefaults.Animations.WALKING else EngineDefaults.Animations.RUNNING
        return AnimationLoader().loadAnimations(AssetPaths().localPath(path)).first()
    }

    private fun poseAt(clip: Animation, skeleton: Skeleton, seconds: Float): Array<Matrix4f> {
        clip.update(seconds % clip.duration, skeleton)
        return Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it].orFail().localTransform) }
    }

    /** The frames in which a step sounds. */
    private fun sounds(skeleton: Skeleton, speed: Float, pose: (Int) -> Array<Matrix4f>): List<Int> {
        val contacts = FootContacts.of(skeleton).orFail()
        val cadence = FootstepCadence()
        val velocity = Vector3f(0f, 0f, speed)
        return (1..FRAMES).filter { frame ->
            val footDown = contacts.update(pose(frame), Vector3f(0f, 0f, 1f), DT, frame * DT)
            val standing = FootstepCadence.Footing.STANDING
            cadence.update(DT, standing, velocity, config, footDown) == SurfaceSoundKind.FOOTSTEP
        }
    }

    /** The frames in which a sole reaches the ground. */
    private fun landings(skeleton: Skeleton, pose: (Int) -> Array<Matrix4f>): List<Int> =
        LegIk.humanoid().flatMap { leg ->
            val sole = Sole(skeleton, FootIkLegs.resolve(leg, skeleton).orFail())
            val points = List(sole.count) { SolePoint() }
            var lifted = false
            (1..FRAMES).filter { frame ->
                sole.place(IkPass.parentsOf(skeleton), pose(frame), Matrix4f(), points)
                val height = points.minOf { it.at.y }
                val lands = lifted && height < ON_GROUND
                lifted = !lands && (lifted || height > OFF_GROUND)
                lands
            }
        }.sorted()

    @ParameterizedTest
    @CsvSource(
        "jimbo, walking, 2.5", "james, walking, 2.5", "jimbo, walking, 1.2",
        "jimbo, running, 8", "james, running, 8", "jimbo, running, 5.5",
    )
    fun EachStep_SoundsOnce_WhenTheFootComesDown(model: String, name: String, speed: Float) {
        val skeleton = rig(model)
        val clip = StrideFit.of(clip(name), skeleton, speed).orFail().clip
        val pose = { frame: Int -> poseAt(clip, skeleton, frame * DT) }
        val landings = landings(skeleton, pose).filter { it > STARTING }
        assertTrue(landings.size >= 2 * (SECONDS / clip.duration).toInt() - 2, "$landings")
        assertHeard(landings, sounds(skeleton, speed, pose).filter { it > STARTING })
    }

    @Test
    fun FadeFromIdleIntoTheWalk_SoundsWhenTheFirstFootLands() {
        val skeleton = rig("jimbo")
        val walk = StrideFit.of(clip("walking"), skeleton, WALK).orFail().clip
        val idle = AnimationLoader().loadAnimations(AssetPaths().localPath(EngineDefaults.Animations.IDLE_0)).first()
        val pose = { frame: Int ->
            val share = ((frame - STARTING) / FADE).coerceIn(0f, 1f)
            val from = poseAt(idle, skeleton, frame * DT)
            val to = poseAt(walk, skeleton, (frame - STARTING).coerceAtLeast(0) * DT)
            Array(from.size) { from[it].lerp(to[it], share) }
        }
        assertHeard(landings(skeleton, pose), sounds(skeleton, WALK, pose))
    }

    @ParameterizedTest
    @CsvSource("100", "106", "112", "118", "124")
    fun WalkIntoARunThatStartsInItsMiddle_SoundsEachStepOnce(change: Int) {
        val skeleton = rig("jimbo")
        val walk = StrideFit.of(clip("walking"), skeleton, WALK).orFail().clip
        val run = StrideFit.of(clip("running"), skeleton, RUN).orFail().clip
        val fade = PoseFade(skeleton.boneCount)
        val start = StepIn.of(run, skeleton).orFail()
        var begin = 0f
        val poses = (0..FRAMES).map { frame ->
            if (frame == change) {
                begin = start.timeFor(fade.movement.orFail(), 1f, BLEND)
                fade.start()
            }
            val since = (frame - change) * DT
            val walks = frame < change
            val clip = if (walks) walk else run
            val left = if (walks) 0f else maxOf(BLEND - since, 0f)
            val pose = poseAt(clip, skeleton, if (walks) frame * DT else begin + since)
            pose.also { fade.show(it, clip, DT, left) }
        }
        assertTrue(begin > 0f, "starts in the middle")
        val sounds = sounds(skeleton, RUN, poses::get)
        val closest = sounds.zipWithNext { a, b -> b - a }.min()
        assertTrue(closest * DT >= run.duration / 4f, "half a step of the run apart at least: $sounds")
        val faded = change + 2 * (BLEND / DT).toInt()
        assertHeard(landings(skeleton, poses::get).filter { it > faded }, sounds.filter { it > faded })
    }

    private fun assertHeard(landings: List<Int>, sounds: List<Int>) {
        assertEquals(landings.size, sounds.size, "landings $landings, sounds $sounds")
        assertTrue(landings.zip(sounds).all { (foot, sound) -> abs(foot - sound) <= 2 }, "$landings, $sounds")
    }

    @ParameterizedTest
    @CsvSource("walking, 1.5", "running, 3.9")
    fun ClipThatIsNotFitted_SoundsOncePerStep(name: String, speed: Float) {
        val clip = clip(name)
        val skeleton = rig("jimbo")
        val steps = 2 * SECONDS / clip.duration
        assertEquals(steps, sounds(skeleton, speed) { poseAt(clip, skeleton, it * DT) }.size.toFloat(), 1.5f)
    }

    @ParameterizedTest
    @CsvSource("walking, 2.5", "running, 8")
    fun CharacterOffScreen_StepsAsOftenAsItsClip(name: String, speed: Float) {
        val skeleton = rig("jimbo")
        val fit = StrideFit.of(clip(name), skeleton, speed).orFail()
        val sounds = sounds(skeleton, speed) { poseAt(fit.clip, skeleton, it / OFF_SCREEN * OFF_SCREEN * DT) }
        assertEquals(fit.stepsPerSecond * SECONDS, sounds.size.toFloat(), 1.5f)
    }

    private companion object {
        const val DT = 1f / 60f
        const val RUN = 8f
        const val BLEND = 0.2f
        const val SECONDS = 5f
        const val FRAMES = 300
        const val STARTING = 20
        const val WALK = 2.5f

        /** Frames. */
        const val FADE = 12f
        const val ON_GROUND = 0.015f
        const val OFF_GROUND = 0.03f

        /** Frames between two poses. */
        const val OFF_SCREEN = 15
    }
}
