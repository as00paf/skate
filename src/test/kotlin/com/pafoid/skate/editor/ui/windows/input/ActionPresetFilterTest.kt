package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.input.BindingOperation
import com.pafoid.skate.editor.commands.input.EditBindingsCommand
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.Keys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** INP-18: Key Bindings › Game actions › Preset picks one preset's actions and resets them. */
class ActionPresetFilterTest {
    private var presets = mapOf("skate" to setOf("push", "ollie"), "interaction" to setOf("interact"))
    private val filter = ActionPresetFilter { presets }
    private val map = ActionMap().apply {
        define(ActionDefinition("push", InputContext.GAMEPLAY, "Skate", defaults = listOf(ActionBinding.Key(Keys.LEFT_SHIFT))))
        define(ActionDefinition("ollie", InputContext.GAMEPLAY, "Skate", defaults = listOf(ActionBinding.Key(Keys.SPACE))))
        define(ActionDefinition("interact", InputContext.GAMEPLAY, "Actions", defaults = listOf(ActionBinding.Key('F'.code))))
        define(ActionDefinition("fire", InputContext.GAMEPLAY, "Combat", origin = ActionOrigin.PROJECT))
        define(ActionDefinition("zoom", InputContext.GAMEPLAY, "Camera"))
    }

    private fun shown() = ActionBindingsModel.groups(map, "", { it.id }, { it.category }, include = filter::includes)
        .flatMap { it.rows }.map { it.definition.id }.toSet()

    @Test
    fun PresetFilter_PicksAllProjectOrOnePreset() {
        assertEquals(setOf("push", "ollie", "interact", "fire", "zoom"), shown())
        assertNull(filter.preset)
        filter.select("skate")
        assertEquals(setOf("push", "ollie"), shown())
        assertEquals("skate", filter.preset)
        filter.select(PRESET_FILTER_PROJECT)
        assertEquals(setOf("fire"), shown())
        assertNull(filter.preset)
        assertEquals(listOf("skate", "interaction"), filter.presetIds())
    }

    @Test
    fun PresetFilter_UnknownOrRemovedPresetFallsBackToAll() {
        filter.select("nope")
        assertEquals(PRESET_FILTER_ALL, filter.selected)
        filter.select("interaction")
        presets = mapOf("skate" to setOf("push", "ollie"))
        filter.sync()
        assertEquals(PRESET_FILTER_ALL, filter.selected)
    }

    @Test
    fun PresetFilter_OriginAndLabel() {
        assertEquals("skate", filter.presetOf("ollie"))
        assertNull(filter.presetOf("fire"))
        assertNull(filter.presetOf("zoom"))
        assertEquals("Interaction", presetLabel("interaction", mapOf("lbl.keybindings.preset.interaction" to "Interaction")::get))
        assertEquals("Skate", presetLabel("Skate") { null })
    }

    @Test
    fun PresetFilter_ResetRestoresOnlyThePresetsDefaultsAndUndoes() {
        val mappings = InputMappings()
        EditBindingsCommand(map, mappings, BindingOperation.Rebind("ollie", 0, ActionBinding.Key(Keys.Q))).execute()
        EditBindingsCommand(map, mappings, BindingOperation.Rebind("interact", 0, ActionBinding.Key(Keys.E))).execute()
        filter.select("skate")
        assertEquals(listOf("push", "ollie"), filter.resetIds(map))

        val reset = EditBindingsCommand(map, mappings, BindingOperation.Reset(filter.resetIds(map), "command.bindings.reset_preset", listOf("Skate")))
        reset.execute()
        assertEquals(listOf(ActionBinding.Key(Keys.SPACE)), map.bindings("ollie"))
        assertEquals(listOf(ActionBinding.Key(Keys.E)), map.bindings("interact"), "other presets keep their bindings")
        reset.undo()
        assertEquals(listOf(ActionBinding.Key(Keys.Q)), map.bindings("ollie"))

        filter.select(PRESET_FILTER_ALL)
        assertEquals(emptyList<String>(), filter.resetIds(map), "no preset picked, no reset")
    }
}
