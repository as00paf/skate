package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IkTest {
    // Bones: 0 hip at (0,1,0), 1 knee 0.5 below, 2 ankle 0.5 below; the knee sits slightly forward (+Z).
    private fun leg(): Pair<Skeleton, Array<Matrix4f>> {
        val hip = Bone(0, "hip", Matrix4f().translation(0f, 1f, 0f))
        val knee = Bone(1, "knee", Matrix4f().translation(0f, -0.5f, 0.05f))
        val ankle = Bone(2, "ankle", Matrix4f().translation(0f, -0.5f, -0.05f))
        hip.addChild(knee); knee.addChild(ankle)
        val skeleton = Skeleton(hip, 3)
        return skeleton to arrayOf(Matrix4f(hip.localTransform), Matrix4f(knee.localTransform), Matrix4f(ankle.localTransform))
    }

    private val parents = intArrayOf(-1, 0, 1)

    private fun pos(locals: Array<Matrix4f>, bone: Int) =
        IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f())

    @Test
    fun `TwoBone_EndReachesReachableTarget_AndKeepsBoneLengths`() {
        val (_, locals) = leg()
        val l1 = pos(locals, 0).distance(pos(locals, 1))
        val l2 = pos(locals, 1).distance(pos(locals, 2))
        val target = Vector3f(0.3f, 0.35f, 0.2f)

        assertTrue(IkSolvers.solveTwoBone(parents, locals, 0, 1, 2, target))

        assertEquals(0f, pos(locals, 2).distance(target), 1e-3f)
        assertEquals(l1, pos(locals, 0).distance(pos(locals, 1)), 1e-4f)
        assertEquals(l2, pos(locals, 1).distance(pos(locals, 2)), 1e-4f)
    }

    @Test
    fun `TwoBone_UnreachableTargetStretchesTowardsIt`() {
        val (_, locals) = leg()
        IkSolvers.solveTwoBone(parents, locals, 0, 1, 2, Vector3f(0f, -5f, 0f))
        val end = pos(locals, 2)
        assertEquals(0f, end.x, 1e-3f)
        assertTrue(end.y < 0.05f)
        assertEquals(1f, pos(locals, 0).distance(end), 1e-2f)
    }

    @Test
    fun `SoftReach_LeavesNearTargetsAlone_AndEasesFarOnesBelowTheCeiling`() {
        assertEquals(0.5f, IkSolvers.softReach(0.5f, 1f, 0.05f), 1e-6f, "inside the soft zone's start")
        assertEquals(0.95f, IkSolvers.softReach(0.95f, 1f, 0.05f), 1e-6f, "at the start: unchanged")
        val ceiling = 1f - (1f - IkSolvers.SOFT_EASE) * 0.05f
        for (d in listOf(0.97f, 1f, 1.5f, 5f)) {
            val eased = IkSolvers.softReach(d, 1f, 0.05f)
            assertTrue(eased < d && eased < ceiling + 1e-6f && eased > 0.95f, "$d eased to $eased (ceiling $ceiling)")
        }
        assertTrue(IkSolvers.softReach(1f, 1f, 0.05f) < IkSolvers.softReach(1.5f, 1f, 0.05f), "monotonic")
        assertEquals(1.5f, IkSolvers.softReach(1.5f, 1f, 0f), "softness 0: untouched")
        // The input pose already holds the chain at 0.99: nothing up to there changes, a straight one stays straight.
        assertEquals(0.985f, IkSolvers.softReach(0.985f, 1f, 0.05f, keep = 0.99f), 1e-6f)
        assertTrue(IkSolvers.softReach(2f, 1f, 0.05f, keep = 0.99f) in 0.99f..0.998f)
        assertEquals(1f, IkSolvers.softReach(1f, 1f, 0.05f, keep = 1f), 1e-6f)
    }

    @Test
    fun `TwoBone_SoftReach_UnreachableTargetKeepsTheKneeBent_AndTheBoneLengths`() {
        // ANI-59: a leg reaching past its length (stairs, the push spot) must not lock straight.
        val (_, locals) = leg()
        val l1 = pos(locals, 0).distance(pos(locals, 1))
        val l2 = pos(locals, 1).distance(pos(locals, 2))
        IkSolvers.solveTwoBone(parents, locals, 0, 1, 2, Vector3f(0.3f, 0.35f, 0.2f)) // a bent leg, as a stride has it
        IkSolvers.solveTwoBone(parents, locals, 0, 1, 2, Vector3f(0f, -5f, 0f), softness = 0.05f)
        val hip = pos(locals, 0); val knee = pos(locals, 1); val end = pos(locals, 2)
        assertEquals(l1, hip.distance(knee), 1e-4f, "thigh length")
        assertEquals(l2, knee.distance(end), 1e-4f, "shin length")
        val ratio = hip.distance(end) / (l1 + l2)
        assertTrue(ratio < 0.99f && ratio > 0.98f, "the knee stays bent: $ratio of the reach")
        assertEquals(0f, end.x, 1e-3f, "still toward the target")

        // A reachable target is still reached.
        val (_, near) = leg()
        val target = Vector3f(0.3f, 0.35f, 0.2f)
        IkSolvers.solveTwoBone(parents, near, 0, 1, 2, target, softness = 0.05f)
        assertEquals(0f, pos(near, 2).distance(target), 1e-3f)
    }

    @Test
    fun `TwoBone_PoleSelectsBendSide`() {
        val target = Vector3f(0f, 0.4f, 0f)
        val (_, front) = leg()
        IkSolvers.solveTwoBone(parents, front, 0, 1, 2, target, pole = Vector3f(0f, 1f, 5f))
        val (_, back) = leg()
        IkSolvers.solveTwoBone(parents, back, 0, 1, 2, target, pole = Vector3f(0f, 1f, -5f))
        assertTrue(pos(front, 1).z > 0.1f)
        assertTrue(pos(back, 1).z < -0.1f)
        assertEquals(0f, pos(back, 2).distance(target), 1e-3f)
    }

    @Test
    fun `TwoBone_WeightBlendsBetweenAnimatedAndSolvedPose`() {
        val (_, base) = leg()
        val animatedEnd = pos(base, 2)
        val target = Vector3f(0.4f, 0.4f, 0f)

        val (_, half) = leg()
        IkSolvers.solveTwoBone(parents, half, 0, 1, 2, target, weight = 0.5f)
        val (_, zero) = leg()
        assertTrue(!IkSolvers.solveTwoBone(parents, zero, 0, 1, 2, target, weight = 0f))

        assertEquals(0f, pos(zero, 2).distance(animatedEnd), 1e-6f)
        val d = pos(half, 2).distance(target)
        assertTrue(d > 1e-2f && d < animatedEnd.distance(target))
    }

    @Test
    fun `TwoBone_EndRotationOrientsFootToTarget`() {
        val (_, locals) = leg()
        val wanted = Quaternionf().rotateX(Math.toRadians(30.0).toFloat())
        IkSolvers.solveTwoBone(parents, locals, 0, 1, 2, Vector3f(0.2f, 0.4f, 0.1f), endRotation = wanted)
        val actual = IkSolvers.globalOf(parents, locals, 2).getUnnormalizedRotation(Quaternionf()).normalize()
        assertEquals(1f, Math.abs(actual.dot(wanted)), 1e-3f)
    }

    @Test
    fun `LookAt_AimsAxisAtTarget_AndClampsAngle`() {
        val (_, locals) = leg()
        val axis = Vector3f(0f, 0f, 1f)
        val target = Vector3f(5f, 1f, 0f) // 90 degrees to the side of the hip's +Z
        IkSolvers.solveLookAt(parents, locals, 0, axis, target)
        var fwd = IkSolvers.globalOf(parents, locals, 0).transformDirection(Vector3f(axis)).normalize()
        assertEquals(1f, fwd.x, 1e-3f)

        val (_, limited) = leg()
        IkSolvers.solveLookAt(parents, limited, 0, axis, target, maxAngleRad = Math.toRadians(30.0).toFloat())
        fwd = IkSolvers.globalOf(parents, limited, 0).transformDirection(Vector3f(axis)).normalize()
        assertEquals(30f, Math.toDegrees(Math.acos(fwd.z.toDouble())).toFloat(), 0.1f)
    }

    @Test
    fun `IkPass_WorldTargetsFollowCharacterTransform_AndStaticPoseDoesNotDrift`() {
        val (skeleton, locals) = leg()
        val animatedEnd = pos(locals, 2)
        val rig = IkRig()
        // Character stands at x=10; foot pinned at world (10.3, 0.35, 0.2)
        val c = rig.addTwoBone(TwoBoneIkConstraint("hip", "knee", "ankle", Vector3f(10.3f, 0.35f, 0.2f), weight = 0.5f))
        val worldToModel = Matrix4f().translation(10f, 0f, 0f).invert()

        IkPass.run(rig, skeleton, locals, worldToModel, sourceFresh = true)
        val once = pos(locals, 2)
        repeat(5) { IkPass.run(rig, skeleton, locals, worldToModel, sourceFresh = false) }
        assertEquals(0f, pos(locals, 2).distance(once), 1e-4f)

        c.weight = 1f
        IkPass.run(rig, skeleton, locals, worldToModel, sourceFresh = false)
        assertEquals(0f, pos(locals, 2).distance(Vector3f(0.3f, 0.35f, 0.2f)), 1e-3f)

        c.weight = 0f
        IkPass.run(rig, skeleton, locals, worldToModel, sourceFresh = false)
        assertEquals(0f, pos(locals, 2).distance(animatedEnd), 1e-5f)
    }

    @Test
    fun `IkPass_IgnoresUnknownOrNonChainBones`() {
        val (skeleton, locals) = leg()
        val rig = IkRig()
        rig.addTwoBone(TwoBoneIkConstraint("hip", "ankle", "knee", Vector3f(), weight = 1f))
        rig.addTwoBone(TwoBoneIkConstraint("nope", "knee", "ankle", Vector3f(), weight = 1f))
        assertEquals(0, IkPass.apply(rig, skeleton, locals))
    }

    // A spine: four bones, each 0.5 above the last, rooted at the origin.
    private fun spine(): Pair<IntArray, Array<Matrix4f>> {
        val locals = Array(4) { Matrix4f().translation(0f, if (it == 0) 0f else 0.5f, 0f) }
        return intArrayOf(-1, 0, 1, 2) to locals
    }

    private fun spinePos(locals: Array<Matrix4f>, bone: Int) =
        IkSolvers.globalOf(intArrayOf(-1, 0, 1, 2), locals, bone).getTranslation(Vector3f())

    @Test
    fun `Chain_TipReachesTarget_RootStaysAndLengthsHold`() {
        val (parents, locals) = spine()
        val target = Vector3f(0.6f, 1.0f, 0.2f)

        assertTrue(IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), target))

        assertEquals(0f, spinePos(locals, 3).distance(target), 2e-3f)
        assertEquals(0f, spinePos(locals, 0).length(), 1e-4f)
        for (b in 1..3) assertEquals(0.5f, spinePos(locals, b).distance(spinePos(locals, b - 1)), 1e-3f)
    }

    @Test
    fun `Chain_UnreachableTargetStretchesStraightTowardsIt`() {
        val (parents, locals) = spine()
        IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), Vector3f(5f, 0f, 0f))
        val tip = spinePos(locals, 3)
        assertEquals(1.5f, tip.x, 3e-2f)
        assertEquals(0f, tip.y, 1e-2f)
    }

    @Test
    fun `Chain_JointLimitsKeepEveryBendWithinTheCone`() {
        val (parents, locals) = spine()
        val limit = Math.toRadians(20.0).toFloat()
        IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), Vector3f(1.2f, 0.2f, 0f), maxBendRad = limit)
        var previous = Vector3f(0f, 1f, 0f)
        for (b in 1..3) {
            val dir = spinePos(locals, b).sub(spinePos(locals, b - 1)).normalize()
            assertTrue(dir.angle(previous) <= limit + 1e-2f, "bone $b bends ${dir.angle(previous)}")
            previous = dir
        }
        assertTrue(spinePos(locals, 3).distance(Vector3f(1.2f, 0.2f, 0f)) > 0.3f, "the limits stop the tip short of the target")
    }

    @Test
    fun `Chain_FalloffKeepsTheRootStifferThanTheTip`() {
        val (parents, locals) = spine()
        IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), Vector3f(0.8f, 0.9f, 0f), falloff = 0.3f)
        val rootBend = spinePos(locals, 1).normalize().angle(Vector3f(0f, 1f, 0f))
        val tipBend = spinePos(locals, 3).sub(spinePos(locals, 2)).normalize().angle(Vector3f(0f, 1f, 0f))
        assertTrue(rootBend < tipBend, "root $rootBend, tip $tipBend")
    }

    @Test
    fun `Chain_ZeroWeightLeavesThePoseAlone_HalfWeightBlends`() {
        val (parents, locals) = spine()
        assertTrue(!IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), Vector3f(1f, 0.5f, 0f), weight = 0f))
        assertEquals(1.5f, spinePos(locals, 3).y, 1e-5f)

        IkSolvers.solveChain(parents, locals, intArrayOf(0, 1, 2, 3), Vector3f(1f, 0.5f, 0f), weight = 0.5f)
        val tip = spinePos(locals, 3)
        assertTrue(tip.x > 0.1f && tip.y > 0.6f && tip.distance(Vector3f(1f, 0.5f, 0f)) > 0.1f)
    }

    @Test
    fun `LookSpread_SharesTheTurnAndTheBonesTogetherFaceTheTarget`() {
        val (parents, locals) = spine()
        val bones = intArrayOf(1, 2, 3)
        val forward = Vector3f(0f, 0f, 1f)
        val target = Vector3f(5f, 1.5f, 0f)

        assertTrue(IkSolvers.solveLookSpread(parents, locals, bones, floatArrayOf(1f, 1f, 2f), forward, target))

        fun facing(b: Int) = IkSolvers.globalOf(parents, locals, b).transformDirection(Vector3f(forward)).normalize()
        assertTrue(facing(3).angle(Vector3f(1f, 0f, 0f)) < 0.05f, "the head faces the target")
        val first = facing(1).angle(forward)
        val head = facing(3).angle(forward)
        assertTrue(first > 0.1f && first < head, "the first bone turns part of the way ($first of $head)")
    }

    @Test
    fun `LookSpread_TotalConeLimitsTheWholeTurn`() {
        val (parents, locals) = spine()
        val forward = Vector3f(0f, 0f, 1f)
        val max = Math.toRadians(40.0).toFloat()
        IkSolvers.solveLookSpread(parents, locals, intArrayOf(1, 2, 3), floatArrayOf(1f, 1f, 1f), forward, Vector3f(5f, 1.5f, 0f), maxAngleRad = max)
        val head = IkSolvers.globalOf(parents, locals, 3).transformDirection(Vector3f(forward)).normalize()
        assertEquals(max, head.angle(forward), 0.03f)
    }

    @Test
    fun `FootRoll_TiltsTheFootToTheSurfaceNormal_WithinTheLimit`() {
        val (_, locals) = leg()
        val slope = Vector3f(0.5f, 1f, 0f).normalize()
        val up = Vector3f(0f, 1f, 0f)

        assertTrue(IkSolvers.solveFootRoll(parents, locals, 2, up, slope))
        val footUp = IkSolvers.globalOf(parents, locals, 2).transformDirection(Vector3f(up)).normalize()
        assertEquals(0f, footUp.angle(slope), 1e-3f)

        val (_, limited) = leg()
        IkSolvers.solveFootRoll(parents, limited, 2, up, slope, maxAngleRad = 0.1f)
        val tilted = IkSolvers.globalOf(parents, limited, 2).transformDirection(Vector3f(up)).normalize()
        assertEquals(0.1f, tilted.angle(up), 1e-3f)
        assertEquals(0f, pos(limited, 2).distance(pos(locals, 2)), 1e-4f)
    }

    @Test
    fun `Solvers_PelvisOffsetThenLegsThenRollThenChains_RunInOrder`() {
        val (skeleton, locals) = leg()
        val rig = IkRig()
        rig.addBoneOffset(BoneOffsetConstraint("hip", Vector3f(0f, -0.1f, 0f), weight = 1f))
        rig.addTwoBone(TwoBoneIkConstraint("hip", "knee", "ankle", Vector3f(0f, 0f, 0f), weight = 1f, endNormal = Vector3f(0.5f, 1f, 0f).normalize()))
        assertEquals(2, IkPass.apply(rig, skeleton, locals))
        assertEquals(0f, pos(locals, 0).distance(Vector3f(0f, 0.9f, 0f)), 1e-4f)
        val footUp = IkSolvers.globalOf(parents, locals, 2).transformDirection(Vector3f(0f, 1f, 0f)).normalize()
        assertTrue(footUp.x > 0.2f, "the foot rolled toward the slope")
    }
}
