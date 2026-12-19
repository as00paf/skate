package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.engine.render.data.LightType
import com.pafoid.skate.engine.ui.UiKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MenuEntriesTest {
    @Test
    fun MenuEntries_EveryEntryNamesARegisteredOperationWithKnownArguments() {
        MenuEntries.all.forEach { entry ->
            val op = EditorOperations.find(entry.operation)
            assertNotNull(op, "${entry.id} runs unknown operation ${entry.operation}")
            val params = op!!.params.map { it.name }.toSet()
            val unknown = entry.args.keys - params
            assertTrue(unknown.isEmpty(), "${entry.id} passes $unknown that ${entry.operation} lacks")
        }
    }

    @Test
    fun MenuEntries_IdsAreUniqueAndListedWithTheirCommands() {
        assertEquals(MenuEntries.all.size, MenuEntries.all.map { it.id }.toSet().size)
        val listing = MenuEntries.all.associate { it.id to it.operation }
        assertEquals("entity.create", listing["create.empty"])
        assertEquals("entity.create", listing["hierarchy.create_empty_child"])
        assertEquals("entity.createPrimitive", listing["create.3d.cube"])
        assertEquals("entity.createLight", listing["create.light.spot"])
        assertEquals("component.add", listing["create.camera"])
        UiKind.entries.forEach { assertEquals("entity.createUi", listing["create.ui.${it.name.lowercase()}"]) }
        assertTrue(MenuEntries.group(MenuEntries.GROUP_PREFAB).all { it.operation == "prefab.spawn" })
    }

    @Test
    fun MenuEntries_EntriesPublishTheEventsTheMenusAlwaysDid() {
        val event = MenuEntries.entry("create.light.point").event(MenuTarget(null))
        assertEquals(ViewportAction.CreateLight("PointLight", LightType.POINT), event)
        assertEquals(null, MenuEntries.entry(MenuEntries.CREATE_EMPTY).event(MenuTarget(null)))
    }
}
