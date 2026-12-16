package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.ui.handlers.CodeActionHandler
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.modules.HookLedger
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor

private fun luaComponent(type: String) = """
    function register(hooks)
      hooks.component("$type", { value = 1 })
    end
""".trimIndent()

/** A project script edited in `Code/` reloads through the watcher, and its warnings reach the console. */
class CodeScriptsReloadTest {

    @TempDir
    lateinit var project: File

    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val ledger = HookLedger()
    private val service = CodeModuleService(
        scenes = { emptyList() },
        onState = {},
        onReplaced = {},
        log = { _, _ -> },
        hostFactory = { dir, onError -> CodeActionHandler.moduleHost(dir, Serializer(), logger, onError, ledger) },
        compileExecutor = Executor { it.run() },
        watch = false,
    )

    @AfterEach
    fun tearDown() = service.close()

    private val code get() = File(project, "Code")

    private fun write(name: String, text: String) = File(code, name).apply { parentFile.mkdirs(); writeText(text) }

    private fun editorWarnings() = logger.logs.filter { it.source == "editor" && it.level == LogLevel.WARN }.map { it.message }

    @Test
    fun LuaEdit_WatcherRefreshes_AndTheRefusedIdWarnsInTheConsole() {
        write("a.lua", luaComponent("Edt199Coin"))
        write("b.lua", luaComponent("Edt199Gem"))
        service.open(project)
        service.update()
        assertTrue(ScriptDataTypes.isRegistered("Edt199Coin"))
        assertTrue(editorWarnings().isEmpty(), "${editorWarnings()}")

        // Driven by hand: the real watcher polls on its own thread.
        val watcher = CodeWatcher(code, service::requestCompile, debounce = CodeChangeDebounce(0))
        watcher.poll() // baseline
        // a.lua now claims the id b.lua holds: the refresh reloads it and the refusal is a warning.
        write("a.lua", luaComponent("Edt199Gem") + "\n-- edited")
        watcher.poll() // sees the edit
        watcher.poll() // quiet: compile
        service.update()

        assertFalse(ScriptDataTypes.isRegistered("Edt199Coin"), "the edited script was reloaded")
        assertTrue(ScriptDataTypes.isRegistered("Edt199Gem"))
        val warning = editorWarnings().singleOrNull { "a.lua" in it }
        assertTrue(warning != null && "Edt199Gem" in warning, "${logger.logs.map { it.level to it.message }}")
    }

    @Test
    fun ScriptAdded_WatcherRefreshes_ScriptLoads() {
        service.open(project)
        service.update()
        val watcher = CodeWatcher(code, service::requestCompile, debounce = CodeChangeDebounce(0))
        watcher.poll()

        write("leaf.lua", luaComponent("Edt199Leaf"))
        watcher.poll()
        watcher.poll()
        service.update()

        assertTrue(ScriptDataTypes.isRegistered("Edt199Leaf"))
        assertTrue(editorWarnings().isEmpty(), "${editorWarnings()}")
    }
}
