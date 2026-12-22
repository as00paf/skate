package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.MaterialData
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.cooked.PartData
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.physics3d.CookedCollisionMeshReader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CachedModelReaderTest {
    @TempDir
    lateinit var dir: File

    private val project by lazy {
        File(dir, "Demo").apply {
            mkdirs()
            File(this, "Demo.skateproject").writeText("{}")
        }
    }

    /** Stands in for Assimp: counts the files it imports. */
    private class FakeCooker(var partName: String = "first") {
        val cooked = ArrayList<File>()
        fun cook(file: File): CookedModel {
            cooked += file
            return CookedModel(model(partName), listOf(Animation("idle", emptyList(), 1f, "source")))
        }
    }

    private fun source(name: String = "Assets/Models/box.obj"): File =
        File(project, name).apply { parentFile.mkdirs(); writeText("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n") }

    @Test
    fun SecondRead_ComesFromTheCacheWithoutImporting() {
        val file = source()
        val cache = ImportCache(project)
        val fake = FakeCooker()
        val reader = CachedModelReader(cacheFor = { cache }, cook = fake::cook)

        val first = reader.read(file.path)
        assertEquals(1, fake.cooked.size, "a miss imports once")
        assertEquals("first", first?.model?.parts?.single()?.name)
        assertEquals(listOf("idle"), first?.clips?.map { it.name }, "the clips are cooked from the same import")

        val again = CachedModelReader(cacheFor = { ImportCache(project) }, cook = fake::cook).read(file.path)
        assertEquals(1, fake.cooked.size, "a hit, even from a new process, imports nothing")
        assertEquals("first", again?.model?.parts?.single()?.name)
        assertEquals(1L, cache.misses)
    }

    @Test
    fun ChangedSource_IsCookedAgain() {
        val file = source()
        val fake = FakeCooker()
        val reader = CachedModelReader(cacheFor = { ImportCache(project) }, cook = fake::cook)
        reader.read(file.path)

        file.appendText("v 2 2 2\n")
        file.setLastModified(file.lastModified() + 2000)
        fake.partName = "second"
        assertEquals("second", reader.read(file.path)?.model?.parts?.single()?.name, "hot reload sees the edit")
        assertEquals(2, fake.cooked.size)
    }

    @Test
    fun SiblingSkmodel_WinsOverTheCache() {
        val file = source()
        val sibling = CookedModel(model("sibling"), emptyList())
        File(CookedModelFormat.cookedPath(file.path)).writeBytes(CookedModelFormat.encode(sibling))
        File(CookedModelFormat.cookedPath(file.path)).setLastModified(file.lastModified() + 2000)
        val fake = FakeCooker()

        val read = CachedModelReader(cacheFor = { ImportCache(project) }, cook = fake::cook).read(file.path)

        assertEquals("sibling", read?.model?.parts?.single()?.name)
        assertTrue(fake.cooked.isEmpty())
    }

    @Test
    fun NoProjectCache_LeavesTheFileToAssimp() {
        val file = source()
        val fake = FakeCooker()

        assertNull(CachedModelReader(cacheFor = { null }, cook = fake::cook).read(file.path))
        assertTrue(fake.cooked.isEmpty(), "outside a project the cooker is never touched")
    }

    @Test
    fun NotCookableOrFailedCook_ReturnsNull() {
        val png = File(project, "Assets/a.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        val fake = FakeCooker()
        val reader = CachedModelReader(cacheFor = { ImportCache(project) }, cook = fake::cook)
        assertNull(reader.read(png.path))
        assertTrue(fake.cooked.isEmpty())

        val failing = CachedModelReader(cacheFor = { ImportCache(project) }, cook = { null })
        assertNull(failing.read(source().path), "a failed cook falls back to Assimp, which reports the error")
    }

    @Test
    fun ForFile_FindsTheNearestProjectAboveTheFile() {
        val file = source("Assets/Models/deep/inner/box.obj")

        val cache = ImportCache.forFile(file)
        assertNotNull(cache)
        assertEquals(project.canonicalFile, cache?.projectRoot?.canonicalFile)
        assertSame(cache, ImportCache.shared(project), "one instance per project")
        val loose = File(dir, "loose/box.obj").apply { parentFile.mkdirs(); writeText("v 0 0 0") }
        assertNull(ImportCache.forFile(loose))
    }

    @Test
    fun CollisionReader_ReadsTheProjectCacheEntry() {
        val file = source()
        val fake = FakeCooker()
        val reader = CachedModelReader(cacheFor = ImportCache::forFile, cook = fake::cook)
        reader.read(file.path)

        val mesh = CookedCollisionMeshReader.read(file.path)

        assertEquals(3, mesh?.vertices?.size, "the entry cooked by the editor serves the collider")
        assertEquals(listOf(0, 1, 2), mesh?.indices)
    }
}

/** One triangle in one part named [name]. */
private fun model(name: String) = ModelData(
    listOf(
        PartData(
            name, floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), floatArrayOf(), floatArrayOf(), floatArrayOf(),
            floatArrayOf(), floatArrayOf(), intArrayOf(), floatArrayOf(), intArrayOf(0, 1, 2), MaterialData(),
        ),
    ),
    null, 0, emptyMap(),
)
