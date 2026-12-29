package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StandardOutputCliTest {
    private val dir: File = Files.createTempDirectory("skate-stdout").toFile()

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun addPrintingScript(project: File) {
        val script = "Assets/Scripts/Printer.lua"
        File(project.parentFile, script).apply { parentFile.mkdirs() }
            .writeText("function onCreate(ctx) print('SCRIPT PRINT') end")
        headlessEditorSession(project) { _, _ -> }.let { session ->
            try {
                val printer = GameObject("Printer").addComponent(Transform()).addComponent(ScriptComponent(script))
                session.scenes.first().apply { addChild(printer) }.isDirty = true
                session.save()
            } finally {
                session.close()
            }
        }
    }

    @Test
    fun Run_InItsOwnProcess_WritesOnlyJsonToTheStandardOutput() {
        val project = TestProjects.create("Quiet", dir)
        addPrintingScript(project)
        val out = File(dir, "out.json")
        val err = File(dir, "err.txt")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java, "-Xmx1g", "-cp", System.getProperty("java.class.path"), "com.pafoid.skate.cli.SkateCliKt",
            "run", project.path, "--frames", "3",
        ).redirectOutput(out).redirectError(err).start()
        try {
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), "skate run timed out")
        } finally {
            process.destroyForcibly().waitFor()
        }
        assertEquals(0, process.exitValue(), err.readText())
        val text = out.readText()
        val result = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
        assertEquals(3, result?.get("frames")?.jsonPrimitive?.int, "standard output:\n$text")
        assertTrue("SCRIPT PRINT" in err.readText(), "the script ran and its print is on the error output")
    }
}
