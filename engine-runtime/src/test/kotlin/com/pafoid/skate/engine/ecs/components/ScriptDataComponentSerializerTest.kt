package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScriptDataComponentSerializerTest {
    private fun decode(text: String) = Json.decodeFromString(ScriptDataComponentSerializer, text)

    private fun encode(component: ScriptDataComponent) = Json.encodeToString(ScriptDataComponentSerializer, component)

    @Test
    fun ScriptData_SavedTextStaysTheSameAfterARoundTrip() {
        val saved = """{"enabled":false,"name":"Big gem","typeId":"script:UnregisteredGem","values":""" +
            """{"value":1.0,"big":1.0E10,"spin":true,"label":"12","at":{"x":1.5,"y":-2.0,"z":0.1}}}"""

        assertEquals(saved, encode(decode(saved)))
    }

    @Test
    fun ScriptData_NumbersReadAsDoublesAndUnsupportedValuesAreDropped() {
        val component = decode(
            """{"typeId":"UnregisteredGem","values":{"int":3,"decimal":1.50,"exponent":1e3,"text":"3","flag":false,""" +
                """"at":{"x":1,"y":2,"z":3},"none":null,"list":[1],"partial":{"x":1}}}""",
        )

        val expected = mapOf(
            "int" to 3.0,
            "decimal" to 1.5,
            "exponent" to 1000.0,
            "text" to "3",
            "flag" to false,
            "at" to Vector3f(1f, 2f, 3f),
        )
        assertEquals<Map<String, Any?>>(expected, component.values)
        assertEquals("script:UnregisteredGem", component.typeId)
    }

    @Test
    fun ScriptData_MissingNullOrMistypedFieldsKeepTheDefaults() {
        val bodies = listOf(
            """{"typeId":"UnregisteredGem"}""",
            """{"typeId":"UnregisteredGem","enabled":null,"name":null,"values":null}""",
            """{"typeId":"UnregisteredGem","enabled":{},"name":[],"values":[1]}""",
            """{"typeId":"UnregisteredGem","enabled":1,"values":"x"}""",
        )
        for (component in bodies.map(::decode)) {
            assertTrue(component.enabled)
            assertEquals("UnregisteredGem", component.name)
            assertTrue(component.values.isEmpty())
        }
        assertEquals("", decode("""{"typeId":null}""").typeId)
        assertEquals("", decode("""{"typeId":{}}""").typeId)
    }

    @Test
    fun ScriptData_PrimitivesOfAnotherKindReadAsTheirText() {
        val component = decode("""{"typeId":5,"enabled":"false","name":7}""")

        assertEquals("script:5", component.typeId)
        assertEquals("7", component.name)
        assertEquals(false, component.enabled)
    }

    @Test
    fun ScriptData_NotAnObjectIsRefused() {
        assertFailsWith<SerializationException> { decode("[]") }
    }
}
