package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import kotlinx.serialization.SerializationException
import java.io.File

internal object SkillSetFile {
    class Loaded(val file: File, private val stamp: Long, private val length: Long, val set: SkillSet) {
        val problems: List<String> = set.validate()

        fun isCurrent(file: File) = this.file == file && stamp == file.lastModified() && length == file.length()
    }

    private var last: Loaded? = null

    fun of(session: EditorSession): File =
        File(
            ProjectLayout.assetsDir(session.project.getProjectDirectory()),
            "${AssetFolder.DATA.dirName}/${SkillSet.FILE_NAME}",
        )

    fun load(file: File): Loaded {
        if (!file.isFile) return Loaded(file, 0L, 0L, SkillSet())
        return last?.takeIf { it.isCurrent(file) }
            ?: Loaded(file, file.lastModified(), file.length(), decode(file)).also { last = it }
    }

    fun write(file: File, set: SkillSet) {
        file.parentFile?.mkdirs()
        file.writeText(set.encode())
        last = Loaded(file, file.lastModified(), file.length(), set)
    }

    fun forget() {
        last = null
    }

    private fun decode(file: File): SkillSet = try {
        SkillSet.decode(file.readText())
    } catch (e: SerializationException) {
        throw OpFailure("${file.name} is not a valid skill set: ${e.message}").apply { initCause(e) }
    }
}
