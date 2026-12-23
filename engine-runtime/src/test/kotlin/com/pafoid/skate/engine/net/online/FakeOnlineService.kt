package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.JoinCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * In-process stand-in for the code routes of the Skate online service until the service's Ktor app can run in these
 * tests: codes live [ttlMs] after the last heartbeat on the clock [now], only the token that
 * registered a code may beat or delete it, the public address is the caller's, lookups are rate limited per IP.
 * It writes its JSON by hand, not with the client's DTOs, so a DTO drift fails the tests.
 */
class FakeOnlineService(
    private val now: () -> Long,
    private val ttlMs: Long = 90_000,
    private val lookupsPerMinute: Int = 60,
    codes: List<String> = listOf("7KQ2MX", "H4RD3R", "N0PE42"),
) {
    private class Entry(
        val token: String,
        val publicAddress: String,
        val port: Int,
        val protocol: Int,
        val lan: List<String>,
        var lastBeat: Long,
    )

    private val entries = mutableMapOf<String, Entry>()
    private val freshCodes = ArrayDeque(codes)
    private val lookups = mutableMapOf<String, MutableList<Long>>()
    val requests = mutableListOf<OnlineRequest>()
    var down = false

    /** Tokens this service does not know (its database was reset). */
    val unknownTokens = mutableSetOf<String>()

    /** What a client with public address [ip] sees. */
    fun client(ip: String): OnlineHttp = OnlineHttp { handle(it, ip) }

    fun isLive(code: String): Boolean = entries[code]?.let { now() - it.lastBeat < ttlMs } == true

    /** A restart or deploy: the service keeps codes in memory only. */
    fun restart() = entries.clear()

    private fun handle(r: OnlineRequest, ip: String): OnlineResponse {
        if (down) throw java.io.IOException("connect timed out")
        requests += r
        entries.entries.removeIf { now() - it.value.lastBeat >= ttlMs }
        val m = Regex("^/games/([^/]+)/codes(?:/([^/]+))?$").matchEntire(r.path) ?: return OnlineResponse(404)
        val code = m.groupValues[2].ifEmpty { null }
        return when {
            r.method == "POST" && code == null -> register(r, ip)
            r.method == "GET" && code != null -> lookup(code, ip)
            r.method == "PUT" && code != null -> owned(code, r) { it.lastBeat = now(); OnlineResponse(204) }
            r.method == "DELETE" && code != null -> owned(code, r) { entries.remove(code); OnlineResponse(204) }
            else -> OnlineResponse(405)
        }
    }

    private fun register(r: OnlineRequest, ip: String): OnlineResponse {
        val token = r.bearer?.takeIf { it !in unknownTokens }
        val text = r.body
        if (token == null || text == null) return if (token == null) unknownToken() else OnlineResponse(400)
        val body = Json.parseToJsonElement(text).jsonObject
        val wanted = body["code"]?.jsonPrimitive?.content
        val code = if (wanted != null && wanted !in entries) wanted else freshCodes.first()
        freshCodes.remove(code)
        check(code.length == JoinCode.LENGTH && code.all { it in JoinCode.ALPHABET })
        val lan = body["lanAddresses"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val port = body.getValue("port").jsonPrimitive.int
        entries[code] = Entry(token, ip, port, body.getValue("protocol").jsonPrimitive.int, lan, now())
        return OnlineResponse(201, buildJsonObject {
            put("code", code); put("publicAddress", ip); put("ttlS", ttlMs / 1000); put("extra", "ignored")
        }.toString())
    }

    private fun lookup(code: String, ip: String): OnlineResponse {
        val recent = lookups.getOrPut(ip) { mutableListOf() }.apply { removeIf { now() - it >= 60_000 } }
        if (recent.size >= lookupsPerMinute) {
            return OnlineResponse(429, retryAfterS = ((recent.first() + 60_000 - now()) / 1000).toInt() + 1)
        }
        recent += now()
        return entries[code]?.let { e ->
            OnlineResponse(200, buildJsonObject {
                put("publicAddress", e.publicAddress); put("port", e.port); put("protocol", e.protocol)
                put("lanAddresses", JsonArray(e.lan.map(::JsonPrimitive))); put("yourAddress", ip)
            }.toString())
        } ?: OnlineResponse(404)
    }

    private fun unknownToken() = OnlineResponse(401, """{"error":"Unknown install token."}""")

    private fun owned(code: String, r: OnlineRequest, action: (Entry) -> OnlineResponse): OnlineResponse {
        val e = entries[code]
        return when {
            r.bearer in unknownTokens -> unknownToken()
            e == null -> OnlineResponse(404)
            r.bearer == null -> unknownToken()
            r.bearer != e.token -> OnlineResponse(403)
            else -> action(e)
        }
    }
}
