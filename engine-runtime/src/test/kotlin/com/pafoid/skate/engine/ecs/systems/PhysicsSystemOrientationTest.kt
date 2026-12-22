package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.EulerMath
import com.pafoid.skate.engine.utils.toRadiansF
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class PhysicsSystemOrientationTest {

    @Test
    fun writeBack_BodyTurningThroughGimbalAngle_KeepsContinuousPose() {
        NativeLibraryLoader().loadNativeLibrary()
        val scene = Scene()
        val go = GameObject("Spinner")
        val transform = Transform().apply { rotation.set(0f, 85f, 0f) }
        go.addComponent(transform)
        val body = RigidBody3D(1f).apply { gravityScale = 0f }
        go.addComponent(body)
        scene.addChild(go)
        val manager = SystemManager()
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
        manager.addSystem(physics)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        physics.fixedUpdate(1f / 60f)
        physics.onFrame(0f, 1f)

        val previous = Vector3f(transform.rotation)
        val previousQ = Quaternionf(transform.orientation)
        var crossed = false
        for (step in 1..60) {
            body.setRotation(Quaternionf().rotationY((85f + step * 0.5f).toRadiansF()))
            physics.fixedUpdate(1f / 60f)
            physics.onFrame(0f, 0.5f)
            physics.onFrame(0f, 1f)
            val r = transform.rotation
            assertTrue(abs(r.x - previous.x) < 2f && abs(r.y - previous.y) < 2f && abs(r.z - previous.z) < 2f) {
                "Euler view jumped from $previous to $r"
            }
            assertTrue(abs(Quaternionf(transform.orientation).dot(previousQ)) > 0.999f) { "pose jumped at $r" }
            val rebuilt = EulerMath.quatFromEulerDegrees(r)
            val matches = abs(rebuilt.dot(Quaternionf(transform.orientation))) > 0.99999f
            assertTrue(matches) { "Euler view $r does not match the pose" }
            if (r.y > 91f || (abs(r.x) > 90f && r.y < 89f)) crossed = true
            previous.set(r)
            previousQ.set(transform.orientation)
        }
        assertTrue(crossed) { "the body never turned past 90°: ${transform.rotation}" }
        val world = body.getRotation()
        assertEquals(1f, abs(world.dot(Quaternionf(transform.orientation))), 1e-3f)
    }
}
