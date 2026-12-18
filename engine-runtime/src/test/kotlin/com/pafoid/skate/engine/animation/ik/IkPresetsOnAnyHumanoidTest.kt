package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.acos
import kotlin.math.sign

/**
 * Every preset applied to two humanoids that share nothing but the humanoid layout: the Mixamo-named test rig with
 * unrotated bones, and an Unreal-named rig of other proportions whose bones point along their own +Y with a roll, as
 * Blender exports them. Feet land on a raised step, hands on an object in front, and the head turns to the look target.
 */
class IkPresetsOnAnyHumanoidTest {
    @Test
    fun EveryPreset_PutsFeetOnTheGround_HandsOnTheObject_AndTheHeadOnTheTarget_OnBothRigs() {
        for (skeleton in listOf(TestHumanoid.skeleton(), UnrealStyleHumanoid.skeleton())) {
            for (preset in IkPreset.entries) apply(preset, skeleton)
        }
    }

    @Test
    fun UnrealStyleRig_ResolvesEverySlotThePresetsUse() {
        val skeleton = UnrealStyleHumanoid.skeleton()
        val slots = IkPreset.entries.flatMap { p -> p.chains.flatMap { it.slots } }.toSet()
        val names = skeleton.getAllBones().map { it.name }
        for (slot in slots) {
            val found = names.filter { HumanoidBone.fromName(it) == slot }
            assertTrue(found.size == 1, "$slot: $found")
        }
    }

    @Test
    fun LookAxis_IsInTheCharactersSpace_WhateverTheHeadBonesRoll() {
        val skeleton = UnrealStyleHumanoid.skeleton()
        val head = globalOf(skeleton, bindLocals(skeleton), "head").getTranslation(Vector3f())
        val left = IkChainDef("Look", IkChainKind.LOOK, listOf(HumanoidBone.HEAD), axis = Vector3f(1f, 0f, 0f))
        val target = placeIkTarget(left, SkeletonPose(skeleton))!!.translation
        val wanted = Vector3f(head).add(LOOK_TARGET_DISTANCE, 0f, 0f)
        assertTrue(target.distance(wanted) < 1e-4f, "toward the character's left: $target")
    }

    private class Expected {
        val positions = HashMap<String, Vector3f>()
        val rotations = HashMap<String, Quaternionf>()
        val lookAt = HashMap<String, Vector3f>()
    }

    private fun apply(preset: IkPreset, skeleton: Skeleton) {
        val label = "$preset on ${skeleton.rootBone.name}"
        val setup = IkSetup(preset.chains.toMutableList())
        val targets = HashMap<String, Matrix4f>()
        val expected = Expected()
        for (def in preset.chains) {
            val bones = (IkChains.resolve(def, skeleton) as? ResolvedChain.Bones)?.names
            assertTrue(bones != null, "$label: ${def.name} does not resolve")
            val (position, rotation) = place(preset, def, skeleton, bones!!.last(), expected)
            if (def.goal.isNotBlank()) {
                setup.setGoal(def.goal, position, rotation)
            } else {
                targets[def.target] = Matrix4f().translationRotate(position, rotation)
            }
        }
        val rig = IkRig()
        IkSetupBinder().update(setup, skeleton, rig, 1f) { targets[it] }
        assertTrue(setup.problems.isEmpty(), "$label: ${setup.problems}")
        val locals = bindLocals(skeleton)
        IkPass.apply(rig, skeleton, locals)
        check(label, skeleton, locals, expected)
    }

