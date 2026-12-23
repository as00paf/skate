package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PrefabTemplateFormatTest {
    private val service = PrefabService(Serializer())

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun template(secondPostName: String = "Post", gemValue: String = "1.50") =
        """{"name":"Rail","components":[{"type":"$TRANSFORM","scale":{"x":2.0,"y":1.0,"z":1.0}},""" +
            """{"type":"com.game.Gem","value":1},{"type":"com.game.Gem","value":$gemValue}],"children":[""" +
            """{"name":"Post","components":[],"children":[]},""" +
            """{"name":"$secondPostName","components":[],"children":[]}]}"""

    @Test
    fun Prefab_ApplyingOverridesChangesOnlyTheirTextInTheTemplate() {
        val asset = PrefabAsset("rail", json(template()))
        val overrides = mapOf(
            PrefabOverrideKey.of("Post#1", PrefabOverrideKey.OBJECT, "name") to JsonPrimitive("Last"),
            PrefabOverrideKey.of("", "Gem#1", "value") to JsonPrimitive(4),
        )
        val renamed = service.instantiate(asset, overrides)
        val gemKey = overrides.keys.last()

        val applied = service.applyOverrides(asset, renamed, listOf(gemKey))

        assertEquals(template(gemValue = "4"), applied.template.toString())
        assertEquals("Last", renamed.children.last().name)
        assertEquals(template(), service.applyOverrides(asset, renamed, emptyList()).template.toString())
    }

    @Test
    fun Prefab_SavedTemplateAndHashStayTheSameAfterARoundTrip() {
        val asset = service.createAsset("rail", service.decodeTemplate(PrefabAsset("rail", json(template()))))

        val again = service.createAsset("rail", service.decodeTemplate(asset))

        assertEquals(asset.template.toString(), again.template.toString())
        assertEquals(asset.hash, again.hash)
    }

    @Test
    fun Prefab_MistypedComponentTypeOrNodeNameFailsInsteadOfDroppingOverrides() {
        val badType = PrefabAsset("bad", json("""{"name":"Rail","components":[{"type":{}}],"children":[]}"""))
        val badName = PrefabAsset("bad", json("""{"name":"Rail","components":[],"children":[{"name":[]}]}"""))

        for (asset in listOf(badType, badName)) {
            assertFailsWith<IllegalArgumentException> { service.liveOverrides(GameObject("Rail"), asset) }
        }
    }
}

private const val TRANSFORM = "com.pafoid.skate.engine.ecs.components.Transform"
