package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.scripting.completion.apiIndexFromReflection
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.TerrainStep
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** The AI kit must not drift from the engine: every hand-written name resolves, every generated table is current. */
class AiKitSyncTest {
    private fun skill(name: String): AiSkill? = AiKitManifest.skills.firstOrNull { it.name == name }

    private val rendered by lazy { AiKit.render(GOLDEN_PROJECT, EmptyTemplate.ID, windows = false) }
    private val areas = EditorOperations.all.map { it.area }.toSet()

    @Test
    fun AiKit_EveryOperationAreaAndComponentGroupHasExactlyOneSkill() {
        areas.forEach { area ->
            val owners = AiKitManifest.skills.filter { area in it.areas }.map { it.name }
            assertEquals(1, owners.size, "operation area '$area' is in skills $owners")
        }
        AiKitManifest.skills.forEach { skill ->
            skill.areas.forEach { assertTrue(it in areas, "${skill.name}: no operation area '$it'") }
            skill.ops.forEach { assertTrue(EditorOperations.find(it) != null, "${skill.name}: no operation '$it'") }
        }
        AiKitReferences.catalog.map { it.category }.toSet().forEach { category ->
            val owners = AiKitManifest.skills.filter { category in it.components }.map { it.name }
            assertEquals(1, owners.size, "component group '${category.id}' is in skills $owners")
        }
    }

