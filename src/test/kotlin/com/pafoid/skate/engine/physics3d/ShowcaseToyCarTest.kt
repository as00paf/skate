package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.atan2

/**
 * PHY-19c: the Feature Showcase toy car (its template VehicleComponent, chassis mass and box) drives alike on Bullet
 * (engine solver) and Jolt (native vehicle), with the throttle the showcase script gives on I, so the manual test in
 * docs/testing/PHY-23-19c.md holds on both backends. FeatureShowcaseDrivingTest covers the script on Bullet.
 */
class ShowcaseToyCarTest {

    private class Drive(val metresIn1s: Float, val speedAfter1s: Float, val speedAfterBrake: Float, val yawAfterTurn: Float)

    private fun templateCar(): GameObject {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })
        return scene.children.single { it.name == FeatureShowcase.VEHICLE_CAR }
    }

    private fun drive(backend: PhysicsBackend): Drive {
        val template = templateCar()
        val vehicle = template.getComponent<VehicleComponent>()!!.settingsSnapshot()
        val shape = template.getComponent<Transform>()!!
        val body = RigidBody3D(template.getComponent<RigidBody3D>()!!.mass)
        val scene = Scene()
        scene.addChild(GameObject("Ground").apply {
            addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
            addComponent(RigidBody3D(0f, BodyType.Static))
            addComponent(BoxCollider3D(Vector3f(30f, 0.5f, 30f)))
        })
        scene.addChild(GameObject("Car").apply {
            addComponent(Transform(Vector3f(0f, 0.8f, 0f), Vector3f(shape.scale)))
            addComponent(body)
            addComponent(BoxCollider3D(Vector3f(1f)))
            addComponent(vehicle)
        })
        val world = PhysicsBackends.create(backend)
        val system = PhysicsSystem(mockk(relaxed = true), null, world)
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        fun seconds(s: Float) = repeat((s * 60).toInt()) { system.fixedUpdate(1f / 60f) }

        seconds(1f)
        assertTrue(vehicle.wheelStates.all { it.grounded }, "$backend: the toy rests on its four wheels")
        val start = body.getWorldPosition()
        // ShowcaseVehicle.kts: I gives throttle 0.8 at rest
        vehicle.throttle = 0.8f
        seconds(1f)
        val metres = body.getWorldPosition().distance(start)
        val speed = body.linearVelocity.length()
        vehicle.throttle = 0f
        vehicle.brake = 1f
        seconds(1f)
        val braked = body.linearVelocity.length()
        vehicle.brake = 0f
        vehicle.throttle = 0.8f
        vehicle.steering = 1f
        seconds(1f)
        val f = Vector3f(0f, 0f, 1f).rotate(body.rawBody!!.getRotation(org.joml.Quaternionf()))
        val yaw = Math.toDegrees(atan2(f.x, f.z).toDouble()).toFloat()
        world.destroy()
        return Drive(metres, speed, braked, yaw)
    }

    @Test
    fun toyCar_PullsAwayBrakesAndTurnsRight_AlikeOnBulletAndJolt() {
        val bullet = drive(PhysicsBackend.BULLET)
        val jolt = drive(PhysicsBackend.JOLT)

        for ((backend, d) in listOf(PhysicsBackend.BULLET to bullet, PhysicsBackend.JOLT to jolt)) {
            assertTrue(d.metresIn1s > 1.5f, "$backend: 1 s of throttle moved the toy ${d.metresIn1s} m")
            assertTrue(d.speedAfter1s in 2f..6f, "$backend: speed after 1 s ${d.speedAfter1s} m/s")
            assertTrue(d.speedAfterBrake < 0.3f, "$backend: 1 s of brake left ${d.speedAfterBrake} m/s")
            assertTrue(d.yawAfterTurn < -20f, "$backend: steering right turns the toy right (yaw ${d.yawAfterTurn}°)")
        }
        assertEquals(jolt.metresIn1s, bullet.metresIn1s, jolt.metresIn1s * 0.1f, "metres in 1 s")
        assertEquals(jolt.speedAfter1s, bullet.speedAfter1s, jolt.speedAfter1s * 0.1f, "speed after 1 s")
    }
}
