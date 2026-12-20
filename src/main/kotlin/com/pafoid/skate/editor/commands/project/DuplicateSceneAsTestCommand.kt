package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.Project
import java.io.File

/** Copies the saved scene file [source] next to itself, adds the copy to [project] and flags it as a test scene. */
class DuplicateSceneAsTestCommand(
    private val project: Project,
    private val source: File,
) : Command {
    private var before: ProjectSceneList.State? = null

    /** The copy the last execute made; null before it and after undo. */
    var copy: File? = null
        private set

    override fun execute() {
        val dir = source.absoluteFile.parentFile
        val base = source.nameWithoutExtension
        val target = generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "${base}_Test.scene" else "${base}_Test$it.scene") }
            .first { !it.exists() }
        source.copyTo(target)
        before = ProjectSceneList.State.of(project)
        ProjectSceneList.add(project, target)
        TestScenes.setTest(project, target, true)
        copy = target
    }

    override fun undo() {
        val target = copy ?: return
        target.delete()
        before?.restore(project)
        copy = null
    }

    override fun getDisplayName(): String = "Duplicate Scene as Test"
    override fun getTargetName(): String? = source.nameWithoutExtension
}
