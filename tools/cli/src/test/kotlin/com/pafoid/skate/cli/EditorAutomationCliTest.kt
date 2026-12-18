package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** CLI-20: a `skate batch` script creates a cube, selects it and moves it in the inspector; the move is saved. */
class EditorAutomationCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-editor-ops").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Batch_SelectsAndMovesACubeInTheInspector_AndSavesIt() {
        val project = TestProjects.create("EditorOps", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val batch = File(dir, "editor.jsonl").apply {
            writeText(
                listOf(
                    """{"op": "entity.createPrimitive", "args": {"scene": "$scene", "type": "CUBE", "name": "Box"}}""",
                    """{"op": "editor.select", "args": {"scene": "$scene", "entity": "Box"}}""",
                    """{"op": "editor.inspector.set", "args": {"scene": "$scene", "component": "Transform", """ +
                        """"fields": {"translation": "2,3,4"}}}""",
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        assertTrue(out.any { it.contains("\"selection\":[\"Box\"]") }, out.joinToString("\n"))

        val session = headlessEditorSession(project)
        try {
            val box = session.entity(session.scene(scene), "Box")
            assertEquals(Vector3f(2f, 3f, 4f), box.getComponent<Transform>()!!.translation)
        } finally {
            session.close()
        }
    }
}
