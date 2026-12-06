package com.pafoid.skate.engine.utils

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.meta.TextureFilter
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.meta.TextureWrap
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettingsCache
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** AST-52 / AST-45: an exported game keeps each sound's and texture's import settings through a packed `.meta` sidecar. */
class PackedImportSettingsTest {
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
        assertEquals(looped, readSoundImportSettings(local))
        assertEquals(looped, SoundImportSettingsCache().get(local.path), "what AudioSystem reads by the extracted path")
    }

    @Test
    fun PackedSidecar_KeepsOnlyTheSoundSettings() {
        val file = sound("music.mp3", looped, extra = mapOf("engine.source" to "Sounds/Music/x.mp3", "engine.sha256" to "abc"))
        val guid = AssetMeta.read(file)!!.guid

        val game = export()
        val packed = AssetMeta.decode(game.readText(PackedImportSettings.sidecarPath("Assets/Sounds/music.mp3"))!!)

        assertEquals(guid, packed.guid)
        assertEquals(looped.toSettings(), packed.settings)
    }

    @Test
    fun SoundsWithDefaultOrNoSettings_PackNoSidecar() {
        sound("plain.wav", null)
        sound("default.wav", SoundImportSettings())

        val game = export()

        assertNull(game.readBytes(PackedImportSettings.sidecarPath("Assets/Sounds/plain.wav")))
        assertNull(game.readBytes(PackedImportSettings.sidecarPath("Assets/Sounds/default.wav")))
        assertEquals(SoundImportSettings(), readSoundImportSettings(File(game.localPath("Assets/Sounds/plain.wav"))))
    }

    @Test
    fun Input_OnlyForSoundsWithSettings() {
        val texture = File(dir, "a.png").apply { writeBytes(byteArrayOf(1)) }
        AssetMeta.write(texture, looped.applyTo(AssetMeta(guid = AssetId.generate())))
        assertNull(PackedImportSettings.input(texture, "Assets/a.png"))

        val input = PackedImportSettings.input(sound("s.ogg", looped), "Assets/Sounds/s.ogg")
        assertNotNull(input)
        assertEquals("Assets/Sounds/s.ogg.meta", input!!.relativePath)
    }

    @Test
    fun ExportedGame_UploadsTheTextureWithItsFilterWrapAndMipmaps() {
        val png = File(ProjectLayout.assetsDir(projectDir), "Textures/pixel.png").apply { parentFile.mkdirs() }
        File("src/main/resources/textures/lightbulb.png").copyTo(png)
        val pixelArt = TextureImportSettings(filter = TextureFilter.POINT, mipmaps = false, wrap = TextureWrap.CLAMP)
        AssetMeta.write(png, pixelArt.applyTo(AssetMeta(guid = AssetId.generate(), importer = "texture")))

        val game = export()
        // What AssetsManager.getTexture does in the game: localPath, then decode and upload the extracted file.
        val device = FakeRhiDevice()
        val loader = TextureLoader { device }
        loader.upload(loader.decodeFromFile(game.localPath("Assets/Textures/pixel.png")))

        val rhi = device.textures.single()
        assertEquals(Filter.NEAREST, rhi.sampler.minFilter)
        assertEquals(Filter.NEAREST, rhi.sampler.magFilter)
        assertEquals(Wrap.CLAMP_TO_EDGE, rhi.sampler.wrap)
        assertEquals(1, rhi.desc.mipLevels)
        assertFalse(rhi.mipsGenerated)
    }

    @Test
    fun TexturesWithDefaultSettings_PackNoSidecar() {
        val png = File(ProjectLayout.assetsDir(projectDir), "Textures/plain.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
        AssetMeta.write(png, AssetMeta(guid = AssetId.generate(), importer = "texture"))

        assertNull(export().readBytes(PackedImportSettings.sidecarPath("Assets/Textures/plain.png")))
    }
}
