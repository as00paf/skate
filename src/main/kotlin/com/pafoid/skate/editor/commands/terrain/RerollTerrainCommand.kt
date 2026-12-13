package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.assets.terrain.TerrainAssetStore
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.assets.terrain.TerrainDocument
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import java.io.File

/** Rerolls a terrain that has sculpted or painted chunks, after the inspector's warning. */
class RerollTerrainCommand(
    private val terrain: TerrainComponent,
    val discardEdits: Boolean,
    private val folder: File?,
    private val save: (TerrainComponent) -> Unit,
    private val invalidate: (String) -> Unit = TerrainAssets::invalidate,
) : Command {
    private var removed: Map<String, ByteArray> = emptyMap()

    override fun execute() {
        if (!discardEdits) {
            terrain.seedOffset++
            save(terrain)
            return
        }
        val store = folder?.let(::TerrainAssetStore)
        removed = store?.regionsDir?.listFiles()?.filter { it.isFile }?.associate { it.name to it.readBytes() }.orEmpty()
        removed.keys.forEach { File(store!!.regionsDir, it).delete() }
        terrain.runtime.discardEdits()
        terrain.seedOffset++
        writeDocument(store)
    }

    override fun undo() {
        if (!discardEdits) {
            terrain.seedOffset--
            save(terrain)
            return
        }
        val store = folder?.let(::TerrainAssetStore)
        if (store != null && removed.isNotEmpty()) {
            store.regionsDir.mkdirs()
            removed.forEach { (name, bytes) -> File(store.regionsDir, name).writeBytes(bytes) }
        }
        terrain.seedOffset--
        writeDocument(store)
        // Rebuilds from the restored records
        terrain.runtime.discardEdits()
    }

    /** The asset's document follows the seed offset, or a rebuild would apply the old one back over the component. */
    private fun writeDocument(store: TerrainAssetStore?) {
        store ?: return
        store.saveDocument(TerrainDocument.of(terrain))
        terrain.asset.takeIf { it.isNotBlank() }?.let(invalidate)
    }

    override fun getDisplayName(): String = if (discardEdits) "Discard Terrain Edits and Reroll" else "Reroll Terrain"
    override fun getTargetName(): String? = terrain.gameObject?.name
}
