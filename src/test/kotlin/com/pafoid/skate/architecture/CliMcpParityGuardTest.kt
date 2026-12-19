package com.pafoid.skate.architecture

import com.pafoid.skate.editor.operations.EditorOperations
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * GameEngine.md rule 15: every editor command is reachable from the CLI and MCP through an operation
 * (`editor/operations`), or is exempt with a reason, or is pending with the task that routes it. `pending` only
 * shrinks: a routed command still listed, or a listed command that no longer exists, fails too.
 */
class CliMcpParityGuardTest {
    private val editor = File("src/main/kotlin/com/pafoid/skate/editor").absoluteFile
    private val commandsDir = File(editor, "commands")
    private val operationsDir = File(editor, "operations")

    private val exempt: Map<String, String> = mapOf(
        "CompositeCommand" to "groups other commands; its parts are routed",
        "ClearLogsCommand" to "view-only: editor console",
        "CopyToClipboardCommand" to "view-only: clipboard",
        "SetRenderPassEnabledCommand" to "view-only: render graph debug view",
        "ToggleIkDebugCommand" to "view-only: debug overlay",
        "TogglePhysicsDebugCommand" to "view-only: debug overlay",
        "OpenSceneCommand" to "scene tabs: a session opens every scene of the project",
        "OpenSceneFileCommand" to "scene tabs: a session opens every scene of the project",
        "CloseSceneCommand" to "scene tabs",
        "CloseOtherScenesCommand" to "scene tabs",
        "CloseAllScenesCommand" to "scene tabs",
        "ReopenAllScenesCommand" to "scene tabs",
        "SwitchSceneCommand" to "scene tabs: operations address scenes by name",
        "KeepPlayChangesCommand" to
            "editor Play session: keeps the Properties edits made during the editor's Play; tools use component.set",
        "LoadLastProjectCommand" to "editor start-up: reopens the project remembered in the editor's own settings; tools open by path (project.open)",
    ) + listOf(
        "InitRepositoryCommand",
        "CommitChangesCommand",
        "CreateBranchCommand",
        "SwitchBranchCommand",
        "DeleteBranchCommand",
        "DiscardChangesCommand",
        "ResolveConflictCommand",
        "SetRemoteCommand",
        "FetchCommand",
        "PullCommand",
        "PushCommand",
        "MergeBranchCommand",
        "AbortMergeCommand",
    ).associateWith { "version control: git works headless, the commands drive the same git" }

    /** Not routed yet: the slice task that adds the operation. */
    private val pending: Map<String, String> = mapOf(
        "SetSceneTestFlagCommand" to "CLI-35",
        "DuplicateSceneAsTestCommand" to "CLI-35",
    )

    /** Routed commands still built outside `editor/operations`, until the editor calls the operation: the task. */
    private val migrating: Map<String, String> = emptyMap()

    private val forbiddenImports = listOf("imgui.", "org.lwjgl.glfw", "org.lwjgl.opengl", "org.lwjgl.util.tinyfd", "javax.swing", "java.awt")

    private fun kotlinFiles(root: File) = SourceIndex.kotlinFiles(root)

    private fun code(file: File) = SourceIndex.code(file)

    private val commands: Set<String> by lazy {
        kotlinFiles(commandsDir).flatMap { f -> concreteCommands(code(f)) }.toSet()
    }

    /**
     * Commands that only group others: an operation may build one around routed parts (one undo step), and the editor
     * keeps building its own, so they never count as routed.
     */
    private val grouping = setOf("CompositeCommand")

    private val routed: Set<String> by lazy {
        val opsCode = kotlinFiles(operationsDir).joinToString("\n") { code(it) }
        constructed(opsCode, commands - grouping)
    }

    @Test
    fun EveryCommand_IsRoutedExemptOrPending() {
        val unlisted = commands - routed - exempt.keys - pending.keys
        assertEquals(emptySet<String>(), unlisted, "Commands with no CLI/MCP route: add an operation, or list them as exempt (with a reason) or pending (with a task)")
        assertEquals(emptySet<String>(), (exempt.keys + pending.keys) - commands, "Listed commands that no longer exist")
        assertEquals(emptySet<String>(), routed.intersect(pending.keys), "Routed now: remove them from pending")
        assertEquals(emptySet<String>(), routed.intersect(exempt.keys), "Routed but listed as exempt")
        assertEquals(emptySet<String>(), exempt.keys.intersect(pending.keys), "Both exempt and pending")
    }

    /**
     * Editor features with no editor command of their own (the `Code/` module compiles on a watcher), whose
     * design names the operations that give the CLI and MCP the same reach: the design note.
     */
    private val designedOperations: Map<String, String> = mapOf(
        "code.build" to "TLG-93",
        "code.status" to "TLG-93",
        "scenario.run" to "CLI-18",
    )

