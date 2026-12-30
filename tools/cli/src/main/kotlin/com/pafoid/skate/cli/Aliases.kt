package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.ExportOps
import com.pafoid.skate.editor.operations.ImportCacheOps
import com.pafoid.skate.editor.operations.OnlineOps
import com.pafoid.skate.editor.operations.ProjectAiFilesOps
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateRegistry
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

data class OperationCall(val op: String, val project: String?, val args: JsonObject)

fun CliCommand.operationCall(): OperationCall? = when (this) {
    is CliCommand.Create -> OperationCall(ProjectLifecycleOps.create.id, null, createArgs(name, File(directory), settings))
    is CliCommand.Sample -> {
        val projectName = TemplateRegistry.sampleNames.getValue(name)
        OperationCall(ProjectLifecycleOps.create.id, null, createArgs(projectName, File(dir), NewProjectSettings(template = name, copyEngineDefaults = false)))
    }
    is CliCommand.Validate -> OperationCall(QueryOps.validate.id, project, JsonObject(emptyMap()))
    is CliCommand.Pack -> OperationCall(QueryOps.pack.id, project, buildJsonObject { if (stats) put("stats", true) })
    is CliCommand.Export -> OperationCall(ExportOps.export.id, project, buildJsonObject {
        put("outputDir", File(output).absolutePath)
        put("target", (target ?: ExportTarget.PACK_ONLY).name)
        androidSdk?.let { put("androidSdk", File(it).absolutePath) }
        if (bundle) put("androidFormat", AndroidFormat.AAB.name)
    })
    is CliCommand.Run -> OperationCall(QueryOps.sceneRun.id, project, buildJsonObject {
        scene?.let { put("scene", it) }
        put("frames", frames)
        put("dt", dt)
        input?.let { put("input", it) }
        track?.let { put("track", it) }
        clients?.let { put("clients", it) }
        latencyMs?.let { put("latencyMs", it) }
        loss?.let { put("loss", it) }
    })
    is CliCommand.Test -> OperationCall(ScenarioOps.run.id, project, buildJsonObject {
        if (scenarios.isNotEmpty()) put("scenarios", scenarios.joinToString(","))
        if (windowed) put("windowed", true)
        if (updateBaselines) put("updateBaselines", true)
    })
    is CliCommand.AiUpdate -> OperationCall(ProjectAiFilesOps.update.id, project, buildJsonObject { if (force) put("force", true) })
    is CliCommand.OnlineSyncBoards -> OperationCall(OnlineOps.syncBoards.id, project, JsonObject(emptyMap()))
    is CliCommand.OnlineClearBoard -> OperationCall(OnlineOps.clearBoard.id, project, buildJsonObject {
        put("board", board)
        if (confirm) put("confirm", true)
    })
    is CliCommand.CacheStats -> OperationCall(ImportCacheOps.stats.id, project, JsonObject(emptyMap()))
    is CliCommand.CacheClear -> OperationCall(ImportCacheOps.clear.id, project, JsonObject(emptyMap()))
    CliCommand.Help, is CliCommand.CommandHelp, CliCommand.Version,
    is CliCommand.Ops, is CliCommand.Op, is CliCommand.Batch -> null
}

fun createArgs(name: String, folder: File, settings: NewProjectSettings): JsonObject = buildJsonObject {
    put("name", name)
    put("folder", folder.absolutePath)
    put("template", settings.template)
    put("targetFps", settings.targetFps)
    put("physicsBackend", settings.physicsBackend.name)
    put("graphicsBackend", settings.graphicsBackend.name)
    put("copyEngineDefaults", settings.copyEngineDefaults)
    put("includeAiFiles", settings.includeAiFiles)
    put("versionControl", settings.versionControl)
    settings.splashImage?.let { put("splashImage", it.path) }
}
