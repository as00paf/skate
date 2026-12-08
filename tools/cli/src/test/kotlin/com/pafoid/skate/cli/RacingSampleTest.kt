package com.pafoid.skate.cli

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.RacingTemplate
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * TLG-57 (TLG-13b): `skate sample racing` makes a valid project that loads and runs headless, with its race script
 * and input actions. Its race script maps the drive and steer actions to the car, counts the gates only in order,
 * times three laps from the first crossing of the start line (lap, last-lap and best-lap times), puts a flipped or
 * fallen car back on the last gate, and restarts on the reset action. The car is moved by hand here;
 * `RacingTemplateTest` drives it with physics.
 */
class RacingSampleTest {

    private class FakeInput : ScriptInput {
        val actions = mutableMapOf<String, Float>()
        override fun isKeyDown(key: Int) = false
        override fun isKeyPressed(key: Int) = false
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String) = actions[name] ?: 0f
    }

    private val input = FakeInput()
    private val errors = mutableListOf<ScriptError>()
    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var scene: Scene
    private lateinit var runtime: ScriptRuntime
    private lateinit var controller: ScriptComponent

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-racing").toFile()
        project = SkateCliService(out = {}).createSample(RacingTemplate.ID, dir)
        val service = SkateCliService(out = {})
        assertTrue(service.validate(project.path).isValid, "the generated project validates")
        scene = service.loadScenes(service.loadProject(project.path)).single()
        scene.linkChildren()
        fun bind(go: GameObject) {
            go.components.forEach { it.init(go) }
            go.children.forEach { bind(it) }
        }
        scene.children.forEach { bind(it) }
        controller = scene.children.single { it.name == RacingTemplate.CONTROLLER }.getComponent<ScriptComponent>()!!
        runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) }, ScriptServices(input = input),
            sceneRoot = { scene }, onError = { errors += it },
        )
    }

    @AfterTest
    fun tearDown() {
        runtime.stop()
        dir.deleteRecursively()
    }

    private fun frame() {
        runtime.update(listOf(controller), 0.1f)
        assertTrue(errors.isEmpty(), "script errors: $errors")
    }

    private val car get() = scene.children.single { it.name == RacingTemplate.CAR }
    private val position get() = car.getComponent<Transform>()!!.translation
    private val vehicle get() = car.getComponent<VehicleComponent>()!!
    private fun hud(name: String) = scene.children.single { it.name == "Hud" }.children.single { it.name == name }.getComponent<UITextComponent>()!!
    private fun banner(gate: Int) = scene.children.single { it.name == "${RacingTemplate.GATE_PREFIX}$gate" }.children
        .single { it.name.endsWith("_Banner") }.getComponent<RenderComponent>()!!.material!!.baseColor

    /** Drives the car across gate [gate]'s line by hand: one frame just before it, one just past it. */
    private fun through(gate: Int) {
        val g = RacingTemplate.GATES[gate]
        val (dx, dz) = g.direction
        position.set(g.x - dx, 0.6f, g.z - dz)
        frame()
        position.set(g.x + dx, 0.6f, g.z + dz)
        frame()
    }

    private fun lap() {
        (1..3).forEach { through(it); repeat(20) { frame() } }
        through(0)
    }

    @Test
    fun Sample_IsAValidProject_WithItsScriptAndActions_AndRunsHeadless() {
        assertEquals(RacingTemplate.SCENE_NAME, scene.name)
        val root = project.parentFile
        val script = File(root, "Assets/Scripts/${RacingTemplate.SCRIPT_FILE}")
        assertEquals(RacingTemplate::class.java.getResource(RacingTemplate.SCRIPT_RESOURCE)!!.readText(), script.readText())
        assertTrue(File(root, "Assets/strings.properties").readText().contains("racing.finished="))
        val actions = ProjectActionSet.fromJson(File(root, ProjectActionSet.DEFAULT_PATH).readText()).actions.map { it.id }
        assertEquals(listOf(RacingTemplate.DRIVE_ACTION, RacingTemplate.STEER_ACTION, RacingTemplate.HANDBRAKE_ACTION, RacingTemplate.RESET_ACTION), actions)
        assertTrue(project.readText().contains(ProjectActionSet.DEFAULT_PATH), "the project loads its actions")
        SkateCliService(out = {}).run(project.path, null, 2, 0.016f)
    }

    @Test
    fun RaceScript_MapsDriveSteerAndHandBrake_BackBrakesWhileRollingThenReverses() {
        input.actions[RacingTemplate.DRIVE_ACTION] = 1f
        input.actions[RacingTemplate.STEER_ACTION] = -0.5f
        frame()
        assertEquals(1f, vehicle.throttle)
        assertEquals(0f, vehicle.brake)
        assertEquals(-0.5f, vehicle.steering)
        assertEquals(0f, vehicle.handBrake)
        input.actions[RacingTemplate.HANDBRAKE_ACTION] = 1f
        frame()
        assertEquals(1f, vehicle.handBrake, "the hand brake action pulls the hand brake")
        input.actions[RacingTemplate.HANDBRAKE_ACTION] = 0f
        input.actions[RacingTemplate.DRIVE_ACTION] = -1f
        frame()
        assertEquals(-1f, vehicle.throttle, "at rest, back reverses")
        assertEquals(0f, vehicle.brake)
    }

    @Test
    fun RaceScript_TimesThreeLapsThroughTheGatesInOrder_KeepsTheBest_AndResetRestarts() {
        val start = Vector3f(position)
        frame()
        assertEquals("racing.ready", hud("HintText").key, "waits for the start line")
        assertEquals(listOf("0", "3"), hud("LapText").args)
        repeat(10) { frame() }
        assertEquals(listOf("0:00.0"), hud("TimeText").args, "no clock before the start line")
        assertEquals(YELLOW, banner(0), "the start gate is the one to drive through")

        through(0)
        assertEquals("racing.next", hud("HintText").key)
        assertEquals(listOf("1", "3"), hud("LapText").args)
        assertEquals(YELLOW, banner(1))
        assertNotEquals(YELLOW, banner(0))

        // Skipping gate 1: gates 2 and 3 do not count, and the start line does not end the lap.
        through(2); through(3); through(0)
        assertEquals(listOf("1", "3"), hud("LapText").args, "a skipped gate means no lap")
        assertEquals(listOf("-"), hud("LastLapText").args)

        repeat(20) { frame() }
        lap()
        assertEquals(listOf("2", "3"), hud("LapText").args)
        val first = hud("LastLapText").args.single()
        assertNotEquals("-", first)
        assertEquals(first, hud("BestText").args.single(), "the first lap is the best")

        lap()
        lap()
        assertEquals("racing.finished", hud("HintText").key)
        val total = hud("TimeText").args.single()
        assertEquals(listOf(total, hud("BestText").args.single()), hud("HintText").args)
        repeat(10) { frame() }
        assertEquals(total, hud("TimeText").args.single(), "the clock stopped at the finish")
        assertEquals(1f, vehicle.brake, "the car is held after the finish")
        val best = hud("BestText").args.single()

        input.actions[RacingTemplate.RESET_ACTION] = 1f
        frame()
        assertTrue(position.distance(start) < 1e-3f, "reset puts the car back at the start: $position")
        frame()
        input.actions[RacingTemplate.RESET_ACTION] = 0f
        frame()
        assertEquals("racing.ready", hud("HintText").key)
        assertEquals(listOf("0", "3"), hud("LapText").args)
        assertEquals(listOf("0:00.0"), hud("TimeText").args)
        assertEquals(best, hud("BestText").args.single(), "the best lap stays")
    }

    @Test
    fun RaceScript_PutsAFlippedOrFallenCarBackOnTheLastGate() {
        val start = Vector3f(position)
        frame()
        // Fallen before the start: back at the start.
        position.set(0f, -6f, 0f)
        frame()
        assertTrue(position.distance(start) < 1e-3f, "a fall before the start puts the car back at the start: $position")

        through(0)
        through(1)
        val gate = RacingTemplate.GATES[1]
        val rotation = car.getComponent<Transform>()!!.rotation
        rotation.set(0f, 30f, 180f)
        repeat(10) { frame() }
        assertEquals(180f, rotation.z, "1 s on its roof is not yet a flip")
        repeat(6) { frame() }
        assertEquals(Vector3f(gate.x, 1.2f, gate.z), Vector3f(position), "flipped: back on gate 1")
        assertEquals(Vector3f(0f, gate.yaw, 0f), Vector3f(rotation), "upright, facing along gate 1")
        frame()
        assertEquals(listOf("1", "3"), hud("LapText").args, "the race goes on")
        assertEquals(YELLOW, banner(2), "the next gate is still gate 2")
    }

    private companion object {
        val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    }
}
