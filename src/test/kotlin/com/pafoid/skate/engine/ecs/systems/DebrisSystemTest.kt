package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_LAYER
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_LIFETIME
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.physics3d.destruction.ShatterRequest
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-29c: `DebrisSystem` spawns, budgets, freezes, culls and recycles the pieces of shattered props. */
class DebrisSystemTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val worlds = ArrayList<IPhysics3D>()
    private var camera: Vector3f? = null
    private val debris = DebrisSystem(cameraPosition = { camera })
    private val dt = 1f / 60f

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun start(backend: PhysicsBackend = PhysicsBackend.BULLET) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        manager.addSystem(PhysicsSystem(mockk(relaxed = true), events, world))
        manager.addSystem(debris)
        // No gravity: pieces keep the velocity they spawn with
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        manager.loadScene(scene)
        manager.start()
        scene.start()
        manager.update(dt)
    }

    /** A 0.2 m cube hull around [center]. */
    private fun piece(index: Int, center: Vector3f, anchored: Boolean = false, persistent: Boolean = false): FracturePiece {
        val h = 0.1f
        val hull = listOf(-h, h).flatMap { x -> listOf(-h, h).flatMap { y -> listOf(-h, h).map { z -> Vector3f(center).add(x, y, z) } } }
        return FracturePiece("part$index", index, hull, Vector3f(center), volume = 0.008f, anchored = anchored, persistent = persistent)
    }

    private fun fracture(count: Int, spacing: Float = 0.5f) =
        FractureData(model = "crate", pieces = List(count) { piece(it, Vector3f(it * spacing, 0f, 0f)) })

    private fun model(fracture: FractureData) = `3dModel`("crate.glb", fracture.pieces.map { MeshPart(name = it.meshPart) })

    private fun request(
        fracture: FractureData,
        ref: String = "crate.skfracture",
        position: Vector3f = Vector3f(),
        rotation: Quaternionf = Quaternionf(),
        scale: Vector3f = Vector3f(1f),
        linear: Vector3f = Vector3f(),
        point: Vector3f = Vector3f(position),
        breakImpulse: Float = 0f,
        characters: Boolean = false,
        parent: GameObject = scene,
    ) = ShatterRequest(
        prop = GameObject("Crate"), parent = parent, fracture = fracture, fractureRef = ref, model = model(fracture),
        render = RenderComponent(castShadow = false), position = position, rotation = rotation, scale = scale,
        linearVelocity = linear, angularVelocity = Vector3f(), mass = 10f, point = point, breakImpulse = breakImpulse,
        collidesWithCharacters = characters,
    )

    private fun pieces() = scene.children.filter { it.name.startsWith("Crate piece") }

    private fun steps(seconds: Float) = repeat((seconds / dt).toInt()) { manager.update(dt) }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun Shatter_PiecesAtTheirPlacesInThePropFrame_WithThePropVelocityAndThePush(backend: PhysicsBackend) {
        start(backend)
        val single = FractureData(pieces = listOf(piece(0, Vector3f(1f, 0f, 0f))))
        // Turned 90° about Y and scaled ×2: the piece 1 m along +X sits 2 m along −Z of the prop
        val turned = Quaternionf().rotateY(Math.toRadians(90.0).toFloat())

        val count = debris.shatter(
            request(single, position = Vector3f(10f, 0f, 0f), rotation = turned, scale = Vector3f(2f), linear = Vector3f(1f, 0f, 0f), breakImpulse = 3f),
        )
        repeat(2) { manager.update(dt) }

        assertEquals(1, count)
        val root = pieces().single()
        assertTrue(root.isRuntimeOnly)
        val body = root.getComponent<RigidBody3D>()!!
        val position = body.rawBody!!.getLocation(Vector3f())
        assertEquals(10f, position.x, 0.1f)
        assertEquals(-2f, position.z, 0.1f)
        assertEquals(2f, root.getComponent<Transform>()!!.scale.x, 1e-5f)
        // The prop's 1 m/s along +X plus 3 m/s away from the break point (the prop's centre): along −Z
        val velocity = body.linearVelocity
        assertEquals(1f, velocity.x, 0.05f)
        assertEquals(-3f, velocity.z, 0.05f)
        // The look: one mesh part, the piece's own, centred on the body
        val render = root.children.single().getComponent<RenderComponent>()!!
        assertEquals(listOf("part0"), render.model!!.mesh.map { it.name })
        assertEquals(false, render.castShadow)
        assertEquals(-1f, root.children.single().getComponent<Transform>()!!.translation.x, 1e-5f)
    }

    @Test
    fun AnchoredPieces_AreStaticRemainsUnderTheParent_OutsideTheBudget() {
        start()
        val parent = GameObject("Fence").also { scene.addChild(it) }
        val data = FractureData(pieces = listOf(piece(0, Vector3f(), anchored = true), piece(1, Vector3f(0f, 1f, 0f))))

        debris.shatter(request(data, parent = parent))
        manager.update(dt)

        val remains = parent.children.single()
        assertEquals("Crate (remains)", remains.name)
        assertEquals(BodyType.Static, remains.getComponent<RigidBody3D>()!!.bodyType)
        assertEquals(1, debris.activeCount)
        steps(DEBRIS_LIFETIME + 1f)
        assertSame(parent, remains.parent, "remains never expire")
    }

    @Test
    fun PersistentPieces_FlyOff_ButNeverExpireAndStayOutOfTheBudget() {
        start()
        camera = Vector3f(500f, 0f, 0f) // far beyond the cull distance
        val data = FractureData(pieces = listOf(piece(0, Vector3f(1f, 0f, 0f), persistent = true)))

        debris.shatter(request(data, breakImpulse = 1f))
        repeat(2) { manager.update(dt) }

        val door = pieces().single()
        val body = door.getComponent<RigidBody3D>()!!
        assertEquals(1f, body.linearVelocity.x, 0.05f)
        assertEquals(DebrisSystem.REMAINS_LAYER, body.collisionLayer)
        assertEquals(0, debris.activeCount)
        steps(DEBRIS_LIFETIME + 1f)
        assertSame(scene, door.parent, "still in the scene")
    }

    @Test
    fun Budget_IsNeverExceeded_SettledPiecesGoFirst() {
        start()
        debris.maxActiveDebris = 5
        debris.shatter(request(fracture(4), ref = "a"))
        steps(1.5f) // the first four come to rest and freeze
        val first = pieces().toSet()

        debris.shatter(request(fracture(4, spacing = 0.6f), ref = "b", position = Vector3f(0f, 3f, 0f), breakImpulse = 1f))
        manager.update(dt)

        assertEquals(5, debris.activeCount)
        assertEquals(5, pieces().size)
        assertEquals(1, pieces().count { it in first }, "three settled pieces made room")
        repeat(3) { debris.shatter(request(fracture(4), ref = "c$it")) }
        manager.update(dt)
        assertTrue(debris.activeCount <= 5)
    }

    @Test
    fun SpawnCaps_ThirtyTwoPerBreakAndSixtyFourPerStep_TheRestNextStep() {
        start()

        debris.shatter(request(fracture(40, spacing = 0.3f), ref = "a"))
        assertEquals(32, debris.activeCount)
        assertEquals(8, debris.queuedCount)
        debris.shatter(request(fracture(40, spacing = 0.3f), ref = "b", position = Vector3f(0f, 5f, 0f)))
        assertEquals(64, debris.activeCount, "a second break this step fills the step's 64")
        // Breaks between frames count toward the next fixed step: that one spawns nothing more, the one after the rest
        manager.update(dt)
        assertEquals(64, debris.activeCount)
        manager.update(dt)
        assertEquals(80, debris.activeCount)
        assertEquals(0, debris.queuedCount)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun PieceAtRest_FreezesAfterOneSecond(backend: PhysicsBackend) {
        start(backend)
        debris.shatter(request(fracture(1)))
        steps(0.5f)
        val handle = pieces().single().getComponent<RigidBody3D>()!!.rawBody!!
        assertEquals(false, handle.isKinematic)

        steps(0.7f)

        assertTrue(handle.isKinematic, "frozen after 1 s at rest")
    }

    @Test
    fun Lifetime_ShrinksThenReturnsToThePool_AndThePoolIsReused() {
        start()
        debris.shatter(request(fracture(1)))
        val root = pieces().single()
        val visual = root.children.single().getComponent<Transform>()!!

        steps(DEBRIS_LIFETIME + 0.2f)
        assertTrue(visual.scale.x in 0.2f..0.8f, "shrinking: ${visual.scale.x}")
        assertSame(root, pieces().single())
        steps(0.3f)

        assertEquals(0, debris.activeCount)
        assertTrue(pieces().isEmpty())
        assertEquals(1, debris.pooledCount)
        manager.update(dt) // PhysicsSystem drops the body of the object that left
        debris.shatter(request(fracture(1), position = Vector3f(0f, 2f, 0f)))
        assertSame(root, pieces().single(), "pooled object reused")
        assertEquals(1f, visual.scale.x, 1e-6f)
        repeat(2) { manager.update(dt) }
        assertEquals(2f, root.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).y, 0.05f)
    }

    @Test
    fun FarFromTheCamera_ReturnedAtOnce_AndIdlePoolsAreDropped() {
        start()
        camera = Vector3f(100f, 0f, 0f)
        debris.shatter(request(fracture(2)))
        repeat(2) { manager.update(dt) }

        assertEquals(0, debris.activeCount)
        assertEquals(2, debris.pooledCount)
        steps(DebrisSystem.POOL_IDLE_TIME + 0.5f)
        assertEquals(0, debris.pooledCount)
    }

    @Test
    fun Layers_DebrisSkipsDebris_AndCharactersOnlyWhenTheyOptIn() {
        start()
        debris.shatter(request(fracture(1), ref = "a"))
        debris.shatter(request(fracture(1), ref = "b", position = Vector3f(0f, 2f, 0f), characters = true))

        val (loose, solid) = pieces().map { it.getComponent<RigidBody3D>()!! }
        assertEquals(DEBRIS_LAYER, loose.collisionLayer)
        assertEquals(0, loose.collisionMask and DEBRIS_LAYER)
        assertEquals(DebrisSystem.REMAINS_LAYER, solid.collisionLayer)
        assertEquals(0, solid.collisionMask and DEBRIS_LAYER)
    }
}
