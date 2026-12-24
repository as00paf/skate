package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class RawInputScenarioTest {
    private val dir = createTempDirectory("skate-raw-input").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun invoke(op: Operation<*>, args: JsonObject): JsonObject {
        val result = op.invoke(session, args)
        assertTrue(result is OpResult.Ok, "$result")
        return (result as OpResult.Ok).data.jsonObject
    }

    @Test
    fun ScenarioRun_ARawKeyAnswersARebindThenTriggersTheAction_AndTheNextScenarioStartsUnbound() {
        val project = buildJsonObject {
            put("name", "Rebind")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        }
        invoke(ProjectLifecycleOps.create, project)
        val jump = ProjectAction("jump", defaults = listOf(ActionBinding.Key(Keys.SPACE)))
        val actions = Json.parseToJsonElement(ProjectActionSet(actions = listOf(jump)).toJson())
        invoke(InputSettingsOps.editProjectActions, buildJsonObject { put("actions", actions) })
        val root = session.projectFile.parentFile
        fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)
        write("Assets/Scripts/Rebinder.lua", REBINDER)
        listOf("first", "second").forEach { write("${ScenarioFiles.DIR}/$it${ScenarioFiles.EXTENSION}", SCENARIO) }
        val holder = GameObject("Rebinder").addComponent(Transform())
            .addComponent(ScriptComponent("Assets/Scripts/Rebinder.lua"))
        session.scenes.single().addChild(holder)
        session.save()

        val report = invoke(ScenarioOps.run, JsonObject(emptyMap()))

        assertEquals(2, report.getValue("passed").jsonPrimitive.int, "$report")
    }

    private companion object {
        val REBINDER = """
            local frame, bound = 0, nil
            function onCreate(ctx)
              if ctx.controls.action('jump').bindings[1].code == 'key.space' then ctx.log.info('TEST Fresh: PASS') end
              ctx.controls.listen('any', 0, function(pressed)
                if pressed and ctx.controls.rebind('jump', pressed.code, 'swap') then
                  bound = frame
                  ctx.log.info('TEST Rebind ' .. pressed.code .. ': PASS')
                end
              end)
            end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if not ctx.input.wasActionPressed('jump') then return end
              if bound and frame > bound + 10 then ctx.log.info('TEST Jump: PASS')
              else ctx.log.error('TEST Jump: FAIL, the captured press reached the game') end
            end
        """.trimIndent()

        val SCENARIO = """
            {
              "frames": 40,
              "input": [
                {"frame": 5, "code": "key.t", "tap": true},
                {"frame": 30, "code": "key.t", "tap": true}
              ],
              "expect": {"pass": ["TEST Fresh", "TEST Rebind key.t", "TEST Jump"]}
            }
        """.trimIndent()
    }
}
