package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.TetrisTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** The entities the manual test steps name, on the real Tetris sample: edits survive a save and a reopen. */
class TetrisSampleOpsTest {
    private val dir = createTempDirectory("skate-tetris-ops").toFile()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun EditorSession.ok(op: Operation<*>, args: String) {
        val result = op.invoke(this, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    @Test
    fun AudioAndScriptEdits_AreSavedWithTheScene() {
        val settings = NewProjectSettings(template = TetrisTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Tet", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        val folder = File(project.projectPath).parentFile

        val session = headlessEditorSession(folder)
        session.ok(AudioOps.editComponent, """{"scene":"Game","entity":"SfxMove","fields":{"volume":0.9,"bus":"UI"}}""")
        session.ok(ScriptOps.editProperties, """{"scene":"Game","entity":"TetrisController","properties":{"speed":"2"}}""")
        session.save()
        session.close()

        val reopened = headlessEditorSession(folder)
        try {
            val game = reopened.scene("Game")
            val sfx = reopened.entity(game, "SfxMove").getComponent<AudioComponent>()!!
            assertEquals(0.9f, sfx.volume)
            assertEquals(BusId.UI, sfx.bus)
            assertEquals(mapOf("speed" to "2"), reopened.entity(game, "TetrisController").getComponent<ScriptComponent>()!!.properties.toMap())
        } finally {
            reopened.close()
        }
    }
}
