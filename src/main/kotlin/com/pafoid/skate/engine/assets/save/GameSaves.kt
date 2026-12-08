package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.scatter.ScatterFingerprint
import com.pafoid.skate.engine.terrain.scatter.TerrainStateService
import com.pafoid.skate.engine.terrain.surface.TrailStateService
import java.nio.ByteBuffer

/** Writes and reads its own sections of a save game (use [SaveSections.game] names). */
interface SaveParticipant {
    fun write(save: SaveGame)
    fun read(save: SaveGame)
}

/**
 * In-game save and load of a running game (TLG-20 feature C): every terrain's scatter state, trails and game clock, plus the
 * sections of registered [SaveParticipant]s. Saving over a slot keeps the sections this run does not write (other
 * scenes' terrains, newer systems). Callable from the pause menu and scripts.
 */
class GameSaves(val store: SaveGameStore) {
    private val participants = mutableListOf<SaveParticipant>()

    fun register(participant: SaveParticipant) { if (participant !in participants) participants += participant }

    fun unregister(participant: SaveParticipant) { participants -= participant }

    /** Saves [scene] in [slot]; a slot written by another engine version is replaced. */
    fun save(slot: String, scene: Scene) {
        val previous = runCatching { store.load(slot) }.getOrNull() ?: SaveGame()
        store.save(slot, capture(scene, previous))
    }

    /** Loads [slot] into [scene]; false when the slot is empty. Throws [SaveVersionMismatchException]. */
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
            // Items changed but still on screen are recorded now, not only when their chunk unloads (REN-75)
            runtime.captureScatter()
            val section = TerrainStateService.snapshot(listOf(TerrainStateService.Terrain(id, key.projectSeed, ScatterFingerprint.ofWorld(key), runtime.scatterState)))
            into.put(SaveSections.terrain(id), section.getValue(id))
            into.put(SaveSections.terrainTime(id), ByteBuffer.allocate(Float.SIZE_BYTES).putFloat(runtime.stateTime).array())
            // Trails (REN-62, `SKTR`), next to the scatter section
            into.put(SaveSections.terrainTrails(id), TrailStateService.snapshot(id, ScatterFingerprint.ofWorld(key), runtime.trails))
        }
        participants.forEach { it.write(into) }
        return into
    }

    /** Restores [save] into [scene]'s terrains (built or not yet) and participants; returns the terrains restored. */
    fun apply(save: SaveGame, scene: Scene): Int {
        var restored = 0
        for (terrain in terrainsOf(scene)) {
            val runtime = terrain.runtime
            val id = terrainId(terrain)
            save[SaveSections.terrainTime(id)]?.let { runtime.stateTime = ByteBuffer.wrap(it).float }
            val key = runtime.key
            val terrains = listOf(TerrainStateService.Terrain(id, key?.projectSeed ?: 0L, key?.let(ScatterFingerprint::ofWorld) ?: 0L, runtime.scatterState))
            restored += TerrainStateService.restore(save[SaveSections.terrain(id)]?.let { mapOf(id to it) }.orEmpty(), terrains)
            // Trails: replaced by the save's, or cleared when the save has none (or the ground changed since)
            val trails = save[SaveSections.terrainTrails(id)]
            if (trails == null) runtime.trails.clear()
            else TrailStateService.restore(trails, runtime.trails, key?.let(ScatterFingerprint::ofWorld))
            // Resident chunks: drop records a patch invalidated and let expired items respawn, as when streamed in
            runtime.chunks.forEach(runtime::applyScatterState)
        }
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

/** A terrain's save id: its `.skterrain` GUID, else its seed stream name. */
fun terrainId(terrain: TerrainComponent): String = terrain.asset.ifEmpty { terrain.resolvedSeedName() }
