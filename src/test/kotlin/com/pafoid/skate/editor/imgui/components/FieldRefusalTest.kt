package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.ui.windows.scene.AddableComponents
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.showcaseIslandTerrain
import com.pafoid.skate.engine.terrain.TerrainPreset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FieldRefusalTest {
    private fun refusals(component: Component): List<String> =
        ComponentValues.fields(component.javaClass).mapNotNull { field ->
            val refusal = FieldRefusal.of(field, field.get(component))
            refusal?.let { "${component.javaClass.simpleName}.${it.path} ${it.reason}" }
        }

    @Test
    fun Of_AcceptsEveryDefaultAndTerrainPreset() {
        val terrains = TerrainPreset.entries.map { TerrainComponent(recipe = it.recipe()) } + showcaseIslandTerrain()
        val components = AddableComponents.all().map { it.create() } + terrains
        assertEquals(emptyList<String>(), components.flatMap(::refusals))
    }
}
