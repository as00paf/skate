package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpotCameraSystemTest {

    private val dt = 1f / 60f
    private val tuning = SpotCameraTuning()
    private val scene = Scene("test")
    private val rider = GameObject("Rider").addComponent(Transform(Vector3f())).addComponent(PlayerController())
    private val camera = GameObject(tuning.cameraName).addComponent(Transform(Vector3f(0f, 5f, 5f)))
    private val east = spot("East", 10f)
    private val west = spot("West", -10f)

    private fun spot(name: String, x: Float) =
        GameObject(name).addComponent(Transform(Vector3f(x, 2f, 0f))).also { it.tag = tuning.spotTag }

    private fun system(tuningOf: (GameObject) -> SpotCameraTuning? = { tuning }): SpotCameraSystem {
        listOf(rider, camera, east, west).forEach(scene::addChild)
        return SpotCameraSystem(PlayerController::class, tuningOf).also { it.init(scene) }
    }

    private val cameraPosition get() = camera.requireComponent<Transform>().translation
    private val riderPosition get() = rider.requireComponent<Transform>().translation

    @Test
    fun editMode_LeavesTheCameraAlone() {
        val system = system()
        val manager = SystemManager().apply { addSystem(system); start(); loadScene(scene) }

        manager.update(dt)

        assertEquals(Vector3f(0f, 5f, 5f), cameraPosition)
        assertNull(system.spot)
    }

    @Test
    fun playing_CutsToTheNearestSpot_AtMaxDistance() {
        val system = system()
        scene.isRunning = true

        system.update(dt)

        assertSame(east, system.spot)
        assertEquals(Vector3f(9f, 2f, 0f), cameraPosition)
    }

    @Test
    fun enteringAnotherZone_CutsToItsSpot_KeepingMinDistance() {
        val system = system()
        scene.isRunning = true
        system.update(dt)

        riderPosition.set(-8f, 0f, 0f)
        system.update(dt)

        assertSame(west, system.spot)
        assertEquals(Vector3f(-11f, 2f, 0f), cameraPosition)
    }

    @Test
    fun withinTheSameZone_TheCameraEasesInsteadOfCutting() {
        val system = system()
        scene.isRunning = true
        system.update(dt)

        riderPosition.set(2f, 0f, 0f)
        system.update(dt)

        assertSame(east, system.spot)
        val x = cameraPosition.x
        assertTrue(x > 9f && x < 10f, "eased between the old and new goal, was $x")
    }

    @Test
    fun aRiderWithoutTuning_HasNoSpotCamera() {
        val system = system { null }
        scene.isRunning = true

        system.update(dt)

        assertEquals(Vector3f(0f, 5f, 5f), cameraPosition)
        assertNull(system.spot)
    }
}
