package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.StaticCeilings
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParkourLowCeilingCameraTest {

    private val dt = 1f / 60f

    private fun follow(fromZ: Float, toZ: Float, speed: Float) {
        NativeLibraryLoader().loadNativeLibrary()
        val debug = mockk<DebugRenderer>(relaxed = true)
        val world = BulletPhysics3D(debug)
        try {
            val course = ParkourTemplate.course(prefabsOver(pathEchoAssets()))
            val scene = Scene("Course")
            course.children.filter { it.getComponent<BoxCollider3D>() != null && it.name != ParkourTemplate.RUNNER }
                .forEach(scene::addChild)
            val runner = GameObject(ParkourTemplate.RUNNER).addComponent(Transform(Vector3f(0f, 0f, fromZ)))
            runner.requireComponent<Transform>().rotation.y = 180f
            scene.addChild(runner)
            val courseCamera = course.children.single { it.name == ParkourTemplate.CAMERA }
            val authored = courseCamera.requireComponent<FollowCameraComponent>()
            val camera = GameObject(ParkourTemplate.CAMERA).addComponent(Transform()).addComponent(authored)
            scene.addChild(camera)
            val physics = PhysicsSystem(debug, physics3d = world)
            val system = FollowCameraSystem(
                CameraProbe(physics::sphereCast),
                playerSettings = { CameraSettings.DEFAULT },
                ceilings = StaticCeilings(physics.groundQueries),
            )
            physics.init(scene)
            system.init(scene)
            scene.isRunning = true
            physics.fixedUpdate(dt)

            var z = fromZ
            while (z > toZ) {
                runner.requireComponent<Transform>().translation.z = z
                system.update(dt)
                val eye = camera.requireComponent<Transform>().translation
                val body = Vector3f(0f, 0.4f, z)
                assertNull(world.raycast(eye, body)?.gameObject?.name, "runner at $body hidden from the camera at $eye")
                assertTrue(eye.distance(body) > 2f, "camera at $eye on top of the runner at $body")
                z -= speed * dt
            }
        } finally {
            world.destroy()
        }
    }

    @Test
    fun ParkourCamera_SlideBar_KeepsTheRunnerInView() =
        follow(ParkourTemplate.SLIDE_Z + 6f, ParkourTemplate.SLIDE_Z - 10f, speed = 8f)

    @Test
    fun ParkourCamera_CrawlTunnel_KeepsTheRunnerInView() =
        follow(ParkourTemplate.CRAWL_Z + 5f, ParkourTemplate.CRAWL_Z - 12f, speed = 0.9f)
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
