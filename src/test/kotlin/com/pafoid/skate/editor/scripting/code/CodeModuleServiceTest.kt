package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.imgui.components.ModuleComponents
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor

/** The editor's module service over a real compile of the New Code file templates. */
class CodeModuleServiceTest {

    @TempDir
    lateinit var project: File

    private val ledger = HookLedger()
    private val states = mutableListOf<CodeState>()
    private val logs = mutableListOf<Pair<String, Boolean>>()
    private var swaps = 0
    private val scenes = mutableListOf<Scene>()

    private val service = CodeModuleService(
        CodeModuleEditor(
            scenes = { scenes },
            onState = { states += it },
            dropOldSteps = { 0.also { swaps++ } },
            log = { message, isError -> logs += message to isError },
        ),
        hostFactory = { dir, onError -> ProjectModuleHost(dir, Serializer(), onError, ledger = ledger) },
        compileExecutor = Executor { it.run() },
        watch = false,
    )

    @AfterEach
    fun tearDown() = service.close()

    private val code get() = File(project, "Code")

    private fun create(kind: CodeFileKind, name: String) {
        val plan = CodeTemplates.plan(code, code, kind, name) as CodeTemplates.Plan.Write
        plan.files.forEach { (file, text) -> file.apply { parentFile.mkdirs(); writeText(text) } }
    }

    private fun sceneWithSavedSpinner(speed: Float): GameObject {
        val scene = Scene("S")
        val go = GameObject("Wheel")
        scene.addChild(go)
        go.attachComponent(MissingComponent("game.Spinner", JsonObject(mapOf("speed" to JsonPrimitive(speed)))))
        scenes += scene
        return go
    }

    private fun spinnerOf(go: GameObject): Component = go.components.single { it.javaClass.name == "game.Spinner" }

    private fun Component.speed(): Any? = javaClass.getMethod("getSpeed").invoke(this)

    @Test
    fun Templates_CompileAndLoad_RestoringSavedComponents() {
        create(CodeFileKind.COMPONENT, "Spinner")
        create(CodeFileKind.SYSTEM, "SpinnerSystem")
        val go = sceneWithSavedSpinner(3f)

        service.open(project)
        service.update()

        assertEquals(CodeState(CodeState.Status.READY, emptyList(), "game.Game"), service.state, "$logs")
        val spinner = spinnerOf(go)
        assertEquals(3f, spinner.speed())
        assertEquals(1, swaps)
        assertTrue(ModuleComponents.isModule(spinner.javaClass))
        assertTrue(logs.any { !it.second && it.first.contains("1 component(s) now use the new code") }, "$logs")
        assertEquals(states.last(), service.state)
    }

    @Test
    fun CompileError_KeepsTheModuleAndListsTheFileAndLine_ThenAFixClearsIt() {
        create(CodeFileKind.COMPONENT, "Spinner")
        val go = sceneWithSavedSpinner(3f)
        service.open(project)
        service.update()
        val before = spinnerOf(go)

        val file = File(code, "Spinner.kt")
        file.writeText(file.readText().replace("var speed: Float = 1f", "var speed: Float = \"fast\""))
        service.requestCompile()
        service.update()

        assertEquals(CodeState.Status.FAILED, service.state.status)
        assertEquals("game.Game", service.state.entry)
        val row = CodeErrorRow.of(service.state.errors).first()
        assertEquals(File("Code/Spinner.kt"), row.file)
        assertEquals(12, row.line, "$row")
        assertTrue(logs.any { it.second && it.first.startsWith("Code/Spinner.kt:12") }, "$logs")
        assertTrue(before === spinnerOf(go))

        file.writeText(file.readText().replace("\"fast\"", "2f"))
        service.requestCompile()
        service.update()

        assertEquals(CodeState.Status.READY, service.state.status)
        assertEquals(emptyList<Any>(), service.state.errors)
        assertNotSame(before.javaClass, spinnerOf(go).javaClass)
        assertEquals(3f, spinnerOf(go).speed())
    }

    @Test
    fun ThrowingSystemInPlay_AddsItsErrorToTheList() {
        create(CodeFileKind.SYSTEM, "SpinnerSystem")
        val file = File(code, "SpinnerSystem.kt")
        file.writeText(file.readText().replace("    override fun update(dt: Float) {\n", "    override fun update(dt: Float) {\n        error(\"boom\")\n"))
        service.open(project)
        service.update()
        val engine = Engine()

        service.startPlay(engine)
        engine.systemManager.update(1f / 60f)
        service.update()
        service.stopPlay()

        assertEquals(CodeState.Status.READY, service.state.status)
        val error = service.state.errors.single()
        assertEquals("Code/SpinnerSystem.kt", error.path)
        assertTrue(error.message.contains("boom"), error.message)
        assertEquals(CodeStatusText("lbl.status_bar.code.errors", 1, error = true), CodeStatusText.of(service.state))
    }

    @Test
    fun Close_ReleasesTheModuleAndResetsTheState() {
        create(CodeFileKind.COMPONENT, "Spinner")
        service.open(project)
        service.update()

        service.close()

        assertEquals(CodeState.NONE, service.state)
        assertEquals(emptyList<String>(), ledger.entries("${project.name}/Code"))
    }
}
