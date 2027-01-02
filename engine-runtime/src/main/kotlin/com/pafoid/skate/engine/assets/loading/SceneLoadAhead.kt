package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CollisionMeshes

/**
 * Does on every core what opening a scene would else do on the main thread alone: reads and decodes its models and
 * textures, takes its sounds out of the pack, reads its collision meshes and starts building its terrains.
 */
internal class SceneLoadAhead(
    private val assets: AssetsManager,
    private val jobs: JobSystem,
    /** The project's, which the terrains are built from. */
    private val seed: Long,
) {
    /**
     * [scene] is prepared (`SceneManager.prepareScene`) and not open yet. Returns when its assets
     * are read; the terrains may still be building.
     */
    fun load(scene: Scene) {
        val sounds = LinkedHashSet<String>()
        val meshes = LinkedHashSet<String>()
        scene.children.forEach { visit(it, sounds, meshes) }
        val refs = SceneAssetCollector.collect(listOf(scene), assets.heldTexts::hold)
        val reads = listOf({ assets.prefetch(refs) }) +
            meshes.map { mesh -> { CollisionMeshes.get(mesh) } } +
            sounds.map { sound -> { assets.paths.localPath(sound) } }
        jobs.forEachParallel(reads) { it() }
    }

    /** Only what is switched on: a collision mesh that cannot be read is reported when it is used. */
    private fun visit(go: GameObject, sounds: MutableSet<String>, meshes: MutableSet<String>) {
        if (!go.isEnabled) return
        go.getComponent<AudioComponent>()?.let { sounds += (it.clips + it.soundFilePath).filter(String::isNotBlank) }
        if (go.getComponent<RigidBody3D>() != null) {
            go.components.forEach { c -> (c as? MeshCollider3D)?.meshRef?.takeIf(String::isNotBlank)?.let(meshes::add) }
        }
        go.getComponent<TerrainComponent>()?.takeIf { it.enabled }?.let(::startBuilding)
        go.children.forEach { visit(it, sounds, meshes) }
    }

    private fun startBuilding(terrain: TerrainComponent) {
        TerrainAssets.beforeBuild(terrain)
        terrain.runtime.prepare(terrain.key(seed))
    }
}
