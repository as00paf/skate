package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.commands.objects.AddComponentCommand
import com.pafoid.skate.editor.commands.objects.RemoveComponentCommand
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.editor.commands.scene.DeleteGameObjectCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CodeReloadUndoTest {

    @TempDir
    lateinit var project: File

    private val scene = Scene("S")
    private val wheel = GameObject("Wheel")
    private val lamp = GameObject("Lamp")
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val logs = mutableListOf<String>()
    private val compiles = ArrayDeque<Runnable>()

    private val service = CodeModuleService(
        CodeModuleEditor(
            scenes = { listOf(scene) },
            dropOldSteps = { undo.dropStepsOfReplacedCode(listOf(scene)) },
            log = { message, _ -> logs += message },
        ),
        hostFactory = { dir, onError -> ProjectModuleHost(dir, Serializer(), onError, ledger = HookLedger()) },
        compileExecutor = compiles::add,
        watch = false,
    )

    @BeforeEach
    fun setUp() {
        writeSpinner("1f")
        wheel.attachComponent(MissingComponent(SPINNER, JsonObject(mapOf("speed" to JsonPrimitive(3f)))))
        scene.addChild(wheel)
        scene.addChild(lamp)
        service.open(project)
    }

    @AfterEach
    fun tearDown() = service.close()

    private fun writeSpinner(defaultSpeed: String) {
        val code = File(project, "Code")
        val plan = CodeTemplates.plan(code, code, CodeFileKind.COMPONENT, "Spinner")
        if (plan is CodeTemplates.Plan.Write) {
            plan.files.forEach { (file, text) -> file.apply { parentFile.mkdirs() }.writeText(text) }
        }
        val file = File(code, "Spinner.kt")
        file.writeText(file.readText().replace("var speed: Float = 1f", "var speed: Float = $defaultSpeed"))
    }

    private fun finishCompile() {
        while (compiles.isNotEmpty()) compiles.removeFirst().run()
        service.update()
        assertEquals(CodeState.Status.READY, service.state.status, "$logs")
    }

    private fun rename(gameObject: GameObject, name: String) =
        undo.executeCommand(RenameGameObjectCommand(gameObject, name, gameObject.name))

    private fun spinner(): Component = wheel.components.single { it.javaClass.name == SPINNER }

    @Test
    fun CodeReload_EditsMadeWhileTheCodeCompiles_CanBeUndone() {
        rename(wheel, "Front wheel")
        undo.executeCommand(AddComponentCommand(wheel, { PointLightComponent() }, mockk(relaxed = true)))

        assertFalse(service.isSettled)
        compiles.removeFirst().run()
        assertFalse(service.isSettled, "compiled, not loaded yet")
        finishCompile()
        assertTrue(service.isSettled)
        spinner()
        assertEquals(2, undo.getUndoCount())
        assertTrue(undo.undo())
        assertFalse(wheel.components.any { it is PointLightComponent })
        assertTrue(undo.undo())

        assertEquals("Wheel", wheel.name)
        assertFalse(logs.any { "undo step" in it }, "$logs")
        undo.redo()
        assertEquals("Front wheel", wheel.name)
    }

    @Test
    fun CodeReload_DropsTheStepsOnReplacedComponents_AndTheOlderOnes() {
        finishCompile()
        rename(lamp, "Old lamp")
        val speed = spinner().javaClass.getDeclaredField("speed")
        undo.executeCommand(SetComponentFieldCommand(spinner(), speed, 7f))
        rename(lamp, "New lamp")

        writeSpinner("2f")
        service.requestCompile()
        finishCompile()

        assertEquals(1, undo.getUndoCount())
        assertTrue(logs.any { it.startsWith("2 undo step") }, "$logs")
        undo.undo()
        assertEquals("Old lamp", lamp.name)
        assertEquals(7f, spinner().javaClass.getMethod("getSpeed").invoke(spinner()))
    }

    @Test
    fun CodeReload_DropsARemovedPlaceholder() {
        undo.executeCommand(RemoveComponentCommand(wheel.components.filterIsInstance<MissingComponent>().single()))
        rename(lamp, "New lamp")

        finishCompile()

        assertEquals(listOf("New lamp"), undo.getUndoHistory().map { it.getTargetName() })
    }

    @Test
    fun CodeReload_DropsOnlyDeletedObjectsThatHoldProjectComponents() {
        val objects = mockk<GameObjectManager>(relaxed = true)
        every { objects.removeGameObject(any()) } answers { scene.removeChild(firstArg()) }
        undo.executeCommand(DeleteGameObjectCommand(wheel, scene, objects))
        undo.executeCommand(DeleteGameObjectCommand(lamp, scene, objects))

        finishCompile()

        assertEquals(listOf("Lamp"), undo.getUndoHistory().map { it.getTargetName() })
    }

    private companion object {
        const val SPINNER = "game.Spinner"
    }
}
