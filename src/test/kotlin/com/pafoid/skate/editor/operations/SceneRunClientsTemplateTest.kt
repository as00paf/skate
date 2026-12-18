package com.pafoid.skate.editor.operations

import com.pafoid.skate.templates.ParkourTemplate
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory

/**
 * `scene.run` with clients on a real game scene (the Parkour template's, with its character, camera and physics), as
 * docs/testing/CLI-34.md runs it with `skate run --clients 2`: a host and two clients play it and every check passes.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SceneRunClientsTemplateTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-net-run").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun SceneRun_TwoClients_OnTheParkourScene_EveryCheckPasses() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "NetRun")
            put("folder", dir.path)
            put("template", ParkourTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")

        val result = QueryOps.sceneRun.invoke(session, buildJsonObject {
            put("scene", ParkourTemplate.SCENE_NAME)
            put("frames", 120)
            put("clients", 2)
            put("latencyMs", 40)
        })
        assertTrue(result is OpResult.Ok, "$result")
        val net = (result as OpResult.Ok).data.jsonObject["net"]!!.jsonObject
        val checks = net["checks"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue(net["passed"]!!.jsonPrimitive.boolean, "$checks")
        assertEquals(
            listOf(
                "PASS Host hosting with 3 of 3 players",
                "PASS Client 1 connected, sees 3 of 3 players",
                "PASS Client 2 connected, sees 3 of 3 players",
                "PASS scene '${ParkourTemplate.SCENE_NAME}' loaded on every peer",
            ),
            checks,
        )
    }
}
