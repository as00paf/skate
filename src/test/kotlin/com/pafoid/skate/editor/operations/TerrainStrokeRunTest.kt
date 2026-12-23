package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * A `terrain.stroke` from the tools must reach what `scene.run` plays (its raycasts) in the same session and
 * in a later one that loads the saved scene and `.skterrain`. The terrain is CB-2's: 1024 m at 4 m, a flat recipe.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TerrainStrokeRunTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-terrain-stroke").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Strokes", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val sessions = ArrayList<EditorSession>()

    @AfterAll
    fun cleanup() {
        sessions.forEach { runCatching { it.close() } }
        runCatching { dir.deleteRecursively() }
    }

    /** As `skate batch .` does from the project folder: the project root is spelled `<folder>/.`. */
    private fun open(): EditorSession = headlessEditorSession(File(projectFile.parentFile, ".")).also { sessions += it }

    private fun mountainWithoutScatteredRocks() = TerrainComponent(
        sizeMetres = 1024f, sampleSpacing = 4f, heightScaleMetres = 64f, chunkQuads = 64,
        recipe = TerrainRecipe(listOf(TerrainStep.Clamp(0f, 0f))),
        biomes = mutableListOf(),
    )

    private fun raise(session: EditorSession, scene: String, x: Int): OpResult {
        val point = JsonArray(listOf(JsonPrimitive(x), JsonPrimitive(0)))
        return TerrainOps.stroke.invoke(session, JsonObject(mapOf(
            "scene" to JsonPrimitive(scene), "entity" to JsonPrimitive("Mountain"), "tool" to JsonPrimitive("raise"),
            "points" to JsonObject(mapOf("points" to JsonArray(List(3) { point }))),
            "radius" to JsonPrimitive(30), "strength" to JsonPrimitive(20), "step" to JsonPrimitive(1),
        )))
    }

    /** Plays [scene] as `scene.run` does and casts a ray down onto the copy's terrain at ([x], 0). */
    private fun groundInRun(session: EditorSession, scene: Scene, x: Float): Float {
        val snapshot = ScenePlaySnapshot.capture(scene, session.engine.serializer)
        val play = session.playEngine()
        val played = play.play(scene.name, snapshot, ScenePlayer(1f / 60f, null), 5)
        val copyTerrain = played.copy.children.first { it.name == "Mountain" }.getComponent<TerrainComponent>()!!
        val field = copyTerrain.runtime.heightField!!
        val physics = play.engine.systemManager.getSystem<PhysicsSystem>()!!
        val hit = physics.queries.raycast(Vector3f(x, 500f, 0f), Vector3f(x, -500f, 0f))
        assertNotNull(hit, "the ray hits the terrain")
        val hitY = hit!!.point.y
        assertEquals(field.heightAt(x, 0f), hitY, 0.5f, "the collider follows the played heights")
        return hitY
    }

    private fun ground(scene: Scene, x: Float) =
        scene.children.first { it.name == "Mountain" }.getComponent<TerrainComponent>()!!
            .runtime.heightField!!.heightAt(x, 0f)

    @Test
    fun Raise_IsSeenByTheRun_InTheSameSession_AndInLaterSessions() {
        val first = open()
        val scene = QueryOps.defaultScene(first)
        scene.addChild(GameObject("Mountain").addComponent(Transform()).addComponent(mountainWithoutScatteredRocks()))
        val created = raise(first, scene.name, 0)
        assertTrue(created is OpResult.Ok, "$created")
        val raised = ground(scene, 0f)
        assertTrue(raised > 30f, "the stroke raised the session's terrain: $raised")
        assertEquals(raised, groundInRun(first, scene, 0f), 0.5f, "scene.run in the same session")
        first.save()
        first.close()

        // A later session finds the asset by its GUID: it loads the saved chunks and saves its own stroke
        val second = open()
        val reopened = QueryOps.defaultScene(second)
        assertEquals(raised, groundInRun(second, reopened, 0f), 0.5f, "scene.run after reopening")
        val again = raise(second, reopened.name, 100)
        assertTrue(again is OpResult.Ok, "$again")
        val raisedAt100 = ground(reopened, 100f)
        assertTrue(raisedAt100 > 30f, "the second stroke raised the terrain: $raisedAt100")
        second.save()
        second.close()

        val third = open()
        val last = QueryOps.defaultScene(third)
        assertEquals(raised, groundInRun(third, last, 0f), 0.5f, "the first stroke is kept")
        assertEquals(raisedAt100, groundInRun(third, last, 100f), 0.5f, "the second session's stroke was saved")
    }
}
