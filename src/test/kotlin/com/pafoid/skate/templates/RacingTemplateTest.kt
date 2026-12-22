package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.atan2

class RacingTemplateTest {
    private fun carOf(scene: Scene): GameObject = scene.children.single { it.name == RacingTemplate.CAR }

    private fun vehicleOf(scene: Scene): VehicleComponent = carOf(scene).getComponent<VehicleComponent>()!!

    private val scene: Scene = RacingTemplate.circuit()

    /** Driving order, from the start straight's far end. */
    private val corners = listOf(
        Vector2f(RacingTemplate.CENTER_HALF_X, RacingTemplate.CENTER_HALF_Z),
        Vector2f(-RacingTemplate.CENTER_HALF_X, RacingTemplate.CENTER_HALF_Z),
        Vector2f(-RacingTemplate.CENTER_HALF_X, -RacingTemplate.CENTER_HALF_Z),
        Vector2f(RacingTemplate.CENTER_HALF_X, -RacingTemplate.CENTER_HALF_Z),
    )

    @Test
    fun `the centre line is a 280 m loop and every gate sits on it, pointing round the loop`() {
        val length = corners.indices.sumOf { corners[it].distance(corners[(it + 1) % corners.size]).toDouble() }
        assertEquals(280.0, length, 1e-3)
        assertEquals(4, RacingTemplate.GATES.size)
        RacingTemplate.GATES.forEachIndexed { i, gate ->
            val obj = scene.children.single { it.name == gate.name }
            val t = obj.getComponent<Transform>()!!
            assertEquals(Vector3f(gate.x, 0f, gate.z), t.translation, gate.name)
            assertEquals(gate.yaw, t.rotation.y, gate.name)
            val onX = abs(abs(gate.x) - RacingTemplate.CENTER_HALF_X) < 1e-4f && abs(gate.z) <= RacingTemplate.CENTER_HALF_Z
            val onZ = abs(abs(gate.z) - RacingTemplate.CENTER_HALF_Z) < 1e-4f && abs(gate.x) <= RacingTemplate.CENTER_HALF_X
            assertTrue(onX || onZ, "${gate.name} is on the centre line")
            val (dx, dz) = gate.direction
            val corner = corners[i]
            assertTrue((corner.x - gate.x) * dx + (corner.y - gate.z) * dz > 0f, "${gate.name} points toward corner $corner")
            assertEquals(4, obj.children.size, "${gate.name}: two posts, a banner and a line")
        }
        assertEquals("${RacingTemplate.GATE_PREFIX}0", RacingTemplate.GATES.first().name, "gate 0 is the start/finish line")
    }

    @Test
    fun `the car starts on the start straight before the line, with its vehicle, body and chase camera`() {
        val car = carOf(scene)
        val start = car.getComponent<Transform>()!!.translation
        val gate = RacingTemplate.GATES.first()
        assertEquals(gate.x, start.x, 1e-4f, "on the start line's centre")
        assertTrue(start.z < gate.z, "behind the start line")
        assertEquals(RacingTemplate.CAR_MASS, car.getComponent<RigidBody3D>()!!.mass)
        assertEquals(RacingTemplate.CAR_HALF_EXTENTS, car.getComponent<BoxCollider3D>()!!.halfExtents)
        val vehicle = vehicleOf(scene)
        assertEquals(4, vehicle.wheels.size)
        assertEquals(vehicle.wheels.indices.map { "Wheel_$it" }, car.children.filter { it.name.startsWith("Wheel_") }.map { it.name },
            "one wheel object per wheel, by index")
        car.children.filter { it.name.startsWith("Wheel_") }.forEachIndexed { i, w ->
            val visual = w.getComponent<VehicleWheelComponent>()!!
            assertEquals(i, visual.wheel, w.name)
            assertEquals(RacingTemplate.WHEEL_REST_ROTATION, visual.restRotation, "${w.name}: the cylinder lies on its side")
            assertTrue(visual.followSteering && visual.followSuspension && visual.spin, w.name)
        }
        assertEquals(Vector3f(1f), car.getComponent<Transform>()!!.scale, "an unscaled car root, so spinning wheels are not skewed")
        val camera = scene.children.single { it.name == RacingTemplate.CAMERA }
        assertTrue(camera.getComponent<CameraComponent>()!!.isDefault)
        assertEquals(RacingTemplate.CAR, camera.getComponent<FollowCameraComponent>()!!.targetName)
    }

    @Test
    fun `every circuit box is static and solid`() {
        RacingTemplate.TRACK.forEach { box ->
            val obj = scene.children.single { it.name == box.name }
            assertEquals(BodyType.Static, obj.getComponent<RigidBody3D>()!!.bodyType, box.name)
            assertTrue(obj.getComponent<BoxCollider3D>() != null, box.name)
        }
    }

