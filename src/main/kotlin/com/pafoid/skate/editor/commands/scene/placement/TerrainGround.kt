package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.storedChunks
import com.pafoid.skate.engine.terrain.ChunkedHeightField
import com.pafoid.skate.engine.terrain.TerrainChunkData
import org.joml.Vector3f

class TerrainGround(terrain: TerrainComponent, private val origin: Vector3f, projectSeed: Long) {
    private val runtime = terrain.runtime
    private val key = terrain.also(TerrainAssets::beforeBuild).key(projectSeed)
    private val built = runtime.key == key
    private val layout = key.layout()
    private val generator by lazy { key.generator(layout) }
    private val source = storedChunks(terrain)
    private val loaded = HashMap<Pair<Int, Int>, TerrainChunkData>()
    private val field = ChunkedHeightField(layout, ::chunk)

    private fun chunk(cx: Int, cz: Int): TerrainChunkData =
        (if (built) runtime.chunk(cx, cz) else null) ?: loaded.getOrPut(cx to cz) { source.load(generator, cx, cz) }

    fun heightAt(x: Float, z: Float): Float? {
        val localX = x - origin.x
        val localZ = z - origin.z
        return if (layout.contains(localX, localZ)) origin.y + field.heightAt(localX, localZ) else null
    }
}
