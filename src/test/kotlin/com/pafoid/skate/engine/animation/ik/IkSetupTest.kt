package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-28 slice b: IK chains as data, resolved by humanoid slot, bound to an IkRig with targets, goals and ramps. */
class IkSetupTest {
    private val skeleton = TestHumanoid.skeleton()
    private val leftLeg = IkChainDef(
        "Left foot", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT),
        target = "LeftFootTarget", rampSeconds = 0.1f,
    )
    private val look = IkChainDef("Look", IkChainKind.LOOK, listOf(HumanoidBone.HEAD), target = "Focus", rampSeconds = 0f)

    private fun foot(rig: IkRig): Vector3f {
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        fun walk(b: Bone) { locals[b.index].set(b.bindLocalTransform); b.children.forEach(::walk) }
        walk(skeleton.rootBone)
        IkPass.apply(rig, skeleton, locals)
        return IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, skeleton.getBoneByName("mixamorig:LeftFoot")!!.index).getTranslation(Vector3f())
    }

    @Test
    fun Resolve_BySlotOrByNameOverride() {
        assertEquals(ResolvedChain.Bones(listOf("mixamorig:LeftUpLeg", "mixamorig:LeftLeg", "mixamorig:LeftFoot")), IkChains.resolve(leftLeg, skeleton))
        val custom = Skeleton(Bone(0, "thigh", Matrix4f()).also { t -> t.addChild(Bone(1, "shin", Matrix4f()).also { it.addChild(Bone(2, "paw", Matrix4f())) }) }, 3)
        assertTrue(IkChains.resolve(leftLeg, custom) is ResolvedChain.Problem, "no humanoid names")
        assertEquals(ResolvedChain.Bones(listOf("thigh", "shin", "paw")), IkChains.resolve(leftLeg.copy(boneNames = listOf("thigh", "shin", "paw")), custom))
    }

    @Test
    fun Resolve_ReportsWhatIsWrong() {
        fun reason(def: IkChainDef) = (IkChains.resolve(def, skeleton) as ResolvedChain.Problem).reason
        assertTrue(reason(leftLeg.copy(slots = listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_FOOT))).contains("needs 3"))
        assertTrue(reason(leftLeg.copy(slots = listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.RIGHT_FOOT))).contains("not a parent-child chain"))
        assertTrue(reason(leftLeg.copy(boneNames = listOf("a", "b", "c"))).contains("no bone named 'a'"))
        assertTrue(reason(look.copy(slots = emptyList())).contains("no bones"))
    }

    @Test
    fun Binder_ReachesTheTargetObjectAndRampsIn() {
        val setup = IkSetup(mutableListOf(leftLeg))
        val rig = IkRig()
        val goal = Vector3f(0.25f, 0.2f, 0.3f)
        val targets = mapOf("LeftFootTarget" to Matrix4f().translation(goal))
        val binder = IkSetupBinder()
        binder.update(setup, skeleton, rig, 0.05f) { targets[it] }
        val c = rig.twoBone.single()
        assertEquals(0.5f, c.weight, 1e-5f, "half way through a 0.1 s ramp")
        binder.update(setup, skeleton, rig, 0.05f) { targets[it] }
        assertEquals(1f, c.weight, 1e-5f)
        assertTrue(foot(rig).distance(goal) < 1e-3f, "foot at ${foot(rig)}")
        assertTrue(setup.problems.isEmpty())
    }

    @Test
    fun Binder_StateWeightMultipliesAfterTheChainRamp() {
        val setup = IkSetup(mutableListOf(leftLeg, look))
        val rig = IkRig()
        val binder = IkSetupBinder()
        val targets = mapOf("LeftFootTarget" to Matrix4f().translation(0.25f, 0.2f, 0.3f), "Focus" to Matrix4f().translation(0f, 1.5f, 2f))
        var state = mapOf("Left foot" to 0.25f)
        repeat(2) { binder.update(setup, skeleton, rig, 0.05f, { state[it] ?: 1f }) { targets[it] } }
        assertEquals(0.25f, rig.twoBone.single().weight, 1e-5f, "chain ramped to 1, times the state's 0.25")
        assertEquals(1f, rig.lookAt.single().weight, 1e-5f, "a chain the state does not list keeps its weight")
        // The controller already ramps the state weight over its transition: no second ramp here.
        state = mapOf("Left foot" to 0.6f)
        binder.update(setup, skeleton, rig, 0.01f, { state[it] ?: 1f }) { targets[it] }
        assertEquals(0.6f, rig.twoBone.single().weight, 1e-5f)
        state = mapOf("Left foot" to 0f)
        binder.update(setup, skeleton, rig, 0.01f, { state[it] ?: 1f }) { targets[it] }
        assertEquals(0f, rig.twoBone.single().weight, 1e-5f)
        state = emptyMap()
        binder.update(setup, skeleton, rig, 0.01f, { state[it] ?: 1f }) { targets[it] }
        assertEquals(1f, rig.twoBone.single().weight, 1e-5f, "the chain's own ramp was not reset by the state weight")
    }

    @Test
    fun Binder_GoalWinsAndTargetLossBlendsOutWithoutJumping() {
        val setup = IkSetup(mutableListOf(leftLeg.copy(goal = "board", alignRotation = true)))
        val rig = IkRig()
        val binder = IkSetupBinder()
        val objectTarget = mapOf("LeftFootTarget" to Matrix4f().translation(0.3f, 0.1f, 0f))
        val turn = Quaternionf().rotationY(0.5f)
        setup.setGoal("board", Vector3f(0.1f, 0.2f, 0.4f), turn, weight = 0.5f)
        repeat(3) { binder.update(setup, skeleton, rig, 0.1f) { objectTarget[it] } }
        val c = rig.twoBone.single()
        assertEquals(Vector3f(0.1f, 0.2f, 0.4f), c.target, "the goal wins over the target object")
        assertEquals(0.5f, c.weight, 1e-5f, "goal weight multiplies")
        assertEquals(turn, c.endRotation)

        setup.clearGoal("board")
        binder.update(setup, skeleton, rig, 0.1f) { objectTarget[it] }
        assertEquals(Vector3f(0.3f, 0.1f, 0f), c.target, "back to the target object")

        binder.update(setup, skeleton, rig, 0.05f) { null }
        assertEquals(Vector3f(0.3f, 0.1f, 0f), c.target, "a lost target keeps the last position")
        assertEquals(0.5f, c.weight, 1e-5f, "while blending out")
    }

    @Test
    fun Binder_LeavesCodeConstraintsAndFollowsEdits() {
        val rig = IkRig()
        val fromCode = rig.addTwoBone(TwoBoneIkConstraint("a", "b", "c", weight = 1f))
        val setup = IkSetup(mutableListOf(leftLeg, look))
        val binder = IkSetupBinder()
        val targets = mapOf("LeftFootTarget" to Matrix4f(), "Focus" to Matrix4f().translation(0f, 2f, 5f))
        binder.update(setup, skeleton, rig, 1f) { targets[it] }
        assertEquals(2, rig.twoBone.size)
        assertEquals(1, rig.lookAt.size)
        assertEquals(Vector3f(0f, 2f, 5f), rig.lookAt.single().target)

        // Editing one chain rebuilds the setup's constraints; the ramped weight of the others carries over.
        setup.chains[1] = look.copy(maxAngleDegrees = 30f)
        binder.update(setup, skeleton, rig, 0f) { targets[it] }
        assertEquals(30f, rig.lookAt.single().maxAngleDegrees)
        assertEquals(1f, rig.twoBone.last().weight, "unchanged chain keeps its weight")
        assertTrue(fromCode in rig.twoBone)

        setup.enabled = false
        binder.update(setup, skeleton, rig, 1f) { targets[it] }
        assertEquals(0f, rig.twoBone.last().weight, "a disabled setup blends out")

        binder.detach(rig)
        assertEquals(listOf(fromCode), rig.twoBone)
        assertTrue(rig.lookAt.isEmpty())
    }

    @Test
    fun Binder_ListsChainsThatDoNotFitTheRig() {
        val setup = IkSetup(mutableListOf(leftLeg, leftLeg.copy(name = "Tail", slots = emptyList(), boneNames = listOf("Tail1", "Tail2", "Tail3"))))
        val rig = IkRig()
        IkSetupBinder().update(setup, skeleton, rig, 0f) { null }
        assertEquals(1, rig.twoBone.size, "the valid chain is still set up")
        assertEquals(listOf("'Tail': no bone named 'Tail1'"), setup.problems)
    }

    private fun solved(rig: IkRig): Array<Matrix4f> {
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        fun walk(b: Bone) { locals[b.index].set(b.bindLocalTransform); b.children.forEach(::walk) }
        walk(skeleton.rootBone)
        IkPass.apply(rig, skeleton, locals)
        return locals
    }

    private fun model(locals: Array<Matrix4f>, bone: String) =
        IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, skeleton.getBoneByName(bone)!!.index).getTranslation(Vector3f())

    /** ANI-46: a HIPS chain moves the hips (and everything under them) to its goal, no further than its reach. */
    @Test
    fun Hips_BindsAndMovesTheHipsToTheGoal_WithinReach() {
        val hips = IkChainDef("Hips", IkChainKind.HIPS, listOf(HumanoidBone.HIPS), goal = "wall", rampSeconds = 0f, maxReach = 0.3f)
        assertEquals(ResolvedChain.Bones(listOf("mixamorig:Hips")), IkChains.resolve(hips, skeleton))
        val setup = IkSetup(mutableListOf(hips))
        val rig = IkRig()
        val binder = IkSetupBinder()
        val rest = model(solved(IkRig()), "mixamorig:Hips")
        val headRest = model(solved(IkRig()), "mixamorig:Head")
        setup.setGoal("wall", Vector3f(rest).add(0f, -0.1f, 0.2f))
        binder.update(setup, skeleton, rig, 0.1f) { null }
        assertEquals(1f, rig.boneOffsets.single().weight)
        val locals = solved(rig)
        assertTrue(model(locals, "mixamorig:Hips").distance(Vector3f(rest).add(0f, -0.1f, 0.2f)) < 1e-4f, "hips on the goal")
        assertTrue(model(locals, "mixamorig:Head").distance(Vector3f(headRest).add(0f, -0.1f, 0.2f)) < 1e-4f, "the body comes along")

        setup.setGoal("wall", Vector3f(rest).add(0f, 0f, 2f))
        binder.update(setup, skeleton, rig, 0.1f) { null }
        assertEquals(0.3f, model(solved(rig), "mixamorig:Hips").distance(rest), 1e-4f, "only as far as its reach")
        assertTrue(IkChains.resolve(hips.copy(slots = listOf(HumanoidBone.HIPS, HumanoidBone.SPINE)), skeleton) is ResolvedChain.Problem)
    }

    /** ANI-46: a CHAIN fills in the bones between its ends and bends so its end leans toward the goal. */
    @Test
    fun Chain_FillsInTheSpineAndLeansTowardTheGoal() {
        val spine = IkChainDef("Spine", IkChainKind.CHAIN, listOf(HumanoidBone.SPINE, HumanoidBone.NECK), goal = "lean", rampSeconds = 0f, maxBendDegrees = 30f)
        assertEquals(
            ResolvedChain.Bones(listOf("mixamorig:Spine", "mixamorig:Spine1", "mixamorig:Spine2", "mixamorig:Neck")),
            IkChains.resolve(spine, skeleton),
        )
        val setup = IkSetup(mutableListOf(spine))
        val rig = IkRig()
        val neckRest = model(solved(IkRig()), "mixamorig:Neck")
        val goal = Vector3f(neckRest).add(0f, -0.1f, 0.25f)
        setup.setGoal("lean", goal)
        IkSetupBinder().update(setup, skeleton, rig, 0.1f) { null }
        val c = rig.chains.single()
        assertEquals(30f, c.maxBendDegrees)
        val neck = model(solved(rig), "mixamorig:Neck")
        assertTrue(neck.distance(goal) < neckRest.distance(goal) * 0.5f, "leans toward the goal: $neck, goal $goal")
        assertTrue(neck.z > neckRest.z + 0.1f, "forward: $neck")

        fun reason(def: IkChainDef) = (IkChains.resolve(def, skeleton) as ResolvedChain.Problem).reason
        assertTrue(reason(spine.copy(slots = listOf(HumanoidBone.NECK, HumanoidBone.SPINE))).contains("is not under"))
        assertTrue(reason(spine.copy(slots = listOf(HumanoidBone.SPINE))).contains("needs 2 or more"))
    }

    /** ANI-46: on the bundled James rig, the Parkour preset (and so the showcase's hips and spine chains) all set up. */
    @Test
    fun RealRig_ParkourPresetSetsUp_TheSpineChainFillsIn() {
        val james = com.pafoid.skate.engine.assets.loaders.AssimpLoader(io.mockk.mockk(relaxed = true), io.mockk.mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton!!
        val setup = IkSetup(IkPreset.PARKOUR.chains.toMutableList())
        IkSetupBinder().update(setup, james, IkRig(), 0f) { null }
        assertTrue(setup.problems.isEmpty(), "${setup.problems}")
        val spine = IkChains.resolve(IkPreset.PARKOUR.chains.first { it.kind == IkChainKind.CHAIN }, james) as ResolvedChain.Bones
        assertTrue(spine.names.size >= 3, "spine to neck with the bones between: ${spine.names}")
    }

    /** ANI-46: removing the chains takes their constraints out of the rig. */
    @Test
    fun HipsAndChain_DetachCleanly() {
        val setup = IkSetup(IkPreset.PARKOUR.chains.toMutableList())
        val rig = IkRig()
        val binder = IkSetupBinder()
        binder.update(setup, skeleton, rig, 0f) { null }
        assertTrue(setup.problems.isEmpty(), "${setup.problems}")
        assertEquals(1, rig.boneOffsets.size)
        assertEquals(1, rig.chains.size)
        setup.chains.clear()
        binder.update(setup, skeleton, rig, 0f) { null }
        assertTrue(rig.boneOffsets.isEmpty() && rig.chains.isEmpty() && rig.twoBone.isEmpty())
    }

    @Test
    fun Components_SaveAndLoad() {
        val serializer = Serializer()
        val setup = IkSetup((listOf(leftLeg.copy(pole = "Knee", alignRotation = true), look) + IkPreset.PARKOUR.chains.map { it.copy(maxReach = 0.4f, maxBendDegrees = 25f) }).toMutableList())
        setup.setGoal("board", Vector3f(1f, 2f, 3f))
        val back = serializer.json.decodeFromString(Component.serializer(), serializer.json.encodeToString(Component.serializer(), setup)) as IkSetup
        assertEquals(setup.chains, back.chains)
        assertTrue(back.goals.isEmpty(), "goals are runtime only")
        val target = IkTarget("front foot", Vector3f(0f, 1f, 0f))
        val targetBack = serializer.json.decodeFromString(Component.serializer(), serializer.json.encodeToString(Component.serializer(), target)) as IkTarget
        assertEquals(target, targetBack)
        assertNull(IkSetup().goals["x"])
    }
}
