package com.pafoid.skate.engine.net.online

import com.pafoid.skate.testing.orFail
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * In-process stand-in for the install and leaderboard routes of the Skate online service, with the service's
 * rules: declared boards only, bounds give 422, best score per install, ties rank the earlier score first, names of
 * 3 to 16 characters. It writes its JSON by hand, not with the client's DTOs, so a DTO drift fails the tests.
 */
class FakeLeaderboardService(
    private val now: () -> Long,
    val gameId: String = "crashbang",
    boards: List<OnlineBoard> = listOf(LAPS, POINTS),
) {
    private class Install(val id: String, var name: String)
    private class Score(val install: String, var score: Long, var details: List<Int>, var at: Long)

    private val boards = boards.associateBy { it.id }.toMutableMap()
    private val installs = mutableMapOf<String, Install>()
    private val scores = mutableMapOf<String, MutableList<Score>>()
    private var nextId = 1
    val requests = mutableListOf<OnlineRequest>()

    /** No network: every request throws. */
    var down = false

    /** Every install token is refused, new ones too. */
    var refusesEveryToken = false

    /** Something between the game and the service answers instead of it. */
    var intercepted: OnlineResponse? = null

    /** Each request takes this long (a sleeping service waking up). */
    var latencyMs = 0L
    var blockedNames = setOf("badword")

    val http = OnlineHttp { handle(it) }

    fun installCount() = installs.size

    fun nameOf(token: String) = installs[token]?.name

    fun scoresOf(board: String): List<Long> = sorted(board).map { it.score }

    /** The service's database was reset: every token is unknown. */
    fun forgetInstalls() {
        installs.clear()
        scores.clear()
    }

    /** Another player's score. */
    fun seed(board: String, name: String, score: Long, at: Long = 0) {
        val token = "seed-$name"
        installs[token] = Install("id-$name", name)
        scores.getOrPut(board) { mutableListOf() } += Score(token, score, emptyList(), at)
    }

    private suspend fun handle(r: OnlineRequest): OnlineResponse {
        if (latencyMs > 0) delay(latencyMs)
        if (down) throw IOException("connect timed out")
        requests += r
        intercepted?.let { return it }
        val path = r.path.substringBefore('?')
        val query = r.path.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        val board = Regex("^/games/([^/]+)/boards/([^/]+)/(scores|top|around)$").matchEntire(path)
        return when {
            r.method == "POST" && path == "/installs" -> createInstall(r)
            r.method == "PUT" && path == "/installs/me/name" -> rename(r)
            r.method == "GET" && path == "/games/$gameId/boards" -> boardList()
            board != null -> boardRoute(r, board.groupValues[1], board.groupValues[2], board.groupValues[3], query)
            else -> error(404, "No route.")
        }
    }

    private fun createInstall(r: OnlineRequest): OnlineResponse {
        val body = Json.parseToJsonElement(r.body.orFail()).jsonObject
        val name = checkName(body.getValue("name").jsonPrimitive.content)
        return when {
            body.getValue("gameId").jsonPrimitive.content != gameId -> error(404, "Unknown game.")
            name == null -> error(422, "This name is not allowed.")
            else -> {
                val id = "install-${nextId++}"
                val token = "token-$id"
                installs[token] = Install(id, name)
                OnlineResponse(201, buildJsonObject {
                    put("installId", id); put("token", token); put("name", name); put("extra", true)
                }.toString())
            }
        }
    }

    private fun rename(r: OnlineRequest): OnlineResponse {
        val install = installs[r.bearer]
        val name = checkName(Json.parseToJsonElement(r.body.orFail()).jsonObject.getValue("name").jsonPrimitive.content)
        return when {
            install == null -> error(401, "Install token required.")
            name == null -> error(422, "This name is not allowed.")
            else -> {
                install.name = name
                OnlineResponse(200, buildJsonObject { put("name", name) }.toString())
            }
        }
    }

    private fun boardList() = OnlineResponse(200, buildJsonObject {
        put("boards", buildJsonArray {
            boards.values.forEach { b ->
                add(buildJsonObject {
                    put("id", b.id); put("order", if (b.order == BoardOrder.ASCENDING) "ascending" else "descending")
                    put("minScore", b.minScore); put("maxScore", b.maxScore)
                    put("display", if (b.display == BoardDisplay.TIME_MS) "timeMs" else "number")
                })
            }
        })
    }.toString())

    private fun boardRoute(r: OnlineRequest, game: String, id: String, route: String, query: Map<String, String>) =
        boards[id]?.takeIf { game == gameId }?.let { board ->
            val signedIn = isKnown(r.bearer)
            when {
                r.method != if (route == "scores") "POST" else "GET" -> error(405, "Method not allowed.")
                route == "top" && (signedIn || r.bearer == null) ->
                    entries(board, 0, query["count"]?.toInt() ?: 10, r.bearer)
                !signedIn -> error(401, "Install token required.")
                route == "scores" ->
                    submit(board, r.bearer.orFail(), Json.parseToJsonElement(r.body.orFail()).jsonObject)
                else -> around(board, r.bearer.orFail(), query["range"]?.toInt() ?: 4)
            }
        } ?: error(404, "Unknown board $id.")

    private fun isKnown(token: String?) = !refusesEveryToken && token in installs

    private fun around(board: OnlineBoard, token: String, range: Int): OnlineResponse {
        val rank = sorted(board.id).indexOfFirst { it.install == token }
        val from = maxOf(0, rank - range)
        return entries(board, from, if (rank < 0) 0 else 2 * range + 1, token)
    }

    private fun submit(board: OnlineBoard, token: String, body: JsonObject): OnlineResponse {
        val score = body.getValue("score").jsonPrimitive.long
        val details = body["details"]?.jsonArray?.map { it.jsonPrimitive.int }.orEmpty()
        if (score !in board.minScore..board.maxScore) return error(422, "Score out of bounds.")
        val list = scores.getOrPut(board.id) { mutableListOf() }
        val mine = list.firstOrNull { it.install == token }
        val improved = mine == null || board.better(score, mine.score)
        if (mine == null) {
            list += Score(token, score, details, now())
        } else if (improved) {
            mine.score = score
            mine.details = details
            mine.at = now()
        }
        val rank = sorted(board.id).indexOfFirst { it.install == token } + 1
        val best = list.first { it.install == token }.score
        val body = buildJsonObject { put("rank", rank); put("best", best); put("improved", improved) }
        return OnlineResponse(200, body.toString())
    }

    private fun entries(board: OnlineBoard, from: Int, count: Int, token: String?): OnlineResponse {
        val page = sorted(board.id).withIndex().drop(from).take(count)
        return OnlineResponse(200, buildJsonObject {
            put("entries", buildJsonArray {
                page.forEach { (i, s) ->
                    add(buildJsonObject {
                        put("rank", i + 1); put("name", installs.getValue(s.install).name); put("score", s.score)
                        put("details", JsonArray(s.details.map(::JsonPrimitive))); put("isMe", s.install == token)
                    })
                }
            })
        }.toString())
    }

    private fun sorted(board: String): List<Score> {
        val b = boards.getValue(board)
        val byScore = compareBy<Score> { it.score }
        val order = if (b.order == BoardOrder.ASCENDING) byScore else byScore.reversed()
        return scores[board].orEmpty().sortedWith(order.thenBy { it.at })
    }

    private fun checkName(raw: String): String? =
        PlayerNames.clean(raw)?.takeIf { n -> blockedNames.none { it in n.lowercase() } }

    private fun error(status: Int, message: String, retryAfterS: Int? = null) =
        OnlineResponse(status, buildJsonObject { put("error", message) }.toString(), retryAfterS)

    companion object {
        val LAPS = OnlineBoard("laps", BoardOrder.ASCENDING, 1_000, 600_000, BoardDisplay.TIME_MS)
        val POINTS = OnlineBoard("points", BoardOrder.DESCENDING, 0, 1_000_000, BoardDisplay.NUMBER)
    }
}
