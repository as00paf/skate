package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.requireComponent
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.math.abs
import kotlin.math.atan2

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourClimbPoseTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class Pose(
        val state: TraversalState,
        val facing: Map<HumanoidBone, Vector3f>,
        val at: Map<HumanoidBone, Vector3f>,
    ) {
        fun gap(left: HumanoidBone, right: HumanoidBone) = at.getValue(right).x - at.getValue(left).x
    }

    private fun poseOf(runner: GameObject): Pose {
        val pose = runner.requireComponent<SkeletonComponent>().pose
        val world = runner.requireComponent<Transform>().worldMatrix
        val bind = HashMap<Int, Quaternionf>()
        fun walk(bone: Bone, parent: Matrix4f) {
            val model = Matrix4f(parent).mul(bone.bindLocalTransform)
            bind[bone.index] = model.getNormalizedRotation(Quaternionf())
            bone.children.forEach { walk(it, model) }
        }
        walk(pose.skeleton.rootBone, Matrix4f())
        val bones = pose.skeleton.getAllBones().mapNotNull { b -> HumanoidBone.fromName(b.name)?.let { it to b.index } }
        val facing = bones.filter { it.first in TRUNK }.associate { (bone, i) ->
            val turn = Matrix4f(world).mul(pose.globalTransforms[i]).getNormalizedRotation(Quaternionf())
            bone to turn.mul(bind.getValue(i).conjugate(Quaternionf())).transform(Vector3f(0f, 0f, 1f))
        }
        val at = bones.associate { (bone, i) ->
            bone to world.transformPosition(pose.globalTransforms[i].getTranslation(Vector3f()))
        }
        return Pose(runner.requireComponent<TraversalComponent>().state, facing, at)
    }

    private fun climb(faceZ: Float, state: TraversalState): List<Pose> {
        val poses = ArrayList<Pose>()
        course.play(Vector3f(0f, 0.05f, faceZ + 0.6f), 200, CLIMB_THEN_HOLD) { _, _ ->
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            poses += poseOf(requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER)))
        }
        val on = poses.filter { it.state == state }.drop(SETTLE_FRAMES)
        assertTrue(on.size > 60, "$state: ${poses.map { it.state }.distinct()}")
        return on
    }

    private fun assertFacesIt(state: TraversalState, poses: List<Pose>) {
        for (pose in poses) {
            pose.facing.forEach { (bone, dir) ->
                val away = Math.toDegrees(atan2(abs(dir.x), -dir.z).toDouble())
                assertTrue(away < 60.0, "$state: $bone is turned $away degrees away from the climbable: $dir")
            }
            assertTrue(pose.gap(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.RIGHT_UPPER_ARM) > 0.15f, "$state: shoulders")
            assertTrue(pose.gap(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND) > 0.15f, "$state: hands crossed")
            assertTrue(pose.gap(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT) > 0f, "$state: feet crossed")
        }
    }

    @Test
    fun OnTheLadder_FacesIt_HandsAndFeetOnTheirOwnSides() {
        val poses = climb(ParkourTemplate.LADDER_Z, TraversalState.LADDER)
        assertFacesIt(TraversalState.LADDER, poses)
        for (pose in poses) for (limb in LIMBS) {
            assertEquals(ParkourTemplate.LADDER_Z, pose.at.getValue(limb).z, MAX_METRES_OFF, "$limb off the ladder")
        }
    }

    @Test
    fun OnTheClimbingWall_FacesIt_HandsAndFeetOnTheirOwnSides() =
        assertFacesIt(TraversalState.WALL_CLIMB, climb(ParkourTemplate.CLIMB_WALL_Z, TraversalState.WALL_CLIMB))

    @Test
    fun OnThePole_FacesIt_LimbsNotCrossed() =
        assertFacesIt(TraversalState.POLE, climb(ParkourTemplate.POLE_Z, TraversalState.POLE))

    private companion object {
        val CLIMB_THEN_HOLD = listOf(
            """{"frame": 0, "action": "moveY", "value": 1}""",
            """{"frame": 10, "action": "jump", "tap": true}""",
            """{"frame": 100, "action": "moveY", "value": 0}""",
        )

        const val SETTLE_FRAMES = 30

        const val MAX_METRES_OFF = 0.15f
        val TRUNK = setOf(HumanoidBone.HIPS, HumanoidBone.CHEST, HumanoidBone.HEAD)
        val LIMBS = listOf(
            HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND, HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT,
        )
    }
}
