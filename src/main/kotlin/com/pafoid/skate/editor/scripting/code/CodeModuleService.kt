package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.CodeCompileResult
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost.LoadResult
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * The editor side of the project's game module:
 *
 * - [open] (project open) compiles `Code/` and starts the watcher; every change compiles again after the debounce.
 *   Compiles run on [compileExecutor], never on the UI thread (rule 10).
 * - [update] (once per frame, main thread) swaps a finished compile in with [ProjectModuleHost.apply] over [scenes].
 *   When the swap replaced module components, [onReplaced] drops the undo history: its entries hold old instances.
 * - [startPlay] and [stopPlay] follow Play: module systems run only in Play.
 * - Every change of the state or the error list goes to [onState] on the main thread.
 */
class CodeModuleService(
    private val scenes: () -> List<Scene>,
    private val onState: (CodeState) -> Unit,
    private val onReplaced: (Int) -> Unit,
    private val log: (String, isError: Boolean) -> Unit,
    private val hostFactory: (projectDir: File, onError: (ScriptError) -> Unit) -> ProjectModuleHost,
    private val compileExecutor: Executor = defaultExecutor(),
    private val watch: Boolean = true,
) {
    private class Finished(val host: ProjectModuleHost, val result: CodeCompileResult)

    private var host: ProjectModuleHost? = null
    private var watcher: CodeWatcher? = null
    private val finished = ConcurrentLinkedQueue<Finished>()
    private val runtimeErrors = ConcurrentLinkedQueue<ScriptError>()

    private val lock = Any()
    private var compiling = false
    private var compileAgain = false

    var state: CodeState = CodeState.NONE
        private set

    /** Project open: compiles `Code/` (its components restore in the open scenes) and watches it. */
    fun open(projectDir: File) {
        close()
        val next = hostFactory(projectDir) { runtimeErrors += it }
        host = next
        if (watch) watcher = CodeWatcher(File(projectDir, CODE_DIR), ::requestCompile).also { it.start() }
        requestCompile()
    }

    /** Project close: releases the module and stops watching. */
    fun close() {
        watcher?.close()
        watcher = null
        host?.close()
        host = null
        finished.clear()
        runtimeErrors.clear()
        setState(CodeState.NONE)
    }

    /** Compiles `Code/` off the UI thread; a request during a compile runs once more after it. Any thread. */
    fun requestCompile() {
        val target = host ?: return
        synchronized(lock) {
            if (compiling) {
                compileAgain = true
                return
            }
            compiling = true
        }
        compileExecutor.execute { compileLoop(target) }
    }

    private fun compileLoop(target: ProjectModuleHost) {
        while (true) {
            synchronized(lock) { compileAgain = false }
            val result = try {
                target.compile()
            } catch (e: Throwable) {
                CodeCompileResult.Failure(listOf(ScriptError(CODE_DIR, null, null, e.message ?: e.toString(), e)), 0)
            }
            finished += Finished(target, result)
            synchronized(lock) {
                if (!compileAgain) {
                    compiling = false
                    return
                }
            }
        }
    }

    /** Main thread, between frames: applies finished compiles and reports errors module code raised. */
    fun update() {
        val current = host ?: return
        if (state.status != CodeState.Status.COMPILING && isCompiling()) setState(state.copy(status = CodeState.Status.COMPILING))
        while (true) {
            val done = finished.poll() ?: break
            if (done.host !== current) continue
            apply(current, done.result)
        }
        drainRuntimeErrors()
    }

    private fun isCompiling(): Boolean = synchronized(lock) { compiling } || finished.isNotEmpty()

    private fun apply(target: ProjectModuleHost, result: CodeCompileResult) {
        runtimeErrors.clear()
        val loaded = target.apply(result, scenes())
        val errors = drain()
        errors.forEach { log(describe(it), true) }
        val next = when (loaded) {
            is LoadResult.Loaded -> {
                log("$CODE_DIR/ loaded: ${loaded.entry}", false)
                replaced(loaded.replaced)
                CodeState(CodeState.Status.READY, errors, loaded.entry)
            }
            is LoadResult.Unloaded -> {
                replaced(loaded.replaced)
                CodeState(CodeState.Status.NONE, errors)
            }
            LoadResult.Unchanged ->
                if (result is CodeCompileResult.NoCode) CodeState(CodeState.Status.NONE, errors)
                else CodeState(CodeState.Status.READY, errors, target.entry)
            is LoadResult.Failed -> CodeState(CodeState.Status.FAILED, (loaded.errors + errors).distinct(), target.entry)
        }
        setState(if (isCompiling()) next.copy(status = CodeState.Status.COMPILING) else next)
    }

    private fun replaced(count: Int) {
        if (count <= 0) return
        log("$CODE_DIR/ reloaded: $count component(s) now use the new code; the undo history was cleared", false)
        onReplaced(count)
    }

    private fun drainRuntimeErrors() {
        val errors = drain()
        if (errors.isEmpty()) return
        errors.forEach { log(describe(it), true) }
        setState(state.copy(errors = (state.errors + errors).distinct()))
    }

    private fun drain(): List<ScriptError> = generateSequence { runtimeErrors.poll() }.toList()

    fun startPlay(engine: Engine) {
        host?.startPlay(engine)
        drainRuntimeErrors()
    }

    fun stopPlay() {
        host?.stopPlay()
    }

    private fun setState(next: CodeState) {
        if (next == state) return
        state = next
        onState(next)
    }

    companion object {
        /** `Code/Spinner.kt:12:5`: the path, then the line and column when known. */
        fun location(error: ScriptError): String = buildString {
            append(error.path)
            error.line?.let { append(':').append(it) }
            error.column?.let { if (error.line != null) append(':').append(it) }
        }

        fun describe(error: ScriptError): String = "${location(error)}: ${error.message}"

        private fun defaultExecutor(): Executor =
            Executors.newSingleThreadExecutor { r -> Thread(r, "skate-code-compile").apply { isDaemon = true } }
    }
}
