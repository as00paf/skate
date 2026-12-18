package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.net.online.HttpOnlineHttp
import com.pafoid.skate.engine.net.online.OnlineBoardSync
import com.pafoid.skate.engine.net.online.OnlineFailure
import com.pafoid.skate.engine.net.online.OnlineHttp
import com.pafoid.skate.engine.net.online.OnlineServiceClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The Skate online service's admin side. The admin token comes only from the
 * environment of the process that runs the operation, never from an argument, so agents never hold it.
 */
object OnlineOps {
    const val ADMIN_TOKEN_ENV = "SKATE_ONLINE_ADMIN_TOKEN"

    /** `online.syncBoards` reading the token from [env] and reaching the service through [http] (base URL in). */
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
            val settings = session.project.online
            if (settings.serviceUrl.isBlank() || settings.gameId.isBlank()) {
                throw OpFailure(
                    "The project has no online service: set serviceUrl and gameId (project.setOnlineSettings)",
                )
            }
            val issues = settings.issues()
            if (issues.isNotEmpty()) throw OpFailure("The Online settings are not usable: ${issues.joinToString()}")
            val token = env(ADMIN_TOKEN_ENV)?.trim().orEmpty()
            if (token.isEmpty()) {
                throw OpFailure("$ADMIN_TOKEN_ENV is not set: the service admin sets it in their own shell")
            }
            val client = OnlineServiceClient(http(settings.serviceUrl.trim()), settings.gameId)
            val report = runBlocking { OnlineBoardSync.sync(client, token, settings) }
            report.failure?.let { failure ->
                val hint = if (failure.kind == OnlineFailure.UNAUTHORIZED || failure.kind == OnlineFailure.FORBIDDEN) {
                    " (check $ADMIN_TOKEN_ENV)"
                } else {
                    ""
                }
                val synced = report.synced
                val done = when {
                    settings.leaderboards.isEmpty() -> "the game was not created"
                    synced.isEmpty() -> "no board synced"
                    else -> "synced before it: ${synced.joinToString()}"
                }
                throw OpFailure("Board sync failed: ${failure.kind} ${failure.reason}$hint; $done")
            }
            return OpResult.Ok(buildJsonObject {
                put("serviceUrl", settings.serviceUrl.trim())
                put("gameId", settings.gameId)
                putJsonArray("synced") { report.synced.forEach { add(it) } }
            })
        }
    }

    val syncBoards = syncBoardsOperation()

    val all: List<Operation<*>> = listOf(syncBoards)
}
