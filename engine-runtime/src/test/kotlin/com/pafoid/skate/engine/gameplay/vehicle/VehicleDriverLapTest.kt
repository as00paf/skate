package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class VehicleDriverLapTest {
    private val body = FakeBodyHandle()
    private val wheel = WheelState()
    private val driver = VehicleDriverComponent(driving = false)
    private val path = DrivingPathComponent()
    private val system = VehicleDriverSystem {}
    private val scene = Scene("Race")

    init {
        val track = GameObject("Track").addComponent(Transform()).addComponent(path)
        for (i in 0 until 12) {
            val angle = (2.0 * PI * i / 12).toFloat()
            val point = Vector3f(30f * cos(angle), 0f, -30f * sin(angle))
            track.addChild(GameObject("Point_$i").addComponent(Transform(point)))
        }
        val vehicle = VehicleComponent().apply { wheelStates = listOf(wheel) }
        val car = GameObject("Car").addComponent(Transform()).addComponent(vehicle).addComponent(driver)
            .addComponent(RigidBody3D(100f).apply { rawBody = body })
        scene.addChild(track)
        scene.addChild(car)
        SystemManager().apply { addSystem(system); loadScene(scene); start() }
        path.refresh()
    }

    private fun driveTo(distance: Float, grounded: Boolean = true) {
        wheel.grounded = grounded
        body.setLocation(requireNotNull(path.line).pointAt(distance))
        system.fixedUpdate(DT)
    }

    @Test
    fun VehicleDriver_PutBackBeforeTheStartLine_DoesNotCountTheLapTwice() {
        driveTo(-20f)
        driveTo(-10f)
        driveTo(-1f)
        driveTo(2f, grounded = false)
        assertEquals(1, driver.lap)

        driver.recovery.askToBePutBack()
        system.fixedUpdate(DT)
        assertEquals(0, driver.lap)
        assertEquals(requireNotNull(path.line).length - 1f, driver.distance, 0.1f)

        driveTo(2f)
        assertEquals(1, driver.lap)
    }

    @Test
    fun VehicleDriver_WhilePutBackWhereACarIsParked_GoesFurtherBackAlsoOverTheLine() {
        driveTo(-2f)
        driveTo(3f)
        assertEquals(1, driver.lap)
        val parked = FakeBodyHandle(requireNotNull(path.line).pointAt(3f))
        scene.addChild(
            GameObject("Parked").addComponent(Transform()).addComponent(VehicleComponent())
                .addComponent(RigidBody3D(100f).apply { rawBody = parked }),
        )
        driver.recovery.askToBePutBack()
        repeat(2 * 60) { system.fixedUpdate(DT) }
        assertEquals(3f, driver.distance, 0.1f)
        repeat(6 * 60) { if (driver.lap == 1) system.fixedUpdate(DT) }
        assertEquals(0, driver.lap)
        assertTrue(driver.distance > requireNotNull(path.line).length - 10f, "at ${driver.distance}")
    }

    @Test
    fun VehicleDriver_CountingAfreshJustPastTheLine_StartsBehindItWithoutLosingALap() {
        driveTo(-5f)
        driveTo(2f)
        assertEquals(1, driver.lap)

        driver.countFrom(0)
        driveTo(-8f)
        assertEquals(0, driver.lap)
        driveTo(1f)
        assertEquals(1, driver.lap)
        assertTrue(driver.distance < 2f)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
