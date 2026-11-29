package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.api.ScriptParameter
import com.pafoid.skate.engine.scripting.api.ScriptParameterType
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptParametersTest {

    @Test
    fun ScriptParameters_ParseReadsKotlinAndLuaDirectives() {
        val source = """
            // @param speed: Float = 5
            -- @param label: String = "Hello world"
            //@param count:Int=3
            // @param enabled: Boolean
            fun notAParam() = 1 // @param hidden: Int = 1
        """.trimIndent()

        assertEquals(
            listOf(
                ScriptParameter("speed", ScriptParameterType.FLOAT, "5.0"),
                ScriptParameter("label", ScriptParameterType.STRING, "Hello world"),
                ScriptParameter("count", ScriptParameterType.INT, "3"),
                ScriptParameter("enabled", ScriptParameterType.BOOL, "false"),
            ),
            ScriptParameters.parse(source),
        )
    }

    @Test
    fun ScriptParameters_ParseSkipsUnknownTypesInvalidDefaultsAndRepeats() {
        val source = """
            // @param a: Vector3 = 1
            // @param b: Int = abc
            // @param c: Number = 2.5
            // @param c: Int = 9
        """.trimIndent()

        assertEquals(listOf(ScriptParameter("c", ScriptParameterType.FLOAT, "2.5")), ScriptParameters.parse(source))
    }

    @Test
    fun ScriptParameters_ResolveFillsDefaultsAndRepairsInvalidValues() {
        val declared = listOf(
            ScriptParameter("speed", ScriptParameterType.FLOAT, "5.0"),
            ScriptParameter("count", ScriptParameterType.INT, "3"),
        )

        val resolved = ScriptParameters.resolve(declared, mapOf("count" to "oops", "legacy" to "x"))

        assertEquals(mapOf("count" to "3", "legacy" to "x", "speed" to "5.0"), resolved)
    }

    @Test
    fun ScriptParameters_WithValueNormalizesToTheType() {
        val p = ScriptParameter("on", ScriptParameterType.BOOL, "false")

        assertEquals(mapOf("x" to "1", "on" to "true"), ScriptParameters.withValue(mapOf("x" to "1"), p, " TRUE "))
        assertEquals("false", ScriptParameters.withValue(emptyMap(), p, "maybe")["on"])
    }

    @Test
    fun ScriptParameters_UndeclaredListsStoredKeysNoLongerDeclared() {
        val declared = listOf(ScriptParameter("speed", ScriptParameterType.FLOAT, "1.0"))

        assertEquals(listOf("old", "older"), ScriptParameters.undeclared(declared, linkedMapOf("old" to "1", "speed" to "2", "older" to "3")))
    }
}
