package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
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
import kotlin.math.PI
import kotlin.math.abs

class JumpBackClipTest {
    private val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/jimbo.glb").skeleton.orFail()
    private val path = EngineDefaults.logicalPath(MixamoParkourClips.JUMP_BACK).orFail()
    private val authored = SkAnimFormat.decode(File(EngineDefaults.REPO_ASSETS_DIR, path).readText())
    private val clip = SkAnimFormat.toAnimation(authored, path)
    private val root = RootBone.resolve(skeleton).orFail()

    private fun mark(name: String) = authored.events.single { it.name == name }.time

    private fun place(bone: String, time: Float): Vector3f {
        skeleton.getAllBones().forEach { it.localTransform.set(it.bindLocalTransform) }
        clip.update(time, skeleton)
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { locals[it.index].set(it.localTransform) }
        val index = skeleton.getBoneByName(bone).orFail().index
        return IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, index).getTranslation(Vector3f())
    }

    /** The script checks its own poses; this is what the engine makes of the saved keys. */
    @Test
    fun JumpBack_HandsStayWithinACentimetreOfTheHangsEdge_UntilTheyLetGo() {
        val tuning = LedgeTuning()
        for ((hand, side) in listOf("LeftHand" to 1f, "RightHand" to -1f)) {
            val edge = Vector3f(side * tuning.handSpread, tuning.hangDrop, tuning.wallGap)
                .add(tuning.palm(Vector3f(0f, 0f, -1f)))
            val weights = authored.ikCurves.single { it.chain.replace(" h", "H") == hand }.keys
            val letGo = weights.last { it.weight == 1f }.time
            assertTrue(letGo > mark("push"), "$hand holds while the legs coil")
            for (step in 0..STEPS) {
                val time = letGo * step / STEPS
                val off = place(hand, time).distance(edge)
                assertTrue(off < 0.01f, "$hand at $time s is $off m off the edge")
            }
        }
    }

    @Test
    fun JumpBack_LeavesAsTheGameThrowsHim_AndEndsFacingAway() {
        val track = RootTrack.of(clip, root.name).orFail()
        fun hips(time: Float) = Vector3f().also { RootMotion.heading(root, track.local(root, time, Matrix4f()), it) }
        val off = mark("off")
        val speed = hips(off + FRAME).sub(hips(off)).div(FRAME)
        assertEquals(-4f, speed.z, 0.15f)
        assertEquals(3.5f, speed.y, 0.2f)
        for (time in listOf(mark("ready"), clip.duration)) {
            val heading = RootMotion.heading(root, track.local(root, time, Matrix4f()), Vector3f())
            assertEquals(PI.toFloat(), abs(heading), 0.05f, "he has turned at $time s")
        }
    }

    private companion object {
        const val STEPS = 50
        const val FRAME = 1f / 60f
    }
}
