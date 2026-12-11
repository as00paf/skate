package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.combat.DamageTypeSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import java.io.File

/**
 * New Item and New Damage Types, from the Asset Browser's Items and Data tabs: a file with a free name in the project's
 * folder, created through the undoable create, then revealed and selected so the Properties window shows its inspector
 * ([ItemFileInspector], [DamageTypeFileInspector]).
 */
enum class NewGameplayAsset(val folder: AssetFolder, val baseName: String, val extension: String) {
    ITEM(AssetFolder.ITEMS, "NewItem", ItemDatabase.EXTENSION),
    DAMAGE_TYPES(AssetFolder.DATA, "DamageTypes", DamageTypeSet.EXTENSION);

    fun newFile(projectRoot: File): File {
        val dir = ProjectLayout.typeDir(projectRoot, folder)
        return generateSequence(0) { it + 1 }
            .map { File(dir, "$baseName${if (it == 0) "" else it.toString()}$extension") }
            .first { !it.exists() }
    }

    fun content(file: File): String = when (this) {
        ITEM -> CharacterConfigs.json.encodeToString(ItemDef.serializer(), ItemDef(idFor(file))) + "\n"
        DAMAGE_TYPES -> starterDamageTypes().toJson()
    }

    fun request(projectRoot: File, events: EventSystem): File? {
        val file = newFile(projectRoot)
        events.publish(ProjectEvent.CreateFileRequested(file.absolutePath, false, content(file)))
        if (!file.isFile) return null
        events.publish(FileSystemEvent.RevealInProject(file.absolutePath))
        events.publish(FileSystemEvent.FileSelected(file.absolutePath))
        return file
    }

    companion object {
        fun idFor(file: File): String = file.name.removeSuffix(ItemDatabase.EXTENSION)
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

        fun forFolder(folder: AssetFolder): NewGameplayAsset? = entries.firstOrNull { it.folder == folder }
    }
}
