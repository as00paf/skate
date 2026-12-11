package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.terrain.CreateTerrainAssetCommand
import com.pafoid.skate.engine.assets.terrain.TerrainAssetStore
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import java.io.File
import com.pafoid.skate.engine.ecs.GameObject

/**
 * Terrain asset plumbing for the terrain tools: creates the `.skterrain` asset a terrain needs before it can keep
 * sculpted or painted data, and saves it after strokes.
 */
class TerrainEditing(
    private val dataDir: () -> File?,
    private val register: (File) -> Unit,
    private val run: (Command) -> Unit,
    private val created: (TerrainComponent, File) -> Unit = { _, _ -> },
    /** Saves the asset; a null result means nothing was written (no writable folder). */
    private val saveAsset: (TerrainComponent) -> Any? = { TerrainAssets.save(it) },
    private val onError: (String) -> Unit = {},
) {
    fun save(terrain: TerrainComponent) {
        if (terrain.asset.isBlank()) return
        runCatching { saveAsset(terrain) }
            .onSuccess { if (it != null) TerrainPins.unpin(terrain.runtime) }
            .onFailure { onError("Terrain asset save failed: ${it.message}") }
    }

    fun createAsset(terrain: TerrainComponent): File? {
        val dir = dataDir() ?: return null
        dir.mkdirs()
        val name = assetName(terrain.gameObject?.name ?: "") { File(dir, "$it.${TerrainAssetStore.EXTENSION}").exists() }
        val folder = TerrainAssetStore.create(dir, name, terrain)
        register(folder)
        return folder
    }

    fun ensureAsset(terrain: TerrainComponent): Boolean {
        if (terrain.asset.isNotBlank()) return true
        val command = CreateTerrainAssetCommand(terrain, ::createAsset)
        run(command)
        command.folder?.let { created(terrain, it) }
        return terrain.asset.isNotBlank()
    }

    companion object {
        @Volatile
        var active: TerrainEditing? = null

        fun terrainsIn(root: GameObject): List<TerrainComponent> {
            val out = ArrayList<TerrainComponent>()
            fun walk(go: GameObject) {
                go.components.filterIsInstance<TerrainComponent>().firstOrNull()?.takeIf { it.enabled }?.let { out += it }
                go.children.forEach(::walk)
            }
            walk(root)
            return out
        }

        fun assetName(entityName: String, exists: (String) -> Boolean): String {
            val base = entityName.trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Terrain" }
            if (!exists(base)) return base
            var n = 2
            while (exists("${base}_$n")) n++
            return "${base}_$n"
        }
    }
}
