package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.net.online.HttpOnlineHttp
import com.pafoid.skate.engine.net.online.OnlineBoardSync
import com.pafoid.skate.engine.net.online.OnlineFailure
import com.pafoid.skate.engine.net.online.OnlineHttp
import com.pafoid.skate.engine.net.online.OnlineResult
import com.pafoid.skate.engine.net.online.OnlineServiceClient
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.net.online.isValidOnlineId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

object OnlineOps {
    const val ADMIN_TOKEN_ENV = "SKATE_ONLINE_ADMIN_TOKEN"

    fun syncBoardsOperation(
        env: (String) -> String? = System::getenv,
        http: (String) -> OnlineHttp = { HttpOnlineHttp(it) },
    ): Operation<Unit> = object : Operation<Unit>(
        "online.syncBoards",
        "Sends the project's leaderboard declarations (Online settings) to the Skate online service: creates the " +
            "game id if needed and upserts every board (a project with no boards, join codes only, just creates the " +
            "game); needs $ADMIN_TOKEN_ENV in the environment",
        OpKind.FILE,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val settings = usableSettings(session)
            val token = adminToken(env)
            val client = OnlineServiceClient(http(settings.serviceUrl.trim()), settings.gameId)
            val report = runBlocking { OnlineBoardSync.sync(client, token, settings) }
            report.failure?.let { failure ->
                val synced = report.synced
                val done = when {
                    settings.leaderboards.isEmpty() -> "the game was not created"
                    synced.isEmpty() -> "no board synced"
                    else -> "synced before it: ${synced.joinToString()}"
                }
                throw OpFailure("Board sync failed: ${explained(failure)}; $done")
            }
            return OpResult.Ok(buildJsonObject {
                put("serviceUrl", settings.serviceUrl.trim())
                put("gameId", settings.gameId)
                putJsonArray("synced") { report.synced.forEach { add(it) } }
            })
        }
    }

    data class ClearBoardArgs(val board: String, val confirm: Boolean)

    fun clearBoardOperation(
        env: (String) -> String? = System::getenv,
        http: (String) -> OnlineHttp = { HttpOnlineHttp(it) },
    ): Operation<ClearBoardArgs> = object : Operation<ClearBoardArgs>(
        "online.clearBoard",
        "For the human, never an agent: deletes every score of one leaderboard on the Skate online service, for " +
            "good (it cannot be undone). The board and every other board stay. Needs confirm, and " +
            "$ADMIN_TOKEN_ENV in the environment",
        OpKind.FILE,
        listOf(
            OpParam("board", OpParamType.STRING, true, "Id of the board to clear, such as race.time"),
            OpParam("confirm", OpParamType.BOOL, false, "Deletes the scores; without it nothing is sent"),
        ),
    ) {
        override fun parse(args: OpArgs) = ClearBoardArgs(args.string("board"), args.bool("confirm", false))

        override fun run(session: EditorSession, args: ClearBoardArgs): OpResult {
            val settings = usableSettings(session)
            val (board, confirm) = args
            if (!isValidOnlineId(board)) throw OpFailure("'$board' is not a board id: use letters, digits and . _ -")
            val serviceUrl = settings.serviceUrl.trim()
            val target = "board '$board' of game '${settings.gameId}' on $serviceUrl"
            if (!confirm) {
                throw OpFailure(
                    "Nothing was sent. This deletes every score of $target and cannot be undone: " +
                        "add --confirm (confirm: true) to do it",
                )
            }
            if (session.isDryRun) throw OpFailure("Nothing was sent: a dry run cannot clear $target")
            val token = adminToken(env)
            val client = OnlineServiceClient(http(serviceUrl), settings.gameId)
            val cleared = when (val result = runBlocking { client.clearScores(token, board) }) {
                is OnlineResult.Ok -> result.value
                is OnlineResult.Failed -> {
                    val isUnsure = result.kind == OnlineFailure.UNREACHABLE
                    val hint = if (isUnsure) "; the scores may be gone already" else ""
                    throw OpFailure("Could not clear $target: ${explained(result)}$hint")
                }
            }
            return OpResult.Ok(buildJsonObject {
                put("serviceUrl", serviceUrl)
                put("gameId", settings.gameId)
                put("board", board)
                put("cleared", cleared)
            })
        }
    }

    private fun usableSettings(session: EditorSession): OnlineSettings {
        val settings = session.project.online
        if (settings.serviceUrl.isBlank() || settings.gameId.isBlank()) {
            throw OpFailure("The project has no online service: set serviceUrl and gameId (project.setOnlineSettings)")
        }
        val issues = settings.issues()
        if (issues.isNotEmpty()) throw OpFailure("The Online settings are not usable: ${issues.joinToString()}")
        return settings
    }

    private fun adminToken(env: (String) -> String?): String =
        env(ADMIN_TOKEN_ENV)?.trim().orEmpty().ifEmpty {
            throw OpFailure("$ADMIN_TOKEN_ENV is not set: the service admin sets it in their own shell")
        }

    private fun explained(failure: OnlineResult.Failed): String {
        val refused = failure.kind == OnlineFailure.UNAUTHORIZED || failure.kind == OnlineFailure.FORBIDDEN
        return "${failure.kind} ${failure.reason}${if (refused) " (check $ADMIN_TOKEN_ENV)" else ""}"
    }

    val syncBoards = syncBoardsOperation()
    val clearBoard = clearBoardOperation()

    val all: List<Operation<*>> = listOf(syncBoards, clearBoard)
}
