package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.roundToInt

/** The script checks its own poses; these check what the engine makes of the saved keys. */
class EdgeClipsTest {
    private val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/jimbo.glb").skeleton.orFail()

    private class Clip(reference: String, private val skeleton: Skeleton) {
        private val path = EngineDefaults.logicalPath(reference).orFail()
        private val authored = SkAnimFormat.decode(File(EngineDefaults.REPO_ASSETS_DIR, path).readText())
        private val animation = SkAnimFormat.toAnimation(authored, path)
        private val root = RootBone.resolve(skeleton).orFail()
        private val track = RootTrack.of(animation, root.name).orFail()
        val duration = animation.duration

        fun place(bone: String, time: Float): Vector3f {
            skeleton.getAllBones().forEach { it.localTransform.set(it.bindLocalTransform) }
            animation.update(time.coerceAtMost(duration - BEFORE_THE_END), skeleton)
            val locals = Array(skeleton.boneCount) { Matrix4f() }
            skeleton.getAllBones().forEach { locals[it.index].set(it.localTransform) }
            val index = skeleton.getBoneByName(bone).orFail().index
            return IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, index).getTranslation(Vector3f())
        }

        /** From when to when the clip itself says the hand holds. */
        fun holds(chain: String): List<Pair<Float, Float>> = authored.ikCurves.single { it.chain == chain }.keys
            .zipWithNext().filter { (a, b) -> a.weight == 1f && b.weight == 1f }.map { (a, b) -> a.time to b.time }

        fun hips(time: Float) =
            Vector3f().also { RootMotion.heading(root, track.local(root, time, Matrix4f()), it) }
    }

    private fun hang(side: Float) = LedgeTuning().let {
        Vector3f(side * it.handSpread, it.hangDrop, it.wallGap).add(it.palm(Vector3f(0f, 0f, -1f)))
    }

    /** [places]: where the wrist is in the clip's first hold, its second and so on; its side is 1 for his left. */
    private fun assertHolds(reference: String, vararg places: (Float) -> Vector3f) {
        val clip = Clip(reference, skeleton)
        for ((chain, bone, side) in HANDS) {
            val holds = clip.holds(chain)
            assertEquals(places.size, holds.size, "$reference $chain: $holds")
            holds.forEachIndexed { i, (from, to) ->
                for (n in 0..STEPS) {
                    val time = from + (to - from) * n / STEPS
                    val off = clip.place(bone, time).distance(places[i](side))
                    assertTrue(off < 0.01f, "$reference: $bone at $time s is $off m off its place")
                }
            }
        }
    }

    private fun assertHops(reference: String, step: Vector3f) = assertHolds(reference, ::hang, { hang(it).add(step) })

    @Test
    fun Hops_HandsStayWithinACentimetreOfTheEdge_WhileTheyHold() {
        assertHops(MixamoParkourClips.HOP_UP, Vector3f(0f, 1.8f, 0f))
        assertHops(MixamoParkourClips.HOP_BESIDE_RIGHT, Vector3f(-1.2f, 0f, 0f))
        assertHops(MixamoParkourClips.HOP_BESIDE_LEFT, Vector3f(1.2f, 0f, 0f))
    }

    /** He starts on top with the edge ahead of him and ends turned to it, so his left hand is on the right. */
    @Test
    fun GetDown_HandsStayWithinACentimetreOfTheEdgeAndTheRungs_WhileTheyHold() {
        val edge = { side: Float ->
            val tuning = LedgeTuning()
            Vector3f(-side * tuning.handSpread, 0f, BEFORE_THE_EDGE).add(tuning.palm(Vector3f(0f, 0f, 1f)))
        }
        assertHolds(MixamoParkourClips.GET_DOWN, edge)
        assertHolds(MixamoParkourClips.GET_DOWN_LADDER, edge, { side ->
            if (side > 0f) Vector3f(-0.15f, -0.25f, 0.36f) else Vector3f(0.15f, -0.45f, 0.35f)
        })
    }

    @Test
    fun GetDown_EndsInTheHangThatEveryEdgeClipStartsIn() {
        val start = Clip(MixamoParkourClips.JUMP_BACK, skeleton)
        val down = Clip(MixamoParkourClips.GET_DOWN, skeleton)
        for (bone in listOf("LeftHand", "RightFoot", "LeftLeg", "Head")) {
            val hang = start.place(bone, 0f).sub(start.hips(0f)).mul(-1f, 1f, -1f)
            val off = down.place(bone, down.duration).sub(down.hips(down.duration)).distance(hang)
            assertTrue(off < 0.01f, "$bone is $off m from the hang")
        }
    }

    /** As the engine's limb grip sees it: what is slower than 0.6 m/s is on the wall. */
    @Test
    fun Sideways_HandsAndFeetDoNotSlideWhileTheyHold_AndTheLoopEndsOneStepOn() {
        val loops = mapOf(
            MixamoParkourClips.WALL_SIDE_RIGHT to -0.5f, MixamoParkourClips.WALL_SIDE_LEFT to 0.5f,
            MixamoParkourClips.BRACED_SHIMMY_RIGHT to -0.56f, MixamoParkourClips.BRACED_SHIMMY_LEFT to 0.56f,
        )
        for ((reference, step) in loops) {
            val clip = Clip(reference, skeleton)
            val frames = (clip.duration * FPS).roundToInt()
            for (bone in listOf("LeftHand", "RightHand", "LeftFoot", "RightFoot")) {
                val places = (0..frames).map { clip.place(bone, it.toFloat() / FPS) }
                var from = places.first()
                var held = 0
                places.zipWithNext { a, b ->
                    if (a.distance(b) * FPS > SLOWEST_SWING) {
                        from = b
                    } else {
                        held++
                        assertTrue(b.distance(from) < 0.03f, "$reference: $bone slides ${b.distance(from)} m")
                    }
                }
                assertTrue(held > frames * 0.5f, "$reference: $bone holds in $held of $frames frames")
                val off = places.last().distance(Vector3f(places.first()).add(step, 0f, 0f))
                assertTrue(off < 0.01f, "$reference: $bone ends $off m from where the next loop starts")
            }
        }
    }

    /** So two hops in a row, and a jump back after a hop, go on from the same pose. */
    @Test
    fun HopsAndHang_EndInTheHangThatEveryEdgeClipStartsIn() {
        val start = Clip(MixamoParkourClips.JUMP_BACK, skeleton)
        val edgeClips =
            listOf(MixamoParkourClips.HOP_UP, MixamoParkourClips.HOP_BESIDE_RIGHT, MixamoParkourClips.BRACED_HANG)
        val hops = edgeClips.map { Clip(it, skeleton) }
        val ends = hops.flatMap { listOf(it to 0f, it to it.duration) }
        for (bone in listOf("LeftHand", "RightFoot", "LeftLeg", "Head")) {
            val hang = start.place(bone, 0f).sub(start.hips(0f))
            for ((clip, time) in ends) {
                val off = clip.place(bone, time).sub(clip.hips(time)).distance(hang)
                assertTrue(off < 0.01f, "$bone at $time s is $off m from the hang")
            }
        }
    }

    private companion object {
        val HANDS = listOf(Triple("Left hand", "LeftHand", 1f), Triple("Right hand", "RightHand", -1f))

        /** A clip asked for its very end starts over. */
        const val BEFORE_THE_END = 1e-4f
        const val STEPS = 50
        const val FPS = 60
        const val SLOWEST_SWING = 0.6f
        const val BEFORE_THE_EDGE = 0.35f
    }
}
