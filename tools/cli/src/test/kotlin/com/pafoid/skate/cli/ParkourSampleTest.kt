package com.pafoid.skate.cli

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.ParkourTemplate
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val R = 82

/**
 * `skate sample parkour` makes a valid project that loads and runs headless, and its course script times a
 * run: the clock starts when the runner leaves the start, stops on the goal pad (best time kept), and R or a fall puts
 * the runner back at the start. The runner is moved by hand here; `ParkourTemplateTest` checks the moves.
 */
class ParkourSampleTest {

    private val input = TemplateInput(ParkourTemplate.inputActions)
    private val errors = mutableListOf<ScriptError>()
    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var scene: Scene
    private lateinit var runtime: ScriptRuntime
    private lateinit var controller: ScriptComponent

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-parkour").toFile()
        project = TestProjects.sample(ParkourTemplate.ID, dir)
        assertTrue(TestProjects.validate(project).isValid, "the generated project validates")
        scene = TestProjects.scenes(project).single()
        controller = scene.children.single { it.name == ParkourTemplate.CONTROLLER }.getComponent<ScriptComponent>()!!
        runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) }, ScriptServices(input = input.script),
            sceneRoot = { scene }, onError = { errors += it },
        )
    }

    @AfterTest
    fun tearDown() {
        runtime.stop()
        dir.deleteRecursively()
    }

    private fun frame(press: Int? = null, button: Int? = null) {
        input.keys.clear()
        input.buttons.clear()
        press?.let { input.keys += it }
        button?.let { input.buttons += it }
        input.update()
        runtime.update(listOf(controller), 0.1f)
        assertTrue(errors.isEmpty(), "script errors: $errors")
    }

    private val runner get() = scene.children.single { it.name == ParkourTemplate.RUNNER }.getComponent<Transform>()!!.translation
    private fun hud(name: String) = scene.children.single { it.name == "Hud" }.children.single { it.name == name }.getComponent<UITextComponent>()!!

    @Test
    fun Sample_IsAValidProject_WithItsScript_AndRunsHeadless() {
        assertEquals(ParkourTemplate.SCENE_NAME, scene.name)
        val script = File(project.parentFile, "Assets/Scripts/${ParkourTemplate.SCRIPT_FILE}")
        assertEquals(ParkourTemplate::class.java.getResource(ParkourTemplate.SCRIPT_RESOURCE)!!.readText(), script.readText())
        assertTrue(File(project.parentFile, "Assets/strings.properties").readText().contains("parkour.hint.shimmy="))
        TestProjects.run(project, null, 2, 0.016f)
    }

    @Test
    fun CourseScript_TimesARunToTheGoal_KeepsTheBest_AndRAndFallsResetToTheStart() {
        val start = Vector3f(runner)
        frame()
        assertEquals("parkour.ready", hud("HintText").key, "waits at the start")
        assertEquals(listOf("0:00.0"), hud("TimeText").args)

        runner.set(0f, 0f, -5f)
        repeat(10) { frame() }
        assertEquals("parkour.hint.vault", hud("HintText").key, "the clock runs; the first obstacle's hint shows")
        runner.set(0f, 2f, ParkourTemplate.SHIMMY_WALL_Z + 2f)
        frame()
        assertEquals("parkour.hint.shimmy", hud("HintText").key)
        runner.set(0f, -1f, ParkourTemplate.POOL_NEAR_Z - 4f)
        frame()
        assertEquals("parkour.hint.pool", hud("HintText").key, "swimming in the pool is not a fall")

        runner.set(0f, 0f, ParkourTemplate.GOAL_Z)
        frame()
        assertEquals("parkour.finished", hud("HintText").key)
        val time = hud("TimeText").args.single()
        assertEquals(time, hud("BestText").args.single(), "the first finish is the best time")
        repeat(10) { frame() }
        assertEquals(time, hud("TimeText").args.single(), "the clock stopped on the goal")

        frame(press = R)
        assertTrue(runner.distance(start) < 1e-3f, "R puts the runner back at the start: $runner")
        frame()
        assertEquals("parkour.ready", hud("HintText").key)
        assertEquals(time, hud("BestText").args.single(), "the best time stays")

        runner.set(4f, -6f, -20f)
        frame()
        assertTrue(runner.distance(start) < 1e-3f, "a fall off the course puts the runner back at the start: $runner")

        runner.set(0f, 0f, -5f)
        frame()
        frame(button = GamepadConstants.BUTTON_Y)
        assertTrue(runner.distance(start) < 1e-3f, "the gamepad's Y puts the runner back at the start: $runner")
    }

    @Test
    fun CourseScript_AFallIntoAPit_PutsTheRunnerBackBeforeTheStation_TheClockRunning() {
        frame()
        runner.set(0f, 0f, -5f)
        frame()
        runner.set(0f, -3f, ParkourTemplate.BARS_Z - 3f)
        frame()
        assertEquals(ParkourTemplate.BARS_Z + 7f, runner.z, 1e-3f, "back on the floor before the monkey bars: $runner")
        assertEquals(0f, runner.x, 1e-3f)
        assertTrue(runner.y > -0.5f, "on the floor, not in the pit: $runner")
        frame()
        assertTrue(hud("TimeText").args.single() != "0:00.0", "the clock still runs")
    }
}
