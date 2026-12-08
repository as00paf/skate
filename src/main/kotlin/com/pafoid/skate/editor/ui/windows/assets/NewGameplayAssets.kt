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
 * New Item and New Damage Types (GPL-45), from the Asset Browser's Items and Data tabs: a file with a free name in
 * the project's folder, created through the undoable create, then revealed and selected so the Properties window
 * shows its inspector ([ItemFileInspector], [DamageTypeFileInspector]).
 */
enum class NewGameplayAsset(val folder: AssetFolder, val baseName: String, val extension: String) {
    ITEM(AssetFolder.ITEMS, "NewItem", ItemDatabase.EXTENSION),
    DAMAGE_TYPES(AssetFolder.DATA, "DamageTypes", DamageTypeSet.EXTENSION);

    /** `<folder>/<baseName>[n]<extension>` in [projectRoot] that does not exist yet. */
    fun newFile(projectRoot: File): File {
        val dir = ProjectLayout.typeDir(projectRoot, folder)
        return generateSequence(0) { it + 1 }
            .map { File(dir, "$baseName${if (it == 0) "" else it.toString()}$extension") }
            .first { !it.exists() }
    }

    /** The new file's text: an item whose id is the file's name in snake case, or [starterDamageTypes]. */
    fun content(file: File): String = when (this) {
        ITEM -> CharacterConfigs.json.encodeToString(ItemDef.serializer(), ItemDef(idFor(file))) + "\n"
        DAMAGE_TYPES -> starterDamageTypes().toJson()
    }

    /** Creates the file and shows it; returns it, or null when the create failed (the handler reports it). */
    fun request(projectRoot: File, events: EventSystem): File? {
        val file = newFile(projectRoot)
        events.publish(ProjectEvent.CreateFileRequested(file.absolutePath, false, content(file)))
        if (!file.isFile) return null
        events.publish(FileSystemEvent.RevealInProject(file.absolutePath))
        events.publish(FileSystemEvent.FileSelected(file.absolutePath))
        return file
    }

    companion object {
        /** `NewItem2.item.json` -> `new_item2`. */
        fun idFor(file: File): String = file.name.removeSuffix(ItemDatabase.EXTENSION)
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

        /** What a tab of [folder] offers to create, or null. */
        fun forFolder(folder: AssetFolder): NewGameplayAsset? = entries.firstOrNull { it.folder == folder }
    }
}
