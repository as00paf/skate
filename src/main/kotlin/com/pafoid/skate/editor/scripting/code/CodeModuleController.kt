package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EventListeners
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.ui.actions.CodeControls
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import java.io.File

class CodeModuleController(private val session: EditorSession) : CodeControls, EditorService {
    private val engine = session.engine
    private val eventSystem = engine.eventSystem
    private val listeners = EventListeners(eventSystem)

    val service = CodeModuleService(
        CodeModuleEditor(
            scenes = { session.scenes },
            onState = { eventSystem.publish(CodeEvent.StateChanged(it)) },
            dropOldSteps = { session.undoRedo.dropStepsOfReplacedCode(session.scenes) },
            log = { message, isError ->
                engine.logger.logEditor(message, if (isError) LogLevel.ERROR else LogLevel.INFO)
            },
        ),
        hostFactory = { dir, onError -> projectModuleHost(dir, engine.serializer, engine.logger, onError) },
    )

    override fun start() {
        listeners.listen<ProjectEvent.Opened> { event ->
            service.open(event.project.getProjectFile().absoluteFile.parentFile)
        }
        listeners.listen<ProjectEvent.Closing> { service.close() }
        listeners.listen<EngineAction.SetRuntimePlaying> { event ->
            if (event.playing) service.startPlay(engine) else service.stopPlay()
        }
        EditorViews.code = this
    }

    override fun close() {
        listeners.close()
        if (EditorViews.code === this) EditorViews.code = CodeControls.None
    }

    fun update() = service.update()

    @Suppress("TooGenericExceptionCaught")
    override fun newFile(directory: File, kind: CodeFileKind, input: String) {
        try {
            create(directory, kind, input)
        } catch (e: Exception) {
            engine.logger.logError("Cannot create the code file '$input'", e, source = "editor")
        }
    }

    private fun create(requested: File, kind: CodeFileKind, input: String) {
        val projectDir = session.projects.getProjectDirectory() ?: return
        val codeDir = File(projectDir, CODE_DIR)
        val directory = requested.takeIf { CodeTemplates.isCodeFile(it, projectDir) } ?: codeDir
        when (val plan = CodeTemplates.plan(codeDir, directory, kind, input)) {
            is CodeTemplates.Plan.Refused ->
                eventSystem.publish(EditorError("error.new_code.title", input, plan.reasonKey))
            is CodeTemplates.Plan.Write -> {
                val written = plan.files.all { (file, text) ->
                    ScriptOps.save.runInEditor(session, ScriptOps.Save(Ref.live(file), text)) is OpResult.Ok
                }
                if (!written) return
                EditorViews.scripts.open(plan.files.last().first)
                service.requestCompile()
            }
        }
    }
}

internal fun projectModuleHost(
    dir: File,
    serializer: Serializer,
    logger: LoggerService,
    onError: (ScriptError) -> Unit,
    ledger: HookLedger = HookLedger.process,
) = ProjectModuleHost(
    dir, serializer, onError, ledger = ledger, scriptLog = { level, message -> logger.logEditor(message, level) },
)
