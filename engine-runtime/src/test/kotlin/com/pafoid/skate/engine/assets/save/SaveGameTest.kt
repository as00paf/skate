package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.terrain.scatter.TerrainStateSnapshot
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SaveGameTest {

    private val version = "test-1"

    @Test
    fun SaveGame_SectionsRoundTripByteForByte() {
        val terrain = TerrainStateSnapshot("t-guid", 42L, 7L, emptyMap()).encode()
        val save = SaveGame(mapOf(
            SaveSections.SCENE to "{\"objects\":[]}".toByteArray(),
            SaveSections.terrain("t-guid") to terrain,
            SaveSections.game("progress") to byteArrayOf(),
        ))
        val back = SaveGame.decode(save.encode(version), version)
        assertEquals(save, back)
        assertArrayEquals(terrain, back[SaveSections.terrain("t-guid")])
        assertEquals(42L, TerrainStateSnapshot.decode(back[SaveSections.terrain("t-guid")].orFail()).worldSeed)
        assertArrayEquals(byteArrayOf(), back[SaveSections.game("progress")])
    }

    @Test
    fun SaveGame_UnknownSectionsSurviveALoadEditSave() {
        val original = SaveGame(mapOf("mod/unknown" to byteArrayOf(1, 2, 3), SaveSections.SCENE to byteArrayOf(9)))
        val loaded = SaveGame.decode(original.encode(version), version)
        loaded.put(SaveSections.SCENE, byteArrayOf(10))
        val again = SaveGame.decode(loaded.encode(version), version)
        assertArrayEquals(byteArrayOf(1, 2, 3), again["mod/unknown"])
        assertArrayEquals(byteArrayOf(10), again[SaveSections.SCENE])
        assertEquals(setOf("mod/unknown", SaveSections.SCENE), again.names)
    }

    @Test
    fun SaveGame_EncodingIsDeterministicWhateverTheInsertionOrder() {
        val a = SaveGame(linkedMapOf("b" to byteArrayOf(2), "a" to byteArrayOf(1)))
        val b = SaveGame(linkedMapOf("a" to byteArrayOf(1), "b" to byteArrayOf(2)))
        assertArrayEquals(a.encode(version), b.encode(version))
    }

    @Test
    fun SaveGame_SectionsAreCopiedInAndOut() {
        val data = byteArrayOf(1)
        val save = SaveGame()
        save.put("s", data)
        data[0] = 5
        save["s"].orFail()[0] = 6
        assertArrayEquals(byteArrayOf(1), save["s"])
        assertArrayEquals(byteArrayOf(1), save.remove("s"))
        assertFalse("s" in save)
    }

    @Test
    fun SaveGame_RefusesOtherEngineVersionsBadMagicAndBlankNames() {
        val bytes = SaveGame(mapOf("s" to byteArrayOf(1))).encode("old")
        val e = assertThrows(SaveVersionMismatchException::class.java) { SaveGame.decode(bytes, "new") }
        assertEquals("old", e.savedBy)
        assertThrows(IllegalArgumentException::class.java) { SaveGame.decode(byteArrayOf(0, 0, 0, 0, 0, 1), version) }
        assertThrows(IllegalArgumentException::class.java) { SaveGame().put(" ", byteArrayOf()) }
    }

    @Test
    fun SaveGameStore_SavesAtomicallyListsLoadsAndDeletesSlots(@TempDir dir: File) {
        val store = SaveGameStore(File(dir, "Saves"), version)
        assertNull(store.load("slot1"))
        store.save("slot1", SaveGame(mapOf("s" to byteArrayOf(1))))
        store.save("slot1", SaveGame(mapOf("s" to byteArrayOf(2))))
        store.save("auto-save_2", SaveGame())
        assertEquals(listOf("auto-save_2", "slot1"), store.slots())
        assertArrayEquals(byteArrayOf(2), store.load("slot1").orFail()["s"])
        assertTrue(File(dir, "Saves").listFiles().orFail().none { it.name.endsWith(".tmp") })
        assertTrue(store.delete("slot1"))
        assertEquals(listOf("auto-save_2"), store.slots())
    }

    @Test
    fun SaveGameStore_RejectsSlotNamesThatLeaveTheFolder(@TempDir dir: File) {
        val store = SaveGameStore(dir, version)
        for (bad in listOf("../x", "a/b", "", "a.b")) assertThrows(IllegalArgumentException::class.java) { store.fileOf(bad) }
    }

    @Test
    fun DefaultSaveDirectory_UsesAppDataElseHome() {
        assertEquals(File("C:/Users/u/AppData/Roaming", "Skate${File.separator}Saves"), defaultSaveDirectory("Skate") { "C:/Users/u/AppData/Roaming" })
        assertEquals(File(System.getProperty("user.home"), ".Skate${File.separator}saves"), defaultSaveDirectory("Skate") { null })
    }

    @Test
    fun DefaultSaveDirectory_KeepsTheFolderOfAValidName() {
        for (name in listOf("CrashBang!", "Orange & Co  Rider", "Monsters Inc.", "Été", "Console", "a".repeat(100))) {
            assertEquals(File("R", "$name${File.separator}Saves"), defaultSaveDirectory(name) { "R" })
        }
    }

    @Test
    fun ANameWindowsForbids_SavesAndLoads_InAFolderOfItsOwn(@TempDir dir: File) {
        val names = listOf(
            "Orange & Co: Rider", "Orange & Co? Rider", "Orange & Co Rider",
            "CON", "Rider ", "..", "a/b", "a".repeat(300),
        )
        val stores = names.map { SaveGameStore(defaultSaveDirectory(it) { dir.path }, version) }
        stores.forEachIndexed { i, store -> store.save("slot", SaveGame(mapOf("s" to byteArrayOf(i.toByte())))) }
        stores.forEachIndexed { i, store ->
            assertArrayEquals(byteArrayOf(i.toByte()), store.load("slot").orFail()["s"], names[i])
            assertEquals(dir, store.directory.parentFile.parentFile, names[i])
        }
    }
}
