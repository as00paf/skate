package com.pafoid.skate.online

import com.pafoid.skate.online.api.json
import com.pafoid.skate.online.api.onlineModule
import com.pafoid.skate.online.limits.LimitsConfig
import com.pafoid.skate.online.limits.NameRules
import com.pafoid.skate.online.limits.Rate
import com.pafoid.skate.online.store.Board
import com.pafoid.skate.online.store.MemoryStore
import com.pafoid.skate.online.store.SortOrder
import com.pafoid.skate.online.store.Store
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class FakeClock(var now: Long = 1_000_000L) : Clock {
    override fun millis() = now

    fun advance(ms: Long) {
        now += ms
    }
}

const val ADMIN = "test-admin-token-0123456789abcdef"
const val GAME = "crashbang"
const val IP = "198.51.100.7"

/** Limits high enough to stay out of the way of tests that are not about them. */
val RELAXED = LimitsConfig(
    installs = Rate(1000, HOUR_MS),
    submits = Rate(1000, MINUTE_MS),
    names = Rate(1000, HOUR_MS),
    codeRegisters = Rate(1000, HOUR_MS),
    codeLookups = Rate(1000, MINUTE_MS),
    codeHosting = Rate(1000, MINUTE_MS),
    reads = Rate(1000, MINUTE_MS),
    admin = Rate(1000, MINUTE_MS),
    submitsPerInstall = Rate(1000, MINUTE_MS),
    namesPerInstall = Rate(1000, DAY_MS),
)

fun testService(
    store: Store = MemoryStore(),
    clock: FakeClock = FakeClock(),
    limits: LimitsConfig = RELAXED,
    admin: String? = ADMIN,
) = OnlineService(store, clock, limits, admin, names = NameRules(listOf("badword")))

/** A game with a time board (`laps`, lower is better) and a points board (`points`). */
fun Store.seedGame(gameId: String = GAME) {
    upsertBoard(Board(gameId, "laps", SortOrder.ASCENDING, 1000, 600_000, "timeMs"), 0)
    upsertBoard(Board(gameId, "points", SortOrder.DESCENDING, 0, 1_000_000, "number"), 0)
}

/** The service in-process (no sockets) and a small JSON client for it. */
fun withApi(service: OnlineService, block: suspend Api.() -> Unit) = testApplication {
    application { onlineModule(service) }
    Api(this).block()
}

class Api(builder: ApplicationTestBuilder) {
    val client: HttpClient = builder.client

    suspend fun call(
        method: HttpMethod,
        path: String,
        body: String? = null,
        token: String? = null,
        ip: String = IP,
    ): HttpResponse = client.request(path) {
        this.method = method
        header("X-Forwarded-For", "10.0.0.1, $ip")
        token?.let { header("Authorization", "Bearer $it") }
        if (body != null) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    /** A new install of [gameId]: its id and token. */
    suspend fun status(
        method: HttpMethod,
        path: String,
        body: String? = null,
        token: String? = null,
        ip: String = IP,
    ): Int = call(method, path, body, token, ip).status.value

    suspend fun newInstall(name: String = "Racer", gameId: String = GAME, ip: String = IP): Pair<String, String> {
        val r = call(HttpMethod.Post, "/v1/installs", """{"gameId":"$gameId","name":"$name"}""", ip = ip)
        check(r.status.value == 201) { "install: ${r.status} ${r.bodyAsText()}" }
        val o = r.json()
        return o.str("installId") to o.str("token")
    }

    suspend fun submit(token: String, score: Long, board: String = "laps"): HttpResponse =
        call(HttpMethod.Post, "/v1/games/$GAME/boards/$board/scores", """{"score":$score,"details":[3,1]}""", token)
}

suspend fun HttpResponse.json(): JsonObject = json.parseToJsonElement(bodyAsText()).jsonObject

fun JsonObject.str(key: String): String = getValue(key).jsonPrimitive.content
