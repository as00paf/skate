package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.templates.showcase.FeatureShowcase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** `skate op input.editBindings` and `input.editProjectActions` on a headless session, saved to the project. */
class InputOperationsTest {
    private val dir: File = Files.createTempDirectory("skate-cli-input").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun showcase(): String = TestProjects.sample("feature-showcase", dir).path

    /** Reopens [project] the way a later `skate op` would, and reads its input system. */
    private fun <T> reopened(project: String, read: (InputSystem) -> T): T {
        val session = headlessEditorSession(File(project))
        try {
            return read(session.engine.systemManager.getSystem<InputSystem>()!!)
        } finally {
            session.close()
        }
    }

    private fun args(vararg pairs: Pair<String, Any>) = JsonObject(pairs.associate { (k, v) ->
        k to when (v) {
            is Number -> JsonPrimitive(v)
            is JsonObject -> v
            else -> JsonPrimitive(v.toString())
        }
    })

    @Test
    fun EditBindings_RebindsABuiltInActionAndSavesIt() {
        val project = showcase()
        val f9 = JsonObject(mapOf("type" to JsonPrimitive("key"), "key" to JsonPrimitive(F9)))
        val code = runner.run("input.editBindings", project, args("kind" to "rebind", "action" to CharacterActions.JUMP, "index" to 0, "binding" to f9), dryRun = false)
        assertEquals(0, code, err.joinToString())
        assertEquals(ActionBinding.Key(F9), reopened(project) { it.actionMap.bindings(CharacterActions.JUMP).first() })

        assertEquals(0, runner.run("input.editBindings", project, args("kind" to "reset", "action" to CharacterActions.JUMP), dryRun = false), err.joinToString())
        assertEquals(ActionBinding.Key(Keys.SPACE), reopened(project) { it.actionMap.bindings(CharacterActions.JUMP).first() })

        assertEquals(1, runner.run("input.editBindings", project, args("kind" to "remove", "action" to CharacterActions.JUMP), dryRun = false))
        assertEquals("skate: input.editBindings: remove requires 'index'", err.last())
    }

    @Test
    fun EditProjectActions_AddsAnActionToTheProjectsAsset() {
        val project = showcase()
        val set = FeatureShowcase.inputActions().withAction(ProjectAction(DASH, name = "Dash"))
        val code = runner.run("input.editProjectActions", project, args("actions" to Json.parseToJsonElement(set.toJson()) as JsonObject), dryRun = false)
        assertEquals(0, code, err.joinToString())
        reopened(project) { input ->
            assertNotNull(input.projectActions.current.action(DASH), "${input.projectActions.current.actions}")
            assertNotNull(input.projectActions.current.action(FeatureShowcase.PING_ACTION), "the other actions stay")
            assertNotNull(input.actionMap.definition(DASH))
        }
    }

    @Test
    fun EditProjectActions_DryRunWritesNothing_SoTheRealRunStillChangesIt() {
        // a dry run wrote the actions asset, so the real batch printed {"changed":false}.
        val project = showcase()
        val set = FeatureShowcase.inputActions().withAction(ProjectAction(DASH, name = "Dash"))
        val batch = File(dir, "actions.jsonl").apply {
            val actions = set.toJson().lines().joinToString(" ")
            writeText("""{"op": "input.editProjectActions", "args": {"actions": $actions}}""" + "\n")
        }
        assertEquals(0, runner.batch(project, batch, dryRun = true), err.joinToString())
        reopened(project) { input ->
            assertEquals(null, input.projectActions.current.action(DASH), "the dry run left the asset as it was")
        }

        out.clear()
        assertEquals(0, runner.batch(project, batch, dryRun = false), err.joinToString())
        assertEquals("""{"changed":true}""", out.first())
        reopened(project) { input -> assertNotNull(input.projectActions.current.action(DASH)) }
    }

    private companion object {
        const val F9 = 298
        const val DASH = "tools.dash"
    }
}
