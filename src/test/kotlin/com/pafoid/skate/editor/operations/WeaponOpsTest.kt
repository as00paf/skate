package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class WeaponOpsTest {
    private val dir = createTempDirectory("skate-weapon-ops").toFile()
    private val logger = LoggerService()
    private val undo = UndoRedoManager(EventSystem(), logger)
    private val scene = Scene("Main")
    private val hero = GameObject("Hero")
        .addComponent(WeaponHolderComponent())
        .addComponent(InventoryComponent(capacity = 2))
        .also { scene.addChild(it) }
    private val holder = hero.requireComponent<WeaponHolderComponent>()
    private val inventory = hero.requireComponent<InventoryComponent>()
    private val session: EditorSession

    init {
        File(dir, "Assets/Data").mkdirs()
        File(dir, "Assets/Data/game.weapons").writeText(
            """{"weapons":[{"id":"rifle","magazineSize":30,"ammoType":"bullet"},{"id":"knife"}]}""",
        )
        val projects = mockk<ProjectManager>(relaxed = true)
        val path = File(dir, "w.skate").path
        val project = Project("W", projectPath = path, defaultScene = "Main", scenesPath = emptyList())
        every { projects.currentProject } returns project
        session = mockEditorSession(undo, logger, projects).also {
            val items = ItemDatabase().apply { register(ItemDef("bullet", maxStack = 50)) }
            every { it.engine.weapons } returns WeaponLibrary()
            every { it.engine.items } returns items
            every { it.engine.sceneManager.openScenes } returns mutableListOf(scene)
            every { it.engine.sceneManager.currentScene } returns scene
        }
    }

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun run(op: Operation<*>, json: String): OpResult {
        val target = mapOf("scene" to JsonPrimitive("Main"), "entity" to JsonPrimitive("Hero"))
        return op.invoke(session, JsonObject(Json.parseToJsonElement(json).jsonObject + target))
    }

    @Test
    fun WeaponOps_GiveAddsADefinedWeaponAsOneUndoStep() {
        assertTrue(run(WeaponOps.give, """{"weapon": "rifle"}""").changed)
        assertEquals(listOf("rifle"), holder.weapons.toList())
        assertFalse(run(WeaponOps.give, """{"weapon": "rifle"}""").changed)
        undo.undo()
        assertTrue(holder.weapons.isEmpty())
    }

    @Test
    fun WeaponOps_GiveRejectsAnUndefinedWeapon() {
        assertTrue(run(WeaponOps.give, """{"weapon": "bazooka"}""") is OpResult.Failed)
        assertTrue(holder.weapons.isEmpty())
    }

    @Test
    fun WeaponOps_AmmoSetChangesMagazineAndReserveAndUndoRestoresThem() {
        run(WeaponOps.give, """{"weapon": "rifle"}""")
        assertTrue(run(WeaponOps.ammoSet, """{"weapon": "rifle", "magazine": 12, "reserve": 70}""").changed)
        assertEquals(12, holder.magazines["rifle"])
        assertEquals(70, inventory.inventory.count("bullet"))
        assertFalse(run(WeaponOps.ammoSet, """{"weapon": "rifle", "magazine": 12, "reserve": 70}""").changed)
        undo.undo()
        assertFalse(holder.magazines.containsKey("rifle"))
        assertEquals(0, inventory.inventory.count("bullet"))
    }

    @Test
    fun WeaponOps_AmmoSetRefusesWhatCannotBeHeld() {
        run(WeaponOps.give, """{"weapon": "rifle"}""")
        run(WeaponOps.give, """{"weapon": "knife"}""")
        assertTrue(run(WeaponOps.ammoSet, """{"weapon": "rifle", "magazine": 31}""") is OpResult.Failed)
        assertTrue(run(WeaponOps.ammoSet, """{"weapon": "rifle", "reserve": 101}""") is OpResult.Failed)
        assertTrue(run(WeaponOps.ammoSet, """{"weapon": "knife", "reserve": 5}""") is OpResult.Failed)
        assertTrue(run(WeaponOps.ammoSet, """{"weapon": "rifle"}""") is OpResult.Failed)
        assertEquals(0, inventory.inventory.count("bullet"))
    }

    @Test
    fun WeaponOps_ListShowsDefinitionsAndTheEntityLoadout() {
        run(WeaponOps.give, """{"weapon": "rifle"}""")
        run(WeaponOps.ammoSet, """{"weapon": "rifle", "reserve": 40}""")
        val data = (run(WeaponOps.list, "{}") as OpResult.Ok).data.jsonObject
        assertEquals(2, data.getValue("weapons").jsonArray.size)
        val carried = data.getValue("holder").jsonObject.getValue("weapons").jsonArray.single().jsonObject
        assertEquals("40", carried.getValue("reserve").jsonPrimitive.content)
        assertEquals("30", carried.getValue("magazine").jsonPrimitive.content)
        val noEntity = (WeaponOps.list.invoke(session, JsonObject(emptyMap())) as OpResult.Ok).data.jsonObject
        assertFalse(noEntity.containsKey("holder"))
    }
}
