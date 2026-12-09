package com.pafoid.skate.engine.assets.terrain

import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.utils.AssetInfo
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** AST-40: streamed chunks of an exported terrain are read from `game.bin` by ranged reads, from any thread. */
class PackedTerrainRandomAccessTest {
    @TempDir
    lateinit var dir: File

    private val guid = "11111111222233334444555555555555"
    private val folder = "Assets/Data/Big.skterrain"
    private val quads = 16
    private val spacing = 1f
    private val count = (quads + 3) * (quads + 3)
    private lateinit var source: FileChannelPackSource
    private lateinit var packSize: Number

    private fun heights(slot: Int) = FloatArray(count) { i -> Random((slot * 1000 + i).toLong()).nextFloat() * 50f }

    @BeforeEach
    fun setUp() {
        val records = (0 until 64).associateWith { TerrainRegionFile.record(heights(it)) }
        val region = TerrainRegionFile.encodeRecords(quads, spacing, records)
        val filler = ByteArray(3_000_000).also { Random(7).nextBytes(it) }
        val inputs = listOf(
            PackInput("filler.bin", "Assets/filler.bin", "UNKNOWN", filler),
            PackInput("t", "$folder/regions/r_0_0.bin", "UNKNOWN", region),
            PackedGuids.input(mapOf(guid to folder)),
        )
        val result = PackBuilder.build("Big", inputs)
        val atlas = Atlas()
        inputs.zip(result.manifest.entries).forEach { (input, e) ->
            val ext = File(input.relativePath).extension
            atlas[ext] = atlas[ext].orEmpty() + AssetInfo(if (ext == "json") FileType.JSON else FileType.UNKNOWN, input.relativePath, e.position, e.storedSize, e.rawSize, e.compressed, e.sha256)
        }
        val atlasBytes = Serializer().encode(atlas).toByteArray(Charsets.UTF_8)
        val file = File(dir, "game.bin")
        file.writeBytes(ByteBuffer.allocate(4).putInt(atlasBytes.size).array() + atlasBytes + result.data)
        source = FileChannelPackSource(file)
        packSize = file.length()
        val paths = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, this@PackedTerrainRandomAccessTest.source, atlasBytes.size + 4) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        TerrainAssets.source = TerrainAssetSource.forPack(paths)
    }

    @AfterEach
    fun tearDown() {
        TerrainAssets.clear()
        TerrainAssets.source = TerrainAssetSource.NONE
        source.close()
    }

    @Test
    fun PackedTerrain_ChunkReadsOnlyItsRecordNotTheWholePack() {
        val chunk = TerrainAssets.chunk(guid, 3, 2, quads, spacing)
        assertNotNull(chunk)
        val expected = TerrainRegionFile.decodeRecord(TerrainRegionFile.encodeRecord(heights(2 * 16 + 3)), count)
        assertArrayEquals(expected, chunk!!.heights)
        assertTrue(source.bytesRead < 200_000, "read ${source.bytesRead} of ${packSize.toLong()} bytes")
        assertNull(TerrainAssets.chunk(guid, 40, 0, quads, spacing), "an unsculpted slot has no chunk")
        assertNull(TerrainAssets.chunk(guid, 3, 2, quads + 1, spacing), "other grid settings have no chunk")
    }

    @Test
    fun PackedTerrain_ChunksLoadConcurrentlyFromWorkerThreads() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val jobs = (0 until 64).flatMap { slot -> (0 until 4).map { slot } }.map { slot ->
                Callable { slot to TerrainAssets.chunk(guid, slot % 16, slot / 16, quads, spacing)?.heights }
            }
            pool.invokeAll(jobs).map { it.get() }.forEach { (slot, h) ->
                val expected = TerrainRegionFile.decodeRecord(TerrainRegionFile.encodeRecord(heights(slot)), count)
                assertArrayEquals(expected, h, "slot $slot")
            }
        } finally {
            pool.shutdownNow()
        }
        assertTrue(source.bytesRead < packSize.toLong() / 4, "the 3 MB filler was never read")
    }
}
