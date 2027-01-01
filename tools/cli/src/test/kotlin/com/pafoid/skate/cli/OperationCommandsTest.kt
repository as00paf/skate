package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpParamType
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class OperationCommandsTest {
    private val dir: File = Files.createTempDirectory("skate-cli-ops").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun showcase(): String = TestProjects.sample("feature-showcase", dir).path

    private fun sample(type: OpParamType) = when (type) {
        OpParamType.INT -> "3"
        OpParamType.FLOAT -> "1.5"
        OpParamType.BOOL -> "true"
        OpParamType.JSON -> """{"a":1}"""
        else -> "x"
    }

    @Test
    fun Ops_ListsEveryOperationAndOption() {
        assertEquals(0, runner.list(null))
        val text = out.joinToString("\n")
        EditorOperations.all.forEach { op ->
            assertTrue(text.contains(op.id), "skate ops lists ${op.id}")
            op.params.forEach { assertTrue(text.contains("--${it.name} <"), "${op.id} lists --${it.name}") }
        }
        assertEquals(0, runner.list("scene"))
        assertEquals(1, runner.list("nope"))
    }

    @Test
    fun Op_EveryParamParsesFromItsFlag() {
        EditorOperations.all.forEach { op ->
            val flags = op.params.flatMap { listOf("--${it.name}", sample(it.type)) }
            val parsed = CliArguments.parse(listOf("op", op.id, "Game") + flags) as CliCommand.Op
            assertEquals(op.params.map { it.name }.toSet(), parsed.args.keys, op.id)
            assertEquals("Game", parsed.project)
        }
    }

    @Test
    fun Op_ParsesTypesFlagsAndDryRun() {
        assertEquals(
            CliCommand.Op("logs.list", "P", JsonObject(mapOf("limit" to JsonPrimitive(5))), dryRun = true),
            CliArguments.parse(listOf("op", "logs.list", "P", "--limit", "5", "--dry-run")),
        )
        assertEquals(JsonPrimitive(true), (CliArguments.parse(listOf("op", "project.pack", "--stats", "P")) as CliCommand.Op).args["stats"])
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "nope", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "logs.list", "P", "--limit", "many")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "scene.entities", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "logs.list", "P", "--bogus", "1")) }
        assertEquals(CliCommand.Batch("P", "f.jsonl"), CliArguments.parse(listOf("batch", "P", "f.jsonl")))
        assertEquals(CliCommand.Ops("scene"), CliArguments.parse(listOf("ops", "--area", "scene")))
        listOf("ops", "op", "batch").forEach { assertTrue(CliArguments.usage.contains("  $it "), "usage lists $it") }
    }

    @Test
    fun Op_RunsAQueryOnTheProject() {
        val project = showcase()
        assertEquals(0, runner.run("scene.entities", project, JsonObject(mapOf("scene" to JsonPrimitive("FeatureShowcase"))), dryRun = false))
        assertTrue(out.single().contains("[Physics] Box_0"), out.joinToString())

        assertEquals(1, runner.run("scene.entities", project, JsonObject(mapOf("scene" to JsonPrimitive("Nope"))), dryRun = false))
        assertTrue(err.single().startsWith("skate: scene.entities: Scene 'Nope' not found"), err.joinToString())
        assertEquals(1, runner.run("project.info", File(dir, "missing").path, JsonObject(emptyMap()), dryRun = false))
    }

    @Test
    fun Batch_RunsEachLineInOneSessionAndStopsAtTheFirstFailure() {
        val project = showcase()
        val batch = File(dir, "calls.jsonl").apply {
            writeText(
                """
                # read the project
                {"op": "project.info"}
                {"op": "entity.get", "args": {"scene": "FeatureShowcase", "path": "[Physics] Area/[Physics] Box_0"}}

                {"op": "scene.entities", "args": {"scene": "Nope"}}
                {"op": "scene.list"}
                """.trimIndent()
            )
        }
        assertEquals(1, runner.batch(project, batch, dryRun = false))
        assertEquals(2, out.size, out.joinToString("\n"))
        assertTrue(out[1].contains("Box_0"))
        val failure = err.single()
        assertTrue(failure.startsWith("skate: calls.jsonl:5: scene.entities: Scene 'Nope' not found"), failure)

        batch.writeText("{not json}\n")
        assertEquals(2, runner.batch(project, batch, dryRun = false))
        assertEquals(1, runner.batch(project, File(dir, "none.jsonl"), dryRun = false))
    }

    @Test
    fun SceneCapture_TakesInputEventsInline_InABatchAndOnTheCommandLine() {
        val project = TestProjects.create("Inline", dir).path
        val requests = mutableListOf<CaptureRequest>()
        val host = object : RenderHost {
            override fun capture(request: CaptureRequest): CaptureOutcome {
                requests += request
                val run = ScenePlayer.Run(request.lastFrame, 1.0, emptyList())
                return CaptureOutcome(emptyList(), null, run, emptyList(), emptyList())
            }

            override fun close() = Unit
        }
        val capturing = OperationRunner(
            out = { out += it }, err = { err += it }, log = {},
            openSession = { file, _ -> headlessEditorSession(file, { host }) { _, _ -> } },
        )
        val events = """[{"frame":10,"action":"cb.steer","value":1}]"""
        val batch = File(dir, "capture.jsonl").apply {
            writeText(
                """
                {"op":"scene.create","args":{"name":"Bluebird"}}
                {"op":"scene.capture","args":{"scene":"Bluebird","input":$events}}
                """.trimIndent(),
            )
        }
        assertEquals(0, capturing.batch(project, batch, dryRun = false), err.joinToString())

        val flags = listOf("op", "scene.capture", project, "--scene", "Bluebird", "--input", events)
        val op = CliArguments.parse(flags) as CliCommand.Op
        assertEquals(0, capturing.run(op.id, op.project, op.args, dryRun = false), err.joinToString())

        assertEquals(listOf("cb.steer", "cb.steer"), requests.map { it.timeline?.events?.single()?.action })
    }

    @Test
    fun Batch_EditsTheCopyThatDuplicateAsTestMadeALineEarlier() {
        val project = TestProjects.create("Copies", dir).path
        val batch = File(dir, "copies.jsonl").apply {
            writeText(
                """
                {"op":"scene.create","args":{"name":"Race"}}
                {"op":"entity.create","args":{"scene":"Race","name":"Shared"}}
                {"op":"scene.duplicateAsTest","args":{"scene":"Race"}}
                {"op":"entity.create","args":{"scene":"Race_Test","name":"OnlyInTheCopy"}}
                {"op":"entity.create","args":{"scene":"Race","name":"OnlyInTheSource"}}
                """.trimIndent(),
            )
        }
        assertEquals(0, runner.batch(project, batch, dryRun = false), err.joinToString())

        fun entities(scene: String): String {
            out.clear()
            val args = JsonObject(mapOf("scene" to JsonPrimitive(scene)))
            assertEquals(0, runner.run("scene.entities", project, args, dryRun = false), err.joinToString())
            return out.joinToString()
        }
        val copy = entities("Race_Test")
        assertTrue("Shared" in copy && "OnlyInTheCopy" in copy && "OnlyInTheSource" !in copy, copy)
        val source = entities("Race")
        assertTrue("OnlyInTheSource" in source && "OnlyInTheCopy" !in source, source)
    }

    @Test
    fun Batch_WithAnUnknownOperation_NamesItsLineAndRunsNothing() {
        val project = showcase()
        val before = snapshot(project)
        val batch = File(dir, "unknown.jsonl").apply {
            writeText(createCall("NeverMade") + "\n\n" + """{"op": "entity.crate"}""" + "\n")
        }
        assertEquals(2, runner.batch(project, batch, dryRun = false))
        assertEquals(listOf("skate: unknown.jsonl:3: Unknown operation 'entity.crate' (see 'skate ops')"), err)
        assertEquals(emptyList(), out, "no line ran")
        assertUnchanged(before, project)
    }

    private fun snapshot(project: String): Map<String, ByteArray> {
        val root = File(project).let { if (it.isDirectory) it else it.parentFile }
        return root.walkTopDown().onEnter { it.name != ".skate" }.filter { it.isFile }
            .associate { it.relativeTo(root).path to it.readBytes() }
    }

    private fun assertUnchanged(before: Map<String, ByteArray>, project: String) {
        val after = snapshot(project)
        assertEquals(before.keys, after.keys, "no file added or removed")
        before.forEach { (path, bytes) ->
            assertTrue(bytes.contentEquals(after.getValue(path)), "$path is byte-identical")
        }
    }

    private fun saveFile(file: String, material: String) =
        """{"op": "material.saveFile", "args": {"file": "$file", "material": $material}}"""

    private fun createCall(name: String) =
        """{"op": "entity.create", "args": {"scene": "FeatureShowcase", "name": "$name"}}"""

    @Test
    fun DryRun_OpAndBatchNeverClearABoard() {
        val project = showcase()
        val online = Json.parseToJsonElement("""{"settings": {"serviceUrl": "https://127.0.0.1:9", "gameId": "g"}}""")
        assertEquals(0, runner.run("project.setOnlineSettings", project, online.jsonObject, dryRun = false), "$err")
        val clear = """{"board": "laps", "confirm": true}"""
        val args = Json.parseToJsonElement(clear).jsonObject
        val batch = File(dir, "clear.jsonl").apply { writeText("""{"op": "online.clearBoard", "args": $clear}""") }
        assertEquals(1, runner.run("online.clearBoard", project, args, dryRun = true))
        assertEquals(1, runner.batch(project, batch, dryRun = true))
        assertEquals(2, err.count { "a dry run cannot clear board 'laps'" in it }, "$err")
    }

    @Test
    fun DryRun_OpAndBatchSaveNothing() {
        val project = showcase()
        val before = snapshot(project)
        val args = JsonObject(mapOf("scene" to JsonPrimitive("FeatureShowcase"), "name" to JsonPrimitive("DryProbe")))
        assertEquals(0, runner.run("entity.create", project, args, dryRun = true))
        assertUnchanged(before, project)

        val batch = File(dir, "dry.jsonl").apply { writeText(createCall("DryProbe2") + "\n") }
        assertEquals(0, runner.batch(project, batch, dryRun = true))
        assertTrue(out.none { it.contains("\"saved\"") }, out.joinToString("\n"))
        assertUnchanged(before, project)
    }

    @Test
    fun DryRun_PutsBackTheFilesOperationsWriteThemselves() {
        val project = showcase()
        val root = File(project).parentFile
        val params = """{"baseColor":[0.9,0.9,1.0,1.0]}"""
        fun material(name: String) =
            """{"name":"$name","schema":"pbr-metallic-roughness","params":$params,"version":2}"""
        val existing = File(root, "Assets/Materials/dry_existing.skmat")
        existing.parentFile.mkdirs()
        existing.writeText(material("Before"))
        val before = snapshot(project)
        val batch = File(dir, "files.jsonl").apply {
            writeText(
                listOf(
                    """{"op": "scene.create", "args": {"name": "DrySceneProbe"}}""",
                    saveFile("Assets/Materials/DryNew/dry_new.skmat", material("New")),
                    saveFile("Assets/Materials/dry_existing.skmat", material("After")),
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project, batch, dryRun = true), err.joinToString())
        assertUnchanged(before, project)
        assertTrue("Before" in existing.readText())
        assertTrue(!File(root, "Assets/Materials/DryNew").exists(), "the folder the run made goes too")

        batch.appendText("\n" + """{"op": "scene.entities", "args": {"scene": "Nope"}}""")
        assertEquals(1, runner.batch(project, batch, dryRun = false))
        assertUnchanged(before, project)
    }

    @Test
    fun DryRun_OfAProjectWithAbsoluteScenePaths_LeavesItsScenesAlone() {
        val project = TestProjects.create("AbsoluteScenes", dir)
        val scene = project.parentFile.walkTopDown().single { it.extension == "scene" }
        val path = JsonPrimitive(scene.absolutePath)
        val stored = Json.parseToJsonElement(project.readText()).jsonObject
        val absolute = stored + mapOf("defaultScene" to path, "scenesPath" to JsonArray(listOf(path)))
        project.writeText(JsonObject(absolute).toString())
        val before = snapshot(project.path)
        val name = scene.nameWithoutExtension
        val batch = File(dir, "absolute.jsonl").apply {
            writeText(
                """
                {"op": "entity.create", "args": {"scene": "$name", "name": "DryProbe"}}
                {"op": "scene.save", "args": {"scene": "$name"}}
                {"op": "scene.create", "args": {"name": "DrySceneProbe"}}
                {"op": "scene.delete", "args": {"scene": "$name"}}
                """.trimIndent(),
            )
        }

        assertEquals(0, runner.batch(project.path, batch, dryRun = true), err.joinToString())
        assertUnchanged(before, project.path)
    }

    @Test
    fun DryRun_KeepsWhatOtherProgramsWriteMeanwhile() {
        val project = showcase()
        val root = File(project).parentFile
        val scene = root.walkTopDown().first { it.name == "FeatureShowcase.scene" }
        val shared = File(root, "Assets/shared.skmat").apply { parentFile.mkdirs(); writeText("old") }
        val dropped = File(root, "Assets/dropped.skmat").apply { writeText("old") }
        val before = snapshot(project)
        val log = File(root, ".work/out.txt")
        val meanwhile = OperationRunner(
            out = {
                log.apply { parentFile.mkdirs() }.appendText("line\n")
                scene.writeText("saved by the editor")
                shared.writeText("saved by the editor")
                dropped.delete()
            },
            err = { err += it },
            log = {},
        )
        val batch = File(dir, "meanwhile.jsonl").apply {
            val material = """{"name":"Dry","schema":"pbr-metallic-roughness","params":{},"version":2}"""
            writeText(
                listOf(
                    createCall("DryProbe"),
                    """{"op": "scene.create", "args": {"name": "DrySceneProbe"}}""",
                    saveFile("Assets/shared.skmat", material),
                    saveFile("Assets/dropped.skmat", material),
                ).joinToString("\n"),
            )
        }
        assertEquals(0, meanwhile.batch(project, batch, dryRun = true), err.joinToString())
        assertEquals("line\n".repeat(4), log.readText())
        assertEquals("saved by the editor", scene.readText())
        assertEquals("saved by the editor", shared.readText())
        val others = setOf(scene, log, shared, dropped).map { it.relativeTo(root).path }.toSet()
        val after = snapshot(project)
        assertEquals(before.keys + others - dropped.relativeTo(root).path, after.keys, "the batch's own scene is gone")
        (before.keys - others).forEach { assertTrue(before.getValue(it).contentEquals(after.getValue(it)), it) }
    }

    @Test
    fun DryRun_KeepsBuildsAndCaptures_AndMapsAbsoluteProjectPaths() {
        val project = showcase()
        val root = File(project).parentFile
        val before = snapshot(project)
        val material = """{"name":"Abs","schema":"pbr-metallic-roughness","params":{},"version":2}"""
        val absolute = File(root, "Assets/Materials/dry_absolute.skmat")
        val batch = File(dir, "outputs.jsonl").apply {
            writeText(saveFile(absolute.invariantSeparatorsPath, material) + "\n" + """{"op": "project.pack"}""")
        }
        assertEquals(0, runner.batch(project, batch, dryRun = true), err.joinToString())
        assertTrue(File(root, "Builds/game.bin").isFile, out.joinToString("\n"))
        assertTrue(out.none { "skate-copy" in it }, out.joinToString("\n"))
        val left = snapshot(project).filterKeys { !it.startsWith("Builds") }
        assertEquals(before.keys.filter { !it.startsWith("Builds") }.toSet(), left.keys)
    }

    @Test
    fun DryRun_RefusesAnOutputFolderItWouldNotKeep() {
        val project = showcase()
        val root = File(project).parentFile
        val refusal = "a dry run cannot keep files in"
        fun messages(id: String, option: String, path: String): String {
            err.clear()
            val args = JsonObject(mapOf("scene" to JsonPrimitive("Nope"), option to JsonPrimitive(path)))
            assertEquals(1, runner.run(id, project, args, dryRun = true), "$id $path")
            val batch = File(dir, "out.jsonl").apply { writeText("""{"op": "$id", "args": $args}""") }
            assertEquals(1, runner.batch(project, batch, dryRun = true), "$id $path")
            return err.joinToString("\n")
        }
        val lost = listOf(".work/x", "Captures/../Assets", File(root, ".work/x").path, "", ".git/x")
        val refused = lost.map { Triple("scene.capture", "out", it) } +
            Triple("scene.record", "out", ".work/x") +
            Triple("project.play", "out", ".work/x") +
            Triple("project.export", "outputDir", ".work/x")
        refused.forEach { (id, option, path) ->
            val shown = messages(id, option, path)
            assertEquals(2, shown.split(refusal).size - 1, "$id '$path': $shown")
            assertTrue("out.jsonl:1: $id: $refusal" in shown, shown)
        }
        listOf("Captures/x", "Builds/x", File(root, "Captures/x").path, File(dir, "beside").path).forEach { path ->
            val shown = messages("scene.capture", "out", path)
            assertTrue(refusal !in shown && "Nope" in shown, "'$path': $shown")
        }
    }

    @Test
    fun Batch_ThatFails_KeepsWhatOtherProgramsWriteMeanwhile() {
        val project = showcase()
        val root = File(project).parentFile
        val before = snapshot(project)
        val scene = root.walkTopDown().first { it.name == "FeatureShowcase.scene" }
        val note = File(root, "Assets/Other/note.txt")
        val removed = File(root, before.keys.first { it.endsWith(".scene.meta") })
        val meanwhile = whileRunning {
            scene.writeText("saved by the editor")
            note.apply { parentFile.mkdirs() }.writeText("new")
            removed.delete()
        }
        val batch = File(dir, "failing.jsonl").apply {
            writeText(
                """{"op": "scene.create", "args": {"name": "FailedScene"}}""" + "\n" +
                    """{"op": "scene.entities", "args": {"scene": "Nope"}}""",
            )
        }
        assertEquals(1, meanwhile.batch(project, batch, dryRun = false))
        assertEquals("saved by the editor", scene.readText())
        assertEquals("new", note.readText())
        val others = setOf(scene, note, removed).map { it.relativeTo(root).path }.toSet()
        val after = snapshot(project)
        assertEquals(before.keys + others - removed.relativeTo(root).path, after.keys)
        (before.keys - others).forEach { assertTrue(before.getValue(it).contentEquals(after.getValue(it)), it) }
    }

    @Test
    fun Batch_ThatSucceeds_SavesItsChangesBesideThoseOfOtherPrograms() {
        val project = showcase()
        val root = File(project).parentFile
        val material = """{"name":"Moved","schema":"pbr-metallic-roughness","params":{},"version":2}"""
        fun asset(path: String) = File(root, "Assets/$path").apply { parentFile.mkdirs(); writeText(material) }
        val moved = asset("From/moved.skmat")
        val deleted = asset("deleted.skmat")
        assertEquals(0, runner.run("project.validate", project, JsonObject(emptyMap()), dryRun = false))
        val sidecar = File(root, "Assets/From/moved.skmat.meta").apply { if (!exists()) writeText("{}") }.readText()
        val note = File(root, "note.txt")
        val batch = File(dir, "moves.jsonl").apply {
            writeText(
                listOf(
                    createCall("SavedProbe"),
                    """{"op": "file.create", "args": {"path": "Assets/To", "directory": true}}""",
                    """{"op": "file.move", "args": {"path": "Assets/From/moved.skmat", "targetDir": "Assets/To"}}""",
                    """{"op": "file.delete", "args": {"path": "Assets/deleted.skmat"}}""",
                    """{"op": "file.delete", "args": {"path": "Assets/From"}}""",
                ).joinToString("\n"),
            )
        }
        val meanwhile = whileRunning { note.writeText("new") }
        assertEquals(0, meanwhile.batch(project, batch, dryRun = false), err.joinToString())
        assertTrue(out.last().contains("\"saved\"") && "skate-copy" !in out.last(), out.last())
        assertEquals("new", note.readText())
        assertEquals(material, File(root, "Assets/To/moved.skmat").readText())
        assertEquals(sidecar, File(root, "Assets/To/moved.skmat.meta").readText())
        assertTrue(!moved.exists() && !moved.parentFile.exists() && !deleted.exists())
        val scene = TestProjects.scenes(File(project)).single { it.name == "FeatureShowcase" }
        assertTrue(scene.children.any { it.name == "SavedProbe" })
    }

    @Test
    fun Batch_ThatChangesAFileAnotherProgramChanged_SavesNothingAndNamesIt() {
        val project = showcase()
        val scene = File(project).parentFile.walkTopDown().first { it.name == "FeatureShowcase.scene" }
        val before = snapshot(project)
        val batch = File(dir, "clash.jsonl").apply {
            writeText(createCall("Clash") + "\n" + """{"op": "scene.create", "args": {"name": "ClashScene"}}""")
        }
        val meanwhile = whileRunning { scene.writeText("saved by the editor") }
        assertEquals(1, meanwhile.batch(project, batch, dryRun = false))
        assertTrue("FeatureShowcase.scene" in err.single(), err.joinToString())
        assertTrue(out.none { "\"saved\"" in it }, out.joinToString("\n"))
        assertEquals("saved by the editor", scene.readText())
        assertEquals(before.keys, snapshot(project).keys)
    }

    @Test
    fun Op_WhoseSceneAnotherProgramChangedMeanwhile_SavesNothingAndSaysToRunItAgain() {
        val project = TestProjects.create("Meanwhile", dir)
        val scene = File(project.parentFile, "Scenes/MainScene.scene")
        val meanwhile = whileRunning { scene.writeText("saved by the editor") }
        val args = JsonObject(mapOf("scene" to JsonPrimitive("MainScene"), "name" to JsonPrimitive("Mine")))

        assertEquals(1, meanwhile.run("entity.create", project.path, args, dryRun = false))
        assertTrue("MainScene.scene: run it again" in err.single(), err.joinToString())
        assertEquals("saved by the editor", scene.readText())
    }

    private fun whileRunning(write: () -> Unit) =
        OperationRunner(out = { out += it; write() }, err = { err += it }, log = {})

    @Test
    fun Batch_ThatFailsPartwaySavesNothing() {
        val project = showcase()
        val before = snapshot(project)
        val batch = File(dir, "failing.jsonl").apply {
            writeText(createCall("FailProbe") + "\n" + """{"op": "scene.entities", "args": {"scene": "Nope"}}""" + "\n")
        }
        assertEquals(1, runner.batch(project, batch, dryRun = false))
        assertUnchanged(before, project)
    }

    @Test
    fun Batch_ThatSucceedsSaves() {
        val project = showcase()
        val batch = File(dir, "ok.jsonl").apply { writeText(createCall("SavedProbe") + "\n") }
        assertEquals(0, runner.batch(project, batch, dryRun = false))
        assertTrue(out.any { it.contains("\"saved\"") }, out.joinToString("\n"))
        val scene = TestProjects.scenes(File(project)).single { it.name == "FeatureShowcase" }
        assertTrue(scene.children.any { it.name == "SavedProbe" })
    }

    @Test
    fun Batch_ASceneRunUsesTheSeedSetBeforeIt_DryRunOrNot() {
        val project = TestProjects.create("Seeds", dir)
        val script = "Assets/Scripts/Dice.lua"
        File(project.parentFile, script).apply { parentFile.mkdirs() }
            .writeText("function onCreate(ctx) ctx.log.info('DICE ' .. ctx.random.nextInt(1000000)) end")
        headlessEditorSession(project).let { session ->
            try {
                val dice = GameObject("Dice").addComponent(Transform()).addComponent(ScriptComponent(script))
                session.scenes.first().apply { addChild(dice) }.isDirty = true
                session.save()
            } finally {
                session.close()
            }
        }
        fun seed(value: Int) = """{"op": "project.setRandomSeed", "args": {"seed": "$value"}}"""
        val run = """{"op": "scene.run", "args": {"frames": 1}}"""
        val batch = File(dir, "seeds.jsonl").apply {
            writeText(listOf(seed(1), run, seed(2), run, seed(1), run, """{"op": "logs.list"}""").joinToString("\n"))
        }
        for (dryRun in listOf(true, false)) {
            out.clear()
            assertEquals(0, runner.batch(project.path, batch, dryRun), err.joinToString())
            val rolls = Regex("DICE (\\d+)").findAll(out.single { "DICE" in it }).map { it.groupValues[1] }.toList()
            assertEquals(3, rolls.size, "$rolls")
            assertEquals(rolls[0], rolls[2], "the same seed, dryRun=$dryRun")
            assertNotEquals(rolls[0], rolls[1], "another seed, dryRun=$dryRun")
        }
    }

    @Test
    fun Batch_ASceneRunUsesTheProjectSettingsSetBeforeIt_DryRunOrNot() {
        val project = TestProjects.create("Settings", dir)
        val scene = TestProjects.scenes(project).first().name
        fun batch(name: String, vararg calls: Pair<String, String>) = File(dir, "$name.jsonl").apply {
            writeText(calls.joinToString("\n") { (op, args) -> """{"op": "$op", "args": $args}""" })
        }
        val build = batch(
            "build",
            "entity.createPrimitive" to
                """{"scene":"$scene","type":"cube","name":"Ground","halfExtents":"10,0.5,10"}""",
            "entity.createPrimitive" to
                """{"scene":"$scene","type":"sphere","name":"Ball","halfExtents":"0.5,0.5,0.5","body":"dynamic"}""",
            "entity.transform" to """{"scene":"$scene","entity":"Ball","position":"0,3,0"}""",
        )
        assertEquals(0, runner.batch(project.path, build, dryRun = false), err.joinToString())
        fun layers(row: Int) = "project.setCollisionLayers" to """{"table": {"rows": [$row]}}"""
        val run = "scene.run" to """{"frames": 120, "track": "Ball"}"""
        val runs = batch("runs", layers(-2), run, layers(-1), run, layers(-2), run)
        for (dryRun in listOf(true, false)) {
            out.clear()
            assertEquals(0, runner.batch(project.path, runs, dryRun), err.joinToString())
            val rests = out.mapNotNull { Regex(""""Ball":\[[^,]+,([^,]+),""").find(it) }
                .map { it.groupValues[1].toFloat() > 1f }
            assertEquals(listOf(false, true, false), rests, "dryRun=$dryRun")
        }
    }

    @Test
    fun Validate_IsTheSharedProjectValidation() {
        val project = showcase()
        assertTrue(TestProjects.validate(File(project)).isValid)
        assertEquals(0, runner.run("project.validate", project, JsonObject(emptyMap()), dryRun = true))
        assertTrue(out.single().let { Json.parseToJsonElement(it).jsonObject["valid"].toString() == "true" }, out.joinToString())
    }
}
