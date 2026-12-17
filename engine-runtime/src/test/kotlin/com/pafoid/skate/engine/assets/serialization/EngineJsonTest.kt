package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EngineJsonTest {

    @Serializable
    private data class Sample(val name: String = "a", val count: Int = 1)

    @Test
    fun EngineJson_PrettyPrintsEncodesDefaultsAndIgnoresUnknownKeys() {
        assertTrue(engineJson.configuration.prettyPrint)
        assertTrue(engineJson.configuration.encodeDefaults)
        assertTrue(engineJson.configuration.ignoreUnknownKeys)

        val text = engineJson.encodeToString(Sample.serializer(), Sample())
        assertTrue(text.contains("\n"), "pretty-printed")
        assertTrue(text.contains("\"count\": 1"), "defaults encoded")
        assertEquals(Sample("b"), engineJson.decodeFromString(Sample.serializer(), """{ "name": "b", "extra": true }"""))
    }
}
