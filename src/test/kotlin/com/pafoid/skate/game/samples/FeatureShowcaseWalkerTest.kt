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
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/**
 * The Showcase walker is a player made of engine components only, and walks through the engine systems. TLG-44
 * (PHY-19 §5.5): its body is a [CharacterBody3D], and it stands, walks and jumps on it on every physics backend.
 */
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
    private val showcase = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine))
    private val walker = showcase.children.single { it.name == FeatureShowcase.WALKER }

    @Test
    fun Walker_HasTheEngineCharacterComponentsAndNoGameComponent() {
        listOf(InputStateComponent::class, PlayerController::class, GroundStateComponent::class, LocomotionComponent::class,
            CharacterAnimationComponent::class, CharacterBody3D::class).forEach { type ->
            assertNotNull(walker.components.firstOrNull { type.isInstance(it) }, "walker has a ${type.simpleName}")
        }
        assertNull(walker.getComponent<RigidBody3D>(), "a character body replaces the rigid body")
        assertNull(walker.getComponent<BoxCollider3D>(), "and its box collider: the character body is its own capsule")
        walker.getComponent<CharacterBody3D>()!!.let { body ->
            assertEquals(FeatureShowcase.WALKER_HEIGHT, body.standingHeight, 1e-4f, "as tall as the james model")
            assertEquals(FeatureShowcase.WALKER_MASS, body.mass)
        }
        val game = walker.components.filter { it.javaClass.name.startsWith("com.pafoid.skate.game.") }
        assertTrue(game.isEmpty(), "no game component on the walker: $game")
        assertEquals(InputSource.NONE, walker.getComponent<InputStateComponent>()!!.source, "stands still while the free-fly camera uses WASD")
        assertEquals("idle_0", walker.getComponent<LocomotionComponent>()!!.animations["IDLE"], "a bundled idle clip, no controller")
    }

    @Test
    fun Walker_WalksFromItsInputState() {
        walker.getComponent<CharacterBody3D>()!!.rawCharacter = StillCharacter()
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

    private class StillCharacter : ICharacterHandle {
        override fun getPosition(out: Vector3f): Vector3f = out.set(0f, 0f, 0f)
        override fun getRotation(out: Quaternionf): Quaternionf = out.identity()
        override fun setRotation(rotation: Quaternionf) {}
        override fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean) {}
        override var linearVelocity = Vector3f()
        override val mass = 80f
        override val groundState = CharacterGround.ON_GROUND
        override fun groundNormal(out: Vector3f): Vector3f = out.set(0f, 1f, 0f)
        override val crouching = false
        override fun setCrouching(crouch: Boolean) = !crouch
        override val body: IRigidBodyHandle? = null
    }

    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    /**
     * The showcase's own walker on a floor in [backend]'s world, run by the engine's physics, ground probe, respawn,
     * locomotion and motion systems (in engine order), settled for a second.
     */
    private inner class Rig(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(RespawnSystem())
            addSystem(LocomotionSystem(mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }))
            addSystem(CharacterMotionSystem())
            start()
        }
        val spot = Vector3f(walker.getComponent<Transform>()!!.translation)
        val body get() = walker.getComponent<CharacterBody3D>()!!
        val input get() = walker.getComponent<InputStateComponent>()!!
        val ground get() = walker.getComponent<GroundStateComponent>()!!.ground
        val feet get() = body.getWorldPosition()
        val speed get() = Vector3f(body.linearVelocity.x, 0f, body.linearVelocity.z).length()

        init {
            val floor = GameObject("Floor")
                .addComponent(Transform(Vector3f(spot.x, -0.5f, spot.z)))
                .addComponent(RigidBody3D(0f, BodyType.Static))
                .addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
            val scene = Scene("walker").apply {
                addComponent(ScenePhysicsComponent())
                addChild(floor)
                addChild(walker)
            }
            manager.loadScene(scene)
            scene.isRunning = true
            run(1f)
        }

        fun run(seconds: Float, each: () -> Unit = {}) = repeat((seconds * 60f).toInt()) {
            each()
            manager.update(1f / 60f)
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Walker_StandsWalksAndJumps_OnItsCharacterBody_OnEveryBackend(backend: PhysicsBackend) {
        val r = Rig(backend)
        assertNotNull(r.body.rawCharacter, "$backend: the physics world holds the walker's character")
        assertEquals(0f, r.feet.y, 0.06f, "$backend: dropped from its spawn height onto the floor")
        assertTrue(r.ground.standing, "$backend: standing (${r.ground}, ${r.body.groundState})")

        // In Play the source is Local (the keyboard); a Network source takes the input state as this test sets it.
        r.input.apply { source = InputSource.NETWORK; digitalMove = true; moveDirection.set(0f, 1f) }
        val start = Vector3f(r.feet)
        r.run(2f)
        val locomotion = walker.getComponent<LocomotionComponent>()!!
        assertEquals(LocomotionState.WALK, locomotion.state, backend.name)
        assertEquals(locomotion.walkSpeed, r.speed, 0.35f, "$backend: walk speed")
        assertTrue(Vector3f(r.feet).sub(start).z < -2f, "$backend: walked along the camera's forward (-Z): ${r.feet} from $start")
        assertEquals(0f, r.feet.y, 0.08f, "$backend: still on the floor")

        r.input.moveDirection.set(0f, 0f)
        r.run(1f)
        var top = 0f
        var press = true
        r.run(3f) {
            r.input.jumpPressed = press
            r.input.jumpHeld = true
            press = false
            top = maxOf(top, r.feet.y)
        }
        assertEquals(LocomotionComponent().jumpHeight, top, 0.15f, "$backend: a held jump peaks at the jump height (GPL-80)")
        assertEquals(0f, r.feet.y, 0.08f, "$backend: landed")
        assertTrue(r.ground.standing, "$backend: standing again")
    }
}
