package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.DEFAULT_LAYER_BIT
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class DebrisLayerTest {

    @Test
    fun Characters_IgnoreTheDebrisLayer_ButKeepTheDefaultOne() {
        val go = GameObject("Player").apply {
            addComponent(Transform())
            addComponent(CharacterBody3D())
        }

        val mask = CharacterDescription.of(go).orFail().collisionMask

        assertEquals(0, mask and DEBRIS_LAYER)
        assertNotEquals(0, mask and DEFAULT_LAYER_BIT)
    }
}
