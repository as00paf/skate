package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.operations.PlayOps
import com.pafoid.skate.editor.ui.windows.scene.ComponentCategory
import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.eclipse.jgit.api.Git
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiKitTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun AiKit_WritesEveryFileAndRecordsTheirHashes() {
        val written = AiKit.write(dir, "Demo", TetrisTemplate.ID)
        val rendered = AiKit.render("Demo", TetrisTemplate.ID)
        assertEquals(rendered.keys, written.map { it.relativeTo(dir).invariantSeparatorsPath }.toSet())
        val manifest = Json.parseToJsonElement(File(dir, AiKit.MANIFEST).readText()).jsonObject
        assertEquals(BuildConfig.ENGINE_VERSION, manifest.getValue("engineVersion").jsonPrimitive.content)
        val files = manifest.getValue("files").jsonObject
        assertEquals(rendered.keys, files.keys)
        assertEquals(AiKit.sha256(rendered.getValue("AGENTS.md")), files.getValue("AGENTS.md").jsonPrimitive.content)
        assertTrue(File(dir, ".claude/skills/skate-physics/references/operations.md").readText().contains("`physics.editJoint`"))
        assertEquals("@AGENTS.md\n", File(dir, "CLAUDE.md").readText())
        assertEquals(rendered.getValue("AGENTS.md"), File(dir, "AGENTS.md").readText())
        assertTrue(File(dir, "AGENTS.md").readText().startsWith("# Demo"), "the project root gets the rendered hub")
    }

    @Test
    fun AiKitReferences_TerrainComponent_ListsEveryBuiltInLayerSurface() {
        val text = AiKitReferences.components(listOf(ComponentCategory.RENDERING.id))
        val line = text.lines().single { it.startsWith("`layers[].surface` values:") }
        SurfaceTypes.BUILT_IN.forEach { assertTrue("`\"${it.id}\"`" in line, "missing surface ${it.id}") }
        assertTrue("sand, grass, rock, snow, then grass" in line, line)
        assertTrue(text.indexOf(line) > text.indexOf("### `TerrainComponent`"), "the values follow the terrain table")
    }

    @Test
    fun AiKit_KeepsExistingFilesAndLeavesThemOutOfTheManifest() {
        File(dir, "AGENTS.md").writeText("mine")
        val written = AiKit.write(dir, "Demo", EmptyTemplate.ID)
        assertEquals("mine", File(dir, "AGENTS.md").readText())
        assertFalse(written.any { it.name == "AGENTS.md" })
        assertFalse("\"AGENTS.md\"" in File(dir, AiKit.MANIFEST).readText())
    }

    @Test
    fun AiKit_AddsMissingGitIgnoreEntriesOnce() {
        File(dir, ".gitignore").writeText("Builds/\n*.log")
        AiKit.addGitIgnoreEntries(File(dir, ".gitignore"))
        AiKit.addGitIgnoreEntries(File(dir, ".gitignore"))
        assertEquals("Builds/\n*.log\nCaptures/\n.skate/\n", File(dir, ".gitignore").readText())
        AiKit.addGitIgnoreEntries(File(dir, "new/.gitignore").apply { parentFile.mkdirs() })
        assertEquals("Builds/\nCaptures/\n.skate/\n", File(dir, "new/.gitignore").readText())
    }

    @Test
    fun AiKit_GitIgnore_KeepsANewProjectCleanAfterPlay() {
        // CLI-43 (CB-3): project.play exports to .skate/play/build and logs to Captures/play; git status ignores both.
        AiKit.write(dir, "Demo", TetrisTemplate.ID)
        Git.init().setDirectory(dir).call().use { git ->
            git.add().addFilepattern(".").call()
            git.commit().setMessage("new project").setAuthor("t", "t@t").setCommitter("t", "t@t").setSign(false).call()
            File(dir, "${PlayOps.PLAY_BUILD_DIR}/game.bin").apply { parentFile.mkdirs() }.writeText("pack")
            File(dir, "Captures/play/Main/log.txt").apply { parentFile.mkdirs() }.writeText("log")
            val status = git.status().call()
            assertTrue(status.isClean, "untracked: ${status.untracked}")
        }
    }

    @Test
    fun AiKit_RendersProjectNameAndRejectsUnknownPlaceholders() {
        val text = AiKit.expand("{{projectName}} from {{template}}", mapOf("projectName" to "Demo", "template" to "tetris"))
        assertEquals("Demo from tetris", text)
        assertFailsWith<IllegalArgumentException> { AiKit.expand("{{nope}}", emptyMap()) }
        assertFailsWith<IllegalStateException> { AiKit.expand("{{ops:nope}}", emptyMap()) }
    }

    @Test
    fun AiKit_OperationTablesListAreasAndSingleOperations() {
        val text = AiKit.expand("{{ops:fracture,entity.createUi}}", emptyMap())
        assertTrue("## fracture" in text && "### `fracture.create` (edit)" in text && "### `entity.createUi` (edit)" in text)
        assertFalse("`entity.delete`" in text)
    }

    @Test
    fun AiKit_AgentFrontmatterMapsCapabilitiesPerTool() {
        val agent = AiKitManifest.agents.first { it.name == "skate-playtester" }
        val claude = AiKit.agentFile(AiTool.CLAUDE_CODE, agent, "body\n")
        val copilot = AiKit.agentFile(AiTool.COPILOT, agent, "body\n")
        val query = EditorOperations.all.first { it.kind == OpKind.QUERY }
        val edit = EditorOperations.all.first { it.kind == OpKind.EDIT }
        val claudeTools = AiKit.frontmatter(claude).getValue("tools")
        assertTrue("Read" in claudeTools && "Bash" in claudeTools && "mcp__skate__${query.toolName}" in claudeTools)
        assertFalse("Edit" in claudeTools || "mcp__skate__*" in claudeTools || "mcp__skate__${edit.toolName}," in "$claudeTools,")
        assertTrue("skills:\n  - skate-testing\n" in claude)
        val copilotTools = AiKit.frontmatter(copilot).getValue("tools")
        assertTrue("'execute'" in copilotTools && "'skate/${query.toolName}'" in copilotTools && "'edit'" !in copilotTools)
        assertEquals(agent.description, AiKit.frontmatter(copilot)["description"])
    }

    @Test
    fun AiKit_UseForSentenceFeedsTheSkillTable() {
        assertEquals("Scenes and prefabs", AiKitReferences.useFor("What it is. Use for scenes and prefabs. Not for x (skate-y)."))
    }
}
