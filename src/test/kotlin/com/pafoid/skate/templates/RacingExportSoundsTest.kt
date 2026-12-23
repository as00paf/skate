package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.audio.VehicleEngineSounds
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files

class RacingExportSoundsTest {

    private fun exportedGame(dir: File): AssetPaths {
        val settings = NewProjectSettings(RacingTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create("Race", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService()).pack(project, outputDir = out))
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val header = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, header).toString(Charsets.UTF_8))
        return AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).also { it.initialize(atlas, bin, header) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
    }

    @Test
    fun ExportedRace_HasTheEngineSoundsAndTheTyreAndSkidSoundOfEverySurfaceOfTheCircuit() {
        val dir = Files.createTempDirectory("race-sounds").toFile()
        try {
            val game = exportedGame(dir)
            val surfaces = (RacingTemplate.TRACK + RacingTemplate.SURFACE_STRIP).map { it.surface }.distinct()
            val config = SurfaceAudioConfig()
            val clips = surfaces.mapNotNull(SurfaceTypes::find)
                .flatMap { config.clips(it, SurfaceSoundKind.TYRE) + config.clips(it, SurfaceSoundKind.SKID) } +
                VehicleEngineSounds.ALL
            assertTrue("engine:Sounds/Surfaces/snow/skid_01.wav" in clips)
            assertTrue("engine:Sounds/Surfaces/concrete/skid_01.wav" in clips)
            assertEquals(emptyList<String>(), clips.filterNot { File(game.localPath(it)).isFile })
        } finally {
            dir.deleteRecursively()
        }
    }
}
