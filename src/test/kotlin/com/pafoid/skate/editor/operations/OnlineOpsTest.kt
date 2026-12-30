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

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OnlineOpsTest {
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

    private fun clearBoard(args: String, token: String? = "secret", answer: OnlineHttp): OpResult =
        call(OnlineOps.clearBoardOperation({ if (it == OnlineOps.ADMIN_TOKEN_ENV) token else null }) { answer }, args)

    @Test
    fun ClearBoard_DeletesTheScoresOfThatBoardAndSaysHowMany() {
        setOnline()
        val sent = ArrayList<OnlineRequest>()
        val result = clearBoard("""{"board":"points","confirm":true}""") {
            sent += it
            OnlineResponse(200, """{"cleared":12}""")
        }
        assertTrue(result is OpResult.Ok, "$result")
        assertEquals("12", (result as OpResult.Ok).data.jsonObject.getValue("cleared").jsonPrimitive.content)
        val path = "/admin/games/crashbang/boards/points/scores"
        assertEquals(listOf(OnlineRequest("DELETE", path, bearer = "secret")), sent)
    }

    @Test
    fun ClearBoard_SendsNothingWithoutTheConfirmationTheTokenOrInADryRun() {
        setOnline()
        val unused = OnlineHttp { error("nothing may be sent") }
        val confirmed = """{"board":"points","confirm":true}"""
        listOf("""{"board":"points"}""", """{"board":"points","confirm":false}""").forEach { args ->
            val unconfirmed = failure(clearBoard(args, answer = unused))
            assertTrue("'points'" in unconfirmed && "cannot be undone" in unconfirmed, unconfirmed)
        }
        val noToken = failure(clearBoard(confirmed, token = null, answer = unused))
        assertTrue("${OnlineOps.ADMIN_TOKEN_ENV} is not set" in noToken, noToken)
        val badId = failure(clearBoard("""{"board":"a/b","confirm":true}""", answer = unused))
        assertTrue("not a board id" in badId, badId)
        session.isDryRun = true
        try {
            val dryRun = failure(clearBoard(confirmed, answer = unused))
            assertTrue("dry run" in dryRun, dryRun)
        } finally {
            session.isDryRun = false
        }
    }

    @Test
    fun ClearBoard_ExplainsARefusalAndALostAnswer() {
        setOnline()
        val args = """{"board":"points","confirm":true}"""
        fun refused(status: Int) = failure(clearBoard(args) { OnlineResponse(status, """{"error":"No."}""") })
        listOf(401, 403).forEach { assertTrue("(check ${OnlineOps.ADMIN_TOKEN_ENV})" in refused(it), refused(it)) }
        assertTrue("NOT_FOUND" in refused(404), refused(404))
        val lost = failure(clearBoard(args) { throw IOException("timed out") })
        assertTrue("may be gone already" in lost, lost)
    }

    @Test
    fun Operations_AreRegisteredForTheCliAndMcp() {
        assertEquals(OnlineOps.syncBoards, EditorOperations.find("online.syncBoards"))
        assertEquals(ProjectSettingsOps.setOnlineSettings, EditorOperations.find("project.setOnlineSettings"))
        assertEquals(OnlineOps.clearBoard, EditorOperations.find("online.clearBoard"))
        assertTrue(OnlineOps.syncBoards.params.isEmpty(), "the admin token is never an argument")
        assertEquals(listOf("board", "confirm"), OnlineOps.clearBoard.params.map { it.name })
    }
}
