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
    private val editor = File("src/main/kotlin/com/pafoid/skate/editor")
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
        "EditBindingsCommand" to "EDT-175",
        "EditProjectActionsCommand" to "EDT-175",
        "SetCollisionLayersCommand" to "EDT-175",
        "SetDeadZonesCommand" to "EDT-175",
        "SetDefaultSceneCommand" to "EDT-175",
        "SetGameLanguageCommand" to "EDT-175",
        "SetGraphicsBackendCommand" to "EDT-175",
        "SetNetConfigCommand" to "EDT-175",
        "SetPauseMenuEntryShownCommand" to "EDT-175",
        "SetPhysicsRateCommand" to "EDT-175",
        "SetPhysicsSolverIterationsCommand" to "EDT-175",
        "SetProjectGraphicsQualityCommand" to "EDT-175",
        "SetProjectIconCommand" to "EDT-175",
        "SetProjectLodCommand" to "EDT-175",
        "SetProjectMsaaSamplesCommand" to "EDT-175",
        "SetProjectPhysicsBackendCommand" to "EDT-175",
        "SetProjectShadowQualityCommand" to "EDT-175",
        "SetProjectSplashCommand" to "EDT-175",
        "SetProjectTargetFpsCommand" to "EDT-175",
        "SetProjectTextureQualityCommand" to "EDT-175",
        "SetRandomSeedCommand" to "EDT-175",
        "SetRumbleProfilesCommand" to "EDT-175",
        "SetSteamSettingsCommand" to "EDT-175",
        "CloseProjectCommand" to "EDT-176",
        "CreateFileCommand" to "EDT-176",
        "CreateProjectCommand" to "EDT-176",
        "DeleteFileCommand" to "EDT-176",
        "LoadLastProjectCommand" to "EDT-176",
        "MoveFileCommand" to "EDT-176",
        "OpenProjectFileCommand" to "EDT-176",
        "RenameFileCommand" to "EDT-176",
        "CreateGameObjectCommand" to "EDT-177",
        "CreateLightCommand" to "EDT-177",
        "CreatePrimitiveCommand" to "EDT-177",
        "CreateSceneCommand" to "EDT-177",
        "CreateUiCommand" to "EDT-177",
        "DeleteGameObjectCommand" to "EDT-177",
        "DeleteSceneCommand" to "EDT-177",
        "DuplicateGameObjectCommand" to "EDT-177",
        "LockToggleCommand" to "EDT-177",
        "RenameGameObjectCommand" to "EDT-177",
        "RenameSceneCommand" to "EDT-177",
        "ReparentGameObjectCommand" to "EDT-177",
        "SaveSceneAsCommand" to "EDT-177",
        "SetGameObjectEnabledCommand" to "EDT-177",
        "TransformCommand" to "EDT-177",
        "UiRectCommand" to "EDT-177",
        "VisibilityToggleCommand" to "EDT-177",
        "AddComponentCommand" to "EDT-178",
        "ApplyPrefabOverridesCommand" to "EDT-178",
        "EditComponentFieldsCommand" to "EDT-178",
        "RemoveComponentCommand" to "EDT-178",
        "RenameComponentCommand" to "EDT-178",
        "ResetComponentCommand" to "EDT-178",
        "RevertPrefabOverrideCommand" to "EDT-178",
        "SetComponentEnabledCommand" to "EDT-178",
        "SetComponentFieldCommand" to "EDT-178",
        "SpawnPrefabCommand" to "EDT-178",
        "ApplyTextureCommand" to "EDT-179",
        "AssignMaterialCommand" to "EDT-179",
        "EditMaterialCommand" to "EDT-179",
        "EditWaterWavesCommand" to "EDT-179",
        "EnvironmentPropertyCommand" to "EDT-179",
        "EnvironmentToggleCommand" to "EDT-179",
        "RaiseFarPlaneCommand" to "EDT-179",
        "SaveMaterialAssetCommand" to "EDT-179",
        "SaveMaterialFileCommand" to "EDT-179",
        "SetPostProcessDefaultsCommand" to "EDT-179",
        "SetRenderModelCommand" to "EDT-179",
        "SetScenePostProcessCommand" to "EDT-179",
        "ApplyTerrainPresetCommand" to "EDT-180",
        "ClearTrailsCommand" to "EDT-180",
        "CreateTerrainAssetCommand" to "EDT-180",
        "RerollTerrainCommand" to "EDT-180",
        "SetTerrainStampsCommand" to "EDT-180",
        "TerrainStrokeCommand" to "EDT-180",
        "UsePaintedBiomesCommand" to "EDT-180",
        "AddAudioComponentCommand" to "EDT-181",
        "ApplyAnimationCommand" to "EDT-181",
        "ClipEditCommand" to "EDT-181",
        "ControllerEditCommand" to "EDT-181",
        "CreateAnimationClipCommand" to "EDT-181",
        "CreateControllerCommand" to "EDT-181",
        "CreateIkTargetCommand" to "EDT-181",
        "EditAudioBusesCommand" to "EDT-181",
        "EditAudioComponentCommand" to "EDT-181",
        "EditJointCommand" to "EDT-181",
        "EditReverbZoneCommand" to "EDT-181",
        "EditScriptPropertiesCommand" to "EDT-181",
        "SaveAnimationClipCommand" to "EDT-181",
        "SaveControllerCommand" to "EDT-181",
        "SaveScriptCommand" to "EDT-181",
        "SetAnimatorControllerCommand" to "EDT-181",
        "SetAnimatorLodCommand" to "EDT-181",
        "SetAnimatorMaskCommand" to "EDT-181",
        "SetAnimatorRootMotionCommand" to "EDT-181",
        "SetScriptPathCommand" to "EDT-181",
        "AddCityCommand" to "EDT-182",
        "CopyEngineAssetCommand" to "EDT-182",
        "ImportStoreAssetCommand" to "EDT-182",
        "ReplaceWithEngineVersionCommand" to "EDT-182",
        "SaveConfigFileCommand" to "EDT-182",
        "SaveFontImportSettingsCommand" to "EDT-182",
        "SaveModelImportSettingsCommand" to "EDT-182",
        "SaveSoundImportSettingsCommand" to "EDT-182",
        "SaveTextureImportSettingsCommand" to "EDT-182",
        "CreateFractureDataCommand" to "EDT-183",
        "GenerateFractureCommand" to "EDT-183",
    )

    /** Routed commands still built outside `editor/operations`, until the editor calls the operation: the task. */
    private val migrating: Map<String, String> = mapOf(
        "SaveSceneCommand" to "EDT-177",
        "SaveProjectCommand" to "EDT-176",
    )

    private val forbiddenImports = listOf("imgui.", "org.lwjgl.glfw", "org.lwjgl.opengl", "org.lwjgl.util.tinyfd", "javax.swing", "java.awt")

    private fun kotlinFiles(root: File) = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun code(file: File) = scanKotlinSource(file.readText()).code

    private val commands: Set<String> by lazy {
        kotlinFiles(commandsDir).flatMap { f -> concreteCommands(code(f)) }.toSet()
    }

    private val routed: Set<String> by lazy {
        val opsCode = kotlinFiles(operationsDir).joinToString("\n") { code(it) }
        commands.filter { constructs(opsCode, it) }.toSet()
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

    @Test
    fun PendingEntries_NameTheirSliceTask() {
        val task = Regex("""^[A-Z]{2,4}-\d+$""")
        assertEquals(emptyMap<String, String>(), (pending + migrating).filterValues { !task.matches(it) }, "Each entry names a tracker task")
        assertTrue(exempt.values.all { it.isNotBlank() })
    }

    @Test
    fun RoutedCommands_AreOnlyBuiltByOperations() {
        val sites = kotlinFiles(editor)
            .filter { !it.startsWith(operationsDir) && !it.startsWith(commandsDir) }
            .associateWith { code(it) }
        val outside = routed.associateWith { cmd -> sites.filterValues { constructs(it, cmd) }.keys.map { it.relativeTo(editor).invariantSeparatorsPath } }
            .filterValues { it.isNotEmpty() }
        assertEquals(emptyMap<String, List<String>>(), outside.filterKeys { it !in migrating }, "Call the operation instead of building the command")
        assertEquals(emptySet<String>(), migrating.keys - outside.keys, "Stale: these are only built by operations now; remove them from migrating")
    }

    @Test
    fun Operations_ImportNoUi() {
        val violations = kotlinFiles(operationsDir).flatMap { f ->
            f.readLines().withIndex()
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
        assertTrue(constructs("execute(SaveSceneCommand(scene, projects))", "SaveSceneCommand"))
        assertTrue(!constructs("class SaveSceneCommand(\n", "SaveSceneCommand"))
        assertTrue(!constructs("is SaveSceneCommand ->", "SaveSceneCommand"))
        assertTrue(commands.size > 100 && "CompositeCommand" in commands, "found ${commands.size}")
    }

    private fun concreteCommands(code: String): List<String> =
        Regex("""(?m)^\s*(?:(?:data|internal|private|final)\s+)*class\s+(\w+Command)\b""").findAll(code).map { it.groupValues[1] }.toList()

    private fun constructs(code: String, command: String): Boolean =
        Regex("""(?<!class )(?<![\w.])$command\s*\(""").containsMatchIn(code)
}
