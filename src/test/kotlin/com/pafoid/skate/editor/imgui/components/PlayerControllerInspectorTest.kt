package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.WaterResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** GPL-34: the PlayerController's water section (translated response values, delay only with a bail). */
class PlayerControllerInspectorTest {

    private fun strings(file: String) = Properties().apply {
        File("src/main/resources/editor/strings/$file").reader(Charsets.UTF_8).use { load(it) }
    }

    @Test
    fun `the respawn delay applies only when water makes the player bail`() {
        assertFalse(PlayerController(waterResponse = WaterResponse.NONE).respawnDelayApplies())
        assertTrue(PlayerController(waterResponse = WaterResponse.BAIL).respawnDelayApplies())
    }

    @Test
    fun `every water response value and the water section are translated in EN and FR`() {
        listOf("ecs.properties", "ecs_fr.properties").map(::strings).forEach { table ->
            WaterResponse.entries.forEach { value ->
                assertTrue(table.containsKey(EnumLabels.key(value)), "${EnumLabels.key(value)} missing")
            }
            listOf("water", "water.tooltip", "waterResponse", "waterResponse.tooltip", "respawnDelay", "respawnDelay.tooltip", "respawnIn", "respawnIn.tooltip")
                .forEach { assertTrue(table.containsKey("component.PlayerController.$it"), "component.PlayerController.$it missing") }
        }
        assertEquals("enum.WaterResponse.BAIL", EnumLabels.key(WaterResponse.BAIL))
    }

    @Test
    fun `PlayerController keeps its dedicated inspector`() {
        assertFalse(usesReflectedInspector(PlayerController::class.java))
    }
}
