package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.modules.SerializersModuleCollector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.reflect.KClass

class MissingComponentTest {
    private val serializer = Serializer()

    private val unknown = """
        {
            "type": "com.example.game.Spinner",
            "enabled": true,
            "name": "Spinner",
            "speed": 1.5,
            "axis": { "x": 0.0, "y": 1.0, "z": 0.0 },
            "tags": [ "a", "b" ],
            "target": null
        }
    """.trimIndent()

    @OptIn(ExperimentalSerializationApi::class)
    private fun sceneTextWithUnknownComponent(): String {
        val scene = Scene("S").apply { addChild(GameObject("Wheel").apply { attachComponent(Transform()) }) }
        val root = serializer.json.parseToJsonElement(serializer.encodeFile(FileKind.SCENE, scene)).jsonObject
        val child = root.getValue("children").jsonArray[0].jsonObject
        val spinner = serializer.json.parseToJsonElement(unknown).jsonObject
        val handWritten = JsonObject(spinner + ("speed" to JsonUnquotedLiteral("1.50")))
        val components = JsonArray(child.getValue("components").jsonArray + handWritten)
        val children = JsonArray(listOf(JsonObject(child + ("components" to components))))
        return serializer.json.encodeToString(JsonObject.serializer(), JsonObject(root + ("children" to children)))
    }

    private fun spinnerJson(sceneText: String) = serializer.json.parseToJsonElement(sceneText).jsonObject
        .getValue("children").jsonArray[0].jsonObject.getValue("components").jsonArray
        .map { it.jsonObject }.single { it["type"].toString() == "\"com.example.game.Spinner\"" }

    @Test
    fun UnknownType_LoadsAsMissingComponentNextToKnownOnes() {
        val scene = serializer.decodeFile<Scene>(FileKind.SCENE, sceneTextWithUnknownComponent())

        val wheel = scene.children.single()
        assertNotNull(wheel.getComponent<Transform>())
        val missing = wheel.components.filterIsInstance<MissingComponent>().single()
        assertEquals("com.example.game.Spinner", missing.typeName)
        assertEquals("Spinner", missing.name)
        assertFalse("type" in missing.rawJson)
        assertEquals("1.50", missing.rawJson.getValue("speed").toString())
    }

    @Test
    fun UnknownType_SavesBackByteIdentical() {
        val text = sceneTextWithUnknownComponent()

        val saved = serializer.encodeFile(FileKind.SCENE, serializer.decodeFile<Scene>(FileKind.SCENE, text))

        assertEquals(text, saved)
        assertTrue("\"speed\": 1.50," in saved)
        assertEquals(spinnerJson(text), spinnerJson(saved))
    }

    @Test
    fun UnknownType_SurvivesAnObjectCopy() {
        val wheel = serializer.decodeFile<Scene>(FileKind.SCENE, sceneTextWithUnknownComponent()).children.single()

        val copy = wheel.copy(serializer).components.filterIsInstance<MissingComponent>().single()

        assertEquals("com.example.game.Spinner", copy.typeName)
        assertEquals(wheel.components.filterIsInstance<MissingComponent>().single().rawJson, copy.rawJson)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun MissingComponent_MatchesNoRegisteredComponentTypeAndStaysDisabled() {
        val missing = serializer.decodeFile<Scene>(FileKind.SCENE, sceneTextWithUnknownComponent())
            .children.single().components.filterIsInstance<MissingComponent>().single()
        val registered = mutableListOf<KClass<*>>()
        serializer.engineModule.dumpTo(object : SerializersModuleCollector {
            override fun <T : Any> contextual(
                kClass: KClass<T>,
                provider: (List<KSerializer<*>>) -> KSerializer<*>,
            ) = Unit

            override fun <Base : Any, Sub : Base> polymorphic(
                baseClass: KClass<Base>,
                actualClass: KClass<Sub>,
                actualSerializer: KSerializer<Sub>,
            ) {
                if (baseClass == Component::class) registered += actualClass
            }

            override fun <Base : Any> polymorphicDefaultSerializer(
                baseClass: KClass<Base>,
                defaultSerializerProvider: (Base) -> SerializationStrategy<Base>?,
            ) = Unit

            override fun <Base : Any> polymorphicDefaultDeserializer(
                baseClass: KClass<Base>,
                defaultDeserializerProvider: (String?) -> DeserializationStrategy<Base>?,
            ) = Unit
        })

        assertTrue(Transform::class in registered)
        assertTrue(registered.none { it.isInstance(missing) }, "a registered component type matches MissingComponent")
        assertFalse(missing.enabled)
    }

    @Test
    fun ComponentWithoutType_StillFailsToLoad() {
        val text = sceneTextWithUnknownComponent().replace("\"type\": \"com.example.game.Spinner\",", "")

        val failure = runCatching { serializer.decodeFile<Scene>(FileKind.SCENE, text) }.exceptionOrNull()

        assertNotNull(failure)
    }
}
