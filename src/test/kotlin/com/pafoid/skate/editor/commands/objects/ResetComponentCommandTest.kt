package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll

class ResetComponentCommandTest {
    private val json = Serializer().json
    private val serializer = PolymorphicSerializer(Component::class)

    @Test
    fun Reset_OfEveryComponent_GivesTheValuesOfANewOne_WithUndo() {
        val types = ComponentRegistry.builtIn.filter { it.type != ScriptDataComponent::class }
        assertAll(types.mapNotNull { it.create }.map { create -> { resetAndUndo(create()) } })
    }

    private fun resetAndUndo(new: Component) {
        val type = new::class.simpleName
        val fresh = saved(new)
        val component = json.decodeFromJsonElement(serializer, allChanged(fresh))
        Scene("S").addComponent(component)
        val changed = saved(component)
        val same = (fresh.keys - KEPT).filter { changed[it] == fresh[it] }
        assertEquals(emptyList<String>(), same, "$type: fields this test does not change")

        component.reset()
        assertEquals(changed, saved(component), "$type.reset() clears run state only")

        val command = ResetComponentCommand(component)
        command.execute()
        assertEquals(fresh, saved(component), "$type after the reset")
        command.undo()
        assertEquals(changed, saved(component), "$type after undo")
        command.execute()
        assertEquals(fresh, saved(component), "$type after redo")
    }

    @Test
    fun Reset_OfAScriptDataComponent_GivesTheDefaultsOfItsType_WithUndo() {
        ScriptDataTypes.register("ResetProbe", mapOf("value" to 1))
        try {
            val component = ScriptDataComponent.create("ResetProbe").orFail()
            component.values["value"] = 5.0
            val command = ResetComponentCommand(component)
            command.execute()
            assertEquals(1.0, component.values["value"])
            command.undo()
            assertEquals(5.0, component.values["value"])
        } finally {
            ScriptDataTypes.unregister("ResetProbe")
        }
    }

    private fun saved(component: Component): JsonObject = json.encodeToJsonElement(serializer, component) as JsonObject

    private fun allChanged(fresh: JsonObject): JsonObject = (fresh.keys - KEPT).fold(fresh) { current, key ->
        variants(current.getValue(key), enumNames(fresh, key))
            .map { JsonObject(current + (key to it)) }
            .firstOrNull { differs(it, fresh, key) } ?: current
    }

    private fun differs(changed: JsonObject, fresh: JsonObject, key: String): Boolean =
        runCatching { saved(json.decodeFromJsonElement(serializer, changed))[key] != fresh[key] }.getOrDefault(false)

    private fun enumNames(fresh: JsonObject, key: String): List<String> {
        val type = json.decodeFromJsonElement(serializer, fresh).javaClass
        val constants = ComponentValues.fields(type).firstOrNull { it.name == key }?.type?.enumConstants.orEmpty()
        return constants.map { (it as Enum<*>).name }
    }

    private fun variants(value: JsonElement, names: List<String>): Sequence<JsonElement> = when (value) {
        is JsonNull -> {
            val text = JsonPrimitive("x")
            sequenceOf(text, JsonPrimitive(1), JsonArray(listOf(text)), JsonObject(emptyMap()))
        }
        is JsonPrimitive -> when {
            value.isString -> (names + "x").asSequence().map(::JsonPrimitive)
            value.booleanOrNull != null -> sequenceOf(JsonPrimitive(value.booleanOrNull != true))
            else -> value.double.let { sequenceOf(JsonPrimitive(it + 1), JsonPrimitive(it.toLong() + 1)) }
        }
        is JsonArray -> if (value.isEmpty()) {
            sequenceOf(JsonPrimitive("x"), JsonPrimitive(1), ITEM, JsonPrimitive("SSAO_ENABLED"))
                .map { JsonArray(listOf(it)) }
        } else {
            sequenceOf(JsonArray(value.drop(1)))
        }
        is JsonObject -> if (value.isEmpty()) {
            sequenceOf(JsonPrimitive("x"), JsonPrimitive(1), ITEM).map { JsonObject(mapOf("x" to it)) }
        } else {
            value.entries.asSequence()
                .flatMap { (k, v) -> variants(v, emptyList()).map { JsonObject(value + (k to it)) } }
                .plus(JsonObject(value - value.keys.first()))
        }
    }

    private companion object {
        val KEPT = setOf("type", "name", "enabled")

        val ITEM = JsonObject(
            mapOf("count" to JsonPrimitive(2)) +
                listOf("name", "path", "itemId", "key").associateWith { JsonPrimitive("x") },
        )
    }
}