    @Test
    fun AiKit_HandWrittenFilesNameOnlyExistingOperationsAndScriptMembers() {
        val api = apiIndexFromReflection()
        val problems = AiKit.templateResources.flatMap { path ->
            val text = AiKit.resource(path)
            operationIds(text).filter { EditorOperations.find(it) == null }.map { "$path: no operation `$it`" } +
                CTX.findAll(text).mapNotNull { m ->
                    var type = api.type(api.roots["ctx"])
                    m.groupValues[1].split('.').filter { it.isNotEmpty() }.forEach { name ->
                        val t = type ?: return@mapNotNull null
                        val member = t.member(name) ?: return@mapNotNull "$path: `${t.name}` has no member `$name` (${m.value})"
                        type = api.type(member.type)
                    }
                    null
                }.toList()
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun AiKit_SkillsAndAgentsAreWellFormedAndSized() {
        assertTrue(rendered.values.none { "{{" in it }, "an unresolved placeholder")
        AiKitManifest.skills.forEach { skill ->
            val raw = AiKit.resource("skills/${skill.name}/SKILL.md")
            assertTrue(raw.lines()[2].startsWith("description: \""), "${skill.name}: quote the description, YAML breaks on ': '")
            val text = rendered.getValue("${skill.folder}/SKILL.md")
            val front = AiKit.frontmatter(text)
            assertEquals(skill.name, front["name"], "frontmatter name of ${skill.folder}")
            val description = front["description"].orEmpty()
            assertTrue("Use for " in description && "Not for " in description, "${skill.name}: description needs 'Use for' and 'Not for'")
            assertTrue(text.lines().size <= 200, "${skill.name}: SKILL.md has ${text.lines().size} lines (max 200)")
        }
        val hub = rendered.getValue("AGENTS.md")
        assertTrue(hub.lines().size <= 120, "AGENTS.md has ${hub.lines().size} lines (max 120)")
        AiKitManifest.agents.forEach { agent ->
            agent.skills.forEach { assertTrue(skill(it) != null, "${agent.name}: no skill '$it'") }
            val body = AiKit.resource("agents/${agent.name}.md")
            assertTrue("{{skillsToRead}}" in body && "{{agentRules}}" in body, "${agent.name}: body must name its skills and the rules")
            AiTool.entries.forEach { tool ->
                val file = rendered.getValue("${tool.agentsDir}/${agent.name}${tool.agentSuffix}")
                assertEquals(agent.name, AiKit.frontmatter(file)["name"])
                val lines = file.substringAfter("\n---\n").trim().lines().size
                assertTrue(lines <= 60, "${agent.name}: body has $lines lines (max 60)")
            }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun AiKit_ComponentsReference_ListsEveryTerrainRecipeStepTypeAndStampField_WithADescription() {
        val scenes = skill("skate-scenes") ?: fail("no skill skate-scenes")
        val text = rendered.getValue("${scenes.folder}/references/components.md")
            .substringAfter("### `TerrainComponent`").substringBefore("\n### ")
        fun rows(section: String) =
            text.substringAfter(section).lines().drop(1)
                .takeWhile { !it.startsWith("#") }.filter { it.startsWith("| `") }
        fun names(rows: List<String>) = rows.map { it.substringAfter("| `").substringBefore('`') }
        fun names(d: SerialDescriptor) = (0 until d.elementsCount).map { d.getElementName(it) }

        val steps = TerrainStep.serializer().descriptor.getElementDescriptor(1)
        val stepTypes = (0 until steps.elementsCount).map { steps.getElementDescriptor(it) }
        val expectedTypes = setOf("noise", "domainWarp", "falloff", "terrace", "curve", "clamp")
        assertEquals(expectedTypes, stepTypes.map { it.serialName }.toSet())
        stepTypes.forEach { step ->
            val heading = "##### `\"type\": \"${step.serialName}\"`"
            assertTrue(heading in text, "no recipe step section $heading")
            assertEquals(names(step), names(rows(heading)), "fields of step ${step.serialName}")
        }
        val stampRows = rows("#### Stamps (`stamps[]`)")
        assertEquals(names(TerrainStamp.serializer().descriptor), names(stampRows))
        stampRows.forEach {
            val description = it.trimEnd().removeSuffix("|").substringAfterLast('|')
            assertTrue(description.isNotBlank(), "stamp field without a description: $it")
        }
        assertTrue("| `footprint` | StampFootprint | `\"RECT\"` |" in text, "stamp enum default")
        assertTrue("`CIRCLE`" in text, "stamp enum values")
        assertEquals(names(NoiseSettings.serializer().descriptor), names(rows("#### Noise settings")))
    }

    @Test
    fun AiKit_McpConfigs_StartTheInstalledServer_ThroughCmdOnWindows() {
        val windows = AiKit.render(GOLDEN_PROJECT, EmptyTemplate.ID, windows = true)
        listOf(".mcp.json" to "mcpServers", ".vscode/mcp.json" to "servers").forEach { (path, key) ->
            fun server(files: Map<String, String>) =
                Json.parseToJsonElement(files.getValue(path)).jsonObject.getValue(key).jsonObject.getValue(AiKit.MCP_SERVER).jsonObject
            val onWindows = server(windows)
            assertEquals("cmd", onWindows.getValue("command").jsonPrimitive.content, path)
            assertEquals(listOf("/c", AiKit.MCP_COMMAND), onWindows.getValue("args").jsonArray.map { it.jsonPrimitive.content }, path)
            val elsewhere = server(rendered)
            assertEquals(AiKit.MCP_COMMAND, elsewhere.getValue("command").jsonPrimitive.content, path)
            assertTrue("args" !in elsewhere, path)
        }
        assertEquals(rendered - setOf(".mcp.json", ".vscode/mcp.json"), windows - setOf(".mcp.json", ".vscode/mcp.json"), "only the MCP configs differ")
        assertTrue(AiKit.isWindows("Windows 11") && !AiKit.isWindows("Linux") && !AiKit.isWindows("Mac OS X"))
    }

    @Test
    fun AiKit_GoldenCopyIsUpToDate() {
        val dir = File(GOLDEN_DIR)
        val expected = golden()
        val current = if (dir.isDirectory) {
            dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readText().replace("\r\n", "\n") }
        } else emptyMap()
        if (current != expected) {
            dir.deleteRecursively()
            expected.forEach { (path, text) -> File(dir, path).apply { parentFile.mkdirs() }.writeText(text) }
            val changed = (expected.keys + current.keys).filter { expected[it] != current[it] }.sorted()
            fail("$GOLDEN_DIR was stale and has been regenerated: review and commit it. Changed: $changed")
        }
    }

    @Test
    fun AiKit_EngineRepoShipsNoInstructionFileNamesUnderDocsOrResources() {
        val names = AiKit.ROOT_INSTRUCTIONS.keys.map { it.lowercase() }.toSet()
        val found = listOf("docs", "src/main/resources").map(::File).filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.name.lowercase() in names }
                .map { it.invariantSeparatorsPath }.toList()
        }
        assertTrue(found.isEmpty(), "AI tools load these as instructions for engine-repo sessions: $found")
    }

    private fun golden(): Map<String, String> =
        rendered.mapKeys { (path, _) ->
            when (path) {
                in AiKit.ROOT_INSTRUCTIONS -> "_$path"
                else -> path.split('/').joinToString("/") { if (it.startsWith(".")) "_" + it.drop(1) else it }
            }
        } +
            ("README.md" to README)

    companion object {
        const val GOLDEN_DIR = "docs/ai-kit"
        const val GOLDEN_PROJECT = "MyGame"

        private val CTX = Regex("\\bctx((?:\\.[A-Za-z_][A-Za-z0-9_]*)+)")
        private val BACKTICKED = Regex("`([a-z]+\\.[A-Za-z]+)`")
        private val SKATE_OP = Regex("\\bskate op ([a-z]+\\.[A-Za-z]+)")

        fun operationIds(text: String): Set<String> {
            val areas = EditorOperations.all.map { it.area }.toSet()
            val backticked = BACKTICKED.findAll(text).map { it.groupValues[1] }
                .filter { it.substringBefore('.') in areas || it.substringAfter('.').any(Char::isUpperCase) }
            return (backticked + SKATE_OP.findAll(text).map { it.groupValues[1] }).toSet()
        }

        private val README = """
            # Skate project AI kit (golden copy)

            <!-- Generated by AiKitSyncTest. Do not edit: edit src/main/resources/templates/ai or the AiKit registries, run
                 `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.AiKitSyncTest"` and commit what it rewrites. -->

            The AI files New Project writes, rendered for a project named `$GOLDEN_PROJECT`. A folder or file whose name
            starts with `.` in a project starts with `_` here (`_claude/skills/` is `.claude/skills/`), so the engine
            repository's own AI tools do not load the kit as their skills. For the same reason the project's `AGENTS.md`
            and `CLAUDE.md` are `_AGENTS.md` and `_CLAUDE.md` here. The kit manifest (`${AiKit.MANIFEST}`) and the
            `.gitignore` entries are not shown. The MCP configs (`_mcp.json`, `_vscode/mcp.json`) are shown as written on
            macOS and Linux (`"command": "${AiKit.MCP_COMMAND}"`); on Windows they start the server with
            `"command": "cmd", "args": ["/c", "${AiKit.MCP_COMMAND}"]`.

        """.trimIndent()
    }
}
