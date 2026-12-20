package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every `jsonl` worked example of a kit skill is a `skate batch` file: each line runs, in order, on a fresh project
 * of the Empty template, as an agent following the skill would run it.
 */
class AiKitWorkedExamplesTest {

    @Test
    fun AiKit_WorkedExamplesOfTheSlice2SkillsRunOnANewProject() {
        SKILLS.forEach { skill ->
            val lines = examples(skill)
            assertTrue(lines.isNotEmpty(), "$skill has no jsonl worked example")
            val results = runBatch(skill, lines)
            CHECKS[skill]?.invoke(results)
        }
    }

    /** One result per batch line, as `skate batch` prints them. */
    private fun runBatch(skill: String, lines: List<String>): List<OpResult.Ok> {
        // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
        val dir = createTempDirectory("skate-kit-$skill").toFile()
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("MyGame", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        val projectDir = File(project.projectPath).parentFile
        FIXTURES.forEach { File(projectDir, it).apply { parentFile.mkdirs() }.let(::writeFixture) }
        val session = headlessEditorSession(projectDir)
        try {
            return lines.map { line ->
                val json = Json.parseToJsonElement(line).jsonObject
                val id = json.getValue("op").jsonPrimitive.content
                val op = EditorOperations.find(id) ?: error("$skill: no operation $id")
                val result = op.invoke(session, json["args"]?.jsonObject ?: kotlinx.serialization.json.JsonObject(emptyMap()))
                assertTrue(result is OpResult.Ok, "$skill: $line\n-> $result")
                result as OpResult.Ok
            }
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun writeFixture(file: File) {
        if (file.extension == "png") ImageIO.write(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", file)
        else file.writeBytes(ByteArray(64))
    }

    companion object {
        /** Slice SMP-b of docs/design/CLI-5.md; slice SMP-a's skills can join this list. */
        val SKILLS = listOf(
            "skate-game-ui", "skate-animation", "skate-audio", "skate-ship", "skate-online", "skate-testing",
        )

        /** Files the examples say must exist first (sounds and images an agent copies in). */
        val FIXTURES = listOf(
            "Assets/Sounds/Music/theme.ogg", "Assets/Sounds/Sfx/jump.wav",
            "Assets/Textures/icon.png", "Assets/Textures/splash.png",
        )

        private val BLOCK = Regex("```jsonl\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)

        fun examples(skill: String): List<String> =
            BLOCK.findAll(AiKit.resource("skills/$skill/SKILL.md").replace("\r\n", "\n"))
                .flatMap { it.groupValues[1].lines() }.map { it.trim() }.filter { it.isNotEmpty() }.toList()

        /** What each example promises to leave behind, beyond every line succeeding. */
        private val CHECKS: Map<String, (List<OpResult.Ok>) -> Unit> = mapOf(
            // The host and the client connected and loaded the scene (NetTestHarness's checks).
            "skate-online" to { results ->
                val net = results.last().data.jsonObject.getValue("net").jsonObject
                assertEquals("true", net.getValue("passed").jsonPrimitive.content, "online run: $net")
            },
            "skate-testing" to { results ->
                val logs = results.last().data.jsonObject.getValue("logs").jsonArray.map { it.jsonObject }
                assertTrue(logs.none { it.getValue("level").jsonPrimitive.content == "ERROR" }, "errors in the smoke run: $logs")
                val run = results.last { "simulatedSeconds" in it.data.toString() }.data.jsonObject
                assertEquals("MainScene", run.getValue("scene").jsonPrimitive.content)
                // The headless run plays physics (CLI-12): the dynamic ball dropped at y = 6 has fallen.
                val ball = run.getValue("tracked").jsonObject.getValue("Ball").jsonArray
                assertTrue(ball[1].jsonPrimitive.content.toFloat() < 5.5f, "the ball did not fall: $ball")
            },
        )
    }
}
