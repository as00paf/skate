package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VisitedScenesRunTest {
    @TempDir
    lateinit var dir: File

    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterEach
    fun cleanup() = session.close()

    private fun ok(op: Operation<*>, vararg args: Pair<String, String>) {
        val result = op.invoke(session, JsonObject(args.associate { (k, v) -> k to JsonPrimitive(v) }))
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
    }

    private fun script(name: String, source: String): ScriptComponent {
        val path = "Assets/Scripts/$name.lua"
        File(session.projectFile.parentFile, path).apply { parentFile.mkdirs() }.writeText(source)
        return ScriptComponent(path)
    }

    private fun project() {
        val created = ProjectLifecycleOps.create.invoke(
            session,
            buildJsonObject {
                put("name", "Visits")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            },
        )
        assertTrue(created is OpResult.Ok, "$created")
        listOf("Hub", "Level", "Quiet").forEach { ok(SceneOps.create, "name" to it) }
        val loader = script("Loader", "function onUpdate(ctx, dt) ctx.scene.load('Level') end")
        session.scene("Hub").addChild(GameObject("Loader").addComponent(Transform()).addComponent(loader))
        val walk = script(
            "Walk",
            """
            local steps = 0
            function onCreate(ctx) steps = 0 end
            function onUpdate(ctx, dt)
              local p = ctx.entity.transform.position
              p.x = p.x + 1
              steps = steps + 1
              if steps == 3 then ctx.scene.load('Hub') end
            end
            """.trimIndent(),
        )
        val player = GameObject("Player").addComponent(Transform(Vector3f(START, 0f, 0f))).addComponent(walk)
        session.scene("Level").addChild(player)
        listOf("Hub", "Level").forEach { ok(SaveOps.saveScene, "scene" to it) }
        ok(SaveOps.saveProject)
    }

    private fun levelXAfterRunning(scene: String): Float {
        ok(QueryOps.sceneRun, "scene" to scene, "frames" to "40")
        val level = session.playEngine().engine.sceneManager.openScenes.single { it.name == "Level" }
        return level.children.single { it.name == "Player" }.requireComponent<Transform>().translation.x
    }

    @Test
    fun SceneRun_AfterARunThatEnteredLevel_LevelIsAsBefore() {
        project()

        val first = levelXAfterRunning("Hub")
        assertTrue(first > START, "the run moved the player")
        assertEquals(first, levelXAfterRunning("Hub"), "the second run starts from the same Level")
        assertEquals(START, levelXAfterRunning("Quiet"), "a run that never enters Level finds it as saved")
    }

    @Test
    fun SceneRun_ScriptLoadsLevelAgain_EveryVisitStartsOver() {
        project()

        assertTrue(levelXAfterRunning("Hub") in START..START + 3f)
    }

    @Test
    fun SceneRun_LevelEditedSinceTheLastRun_EntersTheEditedLevel() {
        project()
        levelXAfterRunning("Hub")

        ok(EntityOps.transform, "scene" to "Level", "entity" to "Player", "position" to "$EDITED,0,0")
        assertTrue(levelXAfterRunning("Hub") in EDITED..EDITED + 3f, "an unsaved edit")
        ok(SaveOps.saveScene, "scene" to "Level")
        assertTrue(levelXAfterRunning("Hub") in EDITED..EDITED + 3f, "a saved edit")

        session.undo()
        assertEquals(START, levelXAfterRunning("Quiet"), "the edit undone")
    }

    @Test
    fun SceneRun_ScriptSpawnsUnderASavedEntity_EveryVisitFindsTheSavedEntitiesOnly() {
        project()
        val rider = script(
            "Rider",
            """
            local frames = 0
            function onCreate(ctx)
              local found = {}
              for _, child in ipairs(ctx.entity.children) do found[#found + 1] = child.name end
              ctx.log.info("visit finds " .. table.concat(found, ","))
              ctx.scene.spawnPrimitive("cube", nil, ctx.entity, "none").setName("Rider")
            end
            function onUpdate(ctx, dt)
              frames = frames + 1
              if frames ~= 2 then return end
              local visits = (ctx.saves.get("visits") or 0) + 1
              ctx.saves.set("visits", visits)
              ctx.scene.load(visits % 2 == 0 and "Quiet" or "Level")
            end
            """.trimIndent(),
        )
        val sled = GameObject("Sled").addComponent(Transform()).addComponent(rider)
        sled.addChild(GameObject("Ski").addComponent(Transform()))
        session.scene("Level").addChild(sled)
        val back = script("Back", "function onUpdate(ctx, dt) ctx.scene.load('Level') end")
        session.scene("Quiet").addChild(GameObject("Back").addComponent(Transform()).addComponent(back))
        listOf("Level", "Quiet").forEach { ok(SaveOps.saveScene, "scene" to it) }

        levelXAfterRunning("Level")

        val visits = session.engine.logger.logs.map { it.message }.filter { "visit finds " in it }
        assertTrue(visits.size > 3, "$visits")
        assertEquals(setOf("Ski"), visits.map { it.substringAfter("visit finds ") }.toSet())
    }

    private companion object {
        const val START = 5f
        const val EDITED = 50f
    }
}
