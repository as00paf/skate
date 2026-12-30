package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.Teleported
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.DiskSceneRig
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FollowCameraSystemTest {

    private val dt = 1f / 60f

    private fun sceneWithCamera(events: EventSystem? = null, probe: CameraProbe? = null): Triple<Scene, FollowCameraSystem, GameObject> {
        val scene = Scene("test")
        scene.addChild(GameObject("Skater").addComponent(Transform(Vector3f(2f, 0f, 0f))))
        val camera = GameObject("Camera").addComponent(Transform(Vector3f(0f, 9f, 9f))).addComponent(FollowCameraComponent())
        scene.addChild(camera)
        val system = FollowCameraSystem(probe, events)
        system.init(scene)
        return Triple(scene, system, camera)
    }

    @Test
    fun FollowCameraSystem_EditModeLeavesThePlacedCameraAlone() {
        val (_, system, camera) = sceneWithCamera()

        repeat(2) { system.update(dt) }

        assertEquals(Vector3f(0f, 9f, 9f), camera.requireComponent<Transform>().translation)
    }

    @Test
    fun FollowCameraSystem_PlayFollowsTheNamedTargetAndProbesWithoutItsOwnBody() {
        var excluded: IPhysicsBody3D? = null
        val (scene, system, camera) = sceneWithCamera(probe = { _, _, _, exclude -> excluded = exclude; null })
        val body = RigidBody3D(1f)
        scene.children.single { it.name == "Skater" }.addComponent(body)
        scene.isRunning = true

        system.update(dt)

        val eye = camera.requireComponent<Transform>().translation
        assertEquals(2f, eye.x, 1e-3f)
        assertTrue(eye.z < -3f, "camera not behind the skater: $eye")
        assertSame(body, excluded)
    }

    @Test
    fun FollowCameraSystem_ProbesWithoutTheTargetsCharacterCapsule() {
        var excluded: IPhysicsBody3D? = null
        val (scene, system, _) = sceneWithCamera(probe = { _, _, _, exclude -> excluded = exclude; null })
        val capsule = CharacterBody3D()
        scene.children.single { it.name == "Skater" }.addComponent(capsule)
        scene.isRunning = true

        system.update(dt)

        assertSame(capsule, excluded)
    }

    @Test
    fun FollowCameraSystem_StoppingPlaySnapsBehindTheTargetOnTheNextPlay() {
        val (scene, system, camera) = sceneWithCamera()
        val follow = camera.requireComponent<FollowCameraComponent>()
        scene.isRunning = true
        system.update(dt)
        assertTrue(follow.state.initialized)

        scene.isRunning = false
        system.update(dt)

        assertTrue(!follow.state.initialized)
    }

    @Test
    fun FollowCameraSystem_HardImpactsOnTheTargetShakeTheCamera() {
        val events = EventSystem()
        val (scene, system, camera) = sceneWithCamera(events)
        val follow = camera.requireComponent<FollowCameraComponent>()
        val skater = scene.children.first { it.name == "Skater" }
        scene.isRunning = true
        system.update(dt)

        events.publish(Collision(skater, camera, Vector3f(), Vector3f(), impulse = follow.impactShakeImpulse - 1f))
        events.publish(Collision(camera, skater, Vector3f(), Vector3f(), impulse = 1000f))
        system.update(dt)
        assertEquals(0f, follow.state.trauma, 0f)

        events.publish(Collision(skater, camera, Vector3f(), Vector3f(), impulse = follow.impactShakeImpulse))
        system.update(dt)
        assertTrue(follow.state.trauma > 0.4f)
    }

    @Test
    fun FollowCameraSystem_TeleportDuringAPauseSnapsBehindTheTargetOnResume() {
        val events = EventSystem()
        val (scene, system, camera) = sceneWithCamera(events)
        val skater = scene.children.first { it.name == "Skater" }
        val eye = camera.requireComponent<Transform>().translation
        scene.isRunning = true
        system.update(dt)
        val before = Vector3f(eye)

        scene.isPaused = true
        skater.requireComponent<Transform>().translation.set(50f, 0f, 0f)
        events.publish(Teleported(skater))
        system.update(dt)
        assertEquals(before, eye)

        scene.isPaused = false
        system.update(dt)
        assertEquals(50f, eye.x, 1e-3f)
    }

    @Test
    fun FollowCameraComponent_RoundTripsThroughSceneJsonAndIsAddableInTheEditor() {
        val serializer = Serializer()
        val original = FollowCameraComponent(targetName = "Rider", distance = 7f, probeRadius = 0.4f, collision = false)
        original.shake(1f)

        val decoded = serializer.decode<Component>(serializer.encode<Component>(original)) as FollowCameraComponent

        assertEquals("Rider", decoded.targetName)
        assertEquals(7f, decoded.distance)
        assertEquals(0.4f, decoded.probeRadius)
        assertTrue(!decoded.collision)
        assertEquals(0f, decoded.state.trauma)
        assertTrue(ComponentRegistry.entry(FollowCameraComponent::class)?.create?.invoke() is FollowCameraComponent)
    }
}

class FollowCameraFromDiskTest {

    @Test
    fun DefaultScene_FollowCamFromDiskPullsInFrontOfTheQuarterPipe() {
        val dir = kotlin.io.path.createTempDirectory("gpl05").toFile()
        val debug = mockk<DebugRenderer>(relaxed = true)
        NativeLibraryLoader().loadNativeLibrary()
        val world = BulletPhysics3D(debug)
        try {
            val rig = DiskSceneRig(dir)
            val physics = PhysicsSystem(debug, physics3d = world)
            val probe = CameraProbe(physics::sphereCast)
            val follow = FollowCameraSystem(probe, rig.events)
            val scene = rig.load(running = listOf(GameObjectManager(), TransformSystem(), physics, follow))

            val camera = scene.children.single { it.name == "Camera" }
            val cam = camera.getComponent<FollowCameraComponent>()
            assertNotNull(cam)
            cam.orFail()
            assertEquals("Skater", cam.targetName)
            val skater = scene.children.single { it.name == "Skater" }
            val pipe = scene.children.single { it.name == "QuarterPipe" }
            scene.start()
            physics.fixedUpdate(dt())

            follow.update(dt())
            assertEquals(cam.state.distance, cam.state.armLength, 1e-3f)

            cam.pitch = 0f
            cam.state.initialized = false
            skater.requireComponent<Transform>().translation.set(0f, 0.15f, -3.5f)
            physics.teleport(skater)
            physics.fixedUpdate(dt())
            follow.update(dt())

            assertTrue(cam.state.armLength < cam.state.distance - 0.5f, "arm ${cam.state.armLength} of ${cam.state.distance}")
            val eye = camera.requireComponent<Transform>().translation
            val pivot = cam.state.pivot
            assertNull(world.raycast(pivot, eye, excludeBody = skater.getComponent<RigidBody3D>()), "camera behind the ramp surface at $eye")
            val low = Vector3f(pivot).sub(0f, cam.probeRadius * 0.9f, 0f)
            val blocker = world.raycast(low, Vector3f(low).add(0f, 0f, -cam.state.distance), excludeBody = skater.getComponent<RigidBody3D>())
            assertEquals(pipe, blocker?.gameObject, "the quarter pipe should be what blocks the arm")
        } finally {
            world.destroy()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun dt() = 1f / 60f
}
