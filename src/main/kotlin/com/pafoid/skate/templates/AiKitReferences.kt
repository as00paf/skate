package com.pafoid.skate.templates

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OperationDocs
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.ui.windows.scene.ComponentCategory
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.scripting.completion.ApiIndex
import com.pafoid.skate.engine.scripting.completion.apiIndexFromReflection
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import java.lang.reflect.Field
import java.util.Properties

/** The generated tables of the AI kit, each rendered from an engine registry so it cannot drift from the engine. */
object AiKitReferences {
    /** `{{ops:physics,entity.createUi}}`: every operation of an area, or one operation by id, grouped by area. */
    fun operations(items: List<String>): String {
        val ops = items.flatMap { item ->
            if ('.' in item) listOf(EditorOperations.find(item) ?: error("Unknown operation '$item'"))
            else EditorOperations.all.filter { it.area == item }.ifEmpty { error("Unknown operation area '$item'") }
        }.distinctBy { it.id }
        return buildString {
            appendLine("Run one with `skate op <id> <project> --<option> <value>`, or call the MCP tool named after the id with")
            appendLine("`.` as `_`. Kinds: `query` reads only; `edit` is undoable; `file` writes files and cannot be undone;")
            append("`async` waits for work that completes later.")
            ops.groupBy { it.area }.toSortedMap().forEach { (area, list) ->
                appendLine()
                appendLine()
                append("## $area")
                list.sortedBy { it.id }.forEach { op ->
                    appendLine()
                    appendLine()
                    append(OperationDocs.section(op, level = 3).trimEnd())
                }
            }
        }
    }

    /** `{{opIndex}}`: one row per operation, with the skills that document it. */
    fun operationIndex(): String = buildString {
        appendLine("| Operation | Kind | Skill | Description |")
        append("|-----------|------|-------|-------------|")
        EditorOperations.all.sortedBy { it.id }.forEach { op ->
            val skills = AiKitManifest.skills.filter { op.area in it.areas } + AiKitManifest.skills.filter { op.id in it.ops }
            appendLine()
            append("| `${op.id}` | ${OperationDocs.kind(op)} | ${skills.joinToString(", ") { it.name }} | ${OperationDocs.cell(OperationDocs.firstSentence(op.description))} |")
        }
    }

    class CatalogEntry(val type: Class<out Component>, val category: ComponentCategory, val create: () -> Component)

    /** The engine's components that Add Component and `component.add` create; components a game registers are not the engine's. */
    val catalog: List<CatalogEntry> by lazy {
        ComponentType.entries.filter { it.addable }.mapNotNull { type ->
            type.instantiate()?.let { sample -> CatalogEntry(sample.javaClass, ComponentCategory.of(type)) { type.instantiate()!! } }
        }.sortedBy { it.type.simpleName }
    }

    /** `{{components:physics,ui}}`: by group, each component with its fields, types, defaults and inspector tooltips. */
    fun components(categories: List<String>): String = buildString {
        append("Add one with `component.add --type <Type>`, set a field with `component.set`. A default shown as `-` differs per instance.")
        categories.forEach { id ->
            val category = ComponentCategory.entries.firstOrNull { it.id == id } ?: error("Unknown component group '$id'")
            appendLine()
            appendLine()
            append("## ${strings[category.nameKey] ?: category.id}")
            catalog.filter { it.category == category }.forEach { entry -> append(component(entry)) }
        }
    }

    private fun component(entry: CatalogEntry): String = buildString {
        val name = entry.type.simpleName
        appendLine()
        appendLine()
        append("### `$name`")
        strings["component.$name"]?.takeIf { it != name }?.let { append(" ($it)") }
        val fields = ComponentValues.fields(entry.type)
        if (fields.isEmpty()) return@buildString
        val a = entry.create()
        val b = entry.create()
        appendLine()
        appendLine()
        appendLine("| Field | Type | Default | Description |")
        append("|-------|------|---------|-------------|")
        fields.forEach { f ->
            val first = value(f.get(a))
            val default = if (first == value(f.get(b))) first else "-"
            val doc = strings["component.$name.${f.name}.tooltip"] ?: strings["component.$name.${f.name}"] ?: ""
            appendLine()
            append("| `${f.name}` | ${typeName(f)} | ${default.let { if (it.isEmpty()) "" else "`$it`" }} | ${OperationDocs.cell(doc)} |")
        }
        allowedValues[name]?.forEach { (field, values) ->
            appendLine()
            appendLine()
            append("`$field` values: $values")
        }
    }

    /** Allowed values of nested string fields the table cannot show, per component, read from the engine registry. */
    private val allowedValues: Map<String, List<Pair<String, String>>> by lazy {
        val roles = (0..4).map { SurfaceTypes.forLayerRole(it).id }
        mapOf(
            TerrainComponent::class.java.simpleName to listOf(
                "layers[].surface" to SurfaceTypes.BUILT_IN.joinToString(", ") { "`\"${it.id}\"`" } +
                    ", or the id of a project `.sksurface`. Empty (`\"\"`) uses the layer's default by index: " +
                    roles.dropLast(1).joinToString(", ") + ", then ${roles.last()} for the rest. " +
                    "Unknown ids read as concrete.",
            ),
        )
    }

