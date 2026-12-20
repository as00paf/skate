package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InspectorComponentOrderTest {
    @Test
    fun InspectorOrder_TransformIsFirstThenByTitle() {
        val light = PointLightComponent()
        val transform = Transform()
        val titles = mapOf<Any, String>(light to "Aaa light", transform to "Zzz transform")
        val sorted = InspectorComponentOrder.sorted(listOf(light, transform)) { titles.getValue(it) }
        assertEquals(listOf(transform, light), sorted)
    }
}
