package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.DefinitionSetChange
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import kotlinx.serialization.SerializationException
import java.io.File

internal class GameDataFormat<T>(
    val fileName: String,
    val setName: String,
    val empty: T,
    val decode: (String) -> T,
    val encode: (T) -> String,
    val validate: (T) -> List<String>,
)

internal open class GameDataFile<T>(private val format: GameDataFormat<T>) {
    class Loaded<T>(
        val file: File,
        private val stamp: Long,
        private val length: Long,
        val set: T,
        val problems: List<String>,
    ) {
        fun isCurrent(file: File) = this.file == file && stamp == file.lastModified() && length == file.length()
    }

    private var last: Loaded<T>? = null

    fun of(session: EditorSession): File =
        File(
            ProjectLayout.assetsDir(session.project.getProjectDirectory()),
            "${AssetFolder.DATA.dirName}/${format.fileName}",
        )

    fun load(file: File): Loaded<T> {
        if (!file.isFile) return Loaded(file, 0L, 0L, format.empty, emptyList())
        return last?.takeIf { it.isCurrent(file) } ?: loaded(file, decode(file)).also { last = it }
    }

    fun loadValid(file: File): T {
        val loaded = load(file)
        if (loaded.problems.isNotEmpty()) {
            throw OpFailure("${file.name} cannot be used: ${loaded.problems.joinToString("; ")}")
        }
        return loaded.set
    }

    fun write(file: File, set: T) {
        file.parentFile?.mkdirs()
        file.writeText(format.encode(set))
        last = loaded(file, set)
    }

    fun change(file: File, before: T, after: T, define: (T) -> Unit) =
        DefinitionSetChange(file, before, after, format.encode, define)

    fun forget() {
        last = null
    }

    private fun loaded(file: File, set: T) =
        Loaded(file, file.lastModified(), file.length(), set, format.validate(set))

    private fun decode(file: File): T = try {
        format.decode(file.readText())
    } catch (e: SerializationException) {
        throw OpFailure("${file.name} is not a valid ${format.setName}: ${e.message}").apply { initCause(e) }
    }
}
