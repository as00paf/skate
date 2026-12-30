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
import kotlin.math.hypot

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourClimbPoseTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class Pose(
        val state: TraversalState,
        val facing: Map<HumanoidBone, Vector3f>,
        val at: Map<HumanoidBone, Vector3f>,
        val feet: Vector3f,
    ) {
        val hips: Vector3f get() = Vector3f(at.getValue(HumanoidBone.HIPS)).sub(feet)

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
        return Pose(runner.requireComponent<TraversalComponent>().state, facing, at, world.getTranslation(Vector3f()))
    }

    private fun play(z: Float, frames: Int, input: List<String>): List<Pose> {
        val poses = ArrayList<Pose>()
        course.play(Vector3f(0f, 0.05f, z), frames, input) { _, _ ->
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            poses += poseOf(requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER)))
        }
        return poses
    }

    private fun climb(faceZ: Float, state: TraversalState): List<Pose> {
        val poses = play(faceZ + 0.6f, 200, CLIMB_THEN_HOLD)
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

    private fun assertHoldsStill(what: String, poses: List<Pose>) {
        assertEquals(1, poses.map { it.state }.distinct().size, what)
        for (bone in STILL) {
            val first = poses.first().at.getValue(bone)
            val moved = poses.maxOf { it.at.getValue(bone).distance(first) }
            assertTrue(moved < MAX_SLIP, "$what: $bone moved $moved m while he holds still")
        }
    }

    @Test
    fun HoldingStill_OnTheWallAndTheLadder_HipsAndHandsStayStill() {
        val input = CLIMB_THEN_HOLD + listOf(
            """{"frame": 300, "action": "moveY", "value": -1}""",
            """{"frame": 340, "action": "moveY", "value": 0}""",
        )
        for (z in listOf(ParkourTemplate.CLIMB_WALL_Z, ParkourTemplate.LADDER_Z)) {
            val poses = play(z + 0.6f, 530, input)
            assertHoldsStill("z $z, climbed up", poses.subList(115, 295))
            assertHoldsStill("z $z, climbed down", poses.subList(355, 525))
        }
    }

    @Test
    fun ClimbingTheWall_AHandHoldsItsPlaceUntilItReachesOn() {
        val poses = climb(ParkourTemplate.CLIMB_WALL_Z, TraversalState.WALL_CLIMB).subList(10, 55)
        val climbed = poses.last().feet.y - poses.first().feet.y
        val slid = GRIPPING.minOf { hand ->
            val way = Vector3f(poses.last().at.getValue(hand)).sub(poses.first().at.getValue(hand))
            hypot(way.x, way.y)
        }
        assertTrue(climbed > 0.3f, "climbed $climbed m")
        assertTrue(slid < MAX_SLIP, "both hands slid along the wall, the still one by $slid m of $climbed m")
    }

    private fun assertHipsFollowTheBody(state: TraversalState, poses: List<Pose>, settle: Int = BLEND_FRAMES) {
        val first = poses.indexOfFirst { it.state == state }
        val last = poses.indexOfLast { it.state == state }
        assertTrue(first >= 0 && last > first, "$state: ${poses.map { it.state }.distinct()}")
        for (pose in poses.subList(first + settle, last + 1)) {
            assertEquals(HIPS_HEIGHT, pose.hips.y, MAX_SLIP, "$state: hips height over the feet")
            assertEquals(0f, pose.hips.z, MAX_SLIP, "$state: hips ahead of the feet")
        }
        for (i in last..last + AFTER_FRAMES) {
            val jump = poses[i + 1].hips.distance(poses[i].hips)
            assertTrue(jump < MAX_JUMP, "$state: the hips jump $jump m, ${i - last} frames after it")
        }
    }

    @Test
    fun InEachMove_TheHipsFollowTheBodyOnce() {
        val walk = """{"frame": 0, "action": "moveY", "value": 1}"""
        val run = listOf(walk, """{"frame": 0, "action": "sprint", "value": 1}""")
        fun jump(frame: Int) = """{"frame": $frame, "action": "jump", "tap": true}"""
        val vault = play(ParkourTemplate.VAULT_Z + 1.2f, 90, listOf(walk, jump(10)))
        assertHipsFollowTheBody(TraversalState.VAULT, vault)
        assertHipsFollowTheBody(TraversalState.STEP_UP, play(ParkourTemplate.STEP_UP_Z + 1.5f, 140, listOf(walk)))
        val wallRun = play(ParkourTemplate.WALL_RUN_Z + 6.5f, 180, run + jump(38))
        assertHipsFollowTheBody(TraversalState.WALL_RUN, wallRun)
        val stop = """{"frame": 8, "action": "moveY", "value": 0}"""
        val ledge = play(ParkourTemplate.LEDGE_Z + 0.6f, 200, listOf(walk, stop, jump(10), jump(100)))
        assertHipsFollowTheBody(TraversalState.CLIMB_UP, ledge, settle = HANG_FADE_FRAMES)
    }

    private companion object {
        val CLIMB_THEN_HOLD = listOf(
            """{"frame": 0, "action": "moveY", "value": 1}""",
            """{"frame": 10, "action": "jump", "tap": true}""",
            """{"frame": 100, "action": "moveY", "value": 0}""",
        )

        const val SETTLE_FRAMES = 30

        const val MAX_METRES_OFF = 0.15f
        const val MAX_SLIP = 0.05f
        const val HIPS_HEIGHT = 0.97f

        const val BLEND_FRAMES = 18

        const val HANG_FADE_FRAMES = 28
        const val AFTER_FRAMES = 18
        const val MAX_JUMP = 0.15f
        val GRIPPING = listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND)
        val STILL = GRIPPING + HumanoidBone.HIPS
        val TRUNK = setOf(HumanoidBone.HIPS, HumanoidBone.CHEST, HumanoidBone.HEAD)
        val LIMBS = listOf(
            HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND, HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT,
        )
    }
}
