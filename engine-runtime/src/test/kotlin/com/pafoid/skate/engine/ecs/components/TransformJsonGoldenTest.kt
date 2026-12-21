package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TransformJsonGoldenTest {

    private val serializer = Serializer()

    private fun authored() = Transform(
        translation = Vector3f(1f, 2.5f, -3f),
        scale = Vector3f(2f, 1f, 0.5f),
        rotation = Vector3f(30f, 370f, -45f),
    )

    @Test
    fun Transform_EncodesSameJsonAsBeforeQuaternionStorage() {
        assertEquals(GOLDEN, serializer.encode<Component>(authored()))
    }

    @Test
    fun Transform_ReadingOrientationAddsNothingToTheJson() {
        val t = authored()
        t.orientation
        assertEquals(GOLDEN, serializer.encode<Component>(t))
    }

    @Test
    fun Transform_DecodesTheGoldenToTheAuthoredRotation() {
        val decoded = serializer.decode<Component>(GOLDEN) as Transform
        assertEquals(authored(), decoded)
        assertEquals(authored().orientation, decoded.orientation)
    }

    @Test
    fun Transform_AfterSetOrientationStillSavesEulerDegrees() {
        val t = authored().setOrientation(Quaternionf().rotationY(Math.toRadians(60.0).toFloat()))
        val json = serializer.json.parseToJsonElement(serializer.encode<Component>(t)).jsonObject
        assertEquals(setOf("type", "enabled", "name", "translation", "scale", "rotation"), json.keys)
        val rotation = json.getValue("rotation").jsonObject
        assertEquals(0f, rotation.getValue("x").jsonPrimitive.float, 1e-3f)
        assertEquals(420f, rotation.getValue("y").jsonPrimitive.float, 1e-3f)
        assertEquals(0f, rotation.getValue("z").jsonPrimitive.float, 1e-3f)
    }

    private companion object {
        val GOLDEN = """
            {
                "type": "com.pafoid.skate.engine.ecs.components.Transform",
                "enabled": true,
                "name": "Transform",
                "translation": {
                    "x": 1.0,
                    "y": 2.5,
                    "z": -3.0
                },
                "scale": {
                    "x": 2.0,
                    "y": 1.0,
                    "z": 0.5
                },
                "rotation": {
                    "x": 30.0,
                    "y": 370.0,
                    "z": -45.0
                }
            }
        """.trimIndent()
    }
}
