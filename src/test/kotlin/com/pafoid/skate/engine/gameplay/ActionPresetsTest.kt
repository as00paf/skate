package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** INP-18: the editor reads which actions each preset defines, without touching the live map. */
class ActionPresetsTest {
    private var variant = "a"

    private fun preset(map: ActionMap) {
        val ids = if (variant == "a") listOf("inp18.jump", "inp18.run") else listOf("inp18.jump", "inp18.crouch")
        for (id in ids) {
            val wanted = ActionDefinition(id, InputContext.GAMEPLAY, "Inp18", defaults = listOf(ActionBinding.Key(32)))
            if (map.definition(id) != wanted) map.define(wanted)
        }
    }

    @AfterEach
    fun cleanup() {
        ActionPresets.unregister("inp18.test")
        ActionPresets.unregister("inp18.other")
    }

    @Test
    fun ActionPresets_ActionsListsEachPresetsIdsWithoutChangingLiveMaps() {
        val live = ActionMap()
        ActionPresets.register("inp18.test", ::preset)
        ActionPresets.register("inp18.other") { it.define(ActionDefinition("inp18.use", InputContext.GAMEPLAY, "Inp18")) }
        assertEquals(setOf("inp18.jump", "inp18.run"), ActionPresets.actions()["inp18.test"])
        assertEquals(setOf("inp18.use"), ActionPresets.actions()["inp18.other"])
        assertTrue(live.definitions().isEmpty(), "reading presets applies nothing to a live map")
    }

    @Test
    fun ActionPresets_ActionsAreCachedUntilThePresetChanges() {
        ActionPresets.register("inp18.test", ::preset)
        val first = ActionPresets.actions()
        assertSame(first, ActionPresets.actions(), "cached while the revision is unchanged")
        variant = "b"
        ActionPresets.invalidate()
        assertEquals(setOf("inp18.jump", "inp18.crouch"), ActionPresets.actions()["inp18.test"])
    }

    @Test
    fun ActionPresets_UnregisterRemovesThePreset() {
        ActionPresets.register("inp18.test", ::preset)
        val rev = ActionPresets.revision
        ActionPresets.unregister("inp18.test")
        assertFalse("inp18.test" in ActionPresets.ids)
        assertFalse("inp18.test" in ActionPresets.actions())
        assertTrue(ActionPresets.revision > rev)
        ActionPresets.unregister("inp18.test")
    }
}
