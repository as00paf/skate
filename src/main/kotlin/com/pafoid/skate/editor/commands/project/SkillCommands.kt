package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.SkillSetFile
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import java.io.File

class EditSkillsCommand(
    file: File,
    skills: SkillService,
    before: SkillSet,
    after: SkillSet,
) : EditDataFileCommand<SkillSet>(file, before, after, SkillSetFile::write, skills.definingFrom(before)) {
    override fun undo() {
        super.undo()
        SkillSetFile.forget()
    }
}

class SkillProgressCommand(
    private val skills: SkillService,
    private val target: String,
    private val change: (SkillService) -> Unit,
) : Command {
    private val before = skills.snapshot()

    override fun execute() = change(skills)

    override fun undo() = skills.read(before)

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = target
}

internal fun SkillService.definingFrom(before: SkillSet): (SkillSet) -> Unit {
    var dropped: SaveGame? = null
    return { set ->
        if (set == before) {
            define(set)
            dropped?.let(::read)
        } else {
            val progress = snapshot()
            define(set)
            dropped = progress.takeUnless { it.skills().contentEquals(snapshot().skills()) }
        }
    }
}

private fun SkillService.snapshot() = SaveGame().also(::write)

private fun SaveGame.skills(): ByteArray? = this[SkillService.SECTION]