    private val PACKAGE = Regex("\\b(?:[a-z_][a-z0-9_]*\\.)+(?=[A-Z0-9])")
    private val PRIMITIVES = mapOf(
        "float" to "Float", "int" to "Int", "boolean" to "Boolean", "double" to "Double", "long" to "Long",
        "short" to "Short", "byte" to "Byte", "char" to "Char",
    )

    private fun typeName(f: Field): String {
        val raw = f.genericType.typeName.replace(PACKAGE, "").replace('$', '.')
        return PRIMITIVES[raw] ?: raw.replace("Integer", "Int").replace("? extends ", "")
    }

    private fun num(v: Float) = if (v == v.toLong().toFloat()) "${v.toLong()}" else v.toString()

    private fun value(v: Any?): String = when (v) {
        null -> "null"
        is String -> "\"$v\"".takeIf { it.length <= 40 } ?: ""
        is Float -> num(v)
        is Double -> num(v.toFloat())
        is Number, is Boolean, is Char -> v.toString()
        is Enum<*> -> v.name
        is Vector2f -> "(${num(v.x)}, ${num(v.y)})"
        is Vector3f -> "(${num(v.x)}, ${num(v.y)}, ${num(v.z)})"
        is Vector4f -> "(${num(v.x)}, ${num(v.y)}, ${num(v.z)}, ${num(v.w)})"
        is Quaternionf -> "(${num(v.x)}, ${num(v.y)}, ${num(v.z)}, ${num(v.w)})"
        is Collection<*> -> if (v.isEmpty()) "[]" else ""
        is Map<*, *> -> if (v.isEmpty()) "{}" else ""
        else -> ""
    }.replace("|", "\\|")

    /** `{{scriptApi}}`: every script API type and member, from the same index the script editor completes from. */
    fun scriptApi(index: ApiIndex = apiIndexFromReflection()): String = buildString {
        append("Scripts reach the engine through ${index.roots.entries.joinToString { "`${it.key}` (`${it.value}`)" }}.")
        val roots = index.roots.values.toSet()
        index.types.sortedWith(compareBy({ it.name !in roots }, { it.name })).forEach { type ->
            appendLine()
            appendLine()
            appendLine("## `${type.name}`")
            appendLine()
            appendLine("| Member | Signature | Description |")
            append("|--------|-----------|-------------|")
            type.members.forEach { m ->
                appendLine()
                append("| `${m.name}` | `${m.signature.replace("|", "\\|")}` | ${OperationDocs.cell(m.doc.orEmpty())} |")
            }
        }
    }

    /** `{{templates}}`: the templates `skate create --template` and `project.create` accept. */
    fun templates(): String = buildString {
        appendLine("| Id | Name | Scenes | Description |")
        append("|----|------|--------|-------------|")
        TemplateRegistry.all().forEach { t ->
            appendLine()
            append("| `${t.id}` | ${strings[t.nameKey] ?: t.id} | ${t.sceneNames.joinToString(", ")} | ${OperationDocs.cell(strings[t.descriptionKey].orEmpty())} |")
        }
    }

    /** `{{skills}}`: the hub's table of skills and when to read each one. */
    fun skills(descriptions: Map<String, String>): String = buildString {
        appendLine("| Skill | Read it when you work on |")
        append("|-------|--------------------------|")
        AiKitManifest.skills.forEach { s ->
            appendLine()
            append("| [`${s.name}`](${s.folder}/SKILL.md) | ${OperationDocs.cell(useFor(descriptions[s.name].orEmpty()))} |")
        }
    }

    /** `{{agents}}`: the hub's table of agents. */
    fun agents(): String = buildString {
        appendLine("| Agent | Job |")
        append("|-------|-----|")
        AiKitManifest.agents.forEach { a ->
            appendLine()
            append("| `${a.name}` | ${OperationDocs.cell(a.description)} |")
        }
    }

    /** The `Use for ...` sentence of a skill description, without the prefix. */
    fun useFor(description: String): String {
        val start = description.indexOf("Use for ")
        if (start < 0) return description
        val rest = description.substring(start + "Use for ".length)
        val end = rest.indexOf(". ").takeIf { it >= 0 } ?: rest.length
        return rest.substring(0, end).removeSuffix(".").replaceFirstChar { it.uppercase() }
    }

    /** English editor strings (component and template names, field tooltips), read straight from the tables. */
    val strings: Map<String, String> by lazy {
        val dir = EditorResources.dir("strings") ?: return@lazy emptyMap()
        val locale = Regex(".*_[a-z]{2}\\.properties")
        dir.listFiles { f: File -> f.name.endsWith(".properties") && !f.name.matches(locale) }.orEmpty()
            .sortedBy { it.name }
            .flatMap { file ->
                Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }.let { p -> p.stringPropertyNames().map { it to p.getProperty(it) } }
            }.toMap()
    }
}
