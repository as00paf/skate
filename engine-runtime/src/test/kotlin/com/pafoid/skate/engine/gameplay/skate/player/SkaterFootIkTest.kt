package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The james rig's bones are `LeftUpLeg`, … (the importer strips `mixamorig9_`). */
class SkaterFootIkTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")
    private val skeleton get() = james.skeleton.orFail()

    private class StandingHandle : FakeBodyHandle()

    @Test
    fun FootIkLegs_DefaultLegsResolveOnTheJamesRig() {
        val legs = LegIk.humanoid().map { FootIkLegs.resolve(it, skeleton) }
        assertEquals(
            listOf("LeftUpLeg", "LeftLeg", "LeftFoot"),
            legs[0].orFail().let { listOf(it.rootBone, it.midBone, it.endBone) },
        )
        assertEquals(
            listOf("RightUpLeg", "RightLeg", "RightFoot"),
            legs[1].orFail().let { listOf(it.rootBone, it.midBone, it.endBone) },
        )
        assertEquals("Hips", FootIkLegs.boneName(skeleton, FootIkComponent().pelvisBone))
    }

    @Test
    fun FootIkLegs_OldMixamoPrefixedNamesStillResolveAndMissingBonesDoNot() {
        val old = LegIk("mixamorig9_LeftUpLeg", "mixamorig9_LeftLeg", "mixamorig9_LeftFoot")
        assertEquals("LeftFoot", FootIkLegs.resolve(old, skeleton).orFail().endBone)
        val legless = Skeleton(Bone(0, "Hips").also { it.addChild(Bone(1, "Spine")) }, 2)
        assertNull(FootIkLegs.resolve(LegIk.humanoid()[0], legless))
        assertNull(FootIkLegs.boneName(skeleton, "Tail"))
    }

    @Test
    fun FootIk_IsOnForTheSkaterAndPlantsTheFeetOnRaisedGround() {
        val scene = Scene("Park").apply { isRunning = true }
        val skater = Skater("Skater", james).also(scene::addChild)
        skater.requireComponent<Transform>().worldMatrix.identity()
        skater.requireComponent<RigidBody3D>().rawBody = StandingHandle()
        skater.requireComponent<MountRiderComponent>().mounted = false
        skater.requireComponent<GroundStateComponent>().ground =
            GroundInfo(found = true, distance = 0f, grounded = true)
        val footIk = skater.requireComponent<FootIkComponent>()
        assertTrue(footIk.enabled, "the Skater prefab plants its feet by default")

        val ground = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                PhysicsHit(null, Vector3f(from.x, 0.05f, from.z), Vector3f(0f, 1f, 0f), 0.5f)
            override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? = null
        }
        val ik = FootIkSystem(ground).also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        repeat(30) { animation.update(1f / 60f); ik.update(1f / 60f) }

        val rig = skater.requireComponent<Animator>().ik
        val legs = rig.twoBone.filter { it.relative }
        assertEquals(listOf("LeftFoot", "RightFoot"), legs.map { it.endBone })
        assertTrue(legs.all { it.weight == 1f }, "weights ramped in: ${legs.map { it.weight }}")
        assertTrue(footIk.legStates.all { it.valid && kotlin.math.abs(it.offset - 0.05f) < 1e-3f }, "offsets ${footIk.legStates.map { it.offset }}")

        val pose = skater.requireComponent<SkeletonComponent>().pose
        val parents = IkPass.parentsOf(skeleton)
        for (leg in legs) {
            val endBone = skeleton.getBoneByName(leg.endBone).orFail().index
            val foot = IkSolvers.globalOf(parents, pose.localTransforms, endBone).getTranslation(Vector3f())
            val target = Vector3f(leg.sourceEnd).add(leg.target)
            assertTrue(foot.distance(target) < 0.02f, "${leg.endBone} at $foot, target $target")
            assertEquals(0.05f, target.y - leg.sourceEnd.y, 1e-3f)
        }
    }
}
