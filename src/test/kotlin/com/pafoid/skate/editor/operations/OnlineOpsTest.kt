package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.LeaderboardBackend
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineHttp
import com.pafoid.skate.engine.net.online.OnlineRequest
import com.pafoid.skate.engine.net.online.OnlineResponse
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

/** project.setOnlineSettings and online.syncBoards on a headless session, with a fake service. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OnlineOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-online-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Online", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val project get() = session.project
    private val configBefore = OnlineConfig.settings

    private val settingsJson = """{"serviceUrl":"https://online.example.com","gameId":"crashbang",
        |"leaderboardBackend":"steam","leaderboards":[{"id":"bluebird.timetrial","order":"ascending",
        |"minScore":1000,"maxScore":600000,"display":"timeMs"},{"id":"points"}]}""".trimMargin()

    @AfterEach
    fun resetConfig() {
        OnlineConfig.settings = configBefore
        project.online = OnlineSettings()
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun refused(settings: String) =
        failure(call(ProjectSettingsOps.setOnlineSettings, """{"settings":$settings}"""))

    private fun failure(result: OpResult): String {
        assertTrue(result is OpResult.Failed, "$result")
        return (result as OpResult.Failed).message
    }

    private fun setOnline() = call(ProjectSettingsOps.setOnlineSettings, """{"settings":$settingsJson}""")

    @Test
    fun SetOnlineSettings_ChangesTheProjectAndConfig_UndoRestores_SameValueIsANoOp() {
        val before = project.online
        assertTrue(setOnline().changed)
        val online = project.online
        assertEquals("https://online.example.com", online.serviceUrl)
        assertEquals("crashbang", online.gameId)
        assertEquals(LeaderboardBackend.STEAM, online.leaderboardBackend)
        assertEquals(BoardOrder.ASCENDING, online.board("bluebird.timetrial")?.order)
        assertEquals(600_000L, online.board("bluebird.timetrial")?.maxScore)
        assertEquals(online, OnlineConfig.settings, "a game started afterwards uses them")
        assertFalse(setOnline().changed)

        session.undo()
        assertEquals(before, project.online)
        assertEquals(before, OnlineConfig.settings)
    }

    @Test
    fun SetOnlineSettings_RefusesUnusableSettings() {
        val badUrl = refused("""{"serviceUrl":"ftp://x","gameId":"g"}""")
        assertTrue("SERVICE_URL_INVALID" in badUrl, badUrl)
        val duplicate = refused("""{"leaderboards":[{"id":"a"},{"id":"a"}]}""")
        assertTrue("BOARD_ID_DUPLICATE" in duplicate, duplicate)
        val backend = refused("""{"leaderboardBackend":"epic"}""")
        assertTrue("not valid" in backend, backend)
        assertEquals(OnlineSettings(), project.online)
    }

    @Test
    fun SyncBoards_SendsEveryBoardWithTheTokenFromTheEnvironment() {
        setOnline()
        val undoCount = session.undoRedo.getUndoCount()
        val sent = ArrayList<OnlineRequest>()
        var baseUrl = ""
        val env: (String) -> String? = { if (it == OnlineOps.ADMIN_TOKEN_ENV) "secret" else null }
        val op = OnlineOps.syncBoardsOperation(env) { url ->
            baseUrl = url
            OnlineHttp { sent += it; OnlineResponse(200, "{}") }
        }
        val result = op.invoke(session, Json.parseToJsonElement("{}").jsonObject)
        assertTrue(result is OpResult.Ok, "$result")
        val data = (result as OpResult.Ok).data.jsonObject
        val synced = data.getValue("synced").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("bluebird.timetrial", "points"), synced)
        assertEquals("https://online.example.com", baseUrl)
        val game = "/admin/games/crashbang"
        assertEquals(listOf(game, "$game/boards/bluebird.timetrial", "$game/boards/points"), sent.map { it.path })
        assertTrue(sent.all { it.method == "PUT" && it.bearer == "secret" })
        assertTrue("\"ascending\"" in sent[1].body.orEmpty(), sent[1].body)
        assertEquals(undoCount, session.undoRedo.getUndoCount(), "a sync does not change the project")
    }

    @Test
    fun SyncBoards_WithNoBoards_CreatesTheGameOnly() {
        call(ProjectSettingsOps.setOnlineSettings,
            """{"settings":{"serviceUrl":"https://online.example.com","gameId":"joincodes"}}""")
        val sent = ArrayList<OnlineRequest>()
        val op = OnlineOps.syncBoardsOperation(env = { "secret" }) {
            OnlineHttp { sent += it; OnlineResponse(200, "{}") }
        }
        val result = op.invoke(session, Json.parseToJsonElement("{}").jsonObject)
        assertTrue(result is OpResult.Ok, "$result")
        assertEquals(emptyList<String>(), (result as OpResult.Ok).data.jsonObject.getValue("synced").jsonArray.toList())
        assertEquals(listOf("PUT /admin/games/joincodes"), sent.map { "${it.method} ${it.path}" })
        assertEquals("secret", sent.single().bearer)

        val refused = OnlineOps.syncBoardsOperation(env = { "bad" }) { OnlineHttp { OnlineResponse(403, "") } }
        val forbidden = failure(refused.invoke(session, Json.parseToJsonElement("{}").jsonObject))
        assertTrue("FORBIDDEN" in forbidden && "the game was not created" in forbidden, forbidden)
    }

    @Test
    fun SyncBoards_ExplainsAMissingTokenOrServiceAndAFailedCall() {
        val noEnv = OnlineOps.syncBoardsOperation(env = { null }) { error("no request without a service") }
        assertTrue("serviceUrl" in failure(noEnv.invoke(session, Json.parseToJsonElement("{}").jsonObject)))

        setOnline()
        val noToken = failure(noEnv.invoke(session, Json.parseToJsonElement("{}").jsonObject))
        assertTrue(OnlineOps.ADMIN_TOKEN_ENV in noToken, noToken)

        var calls = 0
        val wrongToken = OnlineOps.syncBoardsOperation(env = { "bad" }) {
            val refused = OnlineResponse(401, """{"error":"Admin token required."}""")
            OnlineHttp { calls++; if (calls == 1) OnlineResponse(200, "{}") else refused }
        }
        val unauthorized = failure(wrongToken.invoke(session, Json.parseToJsonElement("{}").jsonObject))
        assertTrue("UNAUTHORIZED" in unauthorized && OnlineOps.ADMIN_TOKEN_ENV in unauthorized, unauthorized)
        assertTrue("no board synced" in unauthorized, unauthorized)

        val offline = OnlineOps.syncBoardsOperation(env = { "t" }) { OnlineHttp { throw IOException("down") } }
        val down = failure(offline.invoke(session, Json.parseToJsonElement("{}").jsonObject))
        assertTrue("UNREACHABLE" in down, down)
    }

    @Test
    fun Operations_AreRegisteredForTheCliAndMcp() {
        assertEquals(OnlineOps.syncBoards, EditorOperations.find("online.syncBoards"))
        assertEquals(ProjectSettingsOps.setOnlineSettings, EditorOperations.find("project.setOnlineSettings"))
        assertTrue(OnlineOps.syncBoards.params.isEmpty(), "the admin token is never an argument")
    }
}
