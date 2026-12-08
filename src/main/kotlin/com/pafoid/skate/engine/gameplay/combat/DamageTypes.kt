package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import kotlinx.serialization.Serializable
import java.io.File

/**
 * One damage type (GPL-45). Hits and resistances name it by [id] (`HitEvent.type`, `HealthComponent.resistances`,
 * the `resist.<id>` item stats); [nameKey] is the game string key of its display name, [description] a note for
 * designers.
 */
@Serializable
data class DamageTypeDef(val id: String, val nameKey: String = "", val description: String = "")

/**
 * The damage types a project declares, stored as `*.damage.json` in `Assets/Data/` (GPL-45). Damage types stay
 * free-form strings at runtime ([DamageMath]): this list is what the editor offers wherever a type is picked.
 */
@Serializable
data class DamageTypeSet(val types: List<DamageTypeDef> = emptyList()) {
    val ids: List<String> get() = types.map { it.id }

    /** Adds a type named `damage`, `damage2`, ... (the first id free here and among the built-in types). */
    fun added(): DamageTypeSet {
        val taken = ids.toSet() + DamageTypes.BUILT_IN.map { it.id }
        val id = generateSequence(1) { it + 1 }.map { if (it == 1) "damage" else "damage$it" }.first { it !in taken }
        return copy(types = types + DamageTypeDef(id))
    }

    fun replaced(index: Int, type: DamageTypeDef): DamageTypeSet =
        if (index !in types.indices) this else copy(types = types.toMutableList().also { it[index] = type })

    fun removed(index: Int): DamageTypeSet =
        if (index !in types.indices) this else copy(types = types.filterIndexed { i, _ -> i != index })

    /** What stops the set from being saved, as `(problem, index)`: a blank id, an id with spaces, an id used twice. */
    fun problems(): List<Pair<Problem, Int>> = types.flatMapIndexed { i, t ->
        when {
            t.id.isBlank() -> listOf(Problem.BLANK_ID to i)
            t.id.any(Char::isWhitespace) -> listOf(Problem.SPACE_IN_ID to i)
            types.indexOfFirst { it.id == t.id } != i -> listOf(Problem.DUPLICATE_ID to i)
            else -> emptyList()
        }
    }

    enum class Problem { BLANK_ID, SPACE_IN_ID, DUPLICATE_ID }

    fun toJson(): String = CharacterConfigs.json.encodeToString(serializer(), this) + "\n"

    companion object {
        const val EXTENSION = ".damage.json"

        fun fromJson(text: String): DamageTypeSet = CharacterConfigs.json.decodeFromString(serializer(), text)

        fun handles(file: File): Boolean = file.name.lowercase().endsWith(EXTENSION)
    }
}

/** The damage types to offer in the editor: the engine's own, then every project `*.damage.json` (GPL-45). */
object DamageTypes {
    /** A hit's type when its sender names none (`HitEvent`). */
    const val PHYSICAL = "physical"

    /** Damage from collisions and explosions on destructible props (`DAMAGE_TYPE_IMPACT`). */
    const val IMPACT = "impact"

    val BUILT_IN = listOf(DamageTypeDef(PHYSICAL), DamageTypeDef(IMPACT))

    /** The project's damage-type files, in `Assets/Data/` and below, in path order. */
    fun projectFiles(projectRoot: File?): List<File> {
        val dir = projectRoot?.let { ProjectLayout.typeDir(it, AssetFolder.DATA) } ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown().filter { it.isFile && DamageTypeSet.handles(it) }.sortedBy { it.path }.toList()
    }

    /** Built-in types, then the project's; an id is listed once (the first wins). Unreadable files are skipped. */
    fun all(projectRoot: File?, read: (File) -> String? = { runCatching { it.readText() }.getOrNull() }): List<DamageTypeDef> {
        val project = projectFiles(projectRoot).flatMap { file ->
            read(file)?.let { runCatching { DamageTypeSet.fromJson(it).types }.getOrNull() }.orEmpty()
        }
        return (BUILT_IN + project).filter { it.id.isNotBlank() }.distinctBy { it.id }
    }

    fun ids(projectRoot: File?): List<String> = all(projectRoot).map { it.id }
}
