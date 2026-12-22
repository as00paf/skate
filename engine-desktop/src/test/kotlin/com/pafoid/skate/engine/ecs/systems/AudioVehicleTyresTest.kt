package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * A car plays one tyre loop and one skid loop on the surfaces under its wheels, on a fake OpenAL device: the
 * wheel states are set by hand, as the physics backends fill them.
 */
class AudioVehicleTyresTest {

    private val dir = createTempDirectory("aud35").toFile()
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(set: String): String {
        val path = File(dir, "$set.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 100 + buffers.size
        return path
    }

    private val sets = listOf(
        "surface.asphalt.tyre", "surface.gravel.tyre", "surface.asphalt.skid", "surface.gravel.skid",
        "surface.asphalt.roll", "surface.asphalt.slide",
    ).associateWith { listOf(clip(it)) }

    private fun buffer(set: String): Int = buffers.getValue(sets.getValue(set).single())

    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = buffers[firstArg()] ?: 1 } }
    }
    private val transforms = TransformSystem()
    private val scene = Scene("tyres").apply { isRunning = true }
    private val system = AudioSystem(
        AudioEngine(logger, al.backend), logger, assets, cameraManager, eventSystem = EventSystem(logger),
    ).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.surfaceAudio = SurfaceAudioConfig(
            clips = sets, minDistance = 50f, maxDistance = 100f, vehicleMaxDistance = 100f,
        )
        it.init(scene)
    }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun frames(count: Int = 30) = repeat(count) {
        scene.children.forEach { go -> go.getComponent<Transform>()?.let { transforms.updateTransform(it) } }
        transforms.updateTransform(camera)
        system.update(1f / 60f)
    }

    private fun playing(set: String) = al.sources.values.filter { it.buffer == buffer(set) && it.isPlaying }

    private class Car(val go: GameObject, val vehicle: VehicleComponent, val body: FakeBodyHandle) {
        /** Every wheel rolls at the car's [speed] on [surfaces] (front left, front right, rear left, rear right). */
        fun roll(speed: Float, vararg surfaces: String?, load: Float = 3500f) {
            body.linearVelocity.set(0f, 0f, speed)
            vehicle.wheelStates.forEachIndexed { i, w ->
                w.grounded = surfaces[i] != null
                w.contactSurface = surfaces[i]
                w.contactPoint.set(vehicle.wheels[i].offset).add(0f, -0.5f, 0f)
                w.load = if (w.grounded) load else 0f
                w.angularVelocity = speed / vehicle.wheels[i].radius
                w.lateralSlip = 0f
            }
        }
    }

    private fun car(): Car {
        val body = FakeBodyHandle(Vector3f(), mass = 1500f)
        val vehicle = VehicleComponent().also { it.wheelStates = it.wheels.map { WheelState() } }
        val go = GameObject("Car").addComponent(Transform()).addComponent(RigidBody3D(1500f).also { it.rawBody = body })
            .addComponent(vehicle)
        scene.addChild(go)
        return Car(go, vehicle, body)
    }

    @Test
    fun ACarRollingOnAsphalt_PlaysOneTyreLoop_FasterIsHigher_AndNoSkid() {
        val car = car()
        car.roll(5f, "asphalt", "asphalt", "asphalt", "asphalt")
        frames()
        val tyre = playing("surface.asphalt.tyre").single()
        assertTrue(tyre.looping)
        val slow = tyre.pitch
        val quiet = tyre.gain
        assertTrue(playing("surface.asphalt.skid").isEmpty(), "rolling straight does not skid")
        assertTrue(playing("surface.asphalt.roll").isEmpty(), "a car is not a skateboard")

        car.roll(20f, "asphalt", "asphalt", "asphalt", "asphalt")
        frames()
        val fast = playing("surface.asphalt.tyre").single()
        assertTrue(fast.pitch > slow && fast.gain > quiet, "pitch $slow -> ${fast.pitch}, gain $quiet -> ${fast.gain}")
        assertEquals(1, al.playing.size, "one voice for four wheels")
    }

    @Test
    fun WheelsOnTwoSurfaces_CrossFadeTheirTyreLoopsByLoad() {
        val car = car()
        car.roll(10f, "asphalt", "asphalt", "gravel", "gravel")
        frames()
        val asphalt = playing("surface.asphalt.tyre").single().gain
        val gravel = playing("surface.gravel.tyre").single().gain
        assertEquals(asphalt, gravel, 1e-4f, "equal load, equal share")

        car.roll(10f, "gravel", "gravel", "gravel", "gravel")
        frames(60)
        assertTrue(playing("surface.asphalt.tyre").isEmpty(), "the asphalt layer faded out and was released")
        assertEquals(1, playing("surface.gravel.tyre").size)
    }

    @Test
    fun LockedRearWheels_Skid_OnTheSurfaceUnderTheCar() {
        val car = car()
        car.roll(15f, "gravel", "gravel", "gravel", "gravel")
        car.vehicle.wheelStates[2].angularVelocity = 0f
        car.vehicle.wheelStates[3].angularVelocity = 0f
        frames()
        assertEquals(1, playing("surface.gravel.skid").size)
        assertTrue(playing("surface.asphalt.skid").isEmpty())

        car.roll(15f, "gravel", "gravel", "gravel", "gravel")
        frames(60)
        assertTrue(playing("surface.gravel.skid").isEmpty(), "grip again: the skid fades out")
    }

    @Test
    fun ACarInTheAir_FadesItsLoopsOut_AndARemovedCarIsReleased() {
        val car = car()
        car.roll(10f, "asphalt", "asphalt", "asphalt", "asphalt")
        frames()
        assertEquals(1, playing("surface.asphalt.tyre").size)
        car.roll(10f, null, null, null, null)
        frames(60)
        assertTrue(al.playing.isEmpty(), "airborne: silent")

        car.roll(10f, "asphalt", "asphalt", "asphalt", "asphalt")
        frames()
        assertEquals(1, playing("surface.asphalt.tyre").size)
        scene.removeChild(car.go)
        frames(60)
        assertTrue(al.playing.isEmpty(), "a car that left the scene stops")
    }
}
