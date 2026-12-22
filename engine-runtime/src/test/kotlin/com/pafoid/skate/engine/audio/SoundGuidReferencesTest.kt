package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** Scenes and prefabs save the sounds of `AudioComponent` and `WaterComponent` by GUID. */
class SoundGuidReferencesTest {
    @TempDir
    lateinit var dir: File

    private val project by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val paths by lazy { AssetPaths().apply { projectRoot = project.absoluteFile } }
    private val sceneFile by lazy { File(ProjectLayout.scenesDir(project), "Main.scene") }

    private fun sound(rel: String): File =
        File(ProjectLayout.assetsDir(project), rel).apply {
            parentFile.mkdirs()
            writeBytes(ByteArray(64) { it.toByte() })
        }

    private val music by lazy { sound("Sounds/music.ogg") }
    private val pop by lazy { sound("Sounds/pop.wav") }
    private val waves by lazy { sound("Sounds/Water/waves.ogg") }
    private val splash by lazy { sound("Sounds/Water/splash.mp3") }

    private fun speaker() = GameObject("Speaker").addComponent(
        AudioComponent(soundFilePath = music.absolutePath).apply { clips = listOf(pop.absolutePath) },
    )

    private fun pond() = GameObject("Pond").addComponent(
        WaterComponent(
            ambienceClip = waves.absolutePath,
            splashClips = listOf(splash.absolutePath, EngineDefaults.Sounds.MUSIC),
        ),
    )

    private fun saveScene(): File = sceneFile.apply {
        val scene = Scene("Main").apply {
            addChild(speaker())
            addChild(pond())
        }
        writeText(Serializer(paths).encodeFile(FileKind.SCENE, scene))
    }

    private fun load(): Scene = Serializer(paths).decodeFile(FileKind.SCENE, sceneFile.readText())

    private fun Scene.audio(): AudioComponent = checkNotNull(findFirstByName("Speaker")?.getComponent<AudioComponent>())

    private fun Scene.water(): WaterComponent = checkNotNull(findFirstByName("Pond")?.getComponent<WaterComponent>())

    private fun guid(file: File): String =
        checkNotNull(AssetMeta.read(file)) { "no sidecar for ${file.name}" }.guid.value

    private fun String?.normalized(): String = File(checkNotNull(this)).absoluteFile.normalize().path

    private fun File.normalized(): String = absoluteFile.normalize().path

    private fun rename(registry: AssetRegistry, file: File, name: String): File =
        File(file.parentFile, name).also { assertTrue(registry.move(file, it), "rename ${file.name}") }

    @Test
    fun SavedScene_StoresEverySoundAsItsGuid_EngineSoundsStayReferences() {
        val text = saveScene().readText()

        listOf(music, pop, waves, splash).forEach { file ->
            assertTrue(text.contains("\"${guid(file)}\""), "${file.name} is saved as its GUID")
            assertFalse(text.contains(file.name), "no path to ${file.name} is saved")
        }
        assertTrue(text.contains("\"${EngineDefaults.Sounds.MUSIC}\""), "engine sounds keep their engine: reference")

        val scene = load()
        assertEquals(music.normalized(), scene.audio().soundFilePath.normalized())
        assertEquals(listOf(pop.normalized()), scene.audio().clips.map { it.normalized() })
        assertEquals(waves.normalized(), scene.water().ambienceClip.normalized())
        assertEquals(splash.normalized(), checkNotNull(scene.water().splashClips).first().normalized())
    }

    @Test
    fun RenamedSounds_ReopenedScene_FindsThemAtTheirNewPaths() {
        saveScene()
        val registry = AssetRegistry(project).also { it.scan() }
        val song = rename(registry, music, "song.ogg")
        val click = rename(registry, pop, "click.wav")
        val surf = rename(registry, waves, "surf.ogg")
        val plop = rename(registry, splash, "plop.mp3")

        val scene = load()
        assertEquals(song.normalized(), scene.audio().soundFilePath.normalized())
        assertEquals(listOf(click.normalized()), scene.audio().clips.map { it.normalized() })
        assertEquals(surf.normalized(), scene.water().ambienceClip.normalized())
        val splashes = checkNotNull(scene.water().splashClips)
        assertEquals(2, splashes.size)
        assertEquals(plop.normalized(), splashes[0].normalized())
        assertTrue(File(scene.audio().soundFilePath).isFile)
    }

    @Test
    fun SoundRenamedWhileTheSceneIsOpen_SaveAndReopen_KeepsTheSound() {
        saveScene()
        val open = load()
        val song = rename(AssetRegistry(project).also { it.scan() }, music, "song.ogg")

        sceneFile.writeText(Serializer(paths).encodeFile(FileKind.SCENE, open))

        val saved = sceneFile.readText()
        assertTrue(saved.contains("\"${guid(song)}\""), "the stale path is saved as the GUID it came from")
        assertEquals(song.normalized(), load().audio().soundFilePath.normalized())
    }

    @Test
    fun SaveLoadSave_IsStable() {
        val first = saveScene().readText()
        val again = Serializer(paths).encodeFile(FileKind.SCENE, load())
        assertEquals(Json.parseToJsonElement(first), Json.parseToJsonElement(again))
    }

    @Test
    fun RenamedSound_Prefab_InstantiatesWithTheNewPath() {
        val serializer = Serializer(paths)
        val service = PrefabService(serializer)
        val file = File(ProjectLayout.assetsDir(project), "Prefabs/speaker.prefab")
        PrefabStore(serializer).save(service.createAsset("speaker", speaker()), file)
        assertTrue(file.readText().contains("\"${guid(music)}\""), "the prefab saves the sound's GUID")

        val song = rename(AssetRegistry(project).also { it.scan() }, music, "song.ogg")

        val instance = service.instantiate(PrefabStore(serializer).load(file))
        val audio = checkNotNull(instance.getComponent<AudioComponent>())
        assertEquals(song.normalized(), audio.soundFilePath.normalized())
    }

    @Test
    fun ExportedGame_ResolvesSoundGuids_ThroughThePacksTable() {
        saveScene()
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        val game = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(game, outputDir = out))
        project.renameTo(File(dir, "Hidden"))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val packed = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val text = checkNotNull(packed.readText("Scenes/Main.scene")) { "scene not packed" }
        val scene = Serializer(packed).decodeFile<Scene>(FileKind.SCENE, text)

        assertEquals("Assets/Sounds/music.ogg", scene.audio().soundFilePath)
        assertEquals(listOf("Assets/Sounds/pop.wav"), scene.audio().clips)
        assertEquals("Assets/Sounds/Water/waves.ogg", scene.water().ambienceClip)
        listOf("music.ogg", "pop.wav", "Water/waves.ogg", "Water/splash.mp3").forEach {
            assertNotNull(packed.readBytes("Assets/Sounds/$it"), "$it, named only by GUID, is packed")
        }
    }
}
