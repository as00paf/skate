package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.AchievementSetFile
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.platform.Achievements
import java.io.File

class EditAchievementsCommand(
    file: File,
    private val achievements: AchievementService,
    before: AchievementSet,
    after: AchievementSet,
) : EditDataFileCommand<AchievementSet>(file, before, after, AchievementSetFile::write, achievements::define) {
    private var droppedProgress: SaveGame? = null

    override fun execute() {
        val progress = achievements.snapshot()
        super.execute()
        droppedProgress = progress.takeUnless { it.progress().contentEquals(achievements.snapshot().progress()) }
    }

    override fun undo() {
        super.undo()
        AchievementSetFile.forget()
        if (keptFiles.isEmpty()) droppedProgress?.let(achievements::read)
    }
}

sealed class AchievementStateCommand(
    protected val achievements: AchievementService,
    private val steam: Achievements,
    private val id: String?,
    private val unlocked: Boolean,
) : Command {
    protected val targets: List<AchievementDefinition> = achievements.all.filter { id == null || it.id == id }
    private val before = achievements.snapshot()
    private val steamNames = targets.mapNotNull { it.steamName }.distinct().filter { steam.isUnlocked(it) != unlocked }

    val isNoOp: Boolean get() = steamNames.isEmpty() && targets.all(::isSettled)

    protected abstract fun isSettled(definition: AchievementDefinition): Boolean

    protected abstract fun change()

    override fun execute() {
        change()
        steamNames.forEach { setSteam(it, unlocked) }
    }

    override fun undo() {
        achievements.read(before)
        steamNames.forEach { setSteam(it, !unlocked) }
    }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = id ?: "*"

    private fun setSteam(name: String, state: Boolean) {
        if (state) steam.unlock(name) else steam.clear(name)
    }
}

class UnlockAchievementCommand(achievements: AchievementService, steam: Achievements, id: String) :
    AchievementStateCommand(achievements, steam, id, unlocked = true) {
    override fun isSettled(definition: AchievementDefinition) = achievements.isUnlocked(definition.id)

    override fun change() = targets.forEach { achievements.unlock(it.id) }
}

class ResetAchievementCommand(achievements: AchievementService, steam: Achievements, private val only: String?) :
    AchievementStateCommand(achievements, steam, only, unlocked = false) {
    override fun isSettled(definition: AchievementDefinition) =
        achievements.progress(definition.id) == 0 && !achievements.isUnlocked(definition.id)

    override fun change() = achievements.reset(only)
}

private fun AchievementService.snapshot() = SaveGame().also(::write)

private fun SaveGame.progress(): ByteArray? = this[AchievementService.SECTION]
