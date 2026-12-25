package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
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

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PrefabCreateTrackOpsTest {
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
        is JsonElement -> value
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
        result.getValue("tracked").jsonObject.getValue(path).jsonArray.map { it.jsonPrimitive.float }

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
        assertEquals("Assets/Prefabs/Snowball.prefab", created.getValue("path").jsonPrimitive.content)
        assertEquals("Snowball", created.getValue("id").jsonPrimitive.content)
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
    fun PrefabSpawn_PlacesLinkedInstancesOfTheProjectsPrefab_BeforeABuiltInOfTheSameName() {
        projectDir
        val scene = startScene()
        val source = GameObject("Bench").addComponent(Transform(Vector3f(0f, 0.5f, 0f)))
        scene.addChild(source)
        val before = scene.children.toList()
        fun placed() = scene.children.filter { it !in before }
        fun positions() = placed().map { it.requireComponent<Transform>().translation.x }
        try {
            val first = ok(PrefabOps.create, "scene" to scene.name, "entity" to "Bench")
            assertEquals("Assets/Prefabs/Bench.prefab", first.getValue("path").jsonPrimitive.content)
            val second = ok(PrefabOps.create, "scene" to scene.name, "entity" to "Bench")
            assertEquals("Assets/Prefabs/Bench 2.prefab", second.getValue("path").jsonPrimitive.content)
            assertTrue(source.getComponent<PrefabInstance>() == null)

            val at = { x: Int -> JsonObject(mapOf("x" to x, "y" to 0, "z" to 0).mapValues { JsonPrimitive(it.value) }) }
            ok(PrefabOps.spawn, "scene" to scene.name, "prefab" to "Bench", "position" to at(3))
            ok(PrefabOps.spawn, "scene" to scene.name, "prefab" to "Assets/Prefabs/Bench.prefab", "position" to at(6))
            assertEquals(placed(), session.engine.sceneManager.prefabInstancesOf("Bench"))
            assertEquals(listOf(3f, 6f), positions())

            repeat(2) { session.undo() }
            assertEquals(before, scene.children.toList())
            repeat(2) { session.redo() }
            assertEquals(placed(), session.engine.sceneManager.prefabInstancesOf("Bench"))
            assertEquals(listOf(3f, 6f), positions())

            ok(PrefabOps.spawn, "scene" to scene.name, "prefab" to "bench")
            assertTrue(placed().last().getComponent<PrefabInstance>() == null, "the built-in bench")
        } finally {
            (placed() + source).forEach(scene::removeChild)
        }
    }

    @Test
    fun PrefabSpawn_RefusesAFileThatInstancesCouldNotFollow() {
        projectDir
        val scene = startScene().name
        val source = GameObject("Lamp?").addComponent(Transform())
        startScene().addChild(source)
        try {
            val created = ok(PrefabOps.create, "scene" to scene, "entity" to "Lamp?")
            val path = created.getValue("path").jsonPrimitive.content
            assertEquals("Assets/Prefabs/Lamp_.prefab", path)
            val file = File(projectDir, path)
            file.copyTo(File(projectDir, "Assets/A/Copy.prefab"))
            file.copyTo(File(projectDir, "Outside.prefab"))
            val broken = File(projectDir, "Assets/A/Broken.prefab").apply { writeText("{}") }
            listOf(
                "Assets/A/Copy.prefab" to "Assets/Prefabs/Lamp_.prefab",
                "Outside.prefab" to "Assets/Prefabs/Lamp_.prefab",
                "Assets/A/None.prefab" to "not found",
                broken.path to "is not a prefab",
            ).forEach { (name, reason) ->
                val result = call(PrefabOps.spawn, "scene" to scene, "prefab" to name)
                assertTrue(result is OpResult.Failed && reason in result.message, "$name: $result")
            }
        } finally {
            startScene().removeChild(source)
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
