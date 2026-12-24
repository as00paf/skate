package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet

class EditSkillsCommand(
    fileName: String,
    private val skills: SkillService,
    before: SkillSet,
    after: SkillSet,
    private val write: (SkillSet) -> Unit,
) : SetValueCommand<SkillSet>(before, after, { fileName }, { set ->
    write(set)
    skills.define(set)
}) {
    private var droppedProgress: SaveGame? = null

    override fun execute() {
        val progress = skills.snapshot()
        super.execute()
        droppedProgress = progress.takeUnless { it.skills().contentEquals(skills.snapshot().skills()) }
    }

    override fun undo() {
        super.undo()
        droppedProgress?.let(skills::read)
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

private fun SkillService.snapshot() = SaveGame().also(::write)

private fun SaveGame.skills(): ByteArray? = this[SkillService.SECTION]
