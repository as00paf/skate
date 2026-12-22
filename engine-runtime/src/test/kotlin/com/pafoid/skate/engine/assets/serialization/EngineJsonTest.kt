package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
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

    @Test
    fun LenientJson_IgnoresUnknownKeysAndWritesCompactWithoutDefaults() {
        assertTrue(lenientJson.configuration.ignoreUnknownKeys)
        assertFalse(lenientJson.configuration.prettyPrint)
        assertFalse(lenientJson.configuration.encodeDefaults)

        val withExtra = """{ "name": "b", "extra": true }"""
        assertEquals(Sample("b"), lenientJson.decodeFromString(Sample.serializer(), withExtra))
        assertEquals("""{"name":"c"}""", lenientJson.encodeToString(Sample.serializer(), Sample("c")))
    }

    @Test
    fun PrettyJson_PrettyPrintsAndIsStrictOtherwise() {
        assertTrue(prettyJson.configuration.prettyPrint)
        assertFalse(prettyJson.configuration.encodeDefaults)
        assertFalse(prettyJson.configuration.ignoreUnknownKeys)

        assertEquals("{\n    \"name\": \"c\"\n}", prettyJson.encodeToString(Sample.serializer(), Sample("c")))
        assertThrows(SerializationException::class.java) {
            prettyJson.decodeFromString(Sample.serializer(), """{ "extra": true }""")
        }
    }
}
