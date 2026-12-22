package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentCategory
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CloudLayerComponentTest {
    private val serializer = Serializer()

    private fun custom() = CloudLayerComponent(
        quality = CloudQuality.FLAT, seed = 99, coverage = 0.8f, altitude = 2_200f, cloudType = 0.9f,
    ).apply { absorptionTint.set(1f, 0.9f, 0.8f) }

    @Test
    fun Registry_InstantiatesAndMapsBack() {
        val entry = requireNotNull(ComponentRegistry.entry(CloudLayerComponent::class))
        assertTrue(entry.addable)
        assertEquals(ComponentCategory.SCENE, entry.category)
        assertTrue(entry.create?.invoke() is CloudLayerComponent)
    }

    @Test
    fun Serialization_RoundTripsThroughAScene() {
        val scene = Scene("Sky").addComponent(custom()) as Scene
        val reloaded = serializer.decodeFile<Scene>(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))
        assertEquals(custom(), reloaded.getComponent<CloudLayerComponent>())
        assertEquals(custom(), serializer.decode<Component>(serializer.encode<Component>(custom())))
    }

    @Test
    fun Reset_RestoresTheDefaults() {
        val clouds = custom().apply { reset() }
        assertEquals(CloudLayerComponent(), clouds)
    }
}