    @Test
    fun DesignedOperations_Exist() {
        assertEquals(emptySet<String>(), designedOperations.keys.filter { EditorOperations.find(it) == null }.toSet(), "Operations a design promises the CLI and MCP")
        assertTrue(designedOperations.values.all { Regex("""^[A-Z]{2,4}-\d+$""").matches(it) })
    }

    @Test
    fun PendingEntries_NameTheirSliceTask() {
        val task = Regex("""^[A-Z]{2,4}-\d+$""")
        assertEquals(emptyMap<String, String>(), (pending + migrating).filterValues { !task.matches(it) }, "Each entry names a tracker task")
        assertTrue(exempt.values.all { it.isNotBlank() })
    }

    @Test
    fun RoutedCommands_AreOnlyBuiltByOperations() {
        val built = kotlinFiles(editor)
            .filter { !it.startsWith(operationsDir) && !it.startsWith(commandsDir) }
            .associateWith { constructed(code(it), routed) }
        fun rel(file: File) = file.relativeTo(editor).invariantSeparatorsPath
        val outside = routed.associateWith { cmd -> built.filterValues { cmd in it }.keys.map(::rel) }
            .filterValues { it.isNotEmpty() }
        assertEquals(emptyMap<String, List<String>>(), outside.filterKeys { it !in migrating }, "Call the operation instead of building the command")
        assertEquals(emptySet<String>(), migrating.keys - outside.keys, "Stale: these are only built by operations now; remove them from migrating")
    }

    @Test
    fun Operations_ImportNoUi() {
        val violations = kotlinFiles(operationsDir).flatMap { f ->
            SourceIndex.lines(f).withIndex()
                .filter { (_, l) -> l.startsWith("import ") && forbiddenImports.any { l.removePrefix("import ").startsWith(it) } }
                .map { (i, l) -> "${f.name}:${i + 1}: $l" }
        }
        assertTrue(violations.isEmpty(), "Operations run headless; the UI picks paths and passes them in:\n" + violations.joinToString("\n"))
    }

    @Test
    fun OperationIds_AreUniqueAndAreaQualified() {
        val ids = EditorOperations.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val shape = Regex("""^[a-z]+(\.[a-z][a-zA-Z]*)+$""")
        assertEquals(emptyList<String>(), ids.filterNot(shape::matches), "ids are <area>.<name>, lower camel case")
        assertTrue(EditorOperations.all.all { op -> op.params.map { it.name }.toSet().size == op.params.size })
    }

    @Test
    fun Guard_FindsCommandsAndConstructions() {
        assertEquals(listOf("ACommand", "BCommand"), concreteCommands(
            "class ACommand(x: Int) : Command\ndata class BCommand(val y: Int) : Command\nabstract class CCommand : Command\nopen class DCommand : Command",
        ))
        val names = setOf("SaveSceneCommand", "SaveCommand", "MoveCommand", "DeleteCommand")
        val built = "execute(SaveSceneCommand(scene, projects))\nrun(MoveCommand (a))"
        assertEquals(setOf("SaveSceneCommand", "MoveCommand"), constructed(built, names))
        val factory = "val c = DeleteCommand.plan(scene, objects)\nSaveCommand.snapshot(t)"
        assertEquals(setOf("DeleteCommand"), constructed(factory, names))
        val notBuilt = "class SaveSceneCommand(\nis DeleteCommand ->\nx.SaveCommand(1)"
        assertEquals(emptySet<String>(), constructed(notBuilt, names))
        assertTrue(commands.size > 100 && "CompositeCommand" in commands, "found ${commands.size}")
    }

    /** Companion functions that build a command whose constructor is private (DropToSurfaceCommand.plan). */
    private val factories = listOf("plan")

    private fun concreteCommands(code: String): List<String> =
        Regex("""(?m)^\s*(?:(?:data|internal|private|final)\s+)*class\s+(\w+Command)\b""").findAll(code).map { it.groupValues[1] }.toList()

    /**
     * The [commands] that [code] constructs (`Name(`, or a factory in [factories] such as `Name.plan(`; not
     * `class Name(` or `x.Name(`), in one pass over the code.
     */
    private fun constructed(code: String, commands: Set<String>): Set<String> {
        if (commands.isEmpty()) return emptySet()
        val factory = factories.joinToString("|") { Regex.escape(it) }
        val names = commands.joinToString("|") { Regex.escape(it) }
        val call = Regex("""(?<!class )(?<![\w.])($names)\s*(?:\(|\.(?:$factory)\s*\()""")
        return call.findAll(code).map { it.groupValues[1] }.toSet()
    }
}
