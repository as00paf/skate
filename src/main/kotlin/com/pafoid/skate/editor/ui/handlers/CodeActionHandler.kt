package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.scripting.code.CodeModuleService
import com.pafoid.skate.editor.scripting.code.CodeTemplates
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import java.io.File

/**
 * Wires the project's game module into the editor: loads it at project open, follows Play, reloads it when `Code/`
 * changes, and creates code files from their templates (through `script.save`, the CLI's operation).
 */
class CodeActionHandler(private val session: EditorSession) {
    private val engine = session.engine
    private val eventSystem = engine.eventSystem

    val service = CodeModuleService(
        scenes = { engine.sceneManager.openScenes.toList() },
        onState = { eventSystem.publish(CodeEvent.StateChanged(it)) },
        onReplaced = { session.undoRedo.clear() },
        log = { message, isError -> engine.logger.logEditor(message, if (isError) LogLevel.ERROR else LogLevel.INFO) },
        hostFactory = { dir, onError -> moduleHost(dir, engine.serializer, engine.logger, onError) },
    )

    init {
        eventSystem.subscribe<ProjectEvent.Opened> { event ->
            service.open(event.project.getProjectFile().absoluteFile.parentFile)
        }
        eventSystem.subscribe<ProjectEvent.Closing> { service.close() }
        eventSystem.subscribe<EngineAction.SetRuntimePlaying> { event ->
            if (event.playing) service.startPlay(engine) else service.stopPlay()
        }
        eventSystem.subscribe<CodeEvent.Rebuild> { service.requestCompile() }
        eventSystem.subscribe<CodeEvent.NewFile> { event -> create(event) }
    }

    /** Once per frame on the main thread, before the windows draw. */
    fun update() = service.update()

    private fun create(event: CodeEvent.NewFile) {
        val projectDir = session.projects.getProjectDirectory() ?: return
        val codeDir = File(projectDir, CODE_DIR)
        val directory = event.directory.takeIf { CodeTemplates.isCodeFile(it, projectDir) } ?: codeDir
        when (val plan = CodeTemplates.plan(codeDir, directory, event.kind, event.input)) {
            is CodeTemplates.Plan.Refused ->
                eventSystem.publish(EditorError("error.new_code.title", event.input, plan.reasonKey))
            is CodeTemplates.Plan.Write -> {
                val written = plan.files.all { (file, text) ->
                    ScriptOps.save.runInEditor(session, ScriptOps.Save(Ref.live(file), text)) is OpResult.Ok
                }
                if (!written) return
                eventSystem.publish(ScriptEditorAction.Open(plan.files.last().first))
                eventSystem.publish(WindowAction.Show(ScriptEditorActionHandler.WINDOW))
                // The watcher would see it too; this skips its debounce.
                service.requestCompile()
            }
        }
    }

    companion object {
        /** The project's module host; its scripts' log (warnings such as a refused id) goes to the editor console. */
        fun moduleHost(
            dir: File,
            serializer: Serializer,
            logger: LoggerService,
            onError: (ScriptError) -> Unit,
            ledger: HookLedger = HookLedger.process,
        ) = ProjectModuleHost(dir, serializer, onError, ledger = ledger, scriptLog = { level, message -> logger.logEditor(message, level) })
    }
}
