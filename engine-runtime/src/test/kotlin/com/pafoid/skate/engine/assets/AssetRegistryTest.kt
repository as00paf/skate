package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class AssetRegistryTest {
    @TempDir
    lateinit var dir: File

    private fun file(path: String, text: String = "x") = File(dir, path).also { it.parentFile.mkdirs(); it.writeText(text) }

    @Test
    fun AssetMeta_RoundTrips() {
        val meta = AssetMeta(guid = AssetId.generate(), importer = "texture", settings = mapOf("srgb" to "true"))
        assertEquals(meta, AssetMeta.decode(AssetMeta.encode(meta)))
    }

    @Test
    fun AssetId_RoundTripsAsJsonString() {
        val id = AssetId.generate()
        val json = Json.encodeToString(id)
        assertEquals("\"${id.value}\"", json)
        assertEquals(id, Json.decodeFromString<AssetId>(json))
        assertNull(AssetId.parseOrNull("not-a-guid"))
    }

    @Test
    fun AssetRegistry_ScanCreatesSidecarsAndIsStable() {
        val f = file("textures/a.png")
        val reg = AssetRegistry(dir)
        reg.scan()
        val id = reg.idOf("textures/a.png").orFail()
        assertTrue(AssetMeta.sidecarOf(f).exists())
        assertEquals("texture", AssetMeta.read(f).orFail().importer)
        val reg2 = AssetRegistry(dir).also { it.scan() }
        assertEquals(id, reg2.idOf("textures/a.png"))
        assertEquals(1, reg2.size)
    }

    /** project.play's export scans the project root; docs, agent files and the project file got sidecars. */
    @Test
    fun AssetRegistry_ScanWritesNoSidecarForProjectRootNonAssets() {
        val names = listOf("AGENTS.md", "CLAUDE.md", "GAME.md", "Game.skateproject")
            .plus(listOf("tmp_batch.jsonl", "notes.txt", "LICENSE"))
        val nonAssets = names.map { file(it) }
        val rootTexture = file("logo.png")
        val nested = file("Assets/Data/readme.md")
        val reg = AssetRegistry(dir).also { it.scan() }
        nonAssets.forEach { assertFalse(AssetMeta.sidecarOf(it).exists(), "${it.name}.meta") }
        assertNull(reg.idOf("AGENTS.md"))
        assertNotNull(reg.idOf("logo.png"), "asset types at the root are still assets")
        assertTrue(AssetMeta.sidecarOf(rootTexture).exists())
        assertNotNull(reg.idOf("Assets/Data/readme.md"), "only the root is filtered")
        assertTrue(AssetMeta.sidecarOf(nested).exists())
    }

    @Test
    fun AssetRegistry_MovePreservesGuid() {
        val f = file("a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        val id = reg.idOf("a.png").orFail()
        assertTrue(reg.move(f, File(dir, "sub/b.png")))
        assertEquals("sub/b.png", reg.pathOf(id))
        assertNull(reg.idOf("a.png"))
        assertFalse(AssetMeta.sidecarOf(f).exists())
        assertEquals(id, AssetRegistry(dir).also { it.scan() }.idOf("sub/b.png"))
    }

    @Test
    fun AssetRegistry_ExternalRenameWithSidecarKeepsGuid() {
        val f = file("a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        val id = reg.idOf("a.png").orFail()
        f.renameTo(File(dir, "c.png"))
        AssetMeta.sidecarOf(f).renameTo(File(dir, "c.png.meta"))
        reg.scan()
        assertEquals("c.png", reg.pathOf(id))
    }

    @Test
    fun AssetRegistry_DirectoryMoveKeepsGuids() {
        file("d/a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        val id = reg.idOf("d/a.png").orFail()
        assertTrue(reg.move(File(dir, "d"), File(dir, "e")))
        assertEquals("e/a.png", reg.pathOf(id))
    }

    @Test
    fun AssetRegistry_CopiedSidecarGetsFreshGuid() {
        val a = file("a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        val b = File(dir, "b.png").also { a.copyTo(it) }
        AssetMeta.sidecarOf(a).copyTo(AssetMeta.sidecarOf(b))
        reg.scan()
        assertEquals(2, reg.size)
        assertNotEquals(reg.idOf("a.png"), reg.idOf("b.png"))
    }

    @Test
    fun AssetRegistry_ResolveAcceptsGuidOrPath() {
        file("a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        val id = reg.idOf("a.png").orFail()
        assertEquals("a.png", reg.resolve(id.value))
        assertEquals("a.png", reg.resolve("a.png"))
        assertEquals(id.value, reg.idOf("a.png")?.value)
        assertNull(reg.resolve("missing.png"))
    }

    @Test
    fun AssetRegistry_DeleteRemovesSidecar() {
        val f = file("a.png")
        val reg = AssetRegistry(dir).also { it.scan() }
        assertTrue(reg.delete(f))
        assertFalse(AssetMeta.sidecarOf(f).exists())
        assertEquals(0, reg.size)
    }

    @Test
    fun AssetRegistry_ScanSkipsBlenderSideFiles() {
        listOf("cap.blend", "cap.blend1", "cap.blend@", "cap.glb.part").forEach { File(dir, it).writeText("x") }
        val reg = AssetRegistry(dir).also { it.scan() }

        assertNotNull(reg.idOf("cap.blend"))
        listOf("cap.blend1", "cap.blend@", "cap.glb.part").forEach {
            assertNull(reg.idOf(it), it)
            assertFalse(AssetMeta.sidecarOf(File(dir, it)).exists(), "no sidecar for $it")
        }
    }
    /**
     * A spelling of [real] whose `canonicalFile` differs from its `absoluteFile`, or null when this machine has none.
     * Windows expands 8.3 short names (but not junctions) when canonicalising; other systems resolve symlinks.
     */
    private fun nonCanonicalSpellingOf(real: File): File? {
        val short = File(real.parentFile, real.name.uppercase().take(6) + "~1")
        if (short.isDirectory) return short
        return runCatching { Files.createSymbolicLink(File(dir, "link").toPath(), real.toPath()).toFile() }.getOrNull()
    }

    /** CI's Windows runner roots projects at an 8.3 short path (`RUNNER~1`) while the store resolves canonical files. */
    @Test
    fun AssetRegistry_RootSpelledNonCanonically_StillMapsCanonicalFiles() {
        val real = File(dir, "longprojectname").apply { mkdirs() }
        val root = nonCanonicalSpellingOf(real)
        assumeTrue(root != null && root.canonicalFile != root.absoluteFile, "no 8.3 names or symlinks on this machine")
        val reg = AssetRegistry(root.orFail())
        val canonical = File(real.canonicalFile, "Assets/Store/a.png").also { it.parentFile.mkdirs(); it.writeText("x") }

        val id = reg.register(canonical)

        assertEquals(id, reg.idOf("Assets/Store/a.png"))
        assertEquals("Assets/Store/a.png", reg.pathOf(id))
        assertTrue(reg.delete(canonical))
        assertNull(reg.idOf("Assets/Store/a.png"))
    }

    @Test
    fun AssetRegistry_RootWithDotDotSegments_MapsFilesInside() {
        val reg = AssetRegistry(File(dir, "x/.."))
        val id = reg.register(file("textures/b.png"))
        assertEquals(id, reg.idOf("textures/b.png"))
    }

    /**
     * `skate batch .` opens the project as `<cwd>/.`: the root's name starts with a dot but both walks still enter it.
     */
    @Test
    fun AssetRegistry_RootSpelledDot_FindsFilesAndFolderAssets() {
        file("textures/a.png")
        val terrain = File(dir, "Assets/Data/Valley.skterrain").apply { mkdirs() }
        File(terrain, "terrain.json").writeText("{}")
        val plain = AssetRegistry(dir).also { it.scan() }
        val texture = plain.idOf("textures/a.png").orFail()
        val valley = plain.idOf("Assets/Data/Valley.skterrain").orFail()

        val dotted = AssetRegistry(File(dir, ".")).also { it.scan() }

        assertEquals("textures/a.png", dotted.resolve(texture.value))
        assertEquals("Assets/Data/Valley.skterrain", dotted.resolve(valley.value))
        assertNull(dotted.idOf("Assets/Data/Valley.skterrain/terrain.json"), "its inner files are not assets")
    }
}
