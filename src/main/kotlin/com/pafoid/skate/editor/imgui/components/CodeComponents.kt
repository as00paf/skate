package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Component
import imgui.ImGui
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Components of the project's game module (`Code/`): the generic inspector draws their fields, which have no string
 * keys, so a field's label comes from its name ("degreesPerSecond" reads "Degrees per second").
 */
object ModuleComponents {
    private val engineLoader: ClassLoader? = Component::class.java.classLoader

    /** True when project code defined [type]: its class loader is not the engine's. */
    fun isModule(type: Class<*>): Boolean = type.classLoader !== engineLoader

    /** The translated label when the key exists (an engine component), else the field name in words. */
    fun fieldLabel(strings: StringManager, type: Class<*>, field: String): String {
        val key = "component.${type.simpleName}.$field"
        return if (isModule(type) && !strings.hasString(key)) humanize(field) else strings.getString(key)
    }

    /** `degreesPerSecond` → `Degrees per second`, `maxHP` → `Max HP`, `jump_height` → `Jump height`. */
    fun humanize(name: String): String {
        val words = name.replace('_', ' ')
            .replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
            .replace(Regex("(?<=[A-Z])(?=[A-Z][a-z])"), " ")
            .trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return words.mapIndexed { i, w ->
            when {
                w.length > 1 && w.all { it.isUpperCase() || it.isDigit() } -> w
                i == 0 -> w.replaceFirstChar(Char::uppercaseChar)
                else -> w.lowercase()
            }
        }.joinToString(" ")
    }

    /** The saved values of a [MissingComponent], as rows of field name and JSON text. */
    fun missingRows(component: MissingComponent): List<Pair<String, String>> =
        component.rawJson.map { (key, value) -> key to text(value) }

    private fun text(value: JsonElement): String = if (value is JsonPrimitive && value.isString) value.content else value.toString()
}

/** A module component: where it comes from, then every field through the generic inspector. */
internal fun Component.moduleImgui(engine: Engine) {
    MImGui.textDisabled("${Icons.FILE_CODE} ${engine.stringManager.getString("inspector.code.component", javaClass.name)}")
    Tooltips.showIfPresent(engine.stringManager, "inspector.code.component.tooltip")
    ImGui.spacing()
    reflectedImgui(engine)
}

/** A saved component whose type project code does not define (yet): its values, read-only, kept as they are. */
internal fun MissingComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    MImGui.warningText("${Icons.WARNING} ${strings.getString("component.MissingComponent.label", typeName)}")
    Tooltips.showIfPresent(strings, "component.MissingComponent.label.tooltip")
    ImGui.spacing()
    ImGui.pushID("missing_$typeName")
    ModuleComponents.missingRows(this).forEach { (field, value) ->
        MImGui.row(ModuleComponents.humanize(field), field) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled(value)
            ImGui.popTextWrapPos()
            Tooltips.showIfPresent(strings, "inspector.code.missing.readonly")
        }
    }
    ImGui.popID()
}
