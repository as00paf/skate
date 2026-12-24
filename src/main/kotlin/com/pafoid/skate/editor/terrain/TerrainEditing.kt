package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.TerrainOps
import com.pafoid.skate.editor.terrain.TerrainEditRecorder.Snapshot
import com.pafoid.skate.engine.assets.terrain.TerrainAssetStore
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.TerrainStamp
import java.io.File

class TerrainEditing(
    private val dataDir: () -> File?,
    private val register: (File) -> Unit,
    private val session: () -> EditorSession?,
    private val created: (TerrainComponent, File) -> Unit = { _, _ -> },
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
        val result = run(TerrainOps.createAsset, TerrainOps.WithEditing(TerrainOps.Target(terrain = terrain), this))
        result?.let(TerrainOps::createdFolder)?.let { created(terrain, it) }
        return terrain.asset.isNotBlank()
    }

    fun usePaintedBiomes(terrain: TerrainComponent): OpResult? =
        run(TerrainOps.usePaintedBiomes, TerrainOps.WithEditing(TerrainOps.Target(terrain = terrain), this))

    fun setStamps(terrain: TerrainComponent, stamps: List<TerrainStamp>): OpResult? =
        run(TerrainOps.setStamps, TerrainOps.Stamps(TerrainOps.Target(terrain = terrain), stamps))

    fun commitStroke(
        terrain: TerrainComponent, tool: TerrainTool, before: Map<Pair<Int, Int>, Snapshot>, after: Map<Pair<Int, Int>, Snapshot>,
    ): OpResult? = run(
        TerrainOps.stroke,
        TerrainOps.Stroke(TerrainOps.Target(terrain = terrain), tool, recorded = TerrainOps.Recorded(before, after), editing = this),
    )

    private fun <A> run(op: Operation<A>, args: A): OpResult? = session()?.run(op, args)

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
