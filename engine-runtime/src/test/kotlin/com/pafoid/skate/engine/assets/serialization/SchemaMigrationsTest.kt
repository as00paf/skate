package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SchemaMigrationsTest {
    private val serializer = Serializer()

    @Test
    fun Migration_OldScene_FailsWithARecreateMessage_NoUpgradeOnLoad() {
        for (old in listOf(serializer.encode(Scene("Unversioned")), """{"schema": 1, "name": "Old", "components": [], "children": []}""",
            """{"schema": 2, "name": "BeforeGpl40h", "components": [], "children": []}""",
            """{"schema": 3, "name": "BeforeAst99", "components": [], "children": []}""")) {
            val e = assertThrows(OutdatedSchemaException::class.java) { serializer.decodeFile<Scene>(FileKind.SCENE, old) }
            assertEquals(FileKind.SCENE, e.kind)
            assertTrue(e.message.orFail().contains("older Skate version"), e.message)
            assertTrue(e.message.orFail().contains("Recreate"), e.message)
        }
    }

    @Test
    fun Migration_CurrentScene_Loads() {
        assertEquals(4, FileKind.SCENE.currentSchema)
        assertEquals(3, FileKind.PREFAB.currentSchema)
        val text = serializer.encodeFile(FileKind.SCENE, Scene("New"))
        assertEquals("New", serializer.decodeFile<Scene>(FileKind.SCENE, text).name)
    }

    @Test
    fun Migration_PrefabBeforeModelGuids_FailsWithARecreateMessage() {
        val old = """{"schema": 2, "name": "BeforeAst99", "components": [], "children": []}"""
        val e = assertThrows(OutdatedSchemaException::class.java) {
            serializer.decodeFile<JsonObject>(FileKind.PREFAB, old)
        }
        assertEquals(FileKind.PREFAB, e.kind)
        assertEquals(2, e.found)
    }

    @Test
    fun Migration_ProjectBeforeSceneGuids_FailsWithARecreateMessage() {
        assertEquals(2, FileKind.PROJECT.currentSchema)
        val old = """{"schema": 1, "name": "BeforeAst101", "projectPath": "Game.skateproject",
            "defaultScene": "Scenes/Main.scene", "scenesPath": ["Scenes/Main.scene"]}"""
        val e = assertThrows(OutdatedSchemaException::class.java) {
            serializer.decodeFile<com.pafoid.skate.engine.project.Project>(FileKind.PROJECT, old)
        }
        assertEquals(FileKind.PROJECT, e.kind)
        assertEquals(1, e.found)
    }

    @Test
    fun Migration_V0ToV1_StampsSchemaWithoutChangingContent() {
        val root = buildJsonObject { put("a", 1) }
        val out = SchemaMigrations().upgrade(FileKind.GAME_MODULE, root, target = 1)
        assertEquals(1, out["schema"].orFail().jsonPrimitive.int)
        assertEquals(1, out["a"].orFail().jsonPrimitive.int)
    }

    @Test
    fun Migration_ChainRunsEachStepInOrder() {
        val m = SchemaMigrations(
            mapOf(FileKind.PREFAB to mapOf(
                0 to Migration { JsonObject(it + ("v1" to JsonPrimitive(true))) },
                1 to Migration { JsonObject(it + ("v2" to JsonPrimitive(it.containsKey("v1")))) }
            ))
        )
        val out = m.upgrade(FileKind.PREFAB, JsonObject(emptyMap()), target = 2)
        assertEquals(2, m.schemaOf(out))
        assertEquals(true, out["v2"].orFail().jsonPrimitive.boolean)
    }

    @Test
    fun Migration_NewerThanSupportedIsRejected() {
        val root = buildJsonObject { put("schema", 99) }
        assertThrows(UnsupportedSchemaException::class.java) { SchemaMigrations().upgrade(FileKind.SCENE, root) }
    }

    @Test
    fun Migration_EncodeFileStampsSchemaAndRoundTrips() {
        val text = serializer.encodeFile(FileKind.SCENE, Scene("S"))
        val schema = serializer.json.parseToJsonElement(text).jsonObject["schema"].orFail()
        assertEquals(FileKind.SCENE.currentSchema, schema.jsonPrimitive.int)
        assertEquals("S", serializer.decodeFile<Scene>(FileKind.SCENE, text).name)
    }
}
