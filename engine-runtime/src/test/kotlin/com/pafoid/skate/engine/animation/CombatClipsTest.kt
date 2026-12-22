package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.asin

class CombatClipsTest {
    private val sourceFile =
        File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(CombatClips.SOURCE).orFail()).path

    private fun skeleton(path: String): Skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(path).skeleton.orFail()

    private val james = skeleton("assets/Models/james.glb")

    private fun file(spec: CombatClips.Spec) = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(spec.reference).orFail())

    private fun shipped(spec: CombatClips.Spec): SkClip = SkAnimFormat.decode(file(spec).readText())

    private fun spec(name: String) = CombatClips.SPECS.single { it.name == name }

    @Test
    fun SourceFile_HasEveryClipInOrder_OnAHumanoidRig() {
        val animations = AnimationLoader().loadAnimations(sourceFile)
        assertEquals(CombatClips.SPECS.map { it.seconds }, animations.map { Math.round(it.duration * 1000f) / 1000f }, "clips in the script's order")
        val slots = skeleton(sourceFile).getAllBones().mapNotNull { HumanoidBone.fromName(it.name) }.toSet()
        assertEquals(emptySet<HumanoidBone>(), HumanoidBone.entries.toSet() - slots, "every humanoid bone maps")
    }

    /** Writes a missing or stale clip again, then fails so it gets committed. Also catches a change to James. */
    @Test
    fun ShippedClips_AreTheBuildOfTheSource_OnTheCurrentJames() {
        val built = CombatClips.build(AnimationLoader().loadAnimations(sourceFile), skeleton(sourceFile), james)
        val rewritten = ArrayList<String>()
        for ((spec, clip) in CombatClips.SPECS.zip(built)) {
            val f = file(spec)
            val current = f.takeIf { it.isFile }?.let { runCatching { SkAnimFormat.decode(it.readText()) }.getOrNull() }
            if (current != SkAnimFormat.decode(SkAnimFormat.encode(clip))) {
                f.parentFile.mkdirs()
                f.writeText(SkAnimFormat.encode(clip, compact = true))
                rewritten += f.path
            }
        }
        assertEquals(emptyList<String>(), rewritten, "written again from the source: commit them")
    }

    @Test
    fun ShippedClips_AreNamedForTheController_AndDriveJamesLimbs() {
        for (spec in CombatClips.SPECS) {
            val clip = shipped(spec)
            assertEquals(spec.name, clip.name)
            assertEquals(spec.seconds, clip.duration, 2e-3f, spec.name)
            val slots = clip.tracks.mapNotNull { HumanoidBone.fromName(it.bone) }.toSet()
            for (slot in listOf(HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_HAND, HumanoidBone.SPINE, HumanoidBone.LEFT_FOOT)) {
                assertTrue(slot in slots, "${spec.name} drives $slot")
            }
            assertTrue(clip.tracks.all { james.getBoneByName(it.bone) != null }, "${spec.name}: on James' bone names")
        }
    }

    private fun globals(locals: Array<Matrix4f>) = Array(james.boneCount) { Matrix4f() }.also { SkeletonMath.computeGlobalTransforms(james.rootBone, locals, it) }

    private fun Array<Matrix4f>.at(slot: HumanoidBone) = this[james.getAllBones().first { HumanoidBone.fromName(it.name) == slot }.index].getTranslation(Vector3f())

    /** The model's up: hips to head in the bind pose (the file may be Z-up under its armature). */
    private val up: Vector3f by lazy {
        val bind = globals(Array(james.boneCount) { i -> Matrix4f(james.getAllBones().first { it.index == i }.bindLocalTransform) })
        bind.at(HumanoidBone.HEAD).sub(bind.at(HumanoidBone.HIPS)).normalize()
    }

    /** Degrees, + down: the right arm (shoulder to hand) on James, at the clip's start. */
    private fun rightArmPitch(name: String): Float {
        val pose = Pose(james.boneCount)
        ClipMotion.of(SkAnimFormat.toAnimation(shipped(spec(name)), "$name.skanim"), james).evaluate(AnimParameters(), 0f, pose)
        val g = globals(Array(james.boneCount) { pose.toMatrix(it, Matrix4f()) })
        val arm = g.at(HumanoidBone.RIGHT_HAND).sub(g.at(HumanoidBone.RIGHT_UPPER_ARM)).normalize()
        return -Math.toDegrees(asin(arm.dot(up).coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    /** The controller's blend thresholds are these pitches, so an aim pitch points the arm that way. */
    @Test
    fun AimClips_PointTheArmAtTheirThresholdPitch() {
        assertEquals(0f, rightArmPitch(CombatClips.AIM_NEUTRAL), 10f, "level")
        assertEquals(CombatAnimation.AIM_PITCH_UP, rightArmPitch(CombatClips.AIM_UP), 10f, "up")
        assertEquals(CombatAnimation.AIM_PITCH_DOWN, rightArmPitch(CombatClips.AIM_DOWN), 10f, "down")
    }

    /** The recoil layer is additive from the shot's first frame: that frame must be the aim it is laid over. */
    @Test
    fun Fire_StartsOnTheNeutralAim() {
        assertEquals(rightArmPitch(CombatClips.AIM_NEUTRAL), rightArmPitch(CombatClips.FIRE), 2f)
    }
}
