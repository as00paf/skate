package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-43: FoliageComponent (REN-38) is in the component registry, so the editor can offer and find it. */
class FoliageComponentRegistrationTest {
    @Test
    fun ComponentRegistry_FoliageIsAddable_InstantiatesAndMapsBack() {
        assertTrue(ComponentType.FOLIAGE.addable)
        val foliage = ComponentType.FOLIAGE.instantiate()

        assertTrue(foliage is FoliageComponent)
        assertEquals(ComponentType.FOLIAGE, foliage!!.type)
    }

    @Test
    fun ComponentRegistry_GameObjectFindsFoliageByType_AndItRoundTrips() {
        val foliage = FoliageComponent(areaSizeX = 24f, placement = FoliagePlacement.TERRAIN, seedOffset = 3)
        val go = GameObject("Meadow").addComponent(foliage)

        assertSame(foliage, go.getComponent(ComponentType.FOLIAGE))
        val serializer = Serializer()
        assertEquals(foliage, serializer.decode<Component>(serializer.encode<Component>(foliage)))
    }
}
