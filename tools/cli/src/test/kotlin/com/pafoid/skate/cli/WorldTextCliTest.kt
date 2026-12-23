package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorldTextCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-world-text").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun <T> reload(project: File, block: (EditorSession) -> T): T {
        val session = headlessEditorSession(project)
        try {
            return block(session)
        } finally {
            session.close()
        }
    }

    private fun label(project: File, scene: String): WorldTextComponent = reload(project) { s ->
        val sign = s.entity(s.scene(scene), "Sign")
        checkNotNull(sign.getComponent<WorldTextComponent>()) { "no label in the saved scene" }
    }

    private fun op(id: String, project: File, vararg options: String): Int {
        val command = CliArguments.parse(listOf("op", id, project.path) + options) as CliCommand.Op
        return runner.run(command.id, command.project, command.args, command.dryRun)
    }

    private fun setFields(project: File, scene: String, fields: String): Int {
        val target = arrayOf("--scene", scene, "--entity", "Sign", "--component", "WorldTextComponent")
        return op("component.set", project, *target, "--fields", fields)
    }

    private fun addDocumentedLabel(project: File): String {
        val scene = reload(project) { it.scenes.first().name }
        val batch = File(dir, "label.jsonl")
        batch.writeText(CliDocs.labelBatch.joinToString("\n") { it.replace(CliDocs.LABEL_SCENE, scene) })
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        return scene
    }

    @Test
    fun WorldText_DocumentedLabelIsAddedEditedSavedAndReloaded() {
        val project = TestProjects.create("Label", dir)
        val scene = addDocumentedLabel(project)
        val added = label(project, scene)
        assertEquals("Start", added.text)
        assertEquals(0.8f, added.size)
        assertEquals(WorldTextFacing.CAMERA, added.facing)
        val position = reload(project) { s ->
            s.entity(s.scene(scene), "Sign").getComponent<Transform>()?.translation
        }
        assertEquals(Vector3f(0f, 2f, -5f), position)

        assertEquals(0, setFields(project, scene, CliDocs.LABEL_EDIT), err.joinToString())
        val edited = label(project, scene)
        assertEquals("Finish", edited.text)
        assertEquals(Vector4f(1f, 0.8f, 0f, 1f), edited.color)
        assertEquals(0.6f, edited.outline)
        assertEquals(0.8f, edited.size, "a field the edit does not name keeps its value")

        out.clear()
        assertEquals(0, op("entity.get", project, "--scene", scene, "--path", "Sign"), err.joinToString())
        assertTrue("\"text\":\"Finish\"" in out.single(), out.single())
    }

    @Test
    fun WorldText_KeyArgumentsAlignmentAndFontAreSaved() {
        val project = TestProjects.create("Keyed", dir)
        val scene = addDocumentedLabel(project)
        val fields = """{"key": "sign.score", "args": ["@sign.player", "2"], "facing": "FLOOR", """ +
            """"alignX": 0, "alignY": 1, "fontPath": "$FONT"}"""
        assertEquals(0, setFields(project, scene, fields), err.joinToString())

        val saved = label(project, scene)
        assertEquals("sign.score", saved.key)
        assertEquals(listOf("@sign.player", "2"), saved.args)
        assertEquals(WorldTextFacing.FLOOR, saved.facing)
        assertEquals(0f to 1f, saved.alignX to saved.alignY)
        out.clear()
        assertEquals(0, op("entity.get", project, "--scene", scene, "--path", "Sign"), err.joinToString())
        assertTrue("\"fontPath\":\"$FONT\"" in out.single(), out.single())
    }

    @Test
    fun WorldText_BadFacingFailsAndKeepsTheSavedLabel() {
        val project = TestProjects.create("BadFacing", dir)
        val scene = addDocumentedLabel(project)
        assertEquals(1, setFields(project, scene, """{"text": "Lost", "facing": "SIDEWAYS"}"""))
        assertTrue(err.any { "'facing' is not valid" in it }, err.joinToString())
        assertEquals("Start", label(project, scene).text)
    }

    private companion object {
        const val FONT = "engine:Fonts/VictorMono-Regular.ttf"
    }
}
