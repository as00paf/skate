package com.pafoid.skate.architecture

import com.pafoid.skate.architecture.EditorActionModel.actionHandlers
import com.pafoid.skate.architecture.EditorActionModel.commands
import com.pafoid.skate.architecture.EditorActionModel.constructed
import com.pafoid.skate.architecture.EditorActionModel.exemptCommands
import com.pafoid.skate.architecture.EditorActionModel.migratingCommands
import com.pafoid.skate.architecture.EditorActionModel.pendingCommands
import com.pafoid.skate.architecture.EditorActionModel.requestTypes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EditorActionModelGuardTest {
    private class Source(val path: String, val code: String)

    private fun sources(dir: File): List<Source> = SourceIndex.kotlinFiles(dir).map {
        Source(it.relativeTo(EditorActionModel.editor).invariantSeparatorsPath, SourceIndex.code(it))
    }

    private val editorSources: List<Source> by lazy { sources(EditorActionModel.editor) }

    private val callTheOperation = "the window calls session.run(op, args) (docs/design/EDT-consolidation.md)"

    private val handlerClass =
        Regex("""(?m)^\s*(?:(?:data|internal|private|open|abstract|final)\s+)*class\s+(\w+ActionHandler)\b""")

    private fun actionHandlersIn(code: List<String>): Set<String> =
        code.flatMap { c -> handlerClass.findAll(c).map { it.groupValues[1] } }.toSet()

    @Test
    fun ActionHandlers_AreFrozen() {
        val found = actionHandlersIn(editorSources.map { it.code })
        assertEquals(emptySet<String>(), found - actionHandlers.keys, "No new request handler: $callTheOperation")
        assertEquals(emptySet<String>(), actionHandlers.keys - found, "Deleted: remove them from actionHandlers")
    }

    @Test
    fun ActionHandlers_PlantedHandlerIsFound() {
        val planted = editorSources.map { it.code } + "internal class FooActionHandler(bus: Bus) {\n}"
        assertEquals(setOf("FooActionHandler"), actionHandlersIn(planted) - actionHandlers.keys)
        val handlers = "class FooActionHandler(b: Bus) {\n}\n" +
            "internal class BarActionHandler\nval x = FooActionHandler(b)"
        assertEquals(setOf("FooActionHandler", "BarActionHandler"), actionHandlersIn(listOf(handlers)))
    }

    private val sameDeclaration = """(?:(?!\b(?:class|object|interface)\s).)*?"""

    private val actionBase = Regex("""(?s)\bclass\s+(\w+Action)\b$sameDeclaration:\s*Event\s*\(""")

    private val modifiers = """((?:(?:sealed|abstract|open|data|internal|private)\s+)*)"""

    private val eventType =
        Regex("""(?s)\b$modifiers(?:class|object)\s+(\w+)\b$sameDeclaration:\s*Event\s*\(""")

    private fun subtypes(base: String, code: List<String>): List<String> {
        val subtype = Regex("""(?s)\b(?:class|object)\s+(\w+)$sameDeclaration:\s*$base\s*\(""")
        return code.filter { base in it }.flatMap { c -> subtype.findAll(c).map { "$base.${it.groupValues[1]}" } }
    }

    private fun actionRequestsIn(code: List<String>): Pair<Set<String>, Set<String>> {
        val bases = code.flatMap { c -> actionBase.findAll(c).map { it.groupValues[1] } }.toSet()
        return bases to bases.flatMap { subtypes(it, code) }.toSet()
    }

    private fun eventRequestsIn(code: List<String>): Set<String> {
        val declared = code.flatMap { c -> eventType.findAll(c).map { it.groupValues[1] to it.groupValues[2] } }
            .filterNot { (_, name) -> name.endsWith("Action") }
        val concrete = declared.filterNot { (mods, _) -> "sealed" in mods || "abstract" in mods }.map { it.second }
        val types = concrete + declared.flatMap { (_, base) -> subtypes(base, code) }
        return types.filterNot { EditorActionModel.isNotificationName(it.substringAfterLast('.')) }.toSet()
    }

    private fun requestTypesIn(editor: List<Source>): Pair<Set<String>, Set<String>> {
        val (bases, actionTypes) = actionRequestsIn(editor.map { it.code })
        val events = editor.filter { it.path.startsWith("events/") }.map { it.code }
        return bases to actionTypes + eventRequestsIn(events)
    }

    @Test
    fun RequestTypes_AreFrozen() {
        val (bases, found) = requestTypesIn(editorSources)
        val listedBases = requestTypes.keys.map { it.substringBefore('.') }.toSet()
        assertEquals(emptySet<String>(), bases - listedBases, "No new *Action request event: $callTheOperation")
        assertEquals(emptySet<String>(), found - requestTypes.keys,
            "No new request type (an event is a notification, named in the past tense): $callTheOperation")
        assertEquals(emptySet<String>(), requestTypes.keys - found, "Deleted: remove them from requestTypes")
    }

    @Test
    fun RequestTypes_PlantedRequestIsFound() {
        val planted = listOf(
            Source("events/ProjectEvents.kt", "sealed class ProjectEvent(n: String) : Event(n) {\n" +
                "    object CompressRequested : ProjectEvent(\"\")\n" +
                "    data class Compressed(val p: P) : ProjectEvent(\"\")\n}"),
            Source("events/ZipEvent.kt", "data class ZipNow(val path: String) : Event(\"\")\n" +
                "data class Zipped(val path: String) : Event(\"\")"),
            Source("ui/Tool.kt", "data class ShrinkAction(val id: String) : Event(\"\")\n" +
                "data class ShrinkNow(val id: String) : Event(\"\")"),
        )
        val (bases, found) = requestTypesIn(editorSources + planted)
        assertEquals(setOf("ShrinkAction"), bases - requestTypes.keys.map { it.substringBefore('.') }.toSet())
        assertEquals(setOf("ProjectEvent.CompressRequested", "ZipNow"), found - requestTypes.keys,
            "a request in editor/events is found; a notification is not, nor an event outside editor/events")
    }

    @Test
    fun RequestTypes_ScannerFindsSubtypesNotHelpers() {
        val events = """
            sealed class FooAction(eventName: String) : Event(eventName) {
                data class Set(
                    val value: Int = max(1, 2),
                ) : FooAction("foo.set")
                object Reset : FooAction("foo.reset")
                class Helper(val a: Int)
            }
            data class BarAction(val id: String) : Event("bar")
            class MenuAction(val run: () -> Unit)
            fun f() = FooAction.Reset
        """.trimIndent()
        val user = "class Window {\n fun click() = bus.publish(FooAction.Set(1))\n}"
        val expected = setOf("FooAction", "BarAction") to setOf("FooAction.Set", "FooAction.Reset")
        assertEquals(expected, actionRequestsIn(listOf(events, user)))
        val mixed = "class Helper(val a: Int)\nsealed class BazEvent(n: String) : Event(n) {\n" +
            "    object Go : BazEvent(\"\")\n    object Stopped : BazEvent(\"\")\n" +
            "    object Loading : BazEvent(\"\")\n}"
        assertEquals(setOf("BazEvent.Go"), eventRequestsIn(listOf(mixed)), "a helper class before an event is no event")
    }

    @Test
    fun NotificationNames_ArePastTenseOngoingOrOutcomes() {
        val notifications = listOf("Opened", "StateChanged", "Closing", "EditorError", "PlacementResult",
            "FileSystemChangedEvent")
        assertTrue(notifications.all(EditorActionModel::isNotificationName), "$notifications")
        val requests = listOf("SaveRequested", "Exit", "ToggleMaximize", "NewFile", "ReimportRequestedEvent")
        assertTrue(requests.none(EditorActionModel::isNotificationName), "$requests")
    }

    @Test
    fun ActionAllowlist_NamesItsSliceTasks() {
        val unknown = (actionHandlers + requestTypes).filterValues { it !in EditorActionModel.consolidationTasks }
        assertEquals(emptyMap<String, String>(), unknown, "Each entry names its slice task")
    }

    private fun commandsBuiltOutsideOperations(editor: List<Source>, commands: Set<String>): Map<String, List<String>> {
        val guarded = commands - exemptCommands.keys - pendingCommands.keys
        val built = editor.filterNot { it.path.startsWith("operations/") || it.path.startsWith("commands/") }
            .associate { it.path to constructed(it.code, guarded) }
        return guarded.associateWith { cmd -> built.filterValues { cmd in it }.keys.sorted() }
            .filterValues { it.isNotEmpty() }
    }

    @Test
    fun Commands_AreOnlyBuiltByOperations() {
        val outside = commandsBuiltOutsideOperations(editorSources, commands)
        assertEquals(emptyMap<String, List<String>>(), outside.filterKeys { it !in migratingCommands },
            "Call the operation (session.run) instead of building the command")
        assertEquals(emptySet<String>(), migratingCommands.keys - outside.keys,
            "Stale: these are only built by operations now; remove them from migratingCommands")
    }

    @Test
    fun Commands_PlantedConstructionIsFound() {
        val routed = commands - exemptCommands.keys - pendingCommands.keys
        assertFalse(routed.isEmpty(), "found ${commands.size} commands")
        val cmd = routed.sorted().first()
        val exempt = exemptCommands.keys.sorted().first()
        val planted = listOf(
            Source("ui/windows/FooWindow.kt", "fun click() = history.execute($cmd(scene))\nval e = $exempt(a)"),
            Source("operations/FooOps.kt", "val op = edit { $cmd(scene) }"),
        )
        assertEquals(mapOf(cmd to listOf("ui/windows/FooWindow.kt")),
            commandsBuiltOutsideOperations(editorSources + planted, commands) - migratingCommands.keys,
            "a window building a routed command is found; an operation, or an exempt command, is not")
    }

    @Test
    fun Commands_ScannerFindsCommandsAndConstructions() {
        assertEquals(listOf("ACommand", "BCommand"), EditorActionModel.concreteCommands(
            "class ACommand(x: Int) : Command\ndata class BCommand(val y: Int) : Command\n" +
                "abstract class CCommand : Command\nopen class DCommand : Command",
        ))
        val names = setOf("SaveSceneCommand", "SaveCommand", "MoveCommand", "DeleteCommand")
        assertEquals(setOf("SaveSceneCommand", "MoveCommand"),
            constructed("execute(SaveSceneCommand(scene, projects))\nrun(MoveCommand (a))", names))
        assertEquals(setOf("DeleteCommand"),
            constructed("val c = DeleteCommand.plan(scene, objects)\nSaveCommand.snapshot(t)", names))
        val notBuilt = "class SaveSceneCommand(\nis DeleteCommand ->\nx.SaveCommand(1)"
        assertEquals(emptySet<String>(), constructed(notBuilt, names))
        assertTrue(commands.size > 100 && "CompositeCommand" in commands, "found ${commands.size}")
    }
}
