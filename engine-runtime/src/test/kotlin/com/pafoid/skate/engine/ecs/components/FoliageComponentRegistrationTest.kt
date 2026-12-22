package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FoliageComponentRegistrationTest {
    @Test
    fun ComponentRegistry_FoliageIsAddable_InstantiatesAndMapsBack() {
        assertTrue(ComponentRegistry.entry(FoliageComponent::class)?.addable == true)
        val foliage = requireNotNull(ComponentRegistry.entry(FoliageComponent::class)?.create?.invoke())

        assertTrue(foliage is FoliageComponent)
        assertTrue(ComponentRegistry.isRegistered(FoliageComponent::class))
    }

    @Test
    fun ComponentRegistry_GameObjectFindsFoliageByType_AndItRoundTrips() {
        val foliage = FoliageComponent(areaSizeX = 24f, placement = FoliagePlacement.TERRAIN, seedOffset = 3)
        val go = GameObject("Meadow").addComponent(foliage)

        assertSame(foliage, go.components.single { it is FoliageComponent })
        val serializer = Serializer()
        assertEquals(foliage, serializer.decode<Component>(serializer.encode<Component>(foliage)))
    }
}
