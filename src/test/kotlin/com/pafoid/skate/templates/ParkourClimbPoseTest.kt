package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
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
        val grips: Map<HumanoidBone, Vector3f>,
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
        val moves = runner.requireComponent<TraversalComponent>()
        return Pose(moves.state, facing, at, world.getTranslation(Vector3f()), gripsOf(moves))
    }

    private fun gripsOf(moves: TraversalComponent): Map<HumanoidBone, Vector3f> {
        val bar = moves.barHold ?: return emptyMap()
        val right = Vector3f(-bar.along.z, 0f, bar.along.x).mul(moves.climbTuning.handSpread)
        return mapOf(
            HumanoidBone.LEFT_HAND to Vector3f(bar.hands).sub(right),
            HumanoidBone.RIGHT_HAND to Vector3f(bar.hands).add(right),
        )
    }

    private fun play(z: Float, frames: Int, input: List<String>): List<Pose> {
        val poses = ArrayList<Pose>()
        course.play(Vector3f(0f, 0.05f, z), frames, input) { _, _ ->
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            poses += poseOf(requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER)))
        }
        return poses
    }

    private fun climb(faceZ: Float, state: TraversalState, input: List<String> = CLIMB_THEN_HOLD): List<Pose> {
        val poses = play(faceZ + 0.6f, 200, input)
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
        val poses = climb(ParkourTemplate.LADDER_Z, TraversalState.LADDER, WALK_ON_THEN_HOLD)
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

    private fun handOffThePole(hand: Vector3f): Float {
        val half = ParkourTemplate.POLE_HALF
        val x = abs(hand.x) - half
        val z = abs(hand.z - (ParkourTemplate.POLE_Z - half)) - half
        return if (x > 0f || z > 0f) hypot(maxOf(x, 0f), maxOf(z, 0f)) else maxOf(x, z)
    }

    private fun bend(pose: Pose, limb: List<HumanoidBone>, toward: Vector3f): Float {
        val (upper, middle, end) = limb.map { pose.at.getValue(it) }
        val line = Vector3f(end).sub(upper)
        val at = Vector3f(middle).sub(upper)
        return at.sub(line.mul(at.dot(line) / line.lengthSquared())).dot(toward)
    }

    private fun assertGripsThePole(what: String, poses: List<Pose>) {
        assertTrue(poses.size > 10 && poses.all { it.state == TraversalState.POLE }, "$what: ${poses.size} frames")
        for ((i, pose) in poses.withIndex()) {
            for (hand in GRIPPING) {
                val off = handOffThePole(pose.at.getValue(hand))
                assertTrue(off > 0f && off < MAX_SLIP, "$what: $hand is $off m off the pole, frame $i")
            }
            for (arm in ARMS) assertTrue(bend(pose, arm, Vector3f(0f, -1f, 0f)) > 0f, "$what: $arm bends up, frame $i")
            for (leg in LEGS) {
                assertTrue(bend(pose, leg, Vector3f(0f, 0f, -1f)) > 0f, "$what: $leg bends back, frame $i")
            }
        }
    }

    @Test
    fun OnThePole_GripsIt_StepsWithTheDistance_AndSlidesWithoutAJump() {
        val input = CLIMB_THEN_HOLD + listOf(
            """{"frame": 180, "action": "moveY", "value": -1}""",
            """{"frame": 230, "action": "moveY", "value": 0}""",
            """{"frame": 250, "action": "moveY", "value": 1}""",
            """{"frame": 400, "action": "crouch", "value": 1}""",
        )
        val poses = play(ParkourTemplate.POLE_Z + 0.6f, 460, input)
        val on = poses.indexOfFirst { it.state == TraversalState.POLE }
        val off = poses.indexOfLast { it.state == TraversalState.POLE } + 1
        assertGripsThePole("climbing, holding", poses.subList(on + BLEND_FRAMES, 395))
        assertGripsThePole("sliding", poses.subList(400, off))
        assertHoldsStill("on the pole, climbed up", poses.subList(105, 175))
        assertHoldsStill("on the pole, climbed down", poses.subList(235, 245))
        assertTrue(poses[230].feet.y < poses[180].feet.y - 0.2f, "climbs down")
        assertAHandAlwaysHolds(poses.subList(on + BLEND_FRAMES, 95))
        assertAHandAlwaysHolds(poses.subList(185, 225))
        for (i in on - 5 until off + AFTER_FRAMES) {
            val jump = poses[i + 1].hips.distance(poses[i].hips)
            assertTrue(jump < MAX_JUMP, "the hips jump $jump m, ${i - on} frames after the catch")
        }
        val shift = (on - 5 until off).maxOf { i ->
            poses[i + 1].feet.distance(poses[i].feet)
        }
        assertTrue(shift < MAX_JUMP, "the body jumps $shift m")
    }

    private fun assertAHandAlwaysHolds(poses: List<Pose>) = poses.zipWithNext().forEachIndexed { i, (a, b) ->
        val slid = GRIPPING.minOf { b.at.getValue(it).distance(a.at.getValue(it)) }
        assertTrue(slid < HAND_AT_REST, "both hands move on the pole, the slower one by $slid m, frame $i")
    }

    private fun assertHoldsStill(what: String, poses: List<Pose>, bones: List<HumanoidBone> = STILL) {
        assertEquals(1, poses.map { it.state }.distinct().size, what)
        for (bone in bones) {
            val first = poses.first().at.getValue(bone)
            val moved = poses.maxOf { it.at.getValue(bone).distance(first) }
            assertTrue(moved < MAX_SLIP, "$what: $bone moved $moved m while he holds still")
        }
    }

    @Test
    fun HoldingStill_OnTheWallAndTheLadder_HipsAndHandsStayStill() {
        val down = listOf(
            """{"frame": 300, "action": "moveY", "value": -1}""",
            """{"frame": 340, "action": "moveY", "value": 0}""",
        )
        val climbs = listOf(
            Triple(ParkourTemplate.CLIMB_WALL_Z, TraversalState.WALL_CLIMB, CLIMB_THEN_HOLD),
            Triple(ParkourTemplate.LADDER_Z, TraversalState.LADDER, WALK_ON_THEN_HOLD),
        )
        for ((z, state, up) in climbs) {
            val poses = play(z + 0.6f, 530, up + down)
            assertTrue(poses.subList(115, 525).all { it.state == state }, "$state: he lets go")
            assertHoldsStill("z $z, climbed up", poses.subList(115, 295))
            assertHoldsStill("z $z, climbed down", poses.subList(355, 525))
        }
    }

    @Test
    fun ClimbingTheWall_AHandHoldsItsPlaceUntilItReachesOn() {
        val poses = climb(ParkourTemplate.CLIMB_WALL_Z, TraversalState.WALL_CLIMB).subList(10, 55)
        val climbed = poses.last().feet.y - poses.first().feet.y
        val slid = GRIPPING.minOf { poses.last().at.getValue(it).distance(poses.first().at.getValue(it)) }
        assertTrue(climbed > 0.3f, "climbed $climbed m")
        assertTrue(slid < MAX_SLIP, "both hands left their place, the still one by $slid m of $climbed m")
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

    private fun assertHipsPassOver(state: TraversalState, poses: List<Pose>, top: Float) {
        val first = poses.indexOfFirst { it.state == state }
        val last = poses.indexOfLast { it.state == state }
        assertTrue(first >= 0 && last > first, "$state: ${poses.map { it.state }.distinct()}")
        fun hips(i: Int) = poses[i].at.getValue(HumanoidBone.HIPS)
        val highest = (first..last).maxOf { hips(it).y }
        val over = highest - top
        assertTrue(over in LEAST_OVER_TOP..HIPS_HEIGHT + 0.1f, "$state: hips $over m over the top")
        for (i in first..last + AFTER_FRAMES) {
            val jump = hips(i + 1).distance(hips(i))
            assertTrue(jump < MAX_STEP, "$state: the hips jump $jump m at frame ${i - first}")
        }
    }

    private fun assertHipsStayOffTheWall(poses: List<Pose>, top: Float, face: Float) {
        val hips = poses.filter { it.state == TraversalState.WALL_RUN }.map { it.at.getValue(HumanoidBone.HIPS) }
        val nearest = hips.filter { it.y < top }.minOf { it.z - face }
        assertTrue(nearest > MAX_SLIP, "the hips are $nearest m from the wall")
    }

    private fun offTheEdge(hand: Vector3f, height: Float, z: Float) = hypot(hand.y - height, hand.z - z)

    @Test
    fun InEachMove_TheHipsFollowTheBodyOnce() {
        val walk = """{"frame": 0, "action": "moveY", "value": 1}"""
        val run = listOf(walk, """{"frame": 0, "action": "sprint", "value": 1}""")
        fun jump(frame: Int) = """{"frame": $frame, "action": "jump", "tap": true}"""
        val top = ParkourTemplate.VAULT_HEIGHT
        assertHipsPassOver(TraversalState.VAULT, play(ParkourTemplate.VAULT_Z + 1.2f, 90, listOf(walk, jump(10))), top)
        assertHipsPassOver(TraversalState.VAULT, play(ParkourTemplate.VAULT_Z + 6f, 100, run), top)
        assertHipsFollowTheBody(TraversalState.STEP_UP, play(ParkourTemplate.STEP_UP_Z + 1.5f, 140, listOf(walk)))
        val wallRun = play(ParkourTemplate.WALL_RUN_Z + 6.5f, 180, run + jump(38))
        assertHipsPassOver(TraversalState.WALL_RUN, wallRun, ParkourTemplate.WALL_HEIGHT)
        assertHipsStayOffTheWall(wallRun, ParkourTemplate.WALL_HEIGHT, ParkourTemplate.WALL_RUN_Z)
        val stop = """{"frame": 8, "action": "moveY", "value": 0}"""
        val ledge = play(ParkourTemplate.LEDGE_Z + 0.6f, 220, listOf(walk, stop, jump(10), jump(100)))
        assertHipsPassOver(TraversalState.CLIMB_UP, ledge, LEDGE_TOP)
        assertPullsUpByTheEdge(ledge, LEDGE_TOP, ParkourTemplate.LEDGE_Z)
        val stopAtBox = """{"frame": 130, "action": "moveY", "value": 0}"""
        val box = play(ParkourTemplate.VAULT_Z + 1.5f, 260, listOf(walk, stopAtBox, jump(150)))
        assertHipsPassOver(TraversalState.CLIMB_UP, box, top)
        assertPullsUpByTheEdge(box, top, ParkourTemplate.VAULT_Z, pull = 1f / 3f)
    }

    private fun assertPullsUpByTheEdge(poses: List<Pose>, height: Float, z: Float, pull: Float = 0.5f) {
        val climb = poses.filter { it.state == TraversalState.CLIMB_UP }
        val palm = LedgeTuning()
        for (pose in climb.take((climb.size * pull).toInt())) for (hand in GRIPPING) {
            val off = offTheEdge(pose.at.getValue(hand), height + palm.palmUp, z + palm.palmOut)
            assertTrue(off < HAND_BY_THE_EDGE, "$hand is $off m off the edge while he pulls himself up")
        }
    }

    @Test
    fun OnTheSwing_HisHandsStayByTheBar() {
        val input = listOf(
            """{"frame": 0, "action": "moveY", "value": 1}""",
            """{"frame": 0, "action": "sprint", "value": 1}""",
            """{"frame": 50, "action": "jump", "tap": true}""",
        )
        val swing = play(ParkourTemplate.SWING_Z + 6f, 300, input).filter { it.state == TraversalState.SWING }
        assertTrue(swing.size > 120, "${swing.size} frames on the swing")
        for (pose in swing.drop(BLEND_FRAMES)) for (hand in GRIPPING) {
            val off = offTheEdge(pose.at.getValue(hand), ParkourTemplate.SWING_HEIGHT, ParkourTemplate.SWING_Z - 0.5f)
            assertTrue(off < MAX_SLIP, "$hand is $off m off the bar")
        }
    }

    @Test
    fun OnTheMonkeyBars_HisHandsStayOnTheBar_HoldingAndMoving() {
        fun move(frame: Int, value: Int) = """{"frame": $frame, "action": "moveY", "value": $value}"""
        val jump = """{"frame": 10, "action": "jump", "tap": true}"""
        val input = listOf(jump, move(200, 1), move(280, 0), move(400, -1), move(450, 0))
        val poses = play(ParkourTemplate.BARS_Z, 560, input)
        val caught = poses.indexOfFirst { it.state == TraversalState.BARS }
        val on = poses.drop(caught)
        assertTrue(on.size > 500 && on.all { it.state == TraversalState.BARS }, "${poses.map { it.state }.distinct()}")
        for ((i, pose) in on.withIndex().drop(BLEND_FRAMES)) for (hand in GRIPPING) {
            if (i + caught in TURNS) continue
            val at = pose.at.getValue(hand)
            val off = at.distance(pose.grips.getValue(hand))
            assertTrue(off < MAX_SLIP, "$hand is $off m off its place, ${i + caught} frames in")
            assertEquals(ParkourTemplate.BARS_HEIGHT, at.y, MAX_SLIP, "$hand height, ${i + caught} frames in")
        }
        for (held in listOf(40..195, 285..395, 455..555)) {
            assertHoldsStill("on the bars, frames $held", poses.slice(held), GRIPPING)
        }
        val along = poses[280].feet.z - poses[200].feet.z
        assertTrue(along < -2f, "moved $along m along the bars")
    }

    private companion object {
        val CLIMB_THEN_HOLD = listOf(
            """{"frame": 0, "action": "moveY", "value": 1}""",
            """{"frame": 10, "action": "jump", "tap": true}""",
            """{"frame": 100, "action": "moveY", "value": 0}""",
        )
        val WALK_ON_THEN_HOLD = CLIMB_THEN_HOLD.filterNot { "jump" in it }

        const val SETTLE_FRAMES = 30

        const val MAX_METRES_OFF = 0.15f
        const val MAX_SLIP = 0.05f
        const val HIPS_HEIGHT = 0.97f

        const val BLEND_FRAMES = 18

        const val LEDGE_TOP = 2f
        const val LEAST_OVER_TOP = 0.3f
        const val HAND_BY_THE_EDGE = 0.21f
        val TURNS = 399..400
        const val AFTER_FRAMES = 18
        const val HAND_AT_REST = 0.006f
        const val MAX_JUMP = 0.15f
        const val MAX_STEP = 0.25f
        val GRIPPING = listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND)
        val ARMS = listOf(
            listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND),
            listOf(HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_LOWER_ARM, HumanoidBone.RIGHT_HAND),
        )
        val LEGS = listOf(
            listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT),
            listOf(HumanoidBone.RIGHT_UPPER_LEG, HumanoidBone.RIGHT_LOWER_LEG, HumanoidBone.RIGHT_FOOT),
        )
        val STILL = GRIPPING + HumanoidBone.HIPS
        val TRUNK = setOf(HumanoidBone.HIPS, HumanoidBone.CHEST, HumanoidBone.HEAD)
        val LIMBS = listOf(
            HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND, HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT,
        )
    }
}
