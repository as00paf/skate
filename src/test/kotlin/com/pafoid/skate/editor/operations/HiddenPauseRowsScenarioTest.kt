package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.templates.EmptyTemplate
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

class HiddenPauseRowsScenarioTest {
    private val dir = createTempDirectory("skate-hidden-rows").toFile()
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

    private fun createLevelWithAFollowCamera(): File {
        val project = buildJsonObject {
            put("name", "Rows")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        }
        invoke(ProjectLifecycleOps.create, project)
        val root = session.projectFile.parentFile
        fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)
        write("Assets/Scripts/Rows.lua", ROWS)
        write("${ScenarioFiles.DIR}/pause${ScenarioFiles.EXTENSION}", """{"frames": 6}""")
        val scene = session.scenes.single()
        scene.addChild(GameObject("Chase").addComponent(Transform()).addComponent(FollowCameraComponent()))
        scene.addChild(
            GameObject("Rows").addComponent(Transform()).addComponent(ScriptComponent("Assets/Scripts/Rows.lua")),
        )
        session.save()
        return root
    }

    private fun hide(root: File, entries: Set<String>, options: Set<String> = emptySet()) =
        GameSettingsStore(gameSettingsFileIn(root), LoggerService()).update {
            it.copy(hiddenEntries = entries, hiddenOptions = options)
        }

    private fun rowsOfAScenario(): String {
        val before = session.engine.logger.logs.size
        val report = invoke(ScenarioOps.run, JsonObject(emptyMap()))
        assertEquals(1, report.getValue("passed").jsonPrimitive.int, "$report")
        return session.engine.logger.logs.drop(before).map { it.message }
            .single { "ROWS " in it }.substringAfter("ROWS ")
    }

    @Test
    fun ScenarioRun_HidesTheRowsTheSettingsFileHides_AndFollowsAChange() {
        val root = createLevelWithAFollowCamera()

        hide(root, emptySet())
        assertEquals("Restart SaveLoad Group:camera", rowsOfAScenario())

        hide(root, setOf(PauseMenu.SAVE_ROW))
        val file = gameSettingsFileIn(root).readText()
        assertEquals("Restart Group:camera", rowsOfAScenario())
        assertEquals(file, gameSettingsFileIn(root).readText())

        hide(root, setOf(PauseMenu.CAMERA))
        assertEquals("Restart SaveLoad", rowsOfAScenario())

        hide(root, emptySet(), FollowCameraSettings.OPTION_IDS.toSet())
        assertEquals("Restart SaveLoad", rowsOfAScenario())
    }

    private companion object {
        val ROWS = """
            local frame = 0
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame ~= 3 then return end
              local shown = {}
              for _, name in ipairs({'Restart', 'SaveLoad', 'Group:camera'}) do
                if ctx.scene.find(name) then shown[#shown + 1] = name end
              end
              ctx.log.info('ROWS ' .. table.concat(shown, ' '))
            end
        """.trimIndent()
    }
}
