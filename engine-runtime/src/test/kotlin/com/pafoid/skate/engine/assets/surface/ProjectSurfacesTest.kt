package com.pafoid.skate.engine.assets.surface

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.OverlaySurfaces
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.audio.SurfaceSounds
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.terrain.surface.SurfaceDeform
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ProjectSurfacesTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val surfacesDir get() = File(ProjectLayout.assetsDir(projectDir), "Data/Surfaces").also { it.mkdirs() }
    private val editor get() = AssetPaths().apply { projectRoot = projectDir.absoluteFile }
    private var now = 0L

    @BeforeEach
    fun setUp() {
        ProjectSurfaces.reset()
        ProjectSurfaces.clock = { now }
    }

    @AfterEach
    fun tearDown() {
        ProjectSurfaces.reset()
        ProjectSurfaces.clock = System::currentTimeMillis
    }

    private fun write(name: String, text: String) = File(surfacesDir, "$name.${SurfaceAsset.EXTENSION}").apply { writeText(text) }

    @Test
    fun Override_ChangesOnlyTheFieldsItSets() {
        val sand = SurfaceAsset.decode("""{ "id": "sand", "friction": 0.4, "debugColor": "#102030" }""").toSurface()
        assertEquals(SurfaceTypes.SAND.copy(friction = 0.4f, debugColor = 0x102030), sand)
    }

    @Test
    fun NewSurface_StartsFromItsBase_SoundsIncluded() {
        val dust = SurfaceAsset.decode(
            """{ "id": "moon_dust", "base": "sand", "skateGrip": 0.2, "deform": "PRINT", "trailRecoverySeconds": -1 }""",
        ).toSurface()
        assertEquals("moon_dust", dust.id)
        assertEquals(SurfaceTypes.SAND.friction, dust.friction)
        assertEquals(0.2f, dust.skateGrip)
        assertEquals(SurfaceDeform.PRINT, dust.deform)
        assertEquals(SurfaceType.NEVER, dust.trailRecoverySeconds)
        assertEquals(SurfaceTypes.SAND.audio, dust.audio)
        assertEquals(SurfaceTypes.DEFAULT.friction, SurfaceAsset(id = "felt").toSurface().friction, "no base: concrete")
        val roll = SurfaceSounds.placeholderClips(SurfaceTypes.SAND, SurfaceSoundKind.ROLL)
        assertEquals(roll, SurfaceAudioConfig().clips(dust, SurfaceSoundKind.ROLL))
        val puddle = SurfaceAsset(id = "puddle", friction = 0.3f).toSurface()
        assertEquals(OverlaySurfaces.PUDDLE.audio, puddle.audio, "a zone-only surface keeps its sounds")
    }

    @Test
    fun Sounds_ReplaceOrSilenceOneKind_AndTheRestStays() {
        val snow = SurfaceAsset.decode(
            """{ "id": "snow", "sounds": { "roll": ["Assets/Sounds/hiss.wav"], "slide": [] } }""",
        ).toSurface()
        val config = SurfaceAudioConfig()
        assertEquals(listOf("Assets/Sounds/hiss.wav"), config.clips(snow, SurfaceSoundKind.ROLL))
        assertEquals(emptyList<String>(), config.clips(snow, SurfaceSoundKind.SLIDE))
        assertEquals(emptyList<String>(), config.clips(snow, SurfaceSoundKind.GRIND), "grinds with its slide")
        assertEquals(
            SurfaceSounds.placeholderClips(SurfaceTypes.SNOW, SurfaceSoundKind.LAND),
            config.clips(snow, SurfaceSoundKind.LAND),
        )
    }

    @Test
    fun BadAssets_AreRefused() {
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset(id = "Moon Dust").toSurface() }
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset(id = "x", base = "lava").toSurface() }
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset(id = "x", friction = -1f).toSurface() }
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset(id = "x", debugColor = "red").toSurface() }
        assertThrows(IllegalArgumentException::class.java) {
            SurfaceAsset(id = "x", sounds = mapOf("rolling" to emptyList())).toSurface()
        }
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset.decode("""{ "version": 99, "id": "x" }""") }
        assertThrows(IllegalArgumentException::class.java) { SurfaceAsset.decode("""{ "id": 3 ]""") }
    }

    @Test
    fun RoundTrip_WritesOnlyWhatIsSet() {
        val asset = SurfaceAsset(id = "felt", friction = 0.8f)
        val text = SurfaceAsset.encode(asset)
        assertFalse("sinkDepth" in text, text)
        assertEquals(asset, SurfaceAsset.decode(text))
    }

    @Test
    fun Editor_LoadsTheProjectsFiles_FirstByPathWinsADuplicate() {
        write("a_sand", """{ "id": "sand", "friction": 0.4 }""")
        write("b_sand", """{ "id": "sand", "friction": 0.9 }""")
        write("felt", """{ "id": "felt", "base": "carpet" }""")
        write("broken", """{ "id": "Broken" }""")

        assertTrue(ProjectSurfaces.sync(editor))
        assertEquals(setOf("sand", "felt"), ProjectSurfaces.current.keys)
        assertEquals(0.4f, ProjectSurfaces.find("sand").orFail().friction)
        assertEquals(SurfaceTypes.CARPET.rollingResistance, ProjectSurfaces.find("felt").orFail().rollingResistance)
        assertEquals(listOf("b_sand", "broken"), ProjectSurfaces.failures.map { File(it.path).nameWithoutExtension })
        assertNull(ProjectSurfaces.find("snow"))
    }

    @Test
    fun Editor_HotReload_AddsChangesAndRemoves_OnceStable() {
        val sand = write("sand", """{ "id": "sand", "friction": 0.4 }""")
        ProjectSurfaces.sync(editor)
        val version = ProjectSurfaces.version

        sand.writeText("""{ "id": "sand", "friction": 0.45 }""")
        write("felt", """{ "id": "felt" }""")
        now += 5000
        assertFalse(ProjectSurfaces.sync(editor), "not stable yet")
        now += 5000
        assertTrue(ProjectSurfaces.sync(editor))
        assertEquals(0.45f, ProjectSurfaces.find("sand").orFail().friction)
        assertTrue(ProjectSurfaces.version > version)

        sand.delete()
        now += 5000; ProjectSurfaces.sync(editor)
        now += 5000; ProjectSurfaces.sync(editor)
        assertEquals(setOf("felt"), ProjectSurfaces.current.keys)
        now += 5000
        assertFalse(ProjectSurfaces.sync(editor), "nothing changed")
    }

    @Test
    fun Reload_ReadsTheFilesAtOnce_AndIgnoresALookThatIsNotDone() {
        val sand = write("sand", """{ "id": "sand", "friction": 0.4 }""")
        ProjectSurfaces.sync(editor)
        var look = {}
        now += 5000
        ProjectSurfaces.sync(editor) { look = it }

        sand.writeText("""{ "id": "sand", "friction": 0.45 }""")
        ProjectSurfaces.reload(editor)
        assertEquals(0.45f, ProjectSurfaces.find("sand").orFail().friction)

        look()
        repeat(2) {
            now += 5000
            assertFalse(ProjectSurfaces.sync(editor), "already read")
        }
    }

    @Test
    fun ClosingTheProject_DropsItsSurfaces() {
        write("felt", """{ "id": "felt" }""")
        ProjectSurfaces.sync(editor)
        assertTrue(ProjectSurfaces.sync(AssetPaths()))
        assertTrue(ProjectSurfaces.current.isEmpty())
    }

    @Test
    fun Pack_ShipsEverySurface_AndTheGameLoadsThem() {
        val file = write("moon", """{ "id": "moon_dust", "base": "sand" }""")
        assertEquals("surface", AssetMeta.importerFor(file))
        val paths = editor
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(Serializer(paths).encodeFile(FileKind.SCENE, Scene("Main"))) }
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden")) // the game has only the pack

        assertTrue(ProjectSurfaces.sync(openPack(out)))
        assertEquals(SurfaceTypes.SAND.friction, ProjectSurfaces.find("moon_dust").orFail().friction)
        assertEquals(emptyList<SurfaceFailure>(), ProjectSurfaces.failures)
    }

    private fun openPack(out: File): AssetPaths {
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }
}
