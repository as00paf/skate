package com.pafoid.skate.game.player

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.game.prefabs.Skater
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-38 (ANI-28 F1), ported to GPL-40g: the Skater's FootIkComponent binds to the james rig, whose bones are
 * `LeftUpLeg`, … (the importer strips `mixamorig9_`), and through FootIkSystem and AnimationSystem actually puts the
 * feet on the ground.
 */
class SkaterFootIkTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")
    private val skeleton get() = james.skeleton!!

    private class StandingHandle : IRigidBodyHandle {
        override val mass = 80f
        override val linearDamping = 0f
        override val angularDamping = 0f
        override var friction = 0f
        override var restitution = 0f
        override var collisionLayer = 1
        override var collisionMask = -1
        override var isTrigger = false
        override var isKinematic = false
        override var linearVelocity = Vector3f()
        override var angularVelocity = Vector3f()
        override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {}
        override fun setDamping(linear: Float, angular: Float) {}
        override fun setAngularFactor(factor: Vector3f) {}
        override fun applyCentralForce(force: Vector3f) {}
        override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {}
        override fun applyTorqueImpulse(torque: Vector3f) {}
        override fun applyForce(force: Vector3f, relPos: Vector3f) {}
        override fun getLocation(out: Vector3f): Vector3f = out.set(0f, 0f, 0f)
        override fun setLocation(location: Vector3f) {}
        override fun getRotation(out: Quaternionf): Quaternionf = out.identity()
        override fun setRotation(rotation: Quaternionf) {}
    }

    @Test
    fun FootIkLegs_DefaultLegsResolveOnTheJamesRig() {
        val legs = LegIk.humanoid().map { FootIkLegs.resolve(it, skeleton) }
        assertEquals(listOf("LeftUpLeg", "LeftLeg", "LeftFoot"), legs[0]!!.let { listOf(it.rootBone, it.midBone, it.endBone) })
        assertEquals(listOf("RightUpLeg", "RightLeg", "RightFoot"), legs[1]!!.let { listOf(it.rootBone, it.midBone, it.endBone) })
        assertEquals("Hips", FootIkLegs.boneName(skeleton, FootIkComponent().pelvisBone))
    }

    @Test
    fun FootIkLegs_OldMixamoPrefixedNamesStillResolveAndMissingBonesDoNot() {
        val old = LegIk("mixamorig9_LeftUpLeg", "mixamorig9_LeftLeg", "mixamorig9_LeftFoot")
        assertEquals("LeftFoot", FootIkLegs.resolve(old, skeleton)!!.endBone)
        val legless = Skeleton(Bone(0, "Hips").also { it.addChild(Bone(1, "Spine")) }, 2)
        assertNull(FootIkLegs.resolve(LegIk.humanoid()[0], legless))
        assertNull(FootIkLegs.boneName(skeleton, "Tail"))
    }

    @Test
    fun FootIk_IsOnForTheSkaterAndPlantsTheFeetOnRaisedGround() {
        SkateGameplay.register()
        val scene = Scene("Park").apply { isRunning = true }
        val skater = Skater("Skater", james).also(scene::addChild)
        skater.getComponent<Transform>()!!.worldMatrix.identity() // standing at the origin: the floor is y = 0
        skater.getComponent<RigidBody3D>()!!.rawBody = StandingHandle()
        skater.getComponent<MountRiderComponent>()!!.mounted = false
        skater.getComponent<GroundStateComponent>()!!.ground = GroundInfo(found = true, distance = 0f, grounded = true)
        val footIk = skater.getComponent<FootIkComponent>()!!
        assertTrue(footIk.enabled, "the Skater prefab plants its feet by default")

        // Ground 5 cm above the floor under both feet
        val ground = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                PhysicsHit(null, Vector3f(from.x, 0.05f, from.z), Vector3f(0f, 1f, 0f), 0.5f)
            override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? = null
        }
        val ik = FootIkSystem(ground).also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        repeat(30) { animation.update(1f / 60f); ik.update(1f / 60f) } // past the 0.15 s ramp and the smoothing

        val rig = skater.getComponent<Animator>()!!.ik
        val legs = rig.twoBone.filter { it.relative }
        assertEquals(listOf("LeftFoot", "RightFoot"), legs.map { it.endBone })
        assertTrue(legs.all { it.weight == 1f }, "weights ramped in: ${legs.map { it.weight }}")
        assertTrue(footIk.legStates.all { it.valid && kotlin.math.abs(it.offset - 0.05f) < 1e-3f }, "offsets ${footIk.legStates.map { it.offset }}")

        // The pose AnimationSystem solved: each foot sits 5 cm above where the clip put it
        val pose = skater.getComponent<SkeletonComponent>()!!.pose
        val parents = IkPass.parentsOf(skeleton)
        for (leg in legs) {
            val foot = IkSolvers.globalOf(parents, pose.localTransforms, skeleton.getBoneByName(leg.endBone)!!.index).getTranslation(Vector3f())
            val target = Vector3f(leg.sourceEnd).add(leg.target)
            assertTrue(foot.distance(target) < 0.02f, "${leg.endBone} at $foot, target $target")
            assertEquals(0.05f, target.y - leg.sourceEnd.y, 1e-3f)
        }
    }
}
