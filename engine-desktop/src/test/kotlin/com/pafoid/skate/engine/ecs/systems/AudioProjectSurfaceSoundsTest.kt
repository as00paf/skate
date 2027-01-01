package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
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
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** What a car on snow plays, read from the project folder as in the editor and from a pack as in an exported game. */
class AudioProjectSurfaceSoundsTest {
    @TempDir
    lateinit var dir: File

    private val engineRoot get() = File(dir, "engine")
    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val logger = mockk<LoggerService>(relaxed = true)

    @BeforeEach
    fun engineSound() {
        ProjectSurfaces.reset()
        write(File(engineRoot, "assets/Sounds/Surfaces/snow/tyre_01.wav"), "engine")
    }

    @AfterEach
    fun reset() = ProjectSurfaces.reset()

    private fun write(file: File, text: String) = file.apply { parentFile.mkdirs() }.writeText(text)

    private fun asset(path: String, text: String) = write(File(projectDir, "Assets/$path"), text)

    private val editor: AssetPaths by lazy {
        AssetPaths().apply {
            projectRoot = projectDir.absoluteFile
            engineDefaults = EngineDefaultResolver(engineRoot) { projectRoot }
        }
    }

    private fun exported(): AssetPaths {
        val scene = Scene("Main").apply { addChild(GameObject("Car").addComponent(VehicleComponent())) }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene")
        sceneFile.writeText(Serializer(editor).encodeFile(FileKind.SCENE, scene))
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(
            name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath,
            scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"), engineRoot = engineRoot)
        assertTrue(packer.pack(project, outputDir = out))
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply {
            pack = resolver
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
    }

    /** The contents of the files played by a car rolling on snow. */
    private fun heard(paths: AssetPaths): List<String> {
        ProjectSurfaces.sync(paths)
        val played = ArrayList<String>()
        val assets = mockk<AssetsManager>(relaxed = true)
        every { assets.getSound(any()) } answers {
            played += File(firstArg<String>()).readText()
            SoundBuffer(firstArg()).apply { bufferId = 1 }
        }
        val camera = mockk<CameraManager>(relaxed = true)
        every { camera.camera } returns CameraComponent()
        every { camera.transform } returns Transform()
        val scene = Scene("snow").apply { isRunning = true }
        val system = AudioSystem(
            AudioEngine(logger, FakeAudioBackend().backend), logger, assets, camera, paths::localPath,
            EventSystem(logger),
        )
        system.waterAudio = WaterAudioConfig(enabled = false)
        system.init(scene)
        scene.addChild(carOnSnow())
        repeat(5) { system.update(1f / 60f) }
        return played
    }

    private fun carOnSnow(): GameObject {
        val vehicle = VehicleComponent().also { it.wheelStates = it.wheels.map { WheelState() } }
        vehicle.wheelStates.forEachIndexed { i, wheel ->
            wheel.grounded = true
            wheel.contactSurface = "snow"
            wheel.load = 3500f
            wheel.angularVelocity = 20f / vehicle.wheels[i].radius
        }
        val body = FakeBodyHandle(Vector3f(), mass = 1500f).also { it.linearVelocity.set(0f, 0f, 20f) }
        return GameObject("Car").addComponent(Transform())
            .addComponent(RigidBody3D(1500f).also { it.rawBody = body }).addComponent(vehicle)
    }

    private fun assertHeard(vararg files: String) {
        assertEquals(files.toList(), heard(editor), "in the editor")
        assertEquals(files.toList(), heard(exported()), "in the exported game")
    }

    @Test
    fun EngineSound_IsHeardWithoutACopy() = assertHeard("engine")

    @Test
    fun FileAtTheEnginesPath_IsHeardInstead_AddedWhileTheProjectIsOpen() {
        assertEquals(listOf("engine"), heard(editor))
        asset("Sounds/Surfaces/snow/tyre_01.wav", "silence")
        assertHeard("silence")
    }

    @Test
    fun SurfaceFile_NamesItsOwnSound() {
        asset("Sounds/Effects/hiss.wav", "hiss")
        val hiss = "Assets/Sounds/Effects/hiss.wav"
        asset("Data/Surfaces/snow.sksurface", """{"id": "snow", "sounds": {"tyre": ["$hiss"]}}""")
        assertHeard("hiss")
    }

    @Test
    fun SurfaceFile_WithAnEmptyList_IsSilent() {
        asset("Data/Surfaces/snow.sksurface", """{"id": "snow", "sounds": {"tyre": []}}""")
        assertHeard()
    }
}
