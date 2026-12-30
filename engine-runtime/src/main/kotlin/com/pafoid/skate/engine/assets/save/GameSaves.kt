package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.scatter.ScatterFingerprint
import com.pafoid.skate.engine.terrain.scatter.TerrainStateService
import com.pafoid.skate.engine.terrain.surface.TrailStateService
import java.nio.ByteBuffer

/** Use [SaveSections.game] names. */
interface SaveParticipant {
    fun write(save: SaveGame)
    fun read(save: SaveGame)
}

/**
 * Saving over a slot keeps the sections this run does not write (other scenes' terrains, newer systems).
 * [onSaveFailed] gets the slot and the error of a failed [save], which still throws.
 */
class GameSaves(val store: SaveGameStore, private val onSaveFailed: (String, Throwable) -> Unit = { _, _ -> }) {
    private val participants = mutableListOf<SaveParticipant>()

    fun register(participant: SaveParticipant) { if (participant !in participants) participants += participant }

    fun unregister(participant: SaveParticipant) { participants -= participant }

    /** A slot written by another engine version is replaced. */
    fun save(slot: String, scene: Scene) {
        runCatching {
            val previous = runCatching { store.load(slot) }.getOrNull() ?: SaveGame()
            store.save(slot, capture(scene, previous))
        }.onFailure { onSaveFailed(slot, it) }.getOrThrow()
    }

    /** False when the slot is empty. Throws [SaveVersionMismatchException]. */
    fun load(slot: String, scene: Scene): Boolean {
        val save = store.load(slot) ?: return false
        apply(save, scene)
        return true
    }

    fun capture(scene: Scene, into: SaveGame = SaveGame()): SaveGame {
        for (terrain in terrainsOf(scene)) {
            val runtime = terrain.runtime
            val key = runtime.key ?: continue
            val id = terrainId(terrain)
            runtime.captureScatter()
            val section = TerrainStateService.snapshot(listOf(TerrainStateService.Terrain(id, key.projectSeed, ScatterFingerprint.ofWorld(key), runtime.scatterState)))
            into.put(SaveSections.terrain(id), section.getValue(id))
            into.put(SaveSections.terrainTime(id), ByteBuffer.allocate(Float.SIZE_BYTES).putFloat(runtime.stateTime).array())
            into.put(SaveSections.terrainTrails(id), TrailStateService.snapshot(id, ScatterFingerprint.ofWorld(key), runtime.trails))
        }
        val meshTrails = SaveSections.meshTrails(scene.guid)
        if (scene.meshTrails.store.tileCount == 0) {
            into.remove(meshTrails)
        } else {
            into.put(meshTrails, scene.meshTrails.snapshot(scene))
        }
        participants.forEach { it.write(into) }
        return into
    }

    /** Terrains are restored whether built yet or not. Returns how many were restored. */
    fun apply(save: SaveGame, scene: Scene): Int {
        var restored = 0
        for (terrain in terrainsOf(scene)) {
            val runtime = terrain.runtime
            val id = terrainId(terrain)
            save[SaveSections.terrainTime(id)]?.let { runtime.stateTime = ByteBuffer.wrap(it).float }
            val key = runtime.key
            val terrains = listOf(TerrainStateService.Terrain(id, key?.projectSeed ?: 0L, key?.let(ScatterFingerprint::ofWorld) ?: 0L, runtime.scatterState))
            restored += TerrainStateService.restore(save[SaveSections.terrain(id)]?.let { mapOf(id to it) }.orEmpty(), terrains)
            val trails = save[SaveSections.terrainTrails(id)]
            if (trails == null) runtime.trails.clear()
            else TrailStateService.restore(trails, runtime.trails, key?.let(ScatterFingerprint::ofWorld))
            runtime.chunks.forEach(runtime::applyScatterState)
        }
        scene.meshTrails.restore(save[SaveSections.meshTrails(scene.guid)], scene)
        participants.forEach { it.read(save) }
        return restored
    }

    private fun terrainsOf(scene: Scene): List<TerrainComponent> {
        val out = ArrayList<TerrainComponent>()
        fun walk(go: GameObject) {
            go.getComponent<TerrainComponent>()?.let(out::add)
            go.children.forEach(::walk)
        }
        scene.children.forEach(::walk)
        return out
    }
}

fun terrainId(terrain: TerrainComponent): String = terrain.asset.ifEmpty { terrain.resolvedSeedName() }
