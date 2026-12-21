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
    private val pending: Map<String, String> = emptyMap()

    /** Routed commands still built outside `editor/operations`, until the editor calls the operation: the task. */
    private val migrating: Map<String, String> = emptyMap()

    private val actionHandlers: Map<String, String> = buildMap {
        slice("EDT-266", "ConsoleActionHandler", "RenderGraphActionHandler")
        slice("EDT-267", "AchievementActionHandler", "AiFilesActionHandler", "AnimatorActionHandler",
            "AudioActionHandler", "CurrencyActionHandler", "EnvironmentActionHandler", "InputSettingsActionHandler",
            "JointActionHandler", "KeyBindingsActionHandler", "OceanActionHandler", "PlacementActionHandler",
            "PostProcessActionHandler", "PrefabActionHandler", "QuestActionHandler", "ScriptEditorActionHandler",
            "TransformActionHandler", "VehicleActionHandler", "WaterActionHandler", "WeaponActionHandler")
        slice("EDT-268", "AssetStoreActionHandler", "CityImportActionHandler", "EngineAssetActionHandler",
            "FractureActionHandler", "MaterialActionHandler", "TerrainActionHandler")
        slice("EDT-269", "ComponentFieldActionHandler", "PlayChangesActionHandler", "ProjectActionHandler",
            "SceneActionHandler", "ViewportActionHandler")
        slice("EDT-270", "CodeActionHandler", "EditorActionHandler", "VcsActionHandler")
    }

    private val requestTypes: Map<String, String> = buildMap {
        requests("EDT-267", "AchievementAction", "Reset", "Unlock")
        requests("EDT-267", "AnimatorAction", "CreateIkTarget", "SetController", "SetLod", "SetMask", "SetRootMotion",
            "ToggleIkDebug")
        requests("EDT-267", "AudioAction", "EditBuses", "EditComponent", "EditReverbZone")
        requests("EDT-268", "CityImportAction", "AddToScene", "Open", "Regenerate")
        requests("EDT-269", "ComponentFieldAction", "Edited", "Reset", "Set")
        requests("EDT-266", "ConsoleAction", "ClearLogs", "CopyToClipboard")
        requests("EDT-267", "CurrencyAction", "Add", "Define", "DefineShops", "Reset", "SetBalance", "Spend")
        requests("EDT-268", "EngineAssetAction", "CopyIntoProject", "ReplaceWithEngine")
        requests("EDT-267", "EnvironmentAction", "ApplyPresetRequested")
        requests("EDT-265", "EnvironmentAction", "SetAmbientIntensityRequested", "SetAmbientLightRequested",
            "SetAutoAmbientRequested", "SetAutoCalculateBoundsRequested", "SetDepthBiasRequested",
            "SetShadowDistanceRequested", "SetSlopeScaledBiasRequested", "SetStabilizeProjectionRequested",
            "SetSunColorRequested", "SetSunDirectionRequested", "SetSunIntensityRequested", "SetTimeOfDayRequested")
        requests("EDT-268", "FractureAction", "CreateFromModel", "Generate", "OpenGenerator")
        requests("EDT-267", "InputSettingsAction", "SetDeadZones", "SetRumbleProfiles")
        requests("EDT-267", "JointAction", "Edit")
        requests("EDT-267", "KeyBindingsAction", "Apply", "DeleteProfile", "EditProjectActions", "SaveProfile")
        requests("EDT-268", "MaterialAction", "CreateOverride", "Edit", "Load", "RemoveOverride", "Save", "SaveAs",
            "SetModel", "Unlink")
        requests("EDT-267", "OceanAction", "RaiseDrawDistance")
        requests("EDT-267", "PlacementAction", "AlignAlongPath", "Array", "DropToSurface")
        requests("EDT-269", "PlayChangesAction", "Keep")
        requests("EDT-266", "PlayModeAction", "Pause", "Play", "Reset", "Stop", "StopThen", "ToggleInputRecording",
            "TogglePause", "TogglePlay")
        requests("EDT-267", "PostProcessAction", "SetDefaults", "SetScene")
        requests("EDT-267", "PrefabAction", "ApplyOverrides", "OpenEditScene", "RevertAll", "RevertOverride")
        requests("EDT-267", "QuestAction", "Complete", "Define", "Fail", "Reset", "Start")
        requests("EDT-266", "RenderGraphAction", "EnableAll", "SetPassEnabled")
        requests("EDT-267", "ScriptEditorAction", "Create", "EditProperties", "Open", "Save", "Saved", "SetPath")
        requests("EDT-268", "TerrainAction", "ApplyPreset", "ClearTrails", "CreateAsset", "FlattenUnder", "Reroll",
            "SaveAsset", "SetStamps")
        requests("EDT-267", "TransformAction", "Dragged", "Edited", "UiRectEdited")
        requests("EDT-266", "UndoRedoAction", "ClearHistory", "Redo", "RedoTo", "Undo", "UndoTo")
        requests("EDT-270", "VcsAction", "AbortMerge", "Commit", "CreateBranch", "DeleteBranch", "Discard", "Fetch",
            "Initialize", "Merge", "Pull", "Push", "Resolve", "SetRemote", "SignIn", "SignOut", "SwitchBranch")
        requests("EDT-267", "VehicleAction", "ApplyPreset", "FitWheels")
        requests("EDT-269", "ViewportAction", "AddComponent", "ApplyAnimation", "CopyClipboard", "CreateCamera",
            "CreateEmpty", "CreateEmptyChild", "CreateLight", "CreatePrimitive", "CreateUi", "CutClipboard", "Delete",
            "DeleteConfirmed", "DropModel", "DropSound", "DropTexture", "Duplicate", "FocusSelected", "FrameAll",
            "GameObjectSelected", "MultiSelectionChanged", "PasteClipboard", "RemoveComponent", "RenameGameObject",
            "Reparent", "ResetCamera", "ResetTransform", "ScreenshotRequested", "SelectionCleared",
            "SetComponentEnabled", "SetGameObjectEnabled", "SetSimulationTimeScale", "SpawnPrefab", "StartRename",
            "TabSelected", "ToggleFullScreen", "ToggleGizmo", "ToggleLock", "TogglePhysicsDebug", "ToggleVisibility")
        requests("EDT-265", "ViewportAction", "RenameComponent", "TextureApplied")
        requests("EDT-267", "WaterAction", "EditWaves")
        requests("EDT-267", "WeaponAction", "Define")
        requests("EDT-266", "WindowAction", "HelpForFocused", "Hide", "HideAll", "ResetLayout", "RestoreMaximized",
            "Show", "ShowDefault", "ToggleMaximizeFocused", "ToggleToolWindow")
    }

    private val consolidationTasks = setOf("EDT-265", "EDT-266", "EDT-267", "EDT-268", "EDT-269", "EDT-270")

    private fun MutableMap<String, String>.slice(task: String, vararg names: String) = names.forEach { put(it, task) }

    private fun MutableMap<String, String>.requests(task: String, base: String, vararg types: String) =
        types.forEach { put("$base.$it", task) }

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

    private val editorCode: List<String> by lazy { kotlinFiles(editor).map(::code) }

    private val callTheOperation = "the window calls session.run(op, args) (docs/design/EDT-consolidation.md)"

    @Test
    fun ActionHandlers_AreFrozen() {
        val found = actionHandlersIn(editorCode)
        assertEquals(emptySet<String>(), found - actionHandlers.keys, "No new request handler: $callTheOperation")
        assertEquals(emptySet<String>(), actionHandlers.keys - found, "Deleted: remove them from actionHandlers")
    }

    @Test
    fun RequestTypes_AreFrozen() {
        val (bases, found) = requestTypesIn(editorCode)
        val listedBases = requestTypes.keys.map { it.substringBefore('.') }.toSet()
        assertEquals(emptySet<String>(), bases - listedBases, "No new *Action request event: $callTheOperation")
        assertEquals(emptySet<String>(), found - requestTypes.keys, "No new request type: $callTheOperation")
        assertEquals(emptySet<String>(), requestTypes.keys - found, "Deleted: remove them from requestTypes")
    }

    @Test
    fun ActionAllowlist_NamesItsSliceTasks() {
        val unknown = (actionHandlers + requestTypes).filterValues { it !in consolidationTasks }
        assertEquals(emptyMap<String, String>(), unknown, "Each entry names its slice task")
    }

    @Test
    fun Guard_FindsActionHandlersAndRequestTypes() {
        val handlers = "class FooActionHandler(b: Bus) {\n}\n" +
            "internal class BarActionHandler\nval x = FooActionHandler(b)"
        assertEquals(setOf("FooActionHandler", "BarActionHandler"), actionHandlersIn(listOf(handlers)))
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
        assertEquals(expected, requestTypesIn(listOf(events, user)))
        assertTrue(requestTypes.size > 150 && "ViewportAction.Delete" in requestTypes, "listed ${requestTypes.size}")
    }

    private val handlerClass =
        Regex("""(?m)^\s*(?:(?:data|internal|private|open|abstract|final)\s+)*class\s+(\w+ActionHandler)\b""")

    private val requestBase = Regex("""\bclass\s+(\w+Action)\b[^{]*?:\s*Event\s*\(""")

    private fun actionHandlersIn(code: List<String>): Set<String> =
        code.flatMap { c -> handlerClass.findAll(c).map { it.groupValues[1] } }.toSet()

    private fun requestTypesIn(code: List<String>): Pair<Set<String>, Set<String>> {
        val bases = code.flatMap { c -> requestBase.findAll(c).map { it.groupValues[1] } }.toSet()
        val types = bases.flatMap { base ->
            val subtype =
                Regex("""(?s)\b(?:class|object)\s+(\w+)(?:(?!\b(?:class|object|interface)\s).)*?:\s*$base\s*\(""")
            code.filter { base in it }.flatMap { c -> subtype.findAll(c).map { "$base.${it.groupValues[1]}" } }
        }.toSet()
        return bases to types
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
