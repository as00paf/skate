package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.soundImportSettingsOf
import com.pafoid.skate.engine.audio.SoundImportSettingsCache
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.nio.file.Files

/**
 * TLG-26: a new Feature Showcase project's music (the `[Audio] Emitter3D` sound) is a project copy whose `.meta` holds
 * stream Always and no loop region, so the AST-52 export check needs no manual setup. Created through
 * [ProjectCreator], the path of the editor wizard, `skate sample` and the MCP server.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseMusicTest {

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = Files.createTempDirectory("showcase-music").toFile()
    private val prefabs = run {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.logger } returns LoggerService()
        PrefabsGenerator(engine)
    }

    @AfterAll
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun create(copyEngineDefaults: Boolean): File {
        val name = if (copyEngineDefaults) "Copy" else "Reference"
        ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create(name, dir, NewProjectSettings(FeatureShowcaseTemplate.ID, copyEngineDefaults = copyEngineDefaults), prefabs)
            .getOrThrow()
        return File(dir, name)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun NewShowcaseProject_MusicStreamsAlwaysAndHasNoLoopRegion(copyEngineDefaults: Boolean) {
        val projectDir = create(copyEngineDefaults)

        // What the editor's AudioSystem plays and reads: the emitter's engine: reference resolved in the project.
        val paths = AssetPaths().apply {
            projectRoot = projectDir
            engineDefaults = EngineDefaultResolver { projectDir }
        }
        val music = File(paths.localPath(EngineDefaults.Sounds.MUSIC))
        assertTrue(music.startsWith(ProjectLayout.assetsDir(projectDir)), "the emitter plays the project copy: $music")
        val expected = SoundImportSettings(streamMode = StreamMode.ALWAYS)
        assertTrue(!expected.hasLoopRegion)
        assertEquals(expected, SoundImportSettingsCache().get(music.path))

        // Still the override of the engine file, so the Asset Browser keeps its engine badge.
        val meta = requireNotNull(AssetMeta.read(music)) { "the music has no .meta" }
        assertEquals(EngineDefaults.logicalPath(EngineDefaults.Sounds.MUSIC), meta.settings[EngineDefaults.META_SOURCE])

        // What an export packs next to the music (AssetsPacker packs the resolved file under the reference).
        val packed = requireNotNull(PackedImportSettings.input(music, EngineDefaults.Sounds.MUSIC)) { "an export packs no music settings" }
        assertEquals(expected, soundImportSettingsOf(AssetMeta.decode(packed.bytes.toString(Charsets.UTF_8)).settings))
    }
}