    /** Where [def]'s goal or target goes, and what it should reach. */
    private fun place(
        preset: IkPreset,
        def: IkChainDef,
        skeleton: Skeleton,
        end: String,
        expected: Expected,
    ): Pair<Vector3f, Quaternionf> {
        val hipShift = Vector3f(0f, -0.08f, 0.06f)
        val at = globalOf(skeleton, bindLocals(skeleton), end)
        val position = at.getTranslation(Vector3f())
        return when (def.kind) {
            IkChainKind.LIMB -> {
                val foot = def.slots.last() == HumanoidBone.LEFT_FOOT || def.slots.last() == HumanoidBone.RIGHT_FOOT
                // Feet onto a 10 cm step; hands in and forward onto an object at chest height.
                val goal = if (foot) Vector3f(0f, 0.1f, 0.05f) else Vector3f(-0.15f * sign(position.x), -0.1f, 0.15f)
                goal.add(position)
                // The chest comes along with the hips and the lean.
                if (preset == IkPreset.PARKOUR && !foot) goal.add(hipShift)
                val turned = Quaternionf().rotationY(0.3f).mul(at.rotation())
                expected.positions[end] = goal
                if (def.alignRotation) expected.rotations[end] = turned
                goal to turned
            }
            IkChainKind.LOOK -> {
                val start = placeIkTarget(def, SkeletonPose(skeleton))!!.translation
                assertTrue(start.z > position.z + 0.9f, "$preset: the look target starts in front of the face, $start")
                // Within the 70 degree cap even after the parkour lean tips the head down.
                val goal = Vector3f(position).add(0.5f, 0f, 1f)
                expected.lookAt[end] = goal
                goal to Quaternionf()
            }
            IkChainKind.HIPS -> Vector3f(position).add(hipShift).also { expected.positions[end] = it } to Quaternionf()
            IkChainKind.CHAIN -> Vector3f(position).add(hipShift).add(0f, -0.05f, 0.12f) to Quaternionf()
        }
    }

    private fun check(label: String, skeleton: Skeleton, locals: Array<Matrix4f>, expected: Expected) {
        for ((bone, goal) in expected.positions) {
            val got = globalOf(skeleton, locals, bone).getTranslation(Vector3f())
            assertTrue(got.distance(goal) < 2e-3f, "$label: $bone at $got, wanted $goal")
        }
        for ((bone, rotation) in expected.rotations) {
            val off = angle(globalOf(skeleton, locals, bone).rotation(), rotation)
            assertTrue(off < 1f, "$label: $bone turned $off degrees off its target")
        }
        val bindLocals = bindLocals(skeleton)
        for ((bone, goal) in expected.lookAt) {
            // The way the face points: the character's forward, carried by the head's turn from the bind pose.
            val after = globalOf(skeleton, locals, bone)
            val turn = after.rotation().mul(globalOf(skeleton, bindLocals, bone).rotation().invert())
            val facing = turn.transform(Vector3f(0f, 0f, 1f))
            val wanted = Vector3f(goal).sub(after.getTranslation(Vector3f())).normalize()
            val off = Math.toDegrees(acos(facing.dot(wanted).coerceIn(-1f, 1f).toDouble()))
            assertTrue(off < 1.0, "$label: the face points $off degrees off the look target")
        }
    }

    /** Scale-safe: the solved matrices drift a little off unit scale. */
    private fun Matrix4f.rotation() = getUnnormalizedRotation(Quaternionf()).normalize()

    private fun angle(a: Quaternionf, b: Quaternionf): Float {
        val d = Quaternionf(a).mul(Quaternionf(b).invert())
        return Math.toDegrees(2.0 * acos(kotlin.math.abs(d.w).coerceAtMost(1f).toDouble())).toFloat()
    }

    private fun bindLocals(skeleton: Skeleton): Array<Matrix4f> {
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        fun walk(b: Bone) { locals[b.index].set(b.bindLocalTransform); b.children.forEach(::walk) }
        walk(skeleton.rootBone)
        return locals
    }

    private fun globalOf(skeleton: Skeleton, locals: Array<Matrix4f>, bone: String) =
        IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, skeleton.getBoneByName(bone)!!.index)
}

/**
 * Unreal mannequin names (root, pelvis, spine_01, neck_01, thigh_l, upperarm_twist_01_l...), 1.6 m tall, facing +Z
 * with its left at +X. Every bone points along its own +Y toward its child and is rolled about it, so no bone's axes
 * line up with the character's: the head's +Z points backward.
 */
