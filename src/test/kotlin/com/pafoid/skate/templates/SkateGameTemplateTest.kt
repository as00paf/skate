package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkateGameTemplateTest {
    private val prefabs = mockk<PrefabsGenerator>(relaxed = true).also {
        every { it.spawn(any(), any(), any()) } answers {
            GameObject(firstArg<PrefabType>().name).addComponent(Transform(secondArg()))
        }
    }

    @Test
    fun SkateGameTemplate_AddsRespawnPointPropsAndSkateItemPickups() {
        val extras = SkateGameTemplate.extras(prefabs)

        val types = extras.map { it.name }
        assertTrue(listOf("SPAWN_POINT", "Bench", "Crate", "Barrel").all { it in types }, types.toString())
        val pickups = extras.filter { it.getComponent<PickupComponent>() != null }
        assertEquals(setOf(SkateItems.HAT, SkateItems.GLASSES), pickups.map { it.getComponent<PickupComponent>()!!.itemId }.toSet())
        pickups.forEach { assertNotNull(it.getComponent<InteractableComponent>()) }
    }
}
