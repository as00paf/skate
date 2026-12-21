package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class JsonAccessTest {

    private val root = Json.parseToJsonElement(
        """
        {
          "name": "board", "count": 3, "big": 9000000000, "ratio": 0.5, "on": true, "none": null,
          "child": { "a": 1 }, "list": ["x", 2, null, {"o": 1}, ["n"]]
        }
        """
    ) as JsonObject

    @Test
    fun Accessors_ReadValuesOfTheirKind() {
        assertEquals("board", root.string("name"))
        assertEquals(3, root.int("count"))
        assertEquals(9_000_000_000L, root.long("big"))
        assertEquals(0.5f, root.float("ratio"))
        assertEquals(0.5, root.double("ratio"))
        assertEquals(true, root.bool("on"))
        assertEquals(JsonObject(mapOf("a" to JsonPrimitive(1))), root.obj("child"))
        assertEquals(5, root.array("list")?.size)
    }

    @Test
    fun Accessors_GiveNullForMissingKeysJsonNullAndOtherKinds() {
        for (key in listOf("missing", "none", "child")) {
            assertNull(root.string(key), key)
            assertNull(root.int(key), key)
            assertNull(root.long(key), key)
            assertNull(root.float(key), key)
            assertNull(root.double(key), key)
            assertNull(root.bool(key), key)
        }
        assertNull(root.int("name"))
        assertNull(root.int("big"), "out of Int range")
        assertNull(root.bool("count"))
        assertNull(root.obj("list"))
        assertNull(root.array("child"))
    }

    @Test
    fun String_ReadsANumberAsItsText() {
        assertEquals("3", root.string("count"))
    }

    @Test
    fun Strings_KeepsOnlyPrimitiveItems() {
        assertEquals(listOf("x", "2"), root.strings("list"))
        assertEquals(emptyList<String>(), root.strings("child"))
        assertEquals(emptyList<String>(), root.strings("missing"))
    }

    @Test
    fun TextOrNull_ReadsPrimitivesOnly() {
        assertEquals("x", JsonPrimitive("x").textOrNull())
        assertNull(JsonNull.textOrNull())
        assertNull(JsonArray(emptyList()).textOrNull())
        assertNull((null as JsonObject?).textOrNull())
    }
}
