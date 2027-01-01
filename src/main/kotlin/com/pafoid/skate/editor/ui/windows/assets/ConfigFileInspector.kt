package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.engine.assets.serialization.prettyJson
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.ConfigProperties
import imgui.ImGui
import imgui.type.ImBoolean
import imgui.type.ImDouble
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.math.abs

data class ConfigField(val path: String, val section: String, val label: String, val value: JsonPrimitive) {
    enum class Kind { BOOL, NUMBER, TEXT }

    val kind: Kind
        get() = when {
            value.isString -> Kind.TEXT
            value.booleanOrNull != null -> Kind.BOOL
            else -> Kind.NUMBER
        }

    companion object {
        fun number(value: Double): JsonPrimitive =
            if (value % 1.0 == 0.0 && abs(value) < 1e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
    }
}

class ConfigFileDraft {
    var file: File? = null
        private set
    var saved: JsonObject? = null
        private set
    var value: JsonObject? = null
        private set

    var error: String? = null
        private set

    val dirty: Boolean get() = value != saved

    fun show(file: File, text: String) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { Json.parseToJsonElement(text).jsonObject }
        error = parsed.exceptionOrNull()?.message
        saved = parsed.getOrNull()
        value = saved
    }

    val fields: List<ConfigField>
        get() {
            val root = value ?: return emptyList()
            return ConfigProperties.flatten(root).map { (path, v) ->
                val labels = labels(root, path)
                ConfigField(path, labels.first(), labels.drop(1).joinToString(" › ").ifEmpty { labels.first() }, v)
            }
        }

    fun set(path: String, newValue: JsonPrimitive) {
        val root = value ?: return
        value = ConfigProperties.set(root, path, newValue)
    }

    fun revert() {
        value = saved
    }

    fun text(): String = prettyJson.encodeToString(JsonElement.serializer(), value ?: JsonObject(emptyMap()))

    fun applied() {
        saved = value
    }

    private fun labels(root: JsonObject, path: String): List<String> {
        var node: JsonElement? = root
        return path.split('.').map { segment ->
            val current = node
            val index = segment.toIntOrNull()
            if (current is JsonArray && index != null) {
                val element = current.getOrNull(index)
                node = element
                listOf("name", "id").firstNotNullOfOrNull { key ->
                    ((element as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content
                } ?: "#$index"
            } else {
                node = (current as? JsonObject)?.get(segment)
                segment
            }
        }
    }

    companion object {
        fun handles(file: File): Boolean = ConfigFileKind.of(file) != null
    }
}

enum class ConfigFileKind(val suffix: String, val hintKey: String) {
    CHARACTER(".character.json", "lbl.config.applies_on_play"),
    CONTROLLER(".controller.json", "lbl.config.applies_on_play"),

    SKELETON(".skeleton.json", "lbl.config.applies_on_play"),
    ACTIONS(".actions.json", "lbl.config.actions_reload"),
    SURFACE(".sksurface", "lbl.config.surface_reload");

    companion object {
        fun of(file: File): ConfigFileKind? = file.name.lowercase().let { name -> entries.firstOrNull { name.endsWith(it.suffix) } }
    }
}

class ConfigFileInspector(
    private val strings: StringManager,
    private val save: (File, String) -> Boolean = AssetOps::writeConfigFile,
    private val applied: (File, ConfigFileKind?) -> Unit = { _, _ -> },
) : FileInspector {
    private val draft = ConfigFileDraft()
    private val loaded = LoadedFile()

    override fun handles(file: File): Boolean = ConfigFileDraft.handles(file)

    override fun render(file: File) {
        loaded.refresh(file, draft.file) { draft.show(file, it) }

        FileInspectorRows.header(Icons.SLIDERS, file, strings.getString(ConfigFileKind.of(file)?.hintKey ?: "lbl.config.applies_on_play"))
        draft.error?.let {
            MImGui.warningText("${Icons.INFO} ${strings.getString("lbl.config.invalid", it)}")
            return
        }

        draft.fields.groupBy { it.section }.forEach { (section, fields) ->
            if (ImGui.collapsingHeader("$section###cfg_section_$section")) {
                fields.forEach(::row)
            }
        }

        ImGui.spacing()
        FileInspectorRows.revertApply(strings, "btn.config", draft.dirty, revert = draft::revert) { apply(file) }
    }

    private fun apply(file: File) {
        val saved = save(file, draft.text())
        if (saved) {
            draft.applied()
            loaded.saved(file)
            applied(file, ConfigFileKind.of(file))
        }
    }

    private fun row(field: ConfigField) {
        MImGui.propertyRow(field.label) {
            val id = "##cfg_${field.path}"
            when (field.kind) {
                ConfigField.Kind.BOOL -> {
                    val flag = ImBoolean(field.value.content.toBoolean())
                    if (ImGui.checkbox(id, flag)) draft.set(field.path, JsonPrimitive(flag.get()))
                }
                ConfigField.Kind.NUMBER -> {
                    val number = ImDouble(field.value.content.toDoubleOrNull() ?: 0.0)
                    if (NumberFields.inputDouble(id, number, format = "%.4g")) {
                        draft.set(field.path, ConfigField.number(number.get()))
                    }
                }
                ConfigField.Kind.TEXT -> {
                    val text = textBuffer(field.value.content)
                    if (ImGui.inputText(id, text)) draft.set(field.path, JsonPrimitive(text.get()))
                }
            }
        }
    }
}