    @Test
    fun `the surface patches lie flat across the back straight, each a solid box with its surface's material`() {
        val strip = RacingTemplate.SURFACE_STRIP
        assertEquals(listOf("concrete", "dirt", "gravel", "grass", "sand", "snow", "water"), strip.map { it.surface })
        assertEquals("asphalt", RacingTemplate.TRACK.single { it.name == "Ground" }.surface)
        strip.forEach { box ->
            val obj = scene.children.single { it.name == box.name }
            assertEquals(BodyType.Static, obj.getComponent<RigidBody3D>()?.bodyType, box.name)
            assertTrue(obj.getComponent<BoxCollider3D>() != null, box.name)
            assertEquals(box.surface, obj.getComponent<RenderComponent>()?.material?.surface, box.name)
            val top = box.center.y + box.half.y
            assertEquals(RacingTemplate.PATCH_TOP, top, 1e-6f, "${box.name}: just above the asphalt")
            assertEquals(-RacingTemplate.CENTER_HALF_X, box.center.x, "${box.name}: across the -X straight")
            assertTrue(abs(box.center.z) - box.half.z > 1f, "${box.name}: clear of Gate_2's line")
        }
    }

    @Test
    fun `the project's actions drive, steer and restart from keys and the gamepad`() {
        val actions = RacingTemplate.inputActions.actions.associateBy { it.id }
        assertEquals(ActionKind.AXIS, actions.getValue(RacingTemplate.DRIVE_ACTION).kind)
        assertEquals(ActionKind.AXIS, actions.getValue(RacingTemplate.STEER_ACTION).kind)
        val ids = listOf(RacingTemplate.DRIVE_ACTION, RacingTemplate.STEER_ACTION, RacingTemplate.HANDBRAKE_ACTION, RacingTemplate.RESET_ACTION)
        ids.forEach { id ->
            val bindings = actions.getValue(id).defaults
            assertTrue(bindings.any { it is ActionBinding.Key }, "$id has a key")
            assertTrue(bindings.any { it is ActionBinding.GamepadAxis || it is ActionBinding.GamepadButton }, "$id has a gamepad binding")
        }
        val script = RacingTemplate::class.java.getResource(RacingTemplate.SCRIPT_RESOURCE)!!.readText()
        ids.forEach {
            assertTrue(script.contains("\"$it\""), "race.kts reads $it")
        }
        assertTrue(script.contains("val LAPS = ${RacingTemplate.LAPS}"), "race.kts counts the template's laps")
        assertTrue(script.contains("\"${RacingTemplate.CAR}\"") && script.contains("\"${RacingTemplate.GATE_PREFIX}"))
    }

    @Test
    fun `the car drives a whole lap through the gates in order on Bullet`() = lap(PhysicsBackend.BULLET)

    @Test
    fun `the car drives a whole lap through the gates in order on Jolt`() = lap(PhysicsBackend.JOLT)

