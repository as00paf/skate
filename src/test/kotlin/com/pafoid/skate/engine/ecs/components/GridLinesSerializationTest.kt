package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** ECS-15: the shader-driven LOD/edge-fade fields were removed from [GridLines]. */
class GridLinesSerializationTest {
    private val removed = listOf("lodCloseDistance", "lodFarDistance", "edgeFadeEnabled", "edgeFadeStart")

    @Test
    fun GridLines_EncodedJsonNoLongerContainsRemovedFields() {
        val serializer = Serializer()
        val obj = serializer.json.parseToJsonElement(serializer.encode<Component>(GridLines())).jsonObject

        removed.forEach { assertFalse(obj.containsKey(it), "unexpected key $it") }
    }

    @Test
    fun GridLines_LegacyJsonWithRemovedFieldsStillDecodes() {
        val serializer = Serializer()
        val grid = GridLines(majorStep = 5f, showOriginAxes = false)
        val current = serializer.json.parseToJsonElement(serializer.encode<Component>(grid)).jsonObject
        val legacy = JsonObject(current + mapOf(
            "lodCloseDistance" to JsonPrimitive(50f),
            "lodFarDistance" to JsonPrimitive(200f),
            "edgeFadeEnabled" to JsonPrimitive(false),
            "edgeFadeStart" to JsonPrimitive(0.7f),
        ))

        val decoded = serializer.decode<Component>(serializer.json.encodeToString(JsonObject.serializer(), legacy))

        assertEquals(grid, decoded)
    }

    @Test
    fun GridLines_ResetToDefaultsRestoresDefaultValues() {
        val grid = GridLines(majorStep = 3f, minExtent = 1f, showGrid = false, originAxesThickness = 1f)
        grid.majorColor.set(1f, 0f, 0f)

        grid.resetToDefaults()

        assertEquals(GridLines(), grid)
    }
}
