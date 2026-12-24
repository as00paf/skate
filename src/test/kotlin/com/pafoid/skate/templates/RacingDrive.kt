package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.vehicle.TyreEffectsSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.marks.MarkKind
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import kotlin.math.asin

internal class RacingDrive(
    backend: PhysicsBackend,
    start: Vector3f = RacingTemplate.START,
    yaw: Float = 0f,
    private val scene: Scene = RacingTemplate.circuit(),
) : AutoCloseable {
    private val car = scene.children.single { it.name == RacingTemplate.CAR }
    private val carTransform = requireNotNull(car.getComponent<Transform>())
    private val world = PhysicsBackends.create(backend)
    private val physics = PhysicsSystem(mockk(relaxed = true), null, world)
    private val transforms = TransformSystem()
    private val tyreEffects = TyreEffectsSystem()
    private val listener = Transform()
    private val clips = mutableListOf<String>()
    private val al = FakeAudioBackend()
    private val audio: AudioSystem

    val body = requireNotNull(car.getComponent<RigidBody3D>())
    val vehicle = requireNotNull(car.getComponent<VehicleComponent>())
    val position: Vector3f get() = body.getWorldPosition()
    val speed: Float get() = body.linearVelocity.length()

    val leanLeftDegrees: Float get() = Math.toDegrees(asin(-rotated(1f, 0f, 0f).y).toDouble()).toFloat()

    val wheelSurfaces: Set<String?>
        get() = vehicle.wheelStates.filter { it.grounded }.map { it.contactSurface }.toSet()

    val skidMarks: Int get() = scene.surfaceMarks.segmentCount(MarkKind.SKID)

    val smokingWheels: Int get() = scene.children.count { it.name.startsWith(TyreEffectsSystem.SMOKE_NAME) }

    init {
        carTransform.translation.set(start)
        carTransform.rotation.y = yaw
        val logger = mockk<LoggerService>(relaxed = true)
        val cameras = mockk<CameraManager>(relaxed = true)
        every { cameras.camera } returns CameraComponent()
        every { cameras.transform } returns listener
        val assets = mockk<AssetsManager>(relaxed = true)
        every { assets.getSound(any()) } answers {
            val path = firstArg<String>()
            if (path !in clips) clips += path
            SoundBuffer(path).apply { bufferId = FIRST_BUFFER + clips.indexOf(path) }
        }
        val defaults = EngineDefaultResolver()
        audio = AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, cameras, eventSystem = EventSystem(logger),
            localPath = { defaults.resolve(it)?.path ?: it },
        )
        SystemManager().apply {
            addSystem(physics)
            addSystem(tyreEffects)
            loadScene(scene)
            start()
        }
        scene.start()
        audio.init(scene)
        step(SETTLE_STEPS)
    }

    fun rotated(x: Float, y: Float, z: Float): Vector3f =
        Vector3f(x, y, z).rotate(requireNotNull(body.rawBody).getRotation(Quaternionf()))

    fun step(count: Int = 1) = repeat(count) {
        physics.fixedUpdate(DT)
        tyreEffects.fixedUpdate(DT)
        physics.onFrame(DT, 1f)
        transforms.updateTransform(carTransform)
        listener.translation.set(position)
        transforms.updateTransform(listener)
        audio.update(DT)
    }

    fun surfacesHeard(kind: String): Set<String> = heard(kind).map { it.parentFile.name }.toSet()

    fun engineHeard(): List<String> = heard("engine").map { it.nameWithoutExtension }

    private fun heard(kind: String): List<File> = al.playing
        .filter { it.gain > AUDIBLE_GAIN }
        .mapNotNull { clips.getOrNull(it.buffer - FIRST_BUFFER) }
        .map { File(it) }
        .filter { it.name.startsWith("${kind}_") }

    override fun close() = world.destroy()

    companion object {
        const val DT = 1f / 60f
        private const val SETTLE_STEPS = 60
        private const val FIRST_BUFFER = 100
        private const val AUDIBLE_GAIN = 0.02f
    }
}
