package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** scene.array and scene.dropToSurface from `skate batch`: a dry run saves nothing, a real run saves both. */
class PlacementCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-placement").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun ArrayAndDrop_DryRunSavesNothing_RealRunSavesTheCopiesOnTheGround() {
        val project = TestProjects.create("Placement", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val batch = File(dir, "placement.jsonl").apply {
            writeText(
                listOf(
                    step("entity.createPrimitive", scene, """"type": "CUBE", "name": "Floor", "halfExtents":"9,1,9""""),
                    step("entity.transform", scene, """"entity": "Floor", "position": "0,-1,0""""),
                    step("entity.create", scene, """"name": "Cone", "position": "0,4,0""""),
                    step("scene.array", scene, """"entity": "Cone", "count": 2, "offset": "3,1,0""""),
                    step("scene.dropToSurface", scene, """"entity": "Cone,Cone (1),Cone (2)""""),
                ).joinToString("\n"),
            )
        }
        val before = snapshot(project)
        assertEquals(0, runner.batch(project.path, batch, dryRun = true), err.joinToString())
        assertEquals(before, snapshot(project), "the dry run left the project as it was")

        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        assertTrue(out.any { it.contains("\"moved\":3") }, out.joinToString("\n"))
        val session = headlessEditorSession(project)
        try {
            val saved = session.scene(scene)
            listOf("Cone" to 0f, "Cone (1)" to 3f, "Cone (2)" to 6f).forEach { (name, x) ->
                val t = session.entity(saved, name).getComponent<Transform>()!!.translation
                assertEquals(x, t.x, 1e-3f, name)
                assertEquals(0f, t.y, 1e-3f, "$name rests on the floor")
            }
        } finally {
            session.close()
        }
        assertFalse(err.any { it.contains("Failed") }, err.joinToString())
    }

    /** One batch line: [op] on [scene] with the other [args] (JSON members). */
    private fun step(op: String, scene: String, args: String) = """{"op": "$op", "args": {"scene": "$scene", $args}}"""

    /** Every file under the project folder (skipping the editor's own .skate cache) with its bytes. */
    private fun snapshot(project: File): Map<String, String> {
        val root = if (project.isDirectory) project else project.parentFile
        return root.walkTopDown()
            .filter { it.isFile && ".skate" !in it.relativeTo(root).path.split(File.separatorChar) }
            .associate { it.relativeTo(root).path to it.readBytes().contentHashCode().toString() }
    }
}
