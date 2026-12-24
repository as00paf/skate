package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ui.AchievementToastSystem
import com.pafoid.skate.engine.ui.QuestUiSystem
import java.io.File
import java.nio.file.Files

/**
 * The save folder of a test run: `scene.run` and `scene.capture` engines and `project.play`'s game write
 * their saves (scripts' `ctx.saves`, the pause menu's Save) under a folder of their own, never in the player's real
 * save folder (`%APPDATA%\<game>\Saves`), so a run neither reads nor overwrites the player's progress.
 */
object RunSaves {
    /** Subfolder of a `project.play` output folder that the game saves in. */
    const val PLAY_DIR = "Saves"
    private const val DIR_PREFIX = "skate-run-saves-"

    /**
     * Points [engine]'s game saves, opened by its project, at a new temporary folder and returns it. The engine's
     * owner deletes it with [delete] once the engine is destroyed. Null when no project is open.
     */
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
    }

    /** Deletes a folder [redirect] made, after its engine is destroyed (which may write a last save). */
    fun delete(dir: File?) {
        dir?.deleteRecursively()
    }

    /** Where the game `project.play` starts saves, under its output folder [outDir]. */
    fun playDir(outDir: File): File = File(outDir, PLAY_DIR)
}