    /** Checks the gates with the script's rule: crossing a gate's line forward, within [GATE_HALF_WIDTH] of its centre. */
    private fun lap(backend: PhysicsBackend) {
        val car = carOf(scene)
        val body = car.getComponent<RigidBody3D>()!!
        val vehicle = vehicleOf(scene)
        val world = PhysicsBackends.create(backend)
        val system = PhysicsSystem(mockk(relaxed = true), null, world)
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        val dt = 1f / 60f
        try {
            repeat(60) { system.fixedUpdate(dt) }
            assertTrue(vehicle.wheelStates.all { it.grounded }, "$backend: the car rests on its four wheels")

            val wheels = car.children.filter { it.name.startsWith("Wheel_") }.map { it.getComponent<Transform>()!! }
            val turn = FloatArray(wheels.size)
            val rimLow = FloatArray(wheels.size) { 1f }
            val rimHigh = FloatArray(wheels.size) { -1f }
            val passed = mutableListOf<Int>()
            val surfaces = mutableSetOf<String>()
            var next = 0
            var previous = body.getWorldPosition()
            var steps = 0
            while (passed.size < RacingTemplate.GATES.size + 1 && steps < 90 * 60) {
                val p = body.getWorldPosition()
                val forward = Vector3f(0f, 0f, 1f).rotate(body.rawBody!!.getRotation(Quaternionf()))
                val target = ahead(Vector2f(p.x, p.z), LOOK_AHEAD)
                val toTarget = Vector3f(target.x - p.x, 0f, target.y - p.z)
                val cross = forward.z * toTarget.x - forward.x * toTarget.z
                val angle = atan2(cross, forward.x * toTarget.x + forward.z * toTarget.z)
                // A target to the right (toward -X when facing +Z) needs positive steering.
                vehicle.steering = (-angle * 2f).coerceIn(-1f, 1f)
                val speed = body.linearVelocity.dot(forward)
                vehicle.throttle = ((CRUISE - speed) * 0.3f).coerceIn(0f, 1f)
                vehicle.brake = if (speed > CRUISE + 2f) 0.5f else 0f
                system.fixedUpdate(dt)
                system.onFrame(dt, 1f) // the frame pass places the wheel objects
                steps++
                vehicle.wheelStates.filter { it.grounded }.mapNotNullTo(surfaces) { it.contactSurface }

                wheels.forEachIndexed { i, t ->
                    val q = Quaternionf().rotationXYZ(Math.toRadians(t.rotation.x.toDouble()).toFloat(),
                        Math.toRadians(t.rotation.y.toDouble()).toFloat(), Math.toRadians(t.rotation.z.toDouble()).toFloat())
                    // The cylinder's axis (its Y) is the axle; its X is a rim point, which goes round as the wheel spins.
                    val axle = Vector3f(0f, 1f, 0f).rotate(q)
                    turn[i] = maxOf(turn[i], abs(axle.z))
                    val rim = Vector3f(1f, 0f, 0f).rotate(q)
                    rimLow[i] = minOf(rimLow[i], rim.y)
                    rimHigh[i] = maxOf(rimHigh[i], rim.y)
                }
                val now = body.getWorldPosition()
                assertTrue(abs(now.x) < RacingTemplate.CENTER_HALF_X + RacingTemplate.TRACK_HALF_WIDTH &&
                    abs(now.z) < RacingTemplate.CENTER_HALF_Z + RacingTemplate.TRACK_HALF_WIDTH, "$backend: inside the outer walls at $now")
                assertTrue(abs(now.x) > RacingTemplate.CENTER_HALF_X - RacingTemplate.TRACK_HALF_WIDTH ||
                    abs(now.z) > RacingTemplate.CENTER_HALF_Z - RacingTemplate.TRACK_HALF_WIDTH, "$backend: off the infield at $now")
                val gate = RacingTemplate.GATES[next]
                if (crossed(gate, previous, now)) {
                    passed += next
                    next = (next + 1) % RacingTemplate.GATES.size
                }
                previous = now
            }
            assertEquals(listOf(0, 1, 2, 3, 0), passed, "$backend: gates passed in ${steps * dt} s, car at ${body.getWorldPosition()}")
            assertTrue(vehicle.wheelStates.count { it.grounded } >= 3, "$backend: still on its wheels")
            val strip = RacingTemplate.SURFACE_STRIP.map { it.surface }
            assertEquals((strip + "asphalt").toSet(), surfaces, "$backend: tyres on the asphalt and every patch")
            vehicle.wheels.forEachIndexed { i, w ->
                assertTrue(rimLow[i] < -0.9f && rimHigh[i] > 0.9f, "$backend: wheel $i spins (rim height ${rimLow[i]}..${rimHigh[i]})")
                if (w.steerable) assertTrue(turn[i] > 0.15f, "$backend: front wheel $i steers into the corners (axle turn ${turn[i]})")
                else assertTrue(turn[i] < 0.02f, "$backend: rear wheel $i stays straight (axle turn ${turn[i]})")
                val t = wheels[i].translation
                assertTrue(t.y < w.offset.y && t.y >= w.offset.y - w.suspensionMaxLength - 1e-4f, "$backend: wheel $i hangs on its suspension, y ${t.y}")
            }
        } finally {
            world.destroy()
        }
    }

    private fun crossed(gate: RacingTemplate.Gate, from: Vector3f, to: Vector3f): Boolean {
        val (dx, dz) = gate.direction
        val before = (from.x - gate.x) * dx + (from.z - gate.z) * dz
        val after = (to.x - gate.x) * dx + (to.z - gate.z) * dz
        val across = (to.x - gate.x) * dz - (to.z - gate.z) * dx
        return before < 0f && after >= 0f && abs(across) <= GATE_HALF_WIDTH
    }

    private fun ahead(p: Vector2f, distance: Float): Vector2f {
        // The start straight runs from the last corner to the first.
        val loop = listOf(corners.last()) + corners
        var best = 0
        var bestT = 0f
        var bestD = Float.MAX_VALUE
        for (i in 0 until loop.size - 1) {
            val a = loop[i]
            val b = loop[i + 1]
            val ab = Vector2f(b).sub(a)
            val t = (Vector2f(p).sub(a).dot(ab) / ab.lengthSquared()).coerceIn(0f, 1f)
            val d = Vector2f(ab).mul(t).add(a).distance(p)
            if (d < bestD) { bestD = d; best = i; bestT = t }
        }
        var i = best
        var left = distance + bestT * loop[i].distance(loop[i + 1])
        while (true) {
            val a = loop[i]
            val b = loop[i + 1]
            val len = a.distance(b)
            if (left <= len) return Vector2f(b).sub(a).mul(left / len).add(a)
            left -= len
            i = (i + 1) % (loop.size - 1)
        }
    }

    private companion object {
        const val LOOK_AHEAD = 12f
        const val CRUISE = 9f
        const val GATE_HALF_WIDTH = 6.5f
    }
}
