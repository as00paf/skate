package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.DefinitionSetChange
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.RenameDefinitionCommand
import com.pafoid.skate.editor.commands.project.SceneFileIds
import com.pafoid.skate.editor.commands.project.SceneIds
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

internal class DefinitionRename(
    private val noun: String,
    private val change: IdChange,
    private val ids: List<String>,
    private val scenes: SceneIds? = null,
) {
    fun run(session: EditorSession, sets: List<DefinitionSetChange<*>>): OpResult {
        refusal(session)?.let { throw OpFailure(it) }
        if (change.from == change.to) return edited(false)
        val inFiles = scenes?.let { SceneFileIds(it, change, session.engine.serializer.json) }
        val files = inFiles?.let { sceneFiles(session, it) }.orEmpty()
        val edits = scenes?.let { ids -> session.scenes.flatMap { ids.editsIn(it, change) } }.orEmpty()
        session.execute(RenameDefinitionCommand(change, sets.filterNot { it.isNoOp }, edits, files, inFiles))
        val scripts = scriptsNaming(session, change.from)
        if (scripts.isNotEmpty()) {
            session.engine.logger.log(
                "$noun '${change.from}' is now '${change.to}', but these scripts still use the old id: " +
                    scripts.joinToString(),
                LogLevel.WARN,
            )
        }
        return OpResult.Ok(buildJsonObject {
            put("changed", true)
            putJsonArray("scripts") { scripts.forEach { add(it) } }
        })
    }

    private fun refusal(session: EditorSession): String? = when {
        change.from !in ids ->
            "$noun '${change.from}' is not defined (defined: ${ids.joinToString().ifEmpty { "none" }})"
        change.to.isBlank() || change.to != change.to.trim() -> "The new id is blank, or starts or ends with a space"
        change.to != change.from && change.to in ids -> "$noun '${change.to}' is already defined"
        change.to.any { it in RESERVED } ->
            "An id cannot have any of these characters: ${RESERVED.toList().joinToString(" ")}"
        session.scenes.any { it.isRunning } -> "The game is playing: stop it to rename '${change.from}'"
        else -> null
    }

    private fun sceneFiles(session: EditorSession, ids: SceneFileIds): List<File> {
        val dir = session.project.getProjectDirectory()
        val open = session.scenes.mapNotNull { it.savedFile }.toSet()
        return listOf(ProjectLayout.scenesDir(dir), ProjectLayout.assetsDir(dir))
            .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension in SCENE_FILES } }
            .map { it.absoluteFile.normalize() }
            .distinct()
            .filter { it !in open && names(ids, it) }
    }

    private fun names(ids: SceneFileIds, file: File): Boolean = try {
        ids.renamed(file.readText()) != null
    } catch (e: IllegalArgumentException) {
        throw OpFailure("${file.name} cannot be read, so nothing was renamed: ${e.message}").apply { initCause(e) }
    }

    private fun scriptsNaming(session: EditorSession, id: String): List<String> {
        val root = session.project.getProjectDirectory()
        val builds = ProjectLayout.buildsDir(root)
        return root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.name !in NOT_SOURCES && it != builds) }
            .filter { it.isFile && it.extension in SCRIPT_FILES }
            .filter { file -> file.readText().let { "\"$id\"" in it || "'$id'" in it } }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
    }

    companion object {
        const val RESERVED = ",=/"
        const val SCRIPTS_DOC = "Scripts are not changed: the result lists those that still name the old id"
        val newIdParam = OpParam("id", OpParamType.STRING, required = true, doc = "The new id, not used yet")

        private val SCENE_FILES = setOf("scene", PrefabStore.EXTENSION)
        private val SCRIPT_FILES = setOf("kts", "kt", "ts", "js", "lua")
        private val NOT_SOURCES = setOf("build", "node_modules")
    }
}
