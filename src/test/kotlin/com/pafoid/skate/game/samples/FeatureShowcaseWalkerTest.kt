package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-40h: the Showcase walker is a player made of engine components only, and walks through the engine systems. */
class FeatureShowcaseWalkerTest {
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.logger } returns LoggerService()
    }
    private val showcase = FeatureShowcase(PrefabsGenerator(engine)).populate(Scene(FeatureShowcase.SCENE_NAME))
    private val walker = showcase.children.single { it.name == FeatureShowcase.WALKER }

    @Test
    fun Walker_HasTheEngineCharacterComponentsAndNoGameComponent() {
        listOf(InputStateComponent::class, PlayerController::class, GroundStateComponent::class, LocomotionComponent::class,
            CharacterAnimationComponent::class, RigidBody3D::class).forEach { type ->
            assertNotNull(walker.components.firstOrNull { type.isInstance(it) }, "walker has a ${type.simpleName}")
        }
        val game = walker.components.filter { it.javaClass.name.startsWith("com.pafoid.skate.game.") }
        assertTrue(game.isEmpty(), "no game component on the walker: $game")
        assertEquals(InputSource.NONE, walker.getComponent<InputStateComponent>()!!.source, "stands still while the free-fly camera uses WASD")
        assertEquals("idle_0", walker.getComponent<LocomotionComponent>()!!.animations["IDLE"], "a bundled idle clip, no controller")
    }

    @Test
    fun Walker_WalksFromItsInputState() {
        walker.getComponent<RigidBody3D>()!!.rawBody = StillHandle()
        walker.getComponent<GroundStateComponent>()!!.ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true)
        val scene = Scene("walk").apply { isRunning = true; addChild(walker) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)

        chain.update(1f / 60f)
        assertEquals(LocomotionState.IDLE, walker.getComponent<LocomotionComponent>()!!.state)
        assertEquals("idle_0", walker.getComponent<CharacterAnimationComponent>()!!.clip)

        walker.getComponent<InputStateComponent>()!!.apply { source = InputSource.NETWORK; moveDirection.set(0f, 0.5f) }
        repeat(30) { chain.update(1f / 60f) }
        assertEquals(LocomotionState.WALK, walker.getComponent<LocomotionComponent>()!!.state)
        assertEquals("walking", walker.getComponent<CharacterAnimationComponent>()!!.clip)
    }

    private class StillHandle : IRigidBodyHandle {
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
}
