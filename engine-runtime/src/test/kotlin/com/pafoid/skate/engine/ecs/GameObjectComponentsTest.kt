package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.removeComponent
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GameObjectComponentsTest {

    @Test
    fun GameObjectComponents_RemoveTakesTheGivenInstanceNotAnEqualOne() {
        val first = BoxCollider3D()
        val second = BoxCollider3D()
        assertEquals(first, second)
        val go = GameObject("box")
        go.attachComponent(first)
        go.attachComponent(second)

        assertTrue(go.removeComponent(second))

        assertSame(first, go.components.single())
        assertFalse(go.removeComponent(second))
    }

    @Test
    fun GameObjectComponents_AttachAtAnIndexKeepsTheOthersInOrder() {
        val box = BoxCollider3D()
        val last = BoxCollider3D()
        val transform = Transform()
        val go = GameObject("box")
        go.attachComponent(box)
        go.attachComponent(last)
        val version = EcsChanges.version

        go.attachComponent(transform, index = 0)

        assertSame(transform, go.components[0])
        assertSame(box, go.components[1])
        assertSame(last, go.components[2])
        assertNotEquals(version, EcsChanges.version)
    }

    @Test
    fun GameObjectComponents_AreSavedUnderComponentsAndLoadedBackInOrder() {
        val serializer = Serializer()
        val go = GameObject("box")
        go.attachComponent(BoxCollider3D())
        go.attachComponent(Transform())

        val text = serializer.encode(go)
        val loaded = serializer.decode<GameObject>(text)

        assertEquals(2, serializer.json.parseToJsonElement(text).jsonObject.getValue("components").jsonArray.size)
        assertEquals(listOf(BoxCollider3D::class, Transform::class), loaded.components.map { it::class })
    }
}
