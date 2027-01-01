package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.assets.surface.SurfaceAsset
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.audio.SurfaceSounds
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.gameplay.combat.DamageTypeSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import java.io.File

enum class NewGameplayAsset(
    val folder: AssetFolder,
    val baseName: String,
    val extension: String,
    private val subfolder: String = "",
    private val tab: AssetFolder = folder,
) {
    ITEM(AssetFolder.ITEMS, "NewItem", ItemDatabase.EXTENSION),
    DAMAGE_TYPES(AssetFolder.DATA, "DamageTypes", DamageTypeSet.EXTENSION),
    SURFACE(
        AssetFolder.DATA, "NewSurface", ".${SurfaceAsset.EXTENSION}", SurfaceAsset.FOLDER, tab = AssetFolder.SOUNDS,
    );

    fun newFile(projectRoot: File): File {
        val dir = File(ProjectLayout.typeDir(projectRoot, folder), subfolder)
        return generateSequence(0) { it + 1 }
            .map { File(dir, "$baseName${if (it == 0) "" else it.toString()}$extension") }
            .first { !it.exists() }
    }

    fun content(file: File): String = when (this) {
        ITEM -> engineJson.encodeToString(ItemDef.serializer(), ItemDef(idFor(file))) + "\n"
        DAMAGE_TYPES -> starterDamageTypes().toJson()
        SURFACE -> starterSurface(idFor(file))
    }

    fun request(projectRoot: File, events: EventSystem): File? {
        val file = newFile(projectRoot)
        EditorViews.project.createFile(file.absolutePath, false, content(file))
        if (!file.isFile) return null
        EditorViews.projectFiles.reveal(file.absolutePath)
        events.publish(FileSystemEvent.FileSelected(file.absolutePath))
        return file
    }

    companion object {
        fun idFor(file: File): String = file.name.substringBefore('.')
            .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

        fun forFolder(folder: AssetFolder): NewGameplayAsset? = entries.firstOrNull { it.tab == folder }
    }
}

private fun starterSurface(id: String): String {
    val base = SurfaceTypes.CONCRETE
    val sounds = SurfaceSoundKind.entries.associate { it.suffix to SurfaceSounds.placeholderClips(base, it) }
    val surface = SurfaceAsset(
        id = id,
        base = base.id,
        friction = base.friction,
        rollingResistance = base.rollingResistance,
        skateGrip = base.skateGrip,
        pushable = base.pushable,
        sounds = sounds.filterValues { it.isNotEmpty() },
    )
    return SurfaceAsset.encode(surface) + "\n"
}
