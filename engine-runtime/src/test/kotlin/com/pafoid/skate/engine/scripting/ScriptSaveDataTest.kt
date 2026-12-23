package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.scripting.runtime.ScriptSaveData
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `ctx.saves.data` in a save: every supported type comes back with its exact type and value. */
class ScriptSaveDataTest {
    private val warnings = ArrayList<String>()

    private fun roundTrip(values: Map<String, Any?>): Map<String, Any?> {
        val save = SaveGame()
        ScriptSaveData(warnings::add).apply { this.values.putAll(values) }.write(save)
        val reloaded = SaveGame.decode(save.encode())
        return ScriptSaveData(warnings::add).apply { read(reloaded) }.values
    }

    @Test
    fun EverySupportedType_ComesBackWithItsType() {
        val values = mapOf(
            "none" to null, "alive" to true, "name" to "Ana", "coins" to 12, "score" to 9_000_000_000L,
            "speed" to 1.25f, "ratio" to 0.1, "nan" to Float.NaN, "far" to Double.POSITIVE_INFINITY,
            "spawn" to Vector3f(1f, -2.5f, 3f),
            "keys" to listOf("red", 2, listOf(3f)),
            "best" to mapOf("time" to 11.4f, "lap" to 3, "at" to Vector3f(0f, 1f, 0f)),
        )

        val loaded = roundTrip(values)

        assertEquals(values.keys.toList(), loaded.keys.toList(), "keys keep their order")
        assertEquals(values, loaded)
        assertEquals<Class<*>>(Int::class.javaObjectType, loaded.getValue("coins").orFail().javaClass)
        assertEquals<Class<*>>(Float::class.javaObjectType, loaded.getValue("speed").orFail().javaClass)
        assertEquals<Class<*>>(Long::class.javaObjectType, loaded.getValue("score").orFail().javaClass)
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun AVectorIsCopied_AtSaveTime() {
        val position = Vector3f(1f, 2f, 3f)
        val data = ScriptSaveData().apply { values["player"] = position }
        val save = SaveGame()
        data.write(save)
        position.set(9f)

        data.read(save)

        assertEquals(Vector3f(1f, 2f, 3f), data.values["player"])
    }

    @Test
    fun UnsupportedValues_AreLeftOutWithAWarning_TheRestIsSaved() {
        val values = mapOf("coins" to 3, "entity" to Any(), "bag" to listOf(1, Any()), "odd" to mapOf(1 to "a"))
        val loaded = roundTrip(values)

        assertEquals(mapOf<String, Any?>("coins" to 3), loaded)
        assertEquals(4, warnings.size, warnings.toString())
        assertTrue(warnings.any { "'entity'" in it }, warnings.toString())
        assertTrue(warnings.any { "'bag[1]'" in it }, warnings.toString())
    }

    @Test
    fun Load_ReplacesTheData_AndTellsTheListeners() {
        val save = SaveGame()
        val data = ScriptSaveData().apply { values["coins"] = 3 }
        data.write(save)
        var loads = 0
        data.onLoaded { loads++ }
        data.values["coins"] = 50
        data.values["later"] = "gone after the load"

        data.read(save)

        assertEquals(mapOf<String, Any?>("coins" to 3), data.values)
        assertEquals(1, loads)
    }

    @Test
    fun ASaveWithoutScriptData_LoadsEmptyData() {
        val data = ScriptSaveData().apply { values["coins"] = 3 }

        data.read(SaveGame())

        assertEquals(emptyMap(), data.values)
    }

    @Test
    fun AnUnreadableSection_LoadsEmptyData_WithAWarning() {
        val save = SaveGame(mapOf(ScriptSaveData.SECTION to """{"v":{"v3":["1","2"]}}""".toByteArray()))
        val data = ScriptSaveData(warnings::add).apply { values["coins"] = 3 }

        data.read(save)

        assertEquals(emptyMap(), data.values)
        assertEquals(1, warnings.size, warnings.toString())
    }
}