object UnrealStyleHumanoid {
    fun skeleton(): Skeleton {
        var next = 0
        val globals = HashMap<Bone, Matrix4f>()

        fun v(x: Float, y: Float, z: Float) = Vector3f(x, y, z)

        /** [at] and [toward] in model space; [roll] degrees about the bone's own +Y. */
        fun bone(parent: Bone?, name: String, at: Vector3f, toward: Vector3f, roll: Float): Bone {
            val rotation = Quaternionf().rotationTo(Vector3f(0f, 1f, 0f), Vector3f(toward).sub(at).normalize())
                .rotateY(Math.toRadians(roll.toDouble()).toFloat())
            val global = Matrix4f().translationRotate(at, rotation)
            val local = parent?.let { Matrix4f(globals[it]).invert().mul(global) } ?: Matrix4f(global)
            return Bone(next++, name, local).also { b -> globals[b] = global; parent?.addChild(b) }
        }

        val root = bone(null, "root", v(0f, 0f, 0f), v(0f, 1f, 0f), 0f)
        val pelvis = bone(root, "pelvis", v(0f, 0.85f, 0f), v(0f, 1f, 0f), 90f)
        val spine1 = bone(pelvis, "spine_01", v(0f, 0.93f, -0.01f), v(0f, 1.05f, 0f), -90f)
        val spine2 = bone(spine1, "spine_02", v(0f, 1.05f, 0f), v(0f, 1.17f, 0f), -90f)
        val spine3 = bone(spine2, "spine_03", v(0f, 1.17f, 0f), v(0f, 1.32f, 0f), -90f)
        val neck = bone(spine3, "neck_01", v(0f, 1.32f, 0f), v(0f, 1.42f, 0.02f), -90f)
        bone(neck, "head", v(0f, 1.42f, 0.02f), v(0f, 1.6f, 0.02f), 180f)
        for ((suffix, s) in listOf("l" to 1f, "r" to -1f)) {
            val clavicle = bone(spine3, "clavicle_$suffix", v(0.03f * s, 1.28f, 0f), v(0.15f * s, 1.3f, 0f), 45f * s)
            val upperArm = bone(clavicle, "upperarm_$suffix", v(0.15f * s, 1.3f, 0f), v(0.42f * s, 1.3f, 0f), 30f * s)
            bone(upperArm, "upperarm_twist_01_$suffix", v(0.2f * s, 1.3f, 0f), v(0.42f * s, 1.3f, 0f), 30f * s)
            // Slightly bent elbows and knees, as rigs ship.
            val elbow = v(0.42f * s, 1.3f, 0f)
            val lowerArm = bone(upperArm, "lowerarm_$suffix", elbow, v(0.66f * s, 1.3f, 0.02f), -60f * s)
            bone(lowerArm, "lowerarm_twist_01_$suffix", v(0.6f * s, 1.3f, 0.02f), v(0.66f * s, 1.3f, 0.02f), -60f * s)
            bone(lowerArm, "hand_$suffix", v(0.66f * s, 1.3f, 0.02f), v(0.74f * s, 1.3f, 0.02f), 120f * s)
            val thigh = bone(pelvis, "thigh_$suffix", v(0.09f * s, 0.85f, 0f), v(0.09f * s, 0.45f, 0.02f), 170f * s)
            bone(thigh, "thigh_twist_01_$suffix", v(0.09f * s, 0.6f, 0.01f), v(0.09f * s, 0.45f, 0.02f), 170f * s)
            val calf = bone(thigh, "calf_$suffix", v(0.09f * s, 0.45f, 0.02f), v(0.09f * s, 0.07f, 0f), -100f * s)
            val foot = bone(calf, "foot_$suffix", v(0.09f * s, 0.07f, 0f), v(0.09f * s, 0.02f, 0.12f), 15f * s)
            bone(foot, "ball_$suffix", v(0.09f * s, 0.02f, 0.12f), v(0.09f * s, 0.02f, 0.2f), 0f)
        }
        return Skeleton(root, next)
    }
}
