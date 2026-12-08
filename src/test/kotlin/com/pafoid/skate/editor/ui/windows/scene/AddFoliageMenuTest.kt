package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-43: Add Component lists Foliage under Rendering, by its translated name, and adds a FoliageComponent. */
class AddFoliageMenuTest {
    private val strings = StringManager(LoggerService().apply { consoleSink = { _, _ -> } }, "en")
        .apply { assertTrue(loadStrings(Assets.Strings.EDITOR_STRINGS)) }

    @Test
    fun AddComponent_ListsFoliageUnderRendering() {
        val meadow = GameObject("Meadow").addComponent(Transform())

        val (entry, label) = AddableComponents.menu(meadow, "foliage", strings::getString).single { it.first.type == FoliageComponent::class }

        assertEquals("Foliage", label)
        assertEquals(ComponentCategory.RENDERING, entry.category)
        assertTrue(entry.create() is FoliageComponent)
        meadow.addComponent(entry.create())
        assertNull(AddableComponents.menu(meadow, "", strings::getString).firstOrNull { it.first.type == FoliageComponent::class }, "not offered twice")
    }
}
