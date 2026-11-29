package com.pafoid.skate.engine.gameplay.items

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** ECS-20: game item sets reach the engine's item database without the engine importing the game. */
class ItemSetsTest {
    private val files = mapOf(
        "a/hat.item.json" to """{ "id": "t.hat", "equip": { "slot": "HEAD", "model": "hat.obj" } }""",
        "b/cap.item.json" to """{ "id": "t.cap", "equip": { "slot": "HEAD", "model": "cap.obj" } }""",
    )

    @AfterEach
    fun cleanUp() {
        ItemSets.unregister("test.a")
        ItemSets.unregister("test.b")
    }

    @Test
    fun ItemSets_LoadsEveryRegisteredSet() {
        ItemSets.register("test.a", listOf("a/hat.item.json"))
        ItemSets.register("test.b", listOf("b/cap.item.json"))
        val db = ItemDatabase()

        ItemSets.load(db, null, files::get)

        assertEquals("hat.obj", db["t.hat"]!!.equip!!.model)
        assertEquals("cap.obj", db["t.cap"]!!.equip!!.model)
    }

    @Test
    fun ItemSets_RegisteringTheSameIdAgainReplacesTheSet() {
        ItemSets.register("test.a", listOf("a/hat.item.json"))
        ItemSets.register("test.a", listOf("b/cap.item.json"))
        val db = ItemDatabase()

        ItemSets.load(db, null, files::get)

        assertNull(db["t.hat"])
        assertEquals(1, ItemSets.ids.count { it == "test.a" })
    }

    @Test
    fun ItemSets_ProjectItemsOverrideRegisteredOnes(@TempDir project: File) {
        ItemSets.register("test.a", listOf("a/hat.item.json"))
        File(project, "Assets/Items").mkdirs()
        File(project, "Assets/Items/hat.item.json").writeText("""{ "id": "t.hat", "equip": { "slot": "HEAD", "model": "beanie.obj" } }""")
        val db = ItemDatabase()

        ItemSets.load(db, project, files::get)

        assertEquals("beanie.obj", db["t.hat"]!!.equip!!.model)
    }
}
