package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import java.io.File

/** Replaces the game's quest definitions: writes the `.quests` file and gives the set to the running service. */
class EditQuestsCommand(file: File, quests: QuestService, before: QuestSet, after: QuestSet) :
    SetValueCommand<QuestSet>(
        before,
        after,
        { file.name },
        { set ->
            file.parentFile?.mkdirs()
            file.writeText(set.encode())
            quests.define(set)
        },
    )

/** Runs [change] on the quest service; undo puts back the quest state, progress and counters it had before. */
class QuestStateCommand(
    private val quests: QuestService,
    private val target: String,
    private val change: (QuestService) -> Unit,
) : Command {
    private val before = SaveGame().also { quests.write(it) }

    override fun execute() = change(quests)

    override fun undo() = quests.read(before)

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = target
}
