package com.pafoid.skate.engine.ecs.serialization

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

class GameObjectSerializationTest {

    private lateinit var serializer: Serializer

    @BeforeEach
    fun setUp() {
        serializer = Serializer()
    }

    @Test
    fun testTransformSerialization_roundTrip() {
        val transform = Transform()
        transform.translation.set(1f, 2f, 3f)
        transform.rotation.set(0f, 0f, 0f)
        transform.scale.set(2f, 2f, 2f)

        val json = serializer.encode(transform)
        val deserialized = serializer.decode<Transform>(json)

        assertEquals(transform.translation.x, deserialized.translation.x, 0.001f)
        assertEquals(transform.translation.y, deserialized.translation.y, 0.001f)
        assertEquals(transform.translation.z, deserialized.translation.z, 0.001f)
        assertEquals(transform.scale.x, deserialized.scale.x, 0.001f)
        assertEquals(transform.scale.y, deserialized.scale.y, 0.001f)
        assertEquals(transform.scale.z, deserialized.scale.z, 0.001f)
    }

    @Test
    fun testGameObjectSerialization_withTransform() {
        val gameObject = GameObject("TestObject")
        val transform = Transform()
        transform.translation.set(5f, 10f, 0f)
        gameObject.addComponent(transform)

        val json = serializer.encode(gameObject)
        val deserialized = serializer.decode<GameObject>(json)

        assertEquals("TestObject", deserialized.name)
        assertNotNull(deserialized.getComponent<Transform>())
        assertEquals(5f, deserialized.requireComponent<Transform>().translation.x, 0.001f)
        assertEquals(10f, deserialized.requireComponent<Transform>().translation.y, 0.001f)
    }

    @Test
    fun testGameObjectCopy_createsUniqueInstance() {
        val original = GameObject("Original")
        val transform = Transform()
        transform.translation.set(1f, 2f, 3f)
        original.addComponent(transform)
        val originalUid = original.uId

        val copy = original.copy(serializer)

        assertNotEquals(originalUid, copy.uId)
        assertEquals("Original", copy.name)
        assertNotNull(copy.getComponent<Transform>())
        assertEquals(1f, copy.requireComponent<Transform>().translation.x, 0.001f)
    }

    @Test
    fun testGameObjectSerialization_multipleComponents() {
        val gameObject = GameObject("MultiComponentObject")
        val transform = Transform()
        transform.translation.set(1f, 0f, 0f)
        gameObject.addComponent(transform)

        val newTransform = Transform()
        newTransform.translation.set(2f, 0f, 0f)
        gameObject.addComponent(newTransform)

        val json = serializer.encode(gameObject)
        val deserialized = serializer.decode<GameObject>(json)

        assertEquals(1, deserialized.components.size)
        assertEquals(2f, deserialized.requireComponent<Transform>().translation.x, 0.001f)
    }

    @Test
    fun testSerialization_nonPickableComponent() {
        val gameObject = GameObject("NonPickableObject")
        gameObject.addComponent(NonPickable())

        val json = serializer.encode(gameObject)
        val deserialized = serializer.decode<GameObject>(json)

        assertNotNull(deserialized.getComponent<NonPickable>())
    }

    @Test
    fun testSerialization_fileSaveLoad() {
        val testFile = File("test_gameobject.json")
        val gameObject = GameObject("FileTestObject")
        val transform = Transform()
        transform.translation.set(100f, 200f, 300f)
        gameObject.addComponent(transform)

        try {
            val json = serializer.encode(gameObject)
            testFile.writeText(json)

            val loadedJson = testFile.readText()
            val deserialized = serializer.decode<GameObject>(loadedJson)

            assertEquals("FileTestObject", deserialized.name)
            assertEquals(100f, deserialized.requireComponent<Transform>().translation.x, 0.001f)
            assertEquals(200f, deserialized.requireComponent<Transform>().translation.y, 0.001f)
            assertEquals(300f, deserialized.requireComponent<Transform>().translation.z, 0.001f)
        } finally {
            if (testFile.exists()) {
                testFile.delete()
            }
        }
    }

    @Test
    fun testGameObjectCopy_preservesComponentState() {
        val original = GameObject("Original")
        val transform = Transform()
        transform.translation.set(10f, 20f, 30f)
        transform.scale.set(5f, 5f, 5f)
        original.addComponent(transform)

        val copy = original.copy(serializer)
        val copyTransform = copy.getComponent<Transform>()

        assertNotNull(copyTransform)
        assertEquals(10f, copyTransform.orFail().translation.x, 0.001f)
        assertEquals(20f, copyTransform.translation.y, 0.001f)
        assertEquals(30f, copyTransform.translation.z, 0.001f)
        assertEquals(5f, copyTransform.scale.x, 0.001f)
        assertEquals(5f, copyTransform.scale.y, 0.001f)
        assertEquals(5f, copyTransform.scale.z, 0.001f)
    }
}
