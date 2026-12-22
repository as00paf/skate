package com.pafoid.skate.architecture

import java.io.File

object EditorActionModel {
    val editor: File = File(SourceModules.repo, "src/main/kotlin/com/pafoid/skate/editor")
    val commandsDir: File = File(editor, "commands")
    val operationsDir: File = File(editor, "operations")
    val eventsDir: File = File(editor, "events")

    val exemptCommands: Map<String, String> = mapOf(
        "CompositeCommand" to "groups other commands; its parts are routed",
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
        slice("EDT-270", "CodeActionHandler", "VcsActionHandler")
    }

    val requestTypes: Map<String, String> = buildMap {
        requests("EDT-270", "VcsAction", "AbortMerge", "Commit", "CreateBranch", "DeleteBranch", "Discard",
            "Initialize", "Merge", "Pull", "Push", "Resolve", "SetRemote", "SignIn", "SignOut", "SwitchBranch")
        requests("EDT-270", "CodeEvent", "NewFile", "ShowErrors")
        requests("EDT-270", "EditorEvent", "Exit", "Minimize", "RenameScenePrompt", "ToggleMaximize")
        requests("EDT-270", "FileSystemEvent", "ReimportRequested", "RevealInProject")
        requests("EDT-270", "ProjectEvent", "SaveAsRequested")
        put("VcsSignInRequested", "EDT-270")
    }

    val consolidationTasks: Set<String> = setOf("EDT-270")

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
