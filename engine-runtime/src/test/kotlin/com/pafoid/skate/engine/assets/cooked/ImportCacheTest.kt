package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.ModelUpAxis
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.engine.core.JobSystem
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class ImportCacheTest {
    @TempDir
    lateinit var project: File

    private var now = 1_000_000L
    private val kind = ImportCache.Kind("model", listOf(".skmodel"), "v1")
    private val guid = AssetId("0123456789abcdef0123456789abcdef")
    private var cooks = 0

    private fun cache(maxBytes: Long = ImportCache.DEFAULT_MAX_BYTES) = ImportCache(project, maxBytes) { now }

    private fun source(name: String = "Models/box.glb", text: String = "box-v1", mtime: Long = 1_000L): File =
        File(project, name).apply { parentFile.mkdirs(); writeText(text); setLastModified(mtime) }

    /** The cooked bytes are the source's text, upper-cased; decode rejects anything else. */
    private fun ImportCache.load(
        file: File,
        settings: Map<String, String> = emptyMap(),
        id: AssetId? = guid,
        k: ImportCache.Kind = kind,
    ) = getOrCook(k, ImportCache.Source(file, settings, id), decode = ::decodeUpper) {
        cooks++
        file.readText().uppercase().toByteArray()
    }

    private fun ImportCache.keyOf(file: File, id: AssetId = guid, k: ImportCache.Kind = kind): String =
        requireNotNull(key(k, ImportCache.Source(file, guid = id))) { "unreadable $file" }

    private fun decodeUpper(bytes: ByteArray) =
        String(bytes).also { if (it.startsWith("bad")) throw IOException("corrupt") }

    @Test
    fun SecondLookup_Hits_AcrossSessions() {
        val file = source()
        assertEquals("BOX-V1", cache().load(file))
        assertEquals("BOX-V1", cache().load(file))
        val warm = cache()
        assertEquals("BOX-V1", warm.load(file))
        assertEquals(1, cooks)
        assertEquals(1, warm.hits)
        assertEquals(0, warm.misses)
    }

    @Test
    fun Forget_CooksAgain_EvenWhenTheFileLooksUnchanged() {
        val file = source()
        val cache = cache()
        cache.load(file)
        source(text = "box-v2")
        assertEquals("BOX-V1", cache.load(file), "same size and mtime: the index is trusted")

        assertFalse(cache.forget(kind, ImportCache.Source(file, guid = guid)), "v2 was never cooked")
        assertEquals("BOX-V2", cache.load(file))
        assertTrue(cache.forget(kind, ImportCache.Source(file, guid = guid)))
        assertEquals("BOX-V2", cache().load(file))
        assertEquals(3, cooks)
    }

    @Test
    fun EntryIsShardedUnderTheProjectCache_AndNamedByContentNotPath() {
        val file = source()
        val cache = cache()
        cache.load(file)
        val key = cache.keyOf(file)
        assertEquals(File(project, ".skate/cache/import/model/${key.take(2)}/$key.skmodel"), cache.entryFile(kind, key))
        assertTrue(cache.entryFile(kind, key).isFile)
        assertTrue(File(project, ".skate/cache/import/index.json").isFile)
        assertFalse(key.contains(file.nameWithoutExtension))
        assertTrue(project.walk().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun WarmLookup_TrustsSizeAndMtime_WithoutReadingTheSource() {
        val file = source(text = "box-v1")
        val key = cache().also { it.load(file) }.key(kind, ImportCache.Source(file, guid = guid))
        source(text = "box-v2")
        assertEquals(key, cache().key(kind, ImportCache.Source(file, guid = guid)))
    }

    @Test
    fun SourceEdit_Misses() {
        val file = source(text = "box-v1")
        cache().load(file)
        source(text = "box-version-2", mtime = 2_000L)
        assertEquals("BOX-VERSION-2", cache().load(file))
        assertEquals(2, cooks)
    }

    @Test
    fun TouchedSourceWithTheSameBytes_StillHits() {
        val file = source()
        cache().load(file)
        file.setLastModified(5_000L)
        cache().load(file)
        assertEquals(1, cooks)
    }

    @Test
    fun SettingsEdit_Misses_AndRevertingHitsTheFirstEntryAgain() {
        val file = source()
        val half = ModelImportSettings(scale = 0.5f).cookingSettings()
        cache().load(file)
        cache().load(file, half)
        assertEquals(2, cooks)
        cache().load(file)
        cache().load(file, half)
        assertEquals(2, cooks)
    }

    @Test
    fun ModelCookingSettings_AreScaleAndUpAxisOnly() {
        val base = ModelImportSettings()
        val other = base.copy(collision = ModelCollision.MESH, extractMaterials = true)
        assertEquals(base.cookingSettings(), other.cookingSettings())
        assertNotEquals(base.cookingSettings(), base.copy(scale = 0.01f).cookingSettings())
        assertNotEquals(base.cookingSettings(), base.copy(upAxis = ModelUpAxis.Z_UP).cookingSettings())
    }

    @Test
    fun ImporterVersionBump_Misses() {
        val file = source()
        cache().load(file)
        val bumped = kind.copy(version = "v2")
        assertNotEquals(ImportCache.contentKey(kind, file), ImportCache.contentKey(bumped, file))
        cache().load(file, k = bumped)
        assertEquals(2, cooks)
    }

    @Test
    fun KindIsPartOfTheKey() {
        val file = source()
        assertNotEquals(ImportCache.contentKey(kind, file), ImportCache.contentKey(kind.copy(name = "texture"), file))
    }

    @Test
    fun Rename_KeepsTheHit_AndUpdatesTheRowPath() {
        val file = source()
        cache().load(file)
        val moved = File(project, "Models/Props/crate.glb").apply { parentFile.mkdirs() }
        assertTrue(file.renameTo(moved))
        val cache = cache()
        assertEquals("BOX-V1", cache.load(moved))
        assertEquals(1, cooks)
        cache.flush()
        val index = ImportCacheIndex.decode(File(project, ".skate/cache/import/index.json").readText())
        assertEquals("Models/Props/crate.glb", index.rows.getValue(guid.value).path)
    }

    @Test
    fun CopyWithoutMeta_SharesTheEntry() {
        cache().load(source("Models/a.glb"), id = null)
        cache().load(source("Models/b.glb"), id = null)
        assertEquals(1, cooks)
    }

    @Test
    fun CorruptEntry_IsAMiss_AndIsCookedAgain() {
        val file = source()
        val cache = cache()
        cache.load(file)
        val entry = cache.entryFile(kind, cache.keyOf(file))
        entry.writeText("bad bytes")
        assertEquals("BOX-V1", cache().load(file))
        assertEquals(2, cooks)
        assertEquals("BOX-V1", entry.readText())
    }

    @Test
    fun OutdatedEntry_IsAMiss_NeverUpgraded() {
        val file = source()
        val cache = cache()
        cache.load(file)
        val entry = cache.entryFile(kind, cache.keyOf(file))
        entry.writeText("old")
        val value = cache().getOrCook(kind, ImportCache.Source(file, guid = guid), decode = { bytes ->
            String(bytes).also { if (it == "old") throw OutdatedSchemaException(FileKind.COOKED_MODEL, 1) }
        }) { cooks++; "NEW".toByteArray() }
        assertEquals("NEW", value)
        assertEquals(2, cooks)
    }

    @Test
    fun RealSkmodel_AtAnOldVersion_IsAMiss() {
        val file = source()
        val cache = cache()
        val key = cache.keyOf(file)
        val current = CookedModelFormat.encode(CookedModel(null, emptyList()))
        val old = current.copyOf().also { it[7] = (CookedModelFormat.VERSION - 1).toByte() }
        assertThrows(OutdatedSchemaException::class.java) { CookedModelFormat.decode(old, "box.glb") }
        cache.write(kind, key, old)
        val decode = { bytes: ByteArray -> CookedModelFormat.decode(bytes, file.path) }
        val decoded = cache.getOrCook(kind, ImportCache.Source(file, guid = guid), decode = decode) { cooks++; current }
        assertNotNull(decoded)
        assertEquals(1, cooks)
        assertArrayEquals(current, cache.entryFile(kind, key).readBytes())
    }

    @Test
    fun UnreadableSource_IsNull_AndCooksNothing() {
        assertNull(cache().load(File(project, "missing.glb")))
        assertEquals(0, cooks)
    }

    @Test
    fun IndexWithoutSchema_FailsWithOutdatedSchema() {
        val e = assertThrows(OutdatedSchemaException::class.java) {
            ImportCacheIndex.decode("""{"rows": {}, "entries": {}}""")
        }
        assertEquals(FileKind.IMPORT_CACHE_INDEX, e.kind)
        assertEquals(0, e.found)
        assertEquals(1, FileKind.IMPORT_CACHE_INDEX.currentSchema)
    }

    @Test
    fun OutdatedOrCorruptIndex_IsReplaced_AndEntriesStillHit() {
        val file = source()
        cache().load(file)
        val indexFile = File(project, ".skate/cache/import/index.json")
        for (bad in listOf("""{"rows": {}, "entries": {}}""", "{ not json")) {
            indexFile.writeText(bad)
            val cache = cache()
            assertEquals("BOX-V1", cache.load(file))
            cache.flush()
            assertEquals(guid.value, ImportCacheIndex.decode(indexFile.readText()).rows.keys.single())
        }
        assertEquals(1, cooks)
    }

    @Test
    fun IndexHeldByAnotherProcess_TheLookupStillWorks_AndTheNextFlushWritesIt() {
        cache().load(source())
        val indexFile = File(project, ".skate/cache/import/index.json")
        val other = AssetId("f".repeat(32))
        val cache = cache()
        FileInputStream(indexFile).use {
            assertEquals("OTHER", cache.load(source("Models/other.glb", "other"), id = other))
            ImportCacheIndex.decode(indexFile.readText())
        }
        cache.flush()
        assertEquals(setOf(guid.value, other.value), ImportCacheIndex.decode(indexFile.readText()).rows.keys)
    }

    @Test
    fun EntryThatCannotBeStored_StillReturnsTheCook() {
        val file = source()
        File(project, ".skate/cache").mkdirs()
        File(project, ImportCache.DIR).writeText("not a folder")
        assertEquals("BOX-V1", cache().load(file))
        assertEquals(1, cooks)
    }

    @Test
    fun Budget_EvictsLeastRecentlyUsedFirst_DownTo80Percent() {
        val cache = cache(maxBytes = 100)
        val keys = (1..3).map { i ->
            val file = source("Models/m$i.glb", text = "m$i", mtime = i.toLong())
            cache.keyOf(file, AssetId("%032x".format(i))).also {
                now = i.toLong() * 1000
                cache.write(kind, it, ByteArray(40))
            }
        }
        now = 4_000
        cache.read(kind, keys[0])
        now = 5_000
        assertEquals(40, cache.sweep())
        assertTrue(cache.entryFile(kind, keys[0]).isFile)
        assertFalse(cache.entryFile(kind, keys[1]).isFile)
        assertTrue(cache.entryFile(kind, keys[2]).isFile)
        assertEquals(80, cache.sizeOnDisk)
    }

    @Test
    fun Budget_UsesLastUseFromTheIndex_AcrossSessions() {
        val first = cache(maxBytes = 100)
        fun key(name: String, id: Int): String {
            val file = source("Models/$name.glb", text = name)
            return first.keyOf(file, AssetId("%032x".format(id)))
        }
        val a = key("a", 1)
        val b = key("b", 2)
        now = 2_000; first.write(kind, a, ByteArray(60))
        now = 1_000; first.write(kind, b, ByteArray(60))
        first.flush()
        now = 3_000
        cache(maxBytes = 100).sweep()
        assertTrue(cache().entryFile(kind, a).isFile)
        assertFalse(cache().entryFile(kind, b).isFile)
    }

    @Test
    fun SweepAsync_RunsOnAJobSystemWorker_WithTheGivenBudget() {
        val callers = mutableSetOf<Thread>()
        val cache = ImportCache(project) { callers += Thread.currentThread(); now }
        (1..3).forEach { i -> now = i * 1000L; cache.write(kind, "%064x".format(i), ByteArray(40)) }
        val jobs = JobSystem()
        callers.clear()
        try {
            runBlocking { cache.sweepAsync(jobs, maxBytes = 100).join() }
        } finally {
            jobs.destroy()
        }
        assertEquals(80, cache.sizeOnDisk, "trimmed to 80 % of the budget passed in, not the 2 GiB default")
        assertFalse(cache.entryFile(kind, "%064x".format(1)).isFile, "the least recently used entry goes first")
        assertTrue(callers.isNotEmpty() && Thread.currentThread() !in callers, "the sweep never runs on the caller")
    }

    @Test
    fun UnderBudget_KeepsEverything() {
        val cache = cache(maxBytes = 100)
        cache.load(source())
        assertEquals(0, cache.sweep())
        assertEquals(1, cooks)
    }

    @Test
    fun Sweep_DeletesOldOrphans_KeepsYoungOrphansAndRowEntries() {
        val cache = cache()
        val live = cache.keyOf(source())
        cache.write(kind, live, ByteArray(4))
        val oldOrphan = "a".repeat(64)
        val youngOrphan = "b".repeat(64)
        cache.write(kind, oldOrphan, ByteArray(4))
        now += ImportCache.ORPHAN_AGE_MS
        cache.write(kind, youngOrphan, ByteArray(4))
        now += 1
        assertEquals(4, cache.sweep())
        assertTrue(cache.entryFile(kind, live).isFile, "an entry a row points to is never an orphan")
        assertFalse(cache.entryFile(kind, oldOrphan).isFile)
        assertTrue(cache.entryFile(kind, youngOrphan).isFile)
    }

    @Test
    fun MultiFileEntry_IsEvictedAsAWhole() {
        val textures = ImportCache.Kind.TEXTURE
        val cache = cache(maxBytes = 100)
        val key = "c".repeat(64)
        textures.suffixes.forEach { cache.write(textures, key, ByteArray(60), it) }
        assertEquals(listOf(".ktx2", ".etc2.ktx2"), textures.suffixes)
        now += ImportCache.ORPHAN_AGE_MS + 1
        assertEquals(120, cache.sweep())
        textures.suffixes.forEach { assertFalse(cache.entryFile(textures, key, it).exists()) }
    }

    @Test
    fun Sweep_IgnoresTempFilesAndTheIndex() {
        val cache = cache(maxBytes = 1)
        cache.load(source())
        val shard = cache.entryFile(kind, "d".repeat(64)).parentFile
        val tmp = File(shard, "x.skmodel.tmp").apply { parentFile.mkdirs(); writeText("partial") }
        cache.sweep()
        assertTrue(tmp.isFile)
        assertTrue(File(project, ".skate/cache/import/index.json").isFile)
    }

    @Test
    fun Sweep_OfADeletedProject_DoesNotBringItBack() {
        val cache = cache()
        val file = source()
        cache.load(file)
        cache.key(kind, ImportCache.Source(file, mapOf("scale" to "2")))
        assertTrue(project.deleteRecursively())

        cache.sweep()
        cache.write(kind, "d".repeat(64), ByteArray(1))

        assertFalse(project.exists())
    }

    @Test
    fun Sweep_DeletesOldTempFiles() {
        now = ImportCache.ORPHAN_AGE_MS * 2
        val dir = File(project, ImportCache.DIR).apply { mkdirs() }
        val old = File(dir, "index.json.1.tmp").apply { writeText("1234"); setLastModified(1_000L) }
        val young = File(dir, "index.json.2.tmp").apply { writeText("1234"); setLastModified(now - 1_000L) }
        assertEquals(4, cache().sweep())
        assertFalse(old.exists())
        assertTrue(young.exists())
    }

    @Test
    fun Clear_DeletesEverything_AndTheNextLookupCooks() {
        val file = source()
        val cache = cache()
        cache.load(file)
        cache.clear()
        assertFalse(File(project, ImportCache.DIR).exists())
        cache.load(file)
        assertEquals(2, cooks)
    }

    @Test
    @Timeout(30)
    fun Clear_WaitsForARunningSweep() {
        cache().load(source())
        val sweeping = CountDownLatch(1)
        val finishSweep = CountDownLatch(1)
        val cache = ImportCache(project) { sweeping.countDown(); finishSweep.await(); now }
        val sweep = thread { cache.sweep() }
        sweeping.await()
        val clear = thread { cache.clear() }
        try {
            while (clear.state != Thread.State.BLOCKED && clear.isAlive) Thread.sleep(1)
            assertTrue(clear.isAlive, "clear ran while the sweep was running")
            assertTrue(cache.root.isDirectory)
        } finally {
            finishSweep.countDown()
            sweep.join()
            clear.join()
        }
        assertFalse(cache.root.exists())
    }

    private val pair = ImportCache.Kind("pair", listOf(".a", ".b"), "v1")

    /** Every suffix cooked from the source's text; validate rejects bytes starting with "bad". */
    private fun ImportCache.loadAll(file: File, cook: () -> Map<String, ByteArray>? = {
        cooks++
        pair.suffixes.associateWith { "${file.readText()}$it".toByteArray() }
    }) = getOrCookAll(pair, ImportCache.Source(file, guid = guid), { _, bytes -> decodeUpper(bytes) }, cook)

    @Test
    fun MultiFileEntry_HitsAcrossSessions_WithEverySuffix() {
        val file = source()
        val cold = cache()
        val first = cold.loadAll(file)
        assertEquals(1, cold.misses)
        val warm = cache()
        val second = warm.loadAll(file)
        assertEquals(1, cooks)
        assertEquals(1, warm.hits)
        assertEquals(pair.suffixes, second?.keys?.toList())
        pair.suffixes.forEach { assertArrayEquals(first?.get(it), second?.get(it), it) }
    }

    @Test
    fun MultiFileEntry_MissingOrInvalidSuffix_IsCookedAgain() {
        val file = source()
        val cache = cache()
        cache.loadAll(file)
        val key = cache.keyOf(file, k = pair)
        cache.entryFile(pair, key, ".b").delete()
        assertEquals("box-v1.b", cache.loadAll(file)?.get(".b")?.let(::String))
        cache.entryFile(pair, key, ".a").writeText("bad bytes")
        assertEquals("box-v1.a", cache.loadAll(file)?.get(".a")?.let(::String))
        assertEquals(3, cooks)
        assertEquals("box-v1.a", cache.entryFile(pair, key, ".a").readText())
    }

    @Test
    fun MultiFileEntry_NullCookWritesNothing_AndAPartialCookIsRejected() {
        val file = source()
        val cache = cache()
        assertNull(cache.loadAll(file) { null })
        assertFalse(cache.entryFile(pair, cache.keyOf(file, k = pair), ".a").exists())
        assertThrows(IllegalArgumentException::class.java) { cache.loadAll(file) { mapOf(".a" to ByteArray(1)) } }
        assertFalse(cache.entryFile(pair, cache.keyOf(file, k = pair), ".a").exists())
    }
}
