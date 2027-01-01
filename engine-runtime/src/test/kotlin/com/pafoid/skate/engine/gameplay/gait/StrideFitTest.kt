package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.hypot

class StrideFitTest {
    private fun rig(model: String): Skeleton {
        val vao = mockk<VAOLoader>()
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(AssetPaths().localPath(model)).skeleton.orFail()
    }

    private fun clip(path: String): Animation = AnimationLoader().loadAnimations(AssetPaths().localPath(path)).first()

    /** By frame: the sole points of both feet, without the way the body made. */
    private fun soles(clip: Animation, skeleton: Skeleton, frames: Int): List<List<List<Vector3f>>> {
        val legs = LegIk.humanoid().map { Sole(skeleton, FootIkLegs.resolve(it, skeleton).orFail()) }
        return (0 until frames).map { frame ->
            clip.update(frame / FPS, skeleton)
            val pose = Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it].orFail().localTransform) }
            legs.map { sole ->
                val points = List(sole.count) { SolePoint() }
                sole.place(IkPass.parentsOf(skeleton), pose, Matrix4f(), points)
                points.map { it.at }
            }
        }
    }

    private fun slides(soles: List<List<List<Vector3f>>>, speed: Float): List<Float> =
        soles.zipWithNext().flatMap { (before, after) ->
            before.zip(after).mapNotNull { (a, b) ->
                val low = a.indices.minBy { a[it].y + b[it].y }
                val moved = (b[low].z - a[low].z) * FPS + speed
                (hypot(moved, (b[low].x - a[low].x) * FPS) / speed).takeIf { maxOf(a[low].y, b[low].y) < ON_GROUND }
            }
        }

    @ParameterizedTest
    @CsvSource(
        "jimbo, walking, 2.5, 1.0", "james, walking, 2.5, 1.0", "jimbo, walking, 1.2, 1.0",
        "jimbo, running, 8, 0.35", "james, running, 8, 0.35", "jimbo, running, 5.5, 0.4",
    )
    fun PlantedFoot_StaysOnTheGround(model: String, name: String, speed: Float, planted: Float) {
        val skeleton = rig(if (model == "james") EngineDefaults.Models.JAMES else EngineDefaults.Models.JIMBO)
        val path = if (name == "walking") EngineDefaults.Animations.WALKING else EngineDefaults.Animations.RUNNING
        val fit = StrideFit.of(clip(path), skeleton, speed).orFail()
        val frames = (fit.clip.duration * FPS * CYCLES).toInt()
        val slides = slides(soles(fit.clip, skeleton, frames), speed)
        assertTrue(slides.size > planted * frames, "${slides.size} of $frames")
        assertTrue(slides.max() <= 0.15f, "slides by ${slides.max()} of the speed")
        assertEquals(speed, fit.stepsPerSecond * fit.stepLength, 1e-3f)
    }

    @Test
    fun ClipThatDoesNotStep_IsLeftAlone() {
        val skeleton = rig(EngineDefaults.Models.JIMBO)
        assertNull(StrideFit.of(clip(EngineDefaults.Animations.IDLE_0), skeleton, 2.5f))
        assertNull(StrideFit.of(Animation("stub", emptyList(), 1f, "stub.fbx"), skeleton, 2.5f))
    }

    private companion object {
        const val FPS = 60f
        const val CYCLES = 7
        const val ON_GROUND = 0.015f
    }
}
