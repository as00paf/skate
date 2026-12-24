package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StatsOpsTest {
    private val logger = LoggerService()
    private val undo = UndoRedoManager(EventSystem(), logger)
    private val scene = Scene("Main")
    private val hero = GameObject("Hero").addComponent(StatsComponent(mutableListOf("health=100:0:100"))).also {
        scene.addChild(it)
    }
    private val stats = hero.requireComponent<StatsComponent>()
    private val session = mockEditorSession(undo, logger).also {
        every { it.engine.sceneManager.openScenes } returns mutableListOf(scene)
        every { it.engine.sceneManager.currentScene } returns scene
    }

    private fun run(op: Operation<*>, json: String): OpResult {
        val args = Json.parseToJsonElement(json).jsonObject
        val target = mapOf("scene" to JsonPrimitive("Main"), "entity" to JsonPrimitive("Hero"))
        return op.invoke(session, JsonObject(args + target))
    }

    @Test
    fun StatsOps_SetDefinesAndEditsAStatAsOneUndoStep() {
        assertTrue(run(StatsOps.set, """{"stat": "strength", "base": 5}""").changed)
        assertTrue(run(StatsOps.set, """{"stat": "damage", "derivedFrom": "strength", "factor": 2}""").changed)
        assertEquals(10f, stats.set.value("damage"))
        assertFalse(run(StatsOps.set, """{"stat": "strength", "base": 5}""").changed)
        undo.undo()
        assertEquals(listOf("health=100:0:100", "strength=5.0"), stats.stats.toList())
    }

    @Test
    fun StatsOps_SetRejectsBoundsInverted() {
        val result = run(StatsOps.set, """{"stat": "health", "min": 500}""")
        assertTrue(result is OpResult.Failed, result.toString())
    }

    @Test
    fun StatsOps_ModifyAddsAndRemovesLiveModifiers() {
        assertTrue(run(StatsOps.modify, """{"stat": "health", "op": "add", "amount": -30, "source": "p"}""").changed)
        assertEquals(70f, stats.set.value("health"))
        val listed = (run(StatsOps.list, "{}") as OpResult.Ok).data as JsonObject
        assertEquals("70.0", listed.getValue("stats").jsonArray[0].jsonObject.getValue("value").jsonPrimitive.content)
        assertEquals("p", listed.getValue("modifiers").jsonArray[0].jsonObject.getValue("source").jsonPrimitive.content)
        assertTrue(run(StatsOps.modify, """{"stat": "health", "source": "p"}""").changed)
        assertEquals(100f, stats.set.value("health"))
        undo.undo()
        assertEquals(70f, stats.set.value("health"))
    }

    @Test
    fun StatsOps_ModifyRejectsAnUndefinedStat() {
        val result = run(StatsOps.modify, """{"stat": "mana", "op": "ADD", "amount": 1}""")
        assertTrue(result is OpResult.Failed, result.toString())
    }
}
