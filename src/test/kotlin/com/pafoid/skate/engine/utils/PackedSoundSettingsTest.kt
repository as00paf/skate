package com.pafoid.skate.engine.utils

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.assets.AssetId
import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.assets.AssetPaths
import com.pafoid.skate.engine.assets.EngineDefaultResolver
import com.pafoid.skate.engine.assets.ProjectLayout
import com.pafoid.skate.engine.assets.pack.PackedSoundSettings
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettingsCache
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** AST-52: an exported game keeps each sound's AUD-14 import settings through a packed `.meta` sidecar. */
class PackedSoundSettingsTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val looped = SoundImportSettings(StreamMode.ALWAYS, BusId.MUSIC, loopStart = 1.5f, loopEnd = 4f)

    private fun sound(name: String, settings: SoundImportSettings?, extra: Map<String, String> = emptyMap()): File {
        val file = File(ProjectLayout.assetsDir(projectDir), "Sounds/$name").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        if (settings != null) AssetMeta.write(file, settings.applyTo(AssetMeta(guid = AssetId.generate(), importer = "sound", settings = extra)))
        return file
    }

    private fun export(): AssetPaths {
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene")
        sceneFile.writeText(Serializer(AssetPaths().apply { projectRoot = projectDir }).encodeFile(FileKind.SCENE, Scene("Main")))
        val file = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(name = "Game", projectPath = file.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, onlyReferenced = false, outputDir = out))
        assertTrue(projectDir.renameTo(File(dir, "Hidden"))) // the game has only the pack

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }

    @Test
    fun ExportedGame_ReadsTheSoundsStreamModeBusAndLoopPoints() {
        sound("loop.ogg", looped)

        val game = export()
        val local = File(game.localPath("Assets/Sounds/loop.ogg"))

        assertTrue(local.isFile)
        assertEquals(looped, SoundImportSettings.read(local))
        assertEquals(looped, SoundImportSettingsCache().get(local.path), "what AudioSystem reads by the extracted path")
    }

    @Test
    fun PackedSidecar_KeepsOnlyTheSoundSettings() {
        val file = sound("music.mp3", looped, extra = mapOf("engine.source" to "Sounds/Music/x.mp3", "engine.sha256" to "abc"))
        val guid = AssetMeta.read(file)!!.guid

        val game = export()
        val packed = AssetMeta.decode(game.readText(PackedSoundSettings.sidecarPath("Assets/Sounds/music.mp3"))!!)

        assertEquals(guid, packed.guid)
        assertEquals(looped.toSettings(), packed.settings)
    }

    @Test
    fun SoundsWithDefaultOrNoSettings_PackNoSidecar() {
        sound("plain.wav", null)
        sound("default.wav", SoundImportSettings())

        val game = export()

        assertNull(game.readBytes(PackedSoundSettings.sidecarPath("Assets/Sounds/plain.wav")))
        assertNull(game.readBytes(PackedSoundSettings.sidecarPath("Assets/Sounds/default.wav")))
        assertEquals(SoundImportSettings(), SoundImportSettings.read(File(game.localPath("Assets/Sounds/plain.wav"))))
    }

    @Test
    fun Input_OnlyForSoundsWithSettings() {
        val texture = File(dir, "a.png").apply { writeBytes(byteArrayOf(1)) }
        AssetMeta.write(texture, looped.applyTo(AssetMeta(guid = AssetId.generate())))
        assertNull(PackedSoundSettings.input(texture, "Assets/a.png"))

        val input = PackedSoundSettings.input(sound("s.ogg", looped), "Assets/Sounds/s.ogg")
        assertNotNull(input)
        assertEquals("Assets/Sounds/s.ogg.meta", input!!.relativePath)
    }
}
