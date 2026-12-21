package com.pafoid.skate.architecture

import java.io.File

object EditorActionModel {
    val editor: File = File(SourceModules.repo, "src/main/kotlin/com/pafoid/skate/editor")
    val commandsDir: File = File(editor, "commands")
    val operationsDir: File = File(editor, "operations")
    val eventsDir: File = File(editor, "events")

    val exemptCommands: Map<String, String> = mapOf(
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
        "LoadLastProjectCommand" to "editor start-up: reopens the project remembered in the editor's own settings; " +
            "tools open by path (project.open)",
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

    val pendingCommands: Map<String, String> = emptyMap()

    val migratingCommands: Map<String, String> = emptyMap()

    val actionHandlers: Map<String, String> = buildMap {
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

    val requestTypes: Map<String, String> = buildMap {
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
        requests("EDT-265", "CodeEvent", "Rebuild")
        requests("EDT-270", "CodeEvent", "NewFile", "ShowErrors")
        requests("EDT-266", "EditorEvent", "Exit", "Minimize", "OpenSearch", "RenameScenePrompt", "ToggleMaximize")
        requests("EDT-266", "FileSystemEvent", "RevealInProject")
        requests("EDT-270", "FileSystemEvent", "ReimportRequested")
        requests("EDT-268", "AssetStoreEvent", "ImportRequested")
        requests("EDT-269", "ProjectEvent", "CloseProjectRequested", "CreateFileRequested", "CreateProjectRequested",
            "DeleteFileRequested", "ExportRequested", "InstallAndroidRequested", "LaunchProjectRequested",
            "LoadLastProjectRequested", "MoveFileRequested", "OpenProjectFileRequested", "OpenProjectRequested",
            "RenameFileRequested", "SaveAsRequested", "SaveRequested", "SetAndroidSettingsRequested",
            "SetCollisionLayersRequested", "SetDefaultSceneRequested", "SetFullscreenRequested",
            "SetGameLanguageRequested", "SetGraphicsBackendRequested", "SetGraphicsQualityRequested", "SetLodRequested",
            "SetMsaaSamplesRequested", "SetNetConfigRequested", "SetOnlineSettingsRequested",
            "SetPauseMenuEntryShownRequested", "SetPauseMenuOptionShownRequested", "SetPhysicsRateRequested",
            "SetPhysicsSolverIterationsRequested", "SetProjectIconRequested", "SetProjectMetadataRequested",
            "SetProjectPhysicsBackendRequested", "SetProjectSplashRequested", "SetProjectTargetFpsRequested",
            "SetRandomSeedRequested", "SetShadowQualityRequested", "SetSteamSettingsRequested",
            "SetTextureQualityRequested", "SetVsyncRequested", "UpdateAiFilesRequested")
        put("VcsSignInRequested", "EDT-270")
    }

    val consolidationTasks: Set<String> = setOf("EDT-265", "EDT-266", "EDT-267", "EDT-268", "EDT-269", "EDT-270")

    private fun MutableMap<String, String>.slice(task: String, vararg names: String) = names.forEach { put(it, task) }

    private fun MutableMap<String, String>.requests(task: String, base: String, vararg types: String) =
        types.forEach { put("$base.$it", task) }

    fun isNotificationName(name: String): Boolean {
        val stem = name.removeSuffix("Event")
        return !stem.endsWith("Requested") && (stem.endsWith("ed") || stem.endsWith("ing") ||
            stem.endsWith("Error") || stem.endsWith("Result"))
    }

    val commands: Set<String> by lazy {
        SourceIndex.kotlinFiles(commandsDir).flatMap { concreteCommands(SourceIndex.code(it)) }.toSet()
    }

    private val factories = listOf("plan")

    private val commandClass = Regex("""(?m)^\s*(?:(?:data|internal|private|final)\s+)*class\s+(\w+Command)\b""")

    fun concreteCommands(code: String): List<String> = commandClass.findAll(code).map { it.groupValues[1] }.toList()

    fun constructed(code: String, commands: Set<String>): Set<String> {
        if (commands.isEmpty()) return emptySet()
        val factory = factories.joinToString("|") { Regex.escape(it) }
        val names = commands.joinToString("|") { Regex.escape(it) }
        val call = Regex("""(?<!class )(?<![\w.])($names)\s*(?:\(|\.(?:$factory)\s*\()""")
        return call.findAll(code).map { it.groupValues[1] }.toSet()
    }
}
