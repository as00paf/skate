package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.ModelCollisionMeshSource
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class PhysicsSystemChildBodiesTest {
    @TempDir
    lateinit var projectDir: File

    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() {
        worlds.forEach { it.destroy() }
        CollisionMeshes.source = CollisionMeshSource.NONE
    }

    private class Play(val physics: PhysicsSystem, val manager: SystemManager, val scene: Scene) {
        fun run(frames: Int) = repeat(frames) { manager.update(1f / 60f) }
    }

    private fun play(backend: PhysicsBackend, vararg objects: GameObject): Play {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val manager = SystemManager().apply { addSystem(physics); addSystem(PhysicsFrameSystem(physics)); start() }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            objects.forEach { addChild(it) }
        }
        manager.loadScene(scene)
        scene.isRunning = true
        return Play(physics, manager, scene)
    }

    private fun ball(at: Vector3f, half: Float = 0.1f) = GameObject("Ball")
        .addComponent(Transform(Vector3f(at)))
        .addComponent(RigidBody3D(1f))
        .addComponent(BoxCollider3D(Vector3f(half), margin = minOf(0.04f, half / 5f)))

    private fun restingY(backend: PhysicsBackend, top: Float, half: Float) =
        top + if (backend == PhysicsBackend.SIMPLE) half * sqrt(3f) else half

    private fun ballY(go: GameObject) = go.requireComponent<RigidBody3D>().getWorldPosition().y

    private fun parentedSlab(): GameObject {
        val root = GameObject("Root").addComponent(Transform(Vector3f(10f, 0f, 0f), rotation = Vector3f(0f, 90f, 0f), scale = Vector3f(2f)))
        val group = GameObject("Group").addComponent(Transform(Vector3f(0f, 0.25f, 0f)))
        val slab = GameObject("Slab").addComponent(Transform(Vector3f(0f, 0f, 0f)))
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f, 0.25f, 1f)))
        group.addChild(slab)
        root.addChild(group)
        return root
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aStaticColliderOnAChildObject_CollidesInPlay_AtItsWorldPose(backend: PhysicsBackend) {
        val onSlab = ball(Vector3f(11f, 3f, 1f))
        val beside = ball(Vector3f(13.5f, 3f, 0f))
        val p = play(backend, parentedSlab(), onSlab, beside)
        p.run(120)
        assertEquals(restingY(backend, 1f, 0.1f), ballY(onSlab), 0.06f, "$backend: the ball rests on the child slab")
        assertTrue(ballY(beside) < 0f, "$backend: beside the slab the ball falls (${ballY(beside)})")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aDynamicChild_FallsInWorldSpace_AndItsTransformStaysRelativeToItsParent(backend: PhysicsBackend) {
        val parent = GameObject("Parent").addComponent(Transform(Vector3f(5f, 10f, 0f), scale = Vector3f(2f)))
        val child = ball(Vector3f(1f, 0f, 0f)) // world (7, 10, 0)
        parent.addChild(child)
        val p = play(backend, parent, GameObject("Floor").addComponent(Transform())
            .addComponent(RigidBody3D(0f, bodyType = BodyType.Static)).addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f))))
        p.run(1)
        val start = child.requireComponent<RigidBody3D>().getWorldPosition()
        assertEquals(7f, start.x, 1e-3f, "$backend: the child starts at its world pose")
        p.run(120)
        val world = child.requireComponent<RigidBody3D>().getWorldPosition()
        assertEquals(restingY(backend, 0.5f, 0.2f), world.y, 0.06f, "$backend: on the floor (box half size 0.1 x scale 2)")
        val local = child.requireComponent<Transform>().translation
        assertEquals((world.y - 10f) / 2f, local.y, 1e-3f)
        assertEquals((world.x - 5f) / 2f, local.x, 1e-3f)
        assertEquals(10f, parent.requireComponent<Transform>().translation.y, "the parent does not move")
    }

    @Test
    fun movingAParentInEditMode_MovesItsStaticChildsBody() {
        val root = parentedSlab()
        val p = play(PhysicsBackend.BULLET, root)
        p.scene.isRunning = false
        p.run(1)
        root.requireComponent<Transform>().translation.set(-10f, 0f, 0f)
        p.run(1)
        val slab = root.getAllChildren().single { it.name == "Slab" }
        assertEquals(-10f, WorldPose.of(slab).position.x, 1e-4f)
        assertEquals(
            -10f,
            slab.requireComponent<RigidBody3D>().getWorldPosition().x,
            1e-4f,
            "the body followed its parent's edit",
        )
    }

    @ParameterizedTest
    @MethodSource("cityBackends")
    fun theShowcaseCity_IsSolid(backend: PhysicsBackend) {
        val paths = AssetPaths().apply { projectRoot = projectDir }
        val result = CityGenerator(projectDir, Serializer(paths)).generateSample(OsmSamples.BARCELONA_MACBA, backend)
        val registry = AssetRegistry(projectDir).apply { scan() }
        CollisionMeshes.source = ModelCollisionMeshSource(resolve = registry::resolve, localPath = { File(projectDir, it).path })
        val city = result.root
        city.requireComponent<Transform>().apply {
            translation.set(0f, CITY_BASE, 0f)
            scale.set(CITY_SCALE)
        }
        val p = play(backend, city)
        p.run(1)

        val cityBodies = city.getAllChildren().mapNotNull { it.getComponent<RigidBody3D>() }
        assertTrue(cityBodies.isNotEmpty())
        assertTrue(cityBodies.all { it.rawBody != null }, "$backend: every city collider is in the world")

        val world = worlds.last()
        val hits = (-30..30 step 3).flatMap { x -> (-30..30 step 3).mapNotNull { z ->
            world.raycast(Vector3f(x / 10f, 20f, z / 10f), Vector3f(x / 10f, -20f, z / 10f))
        } }
        assertTrue(hits.isNotEmpty(), "$backend: rays find the city")
        val top = hits.maxBy { it.point.y }
        assertNotNull(top.gameObject)
        assertTrue(top.point.y > CITY_BASE + 0.05f, "$backend: a building stands above the base (${top.point})")

        val street = hits.minBy { it.point.y }
        val drops = listOf(middleOfRoof(world, top.point), street.point).map { point ->
            ball(Vector3f(point.x, point.y + 0.1f, point.z), half = 0.02f)
        }
        p.scene.isRunning = false
        drops.forEach { p.scene.addChild(it) }
        p.run(1)
        p.scene.isRunning = true
        p.run(90)
        drops.forEach { drop ->
            val from = drop.requireComponent<Transform>().translation
            val y = ballY(drop)
            assertTrue(y > CITY_BASE, "$backend: a box dropped at $from fell through the city to $y")
        }
        assertTrue(ballY(drops[0]) > top.point.y - 0.05f, "$backend: the box rests on the roof at ${ballY(drops[0])}, the roof is at ${top.point.y}")
    }

    private fun middleOfRoof(world: IPhysics3D, point: Vector3f): Vector3f {
        fun reach(from: Vector3f, step: Vector3f): Vector3f = generateSequence(from) { Vector3f(it).add(step) }
            .takeWhile { at ->
                val hit = world.raycast(Vector3f(at).add(0f, 1f, 0f), Vector3f(at).sub(0f, 1f, 0f))
                hit != null && abs(hit.point.y - point.y) < ROOF_STEP
            }
            .last()
        return listOf(Vector3f(ROOF_STEP, 0f, 0f), Vector3f(0f, 0f, ROOF_STEP)).fold(Vector3f(point)) { at, step ->
            reach(at, step).lerp(reach(at, Vector3f(step).negate()), 0.5f)
        }
    }

    companion object {
        private const val ROOF_STEP = 0.01f
        private const val CITY_BASE = 0.2f
        private const val CITY_SCALE = 1f / 40f

        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE

        @JvmStatic
        fun cityBackends(): List<PhysicsBackend> = listOf(PhysicsBackend.BULLET, PhysicsBackend.JOLT, PhysicsBackend.SIMPLE)
    }
}
