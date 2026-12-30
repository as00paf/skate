package com.pafoid.skate.online.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The golden bodies in src/test/resources/api, which the engine's client tests read too: each one decodes into the
 * service's body class without unknown keys and encodes back to the same JSON, so a field renamed on one side fails.
 */
class GoldenFixturesTest {
    private val strict = Json { encodeDefaults = true }

    private fun <T> roundTrip(file: String, serializer: KSerializer<T>) {
        val text = File("src/test/resources/api/$file").readText()
        val value = strict.decodeFromString(serializer, text)
        assertEquals(strict.parseToJsonElement(text), strict.encodeToJsonElement(serializer, value), file)
    }

    @Test
    fun EveryFixture_MatchesTheServiceBodies() {
        roundTrip("installs-request.json", InstallRequest.serializer())
        roundTrip("installs-response.json", InstallResponse.serializer())
        roundTrip("name-request.json", NameRequest.serializer())
        roundTrip("boards-response.json", BoardsResponse.serializer())
        roundTrip("scores-submit-request.json", ScoreRequest.serializer())
        roundTrip("scores-submit-response.json", ScoreResponse.serializer())
        roundTrip("scores-clear-response.json", ClearScoresResponse.serializer())
        roundTrip("entries-response.json", EntriesResponse.serializer())
        roundTrip("codes-register-request.json", CodeRegisterRequest.serializer())
        roundTrip("codes-register-response.json", CodeRegisterResponse.serializer())
        roundTrip("codes-lookup-response.json", CodeLookupResponse.serializer())
        roundTrip("error-response.json", ErrorResponse.serializer())
    }

    @Test
    fun EveryFixture_IsCovered() {
        val files = File("src/test/resources/api").list().orEmpty().filter { it.endsWith(".json") }.toSet()
        assertEquals(12, files.size, "a new fixture needs a line in EveryFixture_MatchesTheServiceBodies: $files")
    }
}
