package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ui.AchievementToastSystem
import com.pafoid.skate.engine.ui.QuestUiSystem
import java.io.File
import java.nio.file.Files

object RunSaves {
    const val PLAY_DIR = "Saves"
    private const val DIR_PREFIX = "skate-run-saves-"

    fun redirect(engine: Engine, projectName: String?): File? {
        val name = projectName ?: return null
        val dir = Files.createTempDirectory(DIR_PREFIX).toFile()
        engine.openGameSaves(name, dir)
        return dir
    }

    fun startEmpty(engine: Engine) {
        val store = engine.gameSaves?.store?.takeIf { it.directory.name.startsWith(DIR_PREFIX) } ?: return
        store.slots().forEach(store::delete)
        engine.systemManager.getSystem<AchievementToastSystem>()?.queue?.clear()
        engine.systemManager.getSystem<QuestUiSystem>()?.queue?.clear()
        val empty = SaveGame()
        listOf(engine.achievements, engine.quests, engine.skills, engine.currency, engine.shops)
            .forEach { it.read(empty) }
        engine.systemManager.getSystem<InputSystem>()?.playerBindings?.resetAll()
    }

    fun delete(dir: File?) {
        dir?.deleteRecursively()
    }

    fun playDir(outDir: File): File = File(outDir, PLAY_DIR)
}
