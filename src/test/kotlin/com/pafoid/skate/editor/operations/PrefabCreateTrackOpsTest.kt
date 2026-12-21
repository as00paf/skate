package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * `prefab.create` writes a prefab `ctx.scene.spawn` loads, and `scene.run` tracks entities that are not in the start
 * scene: spawned during the run, or in a scene a script loads mid-run (CB-3, CLI-41).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PrefabCreateTrackOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-prefab-track").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    private val projectDir: File by lazy {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Tracks")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        // Before any run: the session's play engine opens the project's scenes from disk on first use.
        ok(SceneOps.create, "name" to "Level")
        session.scene("Level").addChild(GameObject("Player").addComponent(Transform(Vector3f(5f, 0f, 0f))))
        assertTrue(call(SaveOps.saveScene, "scene" to "Level") is OpResult.Ok)
        assertTrue(call(SaveOps.saveProject) is OpResult.Ok)
        session.projectFile.parentFile
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, vararg args: Pair<String, Any>): OpResult =
        op.invoke(session, JsonObject(args.associate { (k, v) -> k to json(v) }))

    private fun json(value: Any): JsonElement = when (value) {
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }

    private fun ok(op: Operation<*>, vararg args: Pair<String, Any>): JsonObject {
        val result = call(op, *args)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun startScene() = session.scenes.first { it.name != "Level" }

    private fun script(name: String, source: String): GameObject {
        val path = "Assets/Scripts/$name.lua"
        File(projectDir, path).apply { parentFile.mkdirs() }.writeText(source)
        return GameObject(name).addComponent(Transform()).addComponent(ScriptComponent(path))
    }

    private fun tracked(result: JsonObject, path: String): List<Float> =
        result["tracked"]!!.jsonObject[path]!!.jsonArray.map { it.jsonPrimitive.float }

    @Test
    fun PrefabCreate_WritesAPrefabThatCtxSceneSpawnLoads_AndTheRunTracksTheSpawnedEntity() {
        projectDir
        val scene = startScene()
        val ball = GameObject("Snowball").addComponent(Transform(Vector3f(0f, 3f, 0f)))
            .also { it.addChild(GameObject("Trail").addComponent(Transform())) }
        scene.addChild(ball)
        val created = try {
            ok(PrefabOps.create, "scene" to scene.name, "entity" to "Snowball", "path" to "Assets/Prefabs/Snowball")
        } finally {
            scene.removeChild(ball)
        }
        assertEquals("Assets/Prefabs/Snowball.prefab", created["path"]!!.jsonPrimitive.content)
        assertEquals("Snowball", created["id"]!!.jsonPrimitive.content)
        val file = File(projectDir, "Assets/Prefabs/Snowball.prefab")
        assertTrue(file.isFile, "a .prefab, not a .prefab.scene")
        assertEquals("Snowball", PrefabStore(session.engine.serializer).load(file).id)

        val spawner = script("Spawner", "function onCreate(ctx) ctx.scene.spawn('Assets/Prefabs/Snowball.prefab') end")
        scene.addChild(spawner)
        try {
            val run = ok(QueryOps.sceneRun, "frames" to 3, "track" to "Snowball, Snowball/Trail")
            assertEquals(3f, tracked(run, "Snowball")[1], 1e-3f, "the spawned prefab keeps its template's position")
            assertEquals(3f, tracked(run, "Snowball/Trail")[1], 1e-3f, "with its child")
        } finally {
            scene.removeChild(spawner)
        }
    }

    @Test
    fun PrefabCreate_RefusesPathsOutsideAssets_TakenFilesAndIds_AndTheScene() {
        projectDir
        val scene = startScene()
        val crate = GameObject("Crate").addComponent(Transform())
        scene.addChild(crate)
        val cratePath = "Assets/Prefabs/Crate.prefab"
        fun create(path: String, vararg more: Pair<String, Any>) =
            call(PrefabOps.create, "scene" to scene.name, "entity" to "Crate", "path" to path, *more)
        try {
            assertTrue(create(cratePath) is OpResult.Ok)
            val outside = create("Prefabs/Crate.prefab")
            assertTrue(outside is OpResult.Failed && "Assets" in outside.message, "$outside")
            val taken = create(cratePath)
            assertTrue(taken is OpResult.Failed && "overwrite" in taken.message, "$taken")
            assertTrue(create(cratePath, "overwrite" to true) is OpResult.Ok)
            val sameId = create("Assets/Other/Box.prefab", "id" to "Crate")
            assertTrue(sameId is OpResult.Failed && cratePath in sameId.message, "$sameId")
            val whole = call(PrefabOps.create, "scene" to scene.name, "entity" to "", "path" to "Assets/S.prefab")
            assertTrue(whole is OpResult.Failed, "$whole")
            val saveAs = call(SceneOps.saveAs, "scene" to scene.name, "path" to "Assets/Prefabs/X.prefab")
            assertTrue(saveAs is OpResult.Failed && "prefab.create" in saveAs.message, "$saveAs")
        } finally {
            scene.removeChild(crate)
        }
        assertTrue(EditorOperations.find("prefab.create") != null, "registered, so the CLI and MCP get it")
    }

    @Test
    fun SceneRun_TracksAnEntityOfASceneLoadedMidRun_AndStillRefusesAPathNoSceneHeld() {
        projectDir
        val start = startScene()
        val loader = script("Loader", "function onUpdate(ctx, dt) ctx.scene.load('Level') end")
        start.addChild(loader)
        try {
            val run = ok(QueryOps.sceneRun, "scene" to start.name, "frames" to 4, "track" to "Player")
            val current = session.playEngine().engine.sceneManager.currentScene?.name
            assertEquals("Level", current, "the script loaded Level")
            assertEquals(listOf(5f, 0f, 0f), tracked(run, "Player"), "tracked in the scene loaded during the run")

            val nobody = call(QueryOps.sceneRun, "scene" to start.name, "frames" to 2, "track" to "Player, Nobody")
            val message = (nobody as? OpResult.Failed)?.message.orEmpty()
            assertTrue("Nobody" in message && "Player" !in message, "only the path no scene held: $nobody")
        } finally {
            start.removeChild(loader)
        }
    }
}
