package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class RacingRunoffTest {
    private val track = "asphalt"

    private fun covers(box: RacingTemplate.TrackBox, x: Float, z: Float) =
        abs(x - box.center.x) < box.half.x && abs(z - box.center.z) < box.half.z

    @Test
    fun `the run-off fills the band between the asphalt and the walls once, with solid boxes of its surfaces`() {
        val scene = RacingTemplate.circuit()
        RacingTemplate.RUNOFF.forEach { box ->
            val placed = scene.children.single { it.name == box.name }
            assertEquals(BodyType.Static, placed.getComponent<RigidBody3D>()?.bodyType, box.name)
            assertNotNull(placed.getComponent<BoxCollider3D>(), box.name)
            assertEquals(box.surface, placed.getComponent<RenderComponent>()?.material?.surface, box.name)
            assertEquals(RacingTemplate.RUNOFF_TOP, box.center.y + box.half.y, 1e-6f, box.name)
        }
        val columns = (0 until RacingTemplate.WALL_X.toInt() * 2).map { it - RacingTemplate.WALL_X + 0.5f }
        val rows = (0 until RacingTemplate.WALL_Z.toInt() * 2).map { it - RacingTemplate.WALL_Z + 0.5f }
        for (x in columns) for (z in rows) {
            val outside = abs(x) > RacingTemplate.TRACK_EDGE_X || abs(z) > RacingTemplate.TRACK_EDGE_Z
            val count = RacingTemplate.RUNOFF.count { covers(it, x, z) }
            assertEquals(if (outside) 1 else 0, count, "run-off boxes at $x, $z")
        }
    }

    @Test
    fun `a car that misses the corner after either long straight ends up in gravel on Bullet`() =
        missBothCorners(PhysicsBackend.BULLET)

    @Test
    fun `a car that misses the corner after either long straight ends up in gravel on Jolt`() =
        missBothCorners(PhysicsBackend.JOLT)

    private fun missBothCorners(backend: PhysicsBackend) {
        val start = RacingTemplate.START
        missCorner(backend, start, 0f)
        missCorner(backend, Vector3f(-start.x, start.y, -start.z), 180f)
    }

    private fun missCorner(backend: PhysicsBackend, start: Vector3f, yaw: Float) {
        for (steering in listOf(0f, 1f)) RacingDrive(backend, start, yaw).use { drive ->
            val case = "$backend, yaw $yaw, steering $steering"
            drive.vehicle.throttle = 1f
            var steps = 0
            while (abs(drive.position.z) < BRAKE_TOO_LATE && steps++ < MAX_STEPS) drive.step()
            assertEquals(setOf<String?>(track), drive.wheelSurfaces, case)
            assertEquals(setOf(track), drive.surfacesHeard("tyre"), "$case: tyre sound")
            val speed = drive.body.linearVelocity.length()
            drive.vehicle.throttle = 0f
            drive.vehicle.brake = 1f
            drive.vehicle.steering = steering
            var tyre = emptySet<String>()
            var skid = emptySet<String>()
            repeat(BRAKING_STEPS) {
                drive.step()
                if (drive.wheelSurfaces == setOf<String?>("gravel")) {
                    tyre = tyre + drive.surfacesHeard("tyre")
                    skid = skid + drive.surfacesHeard("skid")
                }
            }
            val end = "$case: stopped at ${drive.position} from $speed m/s"
            assertEquals(setOf<String?>("gravel"), drive.wheelSurfaces, end)
            assertTrue("gravel" in tyre + skid, "$case: heard tyre $tyre, skid $skid")
        }
    }

    @Test
    fun `every run-off surface changes the wheel surface, the tyre sound and the skid sound on Bullet`() =
        driveEverySurface(PhysicsBackend.BULLET)

    @Test
    fun `every run-off surface changes the wheel surface, the tyre sound and the skid sound on Jolt`() =
        driveEverySurface(PhysicsBackend.JOLT)

    private fun driveEverySurface(backend: PhysicsBackend) {
        val boxes = RacingTemplate.RUNOFF.distinctBy { it.surface }
        val surfaces = setOf("dirt", "grass", "gravel", "concrete", "sand", "snow", "water")
        assertEquals(surfaces, boxes.map { it.surface }.toSet())
        boxes.forEach { box ->
            val start = Vector3f(box.center.x, RacingTemplate.START_HEIGHT, box.center.z - 2f)
            RacingDrive(backend, start).use { drive ->
                val case = "$backend, ${box.name}"
                val expected = setOf(box.surface)
                assertEquals(emptySet<String>(), drive.surfacesHeard("tyre"), "$case: silent at rest")
                drive.body.linearVelocity = Vector3f(0f, 0f, 3f)
                drive.step(30)
                assertEquals(expected, drive.wheelSurfaces, case)
                assertEquals(expected, drive.surfacesHeard("tyre"), "$case: tyre sound")
                drive.body.linearVelocity = Vector3f(0f, 0f, 6f)
                drive.vehicle.brake = 1f
                drive.vehicle.handBrake = 1f
                drive.step(8)
                assertEquals(expected, drive.wheelSurfaces, case)
                assertEquals(expected, drive.surfacesHeard("skid"), "$case: skid sound")
            }
        }
    }

    private companion object {
        const val BRAKE_TOO_LATE = 48f
        const val MAX_STEPS = 1200
        const val BRAKING_STEPS = 240
    }
}
