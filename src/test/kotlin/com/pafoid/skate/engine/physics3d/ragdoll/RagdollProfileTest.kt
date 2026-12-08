package com.pafoid.skate.engine.physics3d.ragdoll

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-34: the ragdoll layout is a [RagdollProfile] the builder reads, saved inline and as a `.ragdoll.json` asset. */
class RagdollProfileTest {
    private var physics: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        physics?.destroy()
    }

    private fun world() = PhysicsBackends.create(PhysicsBackend.BULLET).also { physics = it }

    private val mixamoNames = listOf(
        "Hips", "Spine", "Spine1", "Spine2", "Head", "LeftUpLeg", "LeftLeg", "RightUpLeg", "RightLeg",
        "LeftArm", "LeftForeArm", "RightArm", "RightForeArm",
    )

    private fun mixamoSkeleton(names: List<String> = mixamoNames): Skeleton {
        val root = Bone(0, "mixamorig:${names[0]}")
        names.drop(1).forEachIndexed { i, name -> root.children += Bone(i + 1, "mixamorig:$name") }
        return Skeleton(root, names.size)
    }

    private fun RagdollComponent.mass(bone: String) = boneBodies.getValue("mixamorig:$bone").mass

    private fun RagdollComponent.cones() = joints.map { it as ConeTwistConstraint3D }

    @Test
    fun anEmptyProfile_BuildsTheMixamoHumanoid_AsBeforeProfiles() {
        val ragdoll = RagdollComponent()
        assertTrue(RagdollBuilder.buildInto(world(), mixamoSkeleton(), ragdoll, totalMass = 70f))

        assertEquals(13, ragdoll.boneBodies.size)
        assertEquals(12, ragdoll.joints.size)
        assertEquals(70f, ragdoll.boneBodies.values.sumOf { it.mass.toDouble() }.toFloat(), 1e-3f)
        assertEquals(0.15f * 70f, ragdoll.mass("Hips"), 1e-3f)
        assertTrue(ragdoll.cones().all { kotlin.math.abs(it.swingSpan1 - 0.6f) < 1e-4f && kotlin.math.abs(it.twistSpan - 0.3f) < 1e-4f })
    }

    @Test
    fun aProfile_ChoosesTheBodies_SharesTheMass_AndSetsTheJointLimits() {
        val ragdoll = RagdollComponent(profile = RagdollProfile(
            arrayListOf(RagdollBody("Hips", mass = 3f), RagdollBody("Spine", mass = 1f), RagdollBody("Head", mass = 1f), RagdollBody("NoSuchBone")),
            arrayListOf(RagdollJoint("Hips", "Spine", swing1 = 10f, swing2 = 20f, twist = 5f), RagdollJoint("Spine", "Head"), RagdollJoint("Hips", "NoSuchBone")),
        ))
        assertTrue(RagdollBuilder.buildInto(world(), mixamoSkeleton(), ragdoll, totalMass = 50f))

        assertEquals(setOf("mixamorig:Hips", "mixamorig:Spine", "mixamorig:Head"), ragdoll.boneBodies.keys, "prefix-free names match; unknown bones are skipped")
        assertEquals(30f, ragdoll.mass("Hips"), 1e-3f)
        assertEquals(10f, ragdoll.mass("Spine"), 1e-3f)
        assertEquals(2, ragdoll.joints.size)
        val first = ragdoll.cones().first()
        assertEquals(Math.toRadians(10.0).toFloat(), first.swingSpan1, 1e-5f)
        assertEquals(Math.toRadians(20.0).toFloat(), first.swingSpan2, 1e-5f)
        assertEquals(Math.toRadians(5.0).toFloat(), first.twistSpan, 1e-5f)
    }

    @Test
    fun aProfileNamingNoneOfTheRigsBones_FallsBackToTheAutomaticLayout() {
        val ragdoll = RagdollComponent(profile = RagdollProfile(arrayListOf(RagdollBody("pelvis"))))
        assertTrue(RagdollBuilder.buildInto(world(), mixamoSkeleton(), ragdoll))
        assertEquals(13, ragdoll.boneBodies.size)
    }

    @Test
    fun theAutomaticProfile_IsTheMixamoLayoutTheRigHas_OrOneBodyPerParentBone() {
        val partial = RagdollBuilder.autoProfile(mixamoSkeleton(listOf("Hips", "Spine", "Spine1", "LeftUpLeg")))
        assertEquals(listOf("Hips", "Spine", "Spine1", "LeftUpLeg"), partial.bodies.map { it.bone })
        assertEquals(listOf("Hips" to "Spine", "Spine" to "Spine1", "Hips" to "LeftUpLeg"), partial.joints.map { it.parent to it.child })

        // root -> spine -> neck -> head (leaf); root -> tail (leaf)
        val root = Bone(0, "root")
        val spine = Bone(1, "spine").also { root.children += it }
        val neck = Bone(2, "neck").also { spine.children += it }
        neck.children += Bone(3, "head")
        root.children += Bone(4, "tail")
        val generic = RagdollBuilder.autoProfile(Skeleton(root, 5))
        assertEquals(listOf("root", "spine", "neck"), generic.bodies.map { it.bone })
        assertEquals(listOf("spine", "neck", "head"), generic.bodies.map { it.end }, "each capsule reaches the main child")
        assertEquals(listOf("root" to "spine", "spine" to "neck"), generic.joints.map { it.parent to it.child })
    }

    /**
     * `docs/testing/PHY-34.md` on the showcase's `[Physics] Ragdoll` (james.glb, Mixamo bones without a prefix): "Start
     * from Skeleton" gives the 13-body humanoid; with the arm bodies and joints deleted, the profile saved and read
     * back builds 9 bodies, the 70 kg shared between them.
     */
    @Test
    fun theShowcaseCharacter_StartsFromTheHumanoid_AndBuildsAnEditedProfileReadBackFromItsAsset() {
        val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
        val profile = RagdollBuilder.autoProfile(james)
        assertEquals(13, profile.bodies.size)
        assertEquals(12, profile.joints.size)

        val arms = setOf("LeftArm", "LeftForeArm", "RightArm", "RightForeArm")
        profile.bodies.removeAll { it.bone in arms }
        profile.joints.removeAll { it.child in arms }
        val ragdoll = RagdollComponent(profile = RagdollProfiles.read(RagdollProfiles.write(profile))!!)
        assertTrue(RagdollBuilder.buildInto(world(), james, ragdoll, totalMass = 70f))

        assertEquals(9, ragdoll.boneBodies.size)
        assertEquals(8, ragdoll.joints.size)
        assertTrue(ragdoll.boneBodies.keys.none { it in arms })
        assertEquals(70f, ragdoll.boneBodies.values.sumOf { it.mass.toDouble() }.toFloat(), 1e-3f)
    }

    @Test
    fun theAsset_RoundTripsThroughJson_AndTheSceneKeepsTheProfile() {
        val profile = RagdollProfile.MIXAMO.apply { bodies[0].radius = 0.2f; joints[0].twist = 12f }
        val text = RagdollProfiles.write(profile)
        assertEquals(profile, RagdollProfiles.read(text))
        assertNull(RagdollProfiles.read("{ \"bodies\": 3 }"))
        assertNull(RagdollProfiles.read("not json"))
        assertTrue(RagdollProfiles.isProfile("Assets/Data/Hero.ragdoll.json"))
        assertTrue(!RagdollProfiles.isProfile("Assets/Data/Hero.character.json"))

        val json = Serializer().json
        val saved = json.encodeToString(RagdollComponent.serializer(), RagdollComponent(profile = profile, profileRef = "Assets/Data/Hero.ragdoll.json"))
        val loaded = json.decodeFromString(RagdollComponent.serializer(), saved)
        assertEquals(profile, loaded.profile)
        assertEquals("", loaded.profileRef, "the asset path is an editor-session convenience, not saved")
    }
}
