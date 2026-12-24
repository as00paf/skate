package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.WaterResponse
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerControllerInspectorTest {

    @Test
    fun `the respawn delay applies only when water makes the player bail`() {
        assertFalse(PlayerController(waterResponse = WaterResponse.NONE).respawnDelayApplies())
        assertTrue(PlayerController(waterResponse = WaterResponse.BAIL).respawnDelayApplies())
    }

    @Test
    fun `PlayerController keeps its dedicated inspector`() {
        assertFalse(usesReflectedInspector(PlayerController::class.java))
    }
}
