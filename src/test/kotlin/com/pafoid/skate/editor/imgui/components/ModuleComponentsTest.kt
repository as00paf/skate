package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Transform
import io.mockk.mockk
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class ModuleComponentsTest {

    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    @Test
    fun Humanize_TurnsFieldNamesIntoWords() {
        assertEquals("Degrees per second", ModuleComponents.humanize("degreesPerSecond"))
        assertEquals("Max HP", ModuleComponents.humanize("maxHP"))
        assertEquals("Jump height", ModuleComponents.humanize("jump_height"))
        assertEquals("Speed", ModuleComponents.humanize("speed"))
        assertEquals("HP regen", ModuleComponents.humanize("HPRegen"))
    }

    @Test
    fun EngineComponents_AreNotModuleComponents_AndKeepTheirTranslatedLabels() {
        assertFalse(ModuleComponents.isModule(Transform::class.java))
        assertEquals(strings.getString("component.Transform.translation"), ModuleComponents.fieldLabel(strings, Transform::class.java, "translation"))
    }

    @Test
    fun MissingComponent_RowsShowEverySavedValue() {
        val missing = MissingComponent(
            "game.Spinner",
            JsonObject(mapOf("speed" to JsonPrimitive(1.5), "label" to JsonPrimitive("fast"), "tags" to JsonArray(listOf(JsonPrimitive("a"))))),
        )

        assertEquals(listOf("speed" to "1.5", "label" to "fast", "tags" to "[\"a\"]"), ModuleComponents.missingRows(missing))
        assertEquals(
            "Missing type game.Spinner (fix Code/ to restore)",
            strings.getString("component.MissingComponent.label", missing.typeName),
        )
    }

    @Test
    fun CodeStrings_ExistInEnglish() {
        listOf(
            "context.project.new_code", "context.project.new_code.module.default_name", "lbl.status_bar.code.errors",
            "tab.console.code", "inspector.code.component", "error.new_code.module_exists",
        ).forEach { assertEquals(true, strings.hasString(it), it) }
        assertEquals("Code/: 2 error(s)", strings.getString("lbl.status_bar.code.errors", 2))
    }
}
