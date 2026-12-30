package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlacementOpsTest {
    private val dir = createTempDirectory("skate-placement-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val main = "FeatureShowcase"

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data as? JsonObject ?: JsonObject(emptyMap())
    }

    private fun failure(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun entity(path: String): GameObject = session.entity(session.scene(main), path)

    private fun exists(path: String) = runCatching { entity(path) }.isSuccess

    private fun at(path: String): Vector3f = Vector3f(entity(path).requireComponent<Transform>().translation)

    private fun assertNear(expected: Vector3f, actual: Vector3f, what: String) =
        assertTrue(expected.distance(actual) < 1e-3f, "$what: expected $expected, was $actual")

    private fun create(name: String, position: String) =
        ok(EntityOps.create, """{"scene":"$main","name":"$name","position":"$position"}""")

    private fun names(result: JsonObject, key: String) = (result[key] as JsonArray).map { it.jsonPrimitive.content }

    @Test
    fun Array_MakesCopiesOneStepApart_AndUndoRemovesThem() {
        create("Post", "10,0,10")
        val args = """{"scene":"$main","entity":"Post","count":3,"offset":"2,0,0","rotation":"0,15,0"}"""
        assertEquals(listOf("Post (1)", "Post (2)", "Post (3)"), names(ok(PlacementOps.array, args), "copies"))
        assertNear(Vector3f(16f, 0f, 10f), at("Post (3)"), "third copy")
        assertEquals(45f, entity("Post (3)").requireComponent<Transform>().rotation.y, 1e-3f)

        assertTrue(session.undo())
        assertFalse(exists("Post (1)"))
        assertFalse(exists("Post (3)"))
        assertTrue(exists("Post"))
    }

    @Test
    fun Array_TakesSeveralObjectsAndRejectsABadCount() {
        create("RailA", "0,0,20")
        create("RailB", "0,0,22")
        ok(PlacementOps.array, """{"scene":"$main","entity":["RailA","RailB"],"count":1}""")
        assertNear(Vector3f(1f, 0f, 20f), at("RailA (1)"), "default step is 1,0,0")
        assertTrue(exists("RailB (1)"))
        assertTrue(failure(PlacementOps.array, """{"scene":"$main","entity":"RailA","count":0}""").contains("count"))
        assertTrue(failure(PlacementOps.array, """{"scene":"$main","entity":"Nope","count":2}""").isNotBlank())
    }

    @Test
    fun Drop_LandsOnABoxCollider_ReportsMisses_AndUndoes() {
        ok(EntityOps.createPrimitive, """{"scene":"$main","type":"CUBE","name":"DropFloor","halfExtents":"2,0.5,2"}""")
        ok(EntityOps.transform, """{"scene":"$main","entity":"DropFloor","position":"100,0,100"}""")
        create("Crate", "100,5,100")
        create("Lost", "-500,5,-500")

        val result = ok(PlacementOps.dropToSurface, """{"scene":"$main","entity":"Crate,Lost"}""")
        assertEquals(1, result.getValue("moved").jsonPrimitive.int)
        assertEquals(listOf("Lost"), names(result, "missed"))
        assertNear(Vector3f(100f, 0.5f, 100f), at("Crate"), "the crate rests on the floor's top")
        assertNear(Vector3f(-500f, 5f, -500f), at("Lost"), "nothing under it: left where it was")

        assertTrue(session.undo())
        assertNear(Vector3f(100f, 5f, 100f), at("Crate"), "undo")
    }

    @Test
    fun Drop_LandsOnASculptedTerrain_AndUndoes() {
        val terrain = TerrainComponent(
            sizeMetres = 32f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe(), streaming = TerrainStreaming.OFF,
        )
        val ground = GameObject("DropGround").addComponent(Transform(Vector3f(3000f, 2f, 3000f))).addComponent(terrain)
        session.scene(main).addChild(ground)
        val stroke = """"tool":"RAISE","points":[[0,0]],"radius":6,"strength":1,"step":1"""
        ok(TerrainOps.stroke, """{"scene":"$main","entity":"DropGround",$stroke}""")
        val hill = terrain.runtime.heightField.orFail().heightAt(0f, 0f)
        assertTrue(hill > 0.1f, "the stroke raised the ground: $hill")
        create("Rover", "3000,50,3000")

        ok(PlacementOps.dropToSurface, """{"scene":"$main","entity":"Rover"}""")
        assertNear(Vector3f(3000f, 2f + hill, 3000f), at("Rover"), "on the raised ground")
        terrain.runtime.clear()
        ok(PlacementOps.dropToSurface, """{"scene":"$main","entity":"Rover"}""")
        assertNear(Vector3f(3000f, 2f + hill, 3000f), at("Rover"), "from the saved asset")

        assertTrue(session.undo())
        assertNear(Vector3f(3000f, 50f, 3000f), at("Rover"), "undo")
    }

    @Test
    fun Align_SpreadsAlongThePoints_FacingAlong_AndUndoes() {
        create("ConeA", "0,3,0")
        create("ConeB", "0,3,0")
        create("ConeC", "0,3,0")
        val args = """{"scene":"$main","entity":"ConeA,ConeB,ConeC","points":"0,0,50;10,0,50","faceAlong":true}"""
        val result = ok(PlacementOps.alignAlongPath, args)
        assertEquals(3, result.getValue("moved").jsonPrimitive.int)
        assertNear(Vector3f(0f, 0f, 50f), at("ConeA"), "first point")
        assertNear(Vector3f(5f, 0f, 50f), at("ConeB"), "middle")
        assertNear(Vector3f(10f, 0f, 50f), at("ConeC"), "last point")
        assertEquals(90f, entity("ConeB").requireComponent<Transform>().rotation.y, 1e-3f)

        assertTrue(session.undo())
        assertNear(Vector3f(0f, 3f, 0f), at("ConeC"), "undo")
        val onePoint = """{"scene":"$main","entity":"ConeA","points":"0,0,0"}"""
        assertTrue(failure(PlacementOps.alignAlongPath, onePoint).contains("2 points"))
        ok(PlacementOps.alignAlongPath, """{"scene":"$main","entity":["ConeA","ConeB"],"points":[[0,0,60],[0,0,70]]}""")
        assertNear(Vector3f(0f, 0f, 70f), at("ConeB"), "JSON points")
    }

    @Test
    fun ArraysWrittenAsText_AsOnTheCommandLine_AreRead_AndABracketedNameIsAPath() {
        create("TextA", "0,0,0")
        create("TextB", "0,0,0")
        val entity = """"[\"TextA\", \"TextB\"]""""
        ok(PlacementOps.alignAlongPath, """{"scene":"$main","entity":$entity,"points":"[[0,0,80],[0,0,90]]"}""")
        assertNear(Vector3f(0f, 0f, 90f), at("TextB"), "arrays as text")

        create("[Text]", "0,0,0")
        ok(PlacementOps.array, """{"scene":"$main","entity":"[Text]","count":1}""")
    }

    @Test
    fun Duplicate_TakesAnOffsetAndRotation() {
        create("Bench", "0,0,-30")
        ok(EntityOps.duplicate, """{"scene":"$main","entity":"Bench","offset":"0,0,3","rotation":"0,90,0"}""")
        assertNear(Vector3f(0f, 0f, -27f), at("Bench (1)"), "offset")
        assertEquals(90f, entity("Bench (1)").requireComponent<Transform>().rotation.y, 1e-3f)
        assertTrue(session.undo())
        assertFalse(exists("Bench (1)"))
    }

    @Test
    fun Duplicate_UsesTheEditorsPerObjectStep() {
        create("Lamp", "0,0,-40")
        val lamp = entity("Lamp")
        val scene = session.scene(main)
        val up = mapOf(lamp to EntityOps.Step(Vector3f(0f, 2f, 0f)))
        val args = EntityOps.Duplicate(EntityOps.Targets.of(scene, listOf(lamp)), stepOf = up)
        assertTrue(EntityOps.duplicate.run(session, args) is OpResult.Ok)
        assertNear(Vector3f(0f, 2f, -40f), at("Lamp (1)"), "the editor's repeat step wins")
    }
}
