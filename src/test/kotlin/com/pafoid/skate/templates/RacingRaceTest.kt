package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RacingRaceTest {
    private val dir = createTempDirectory("skate-racing-race").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "RacingRace")
            put("folder", dir.path)
            put("template", RacingTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private class Race {
        var hint: UITextComponent? = null
        var result = emptyList<Pair<String, String>>()
        val places = mutableListOf<String>()
    }

    @Test
    fun `a fast player overtakes three cars and wins`() {
        val race = race(cars = 3, skill = 1f)
        assertEquals("racing.won", race.hint?.key, "$race")
        assertEquals("@racing.car.you", race.result.first().first)
        assertEquals("4", race.places.first(), "the player starts last: ${race.places}")
    }

    @Test
    fun `a slow player loses, and every car is listed with its time`() {
        val race = race(cars = 5, skill = 0.2f)
        assertEquals("racing.lost", race.hint?.key)
        assertEquals(listOf("6", "6"), race.hint?.args)
        assertEquals(6, race.result.map { it.first }.toSet().size, "${race.result}")
        assertEquals(race.result.map { it.second }.sorted(), race.result.map { it.second })
        assertTrue(race.result.none { it.second == "-" }, "${race.result}")
    }

    private fun race(cars: Int, skill: Float): Race {
        val race = Race()
        val host = session.playEngine()
        val scene = session.scene(RacingTemplate.SCENE_NAME)
        val input = (0 until cars - 2).map { """{"frame": ${10 + 6 * it}, "action": "ui.down", "tap": true}""" } +
            """{"frame": 40, "action": "ui.confirm", "tap": true}"""
        val snapshot = ScenePlaySnapshot.capture(scene, session.engine.serializer)
        val played = host.play(scene.name, snapshot) { world ->
            val player = ScenePlayer(1f / FPS, InputTimeline.parse(input.joinToString("\n")))
            player.play(world, MOST_SECONDS * FPS) { frame ->
                if (frame > 0) host.engine.sceneManager.currentScene?.let { watch(it, race, skill) }
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
        println("$cars cars, skill $skill: places ${race.places}, ${race.hint?.key} ${race.hint?.args}, ${race.result}")
        return race
    }

    private fun watch(scene: Scene, race: Race, skill: Float) {
        val car = scene.named(RacingTemplate.CAR)
        val rival = scene.named(RacingRival.BLUE.car).requireComponent<VehicleDriverComponent>()
        val hint = scene.named("HintText").requireComponent<UITextComponent>()
        val over = hint.key == "racing.won" || hint.key == "racing.lost"
        if (rival.driving && car.components.none { it is VehicleDriverComponent }) {
            car.addComponent(VehicleDriverComponent(RacingTemplate.RACING_LINE, skill))
        }
        if (over) car.requireComponent<VehicleDriverComponent>().driving = false
        race.hint = hint
        if (scene.named("PlacePanel").shown()) {
            val place = scene.named("PlaceText").requireComponent<UITextComponent>().args.first()
            if (race.places.lastOrNull() != place) race.places += place
        }
        race.result = (1..6).map { "Result_$it" }.filter { scene.named(it).shown() }.map {
            scene.named("${it}_Name").requireComponent<UITextComponent>().args[1] to
                scene.named("${it}_Time").requireComponent<UITextComponent>().args.first()
        }
    }

    private fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

    private fun GameObject.shown() = requireComponent<UIElementComponent>().visible

    private companion object {
        const val FPS = 60
        const val MOST_SECONDS = 260
    }
}
