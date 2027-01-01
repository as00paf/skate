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

    private fun assertHolds(reference: String, step: Vector3f) {
        val tuning = LedgeTuning()
        val clip = Clip(reference, skeleton)
        for ((chain, bone, side) in HANDS) {
            val holds = clip.holds(chain)
            assertEquals(2, holds.size, "$reference $chain: $holds")
            holds.forEachIndexed { i, (from, to) ->
                val edge = Vector3f(side * tuning.handSpread, tuning.hangDrop, tuning.wallGap)
                if (i == 1) edge.add(step)
                for (n in 0..STEPS) {
                    val time = from + (to - from) * n / STEPS
                    val off = clip.place(bone, time).distance(edge)
                    assertTrue(off < 0.01f, "$reference: $bone at $time s is $off m off the edge")
                }
            }
        }
    }

    @Test
    fun Hops_HandsStayWithinACentimetreOfTheEdge_WhileTheyHold() {
        assertHolds(MixamoParkourClips.HOP_UP, Vector3f(0f, 1.8f, 0f))
        assertHolds(MixamoParkourClips.HOP_BESIDE_RIGHT, Vector3f(-1.2f, 0f, 0f))
        assertHolds(MixamoParkourClips.HOP_BESIDE_LEFT, Vector3f(1.2f, 0f, 0f))
    }

    /** So two hops in a row, and a jump back after a hop, go on from the same pose. */
    @Test
    fun Hops_EndInTheHangThatEveryEdgeClipStartsIn() {
        val start = Clip(MixamoParkourClips.JUMP_BACK, skeleton)
        val hops = listOf(MixamoParkourClips.HOP_UP, MixamoParkourClips.HOP_BESIDE_RIGHT).map { Clip(it, skeleton) }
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
    }
}
