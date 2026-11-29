package com.pafoid.skate.engine.scripting.api

/** Value type of a declared script parameter; values are stored as strings in `ScriptComponent.properties`. */
enum class ScriptParameterType {
    STRING, FLOAT, INT, BOOL;

    /** [raw] when it is a valid value of this type, in canonical form; otherwise null. */
    fun parse(raw: String): String? {
        val v = raw.trim()
        return when (this) {
            STRING -> raw
            FLOAT -> v.toFloatOrNull()?.takeIf { it.isFinite() }?.toString()
            INT -> v.toIntOrNull()?.toString()
            BOOL -> when (v.lowercase()) { "true" -> "true"; "false" -> "false"; else -> null }
        }
    }

    val zero: String get() = when (this) { STRING -> ""; FLOAT -> "0.0"; INT -> "0"; BOOL -> "false" }

    companion object {
        fun of(name: String): ScriptParameterType? = when (name.lowercase()) {
            "string" -> STRING
            "float", "double", "number" -> FLOAT
            "int", "integer", "long" -> INT
            "bool", "boolean" -> BOOL
            else -> null
        }
    }
}

/** One parameter a script declares for the inspector (SCR-08). [default] is already in canonical form. */
data class ScriptParameter(val name: String, val type: ScriptParameterType, val default: String) {
    /** [raw] if valid for [type], else [default]. */
    fun normalize(raw: String?): String = raw?.let(type::parse) ?: default
}

/**
 * Parameters are declared with one comment line each, the same in every script language, so the editor reads them
 * without compiling or running the script:
 *
 * ```
 * // @param speed: Float = 5.0      (Kotlin Script, TypeScript)
 * -- @param label: String = Hello   (Lua)
 * ```
 *
 * Types: `String`, `Float` (`Double`, `Number`), `Int` (`Integer`, `Long`), `Bool` (`Boolean`). The default is
 * optional (zero value of the type); a String default may be quoted. Unknown types, invalid defaults and repeated
 * names are ignored; the first declaration of a name wins.
 */
object ScriptParameters {
    private val directive = Regex("""^\s*(?://|--)\s*@param\s+([A-Za-z_]\w*)\s*:\s*(\w+)\s*(?:=\s*(.*?))?\s*$""")

    fun parse(source: String): List<ScriptParameter> {
        val seen = HashSet<String>()
        return source.lineSequence().mapNotNull { line ->
            val m = directive.matchEntire(line) ?: return@mapNotNull null
            val (name, typeName, rawDefault) = m.destructured
            val type = ScriptParameterType.of(typeName) ?: return@mapNotNull null
            val default = when {
                m.groups[3] == null -> type.zero
                type == ScriptParameterType.STRING -> unquote(rawDefault)
                else -> type.parse(rawDefault) ?: return@mapNotNull null
            }
            ScriptParameter(name, type, default).takeIf { seen.add(name) }
        }.toList()
    }

    /** [properties] with every declared parameter present and valid (defaults fill in); undeclared keys are kept. */
    fun resolve(declared: List<ScriptParameter>, properties: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap(properties)
        declared.forEach { out[it.name] = it.normalize(properties[it.name]) }
        return out
    }

    /** [properties] with [parameter] set to [raw] (normalized to its type), as the inspector commits it. */
    fun withValue(properties: Map<String, String>, parameter: ScriptParameter, raw: String): Map<String, String> =
        LinkedHashMap(properties).apply { put(parameter.name, parameter.normalize(raw)) }

    /** Stored keys no declared parameter uses any more (renamed or removed from the script), in stored order. */
    fun undeclared(declared: List<ScriptParameter>, properties: Map<String, String>): List<String> {
        val names = declared.mapTo(HashSet()) { it.name }
        return properties.keys.filter { it !in names }
    }

    private fun unquote(s: String): String =
        if (s.length >= 2 && (s[0] == '"' || s[0] == '\'') && s.last() == s[0]) s.substring(1, s.length - 1) else s
}
