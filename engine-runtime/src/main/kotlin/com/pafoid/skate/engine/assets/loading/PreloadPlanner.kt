package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.PrefabTemplates
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import java.io.FileNotFoundException

/** Finds what a reference given to [AssetPreloader.preload] needs. On a worker. */
internal class PreloadPlanner(
    private val assets: AssetsManager,
    serializer: Serializer,
    private val templates: PrefabTemplates,
    /** An engine prefab whose assets are only references. */
    private val enginePrefab: (PrefabType) -> GameObject,
) {
    private val service = PrefabService(serializer)

    /** [prefabs] are the project prefabs the reference names, those they break into included. */
    class Plan(val refs: SceneAssetRefs, val prefabs: Set<String> = emptySet())

    /** Throws when [reference] names nothing that can be loaded. */
    fun plan(reference: String): Plan {
        val path = assets.paths.pathOf(reference)?.takeIf { it.isNotBlank() } ?: throw FileNotFoundException(reference)
        val type = PrefabType.entries.firstOrNull { it.name.equals(reference.trim(), ignoreCase = true) }
        return when (path.substringAfterLast('.').lowercase()) {
            in FileType.MODEL_3D.extensions -> Plan(SceneAssetRefs(models = setOf(path)))
            in FileType.TEXTURE.extensions -> Plan(SceneAssetRefs(textures = setOf(path)))
            in FileType.ANIMATION.extensions -> Plan(SceneAssetRefs(animations = setOf(path)))
            in FileType.MATERIAL.extensions -> Plan(SceneAssetCollector.collectMaterial(path, assets.heldTexts::hold))
            else -> if (type != null) Plan(collect(enginePrefab(type))) else prefab(reference)
        }
    }

    /** The assets of [prefab] are loaded: its first spawn need not look for them. */
    fun loaded(prefab: String) {
        templates.firstUse(prefab)
    }

    private fun collect(go: GameObject) = SceneAssetCollector.collectFrom(go, assets.heldTexts::hold)

    private fun prefab(reference: String): Plan {
        val prefabs = LinkedHashSet<String>()
        var refs = SceneAssetRefs()
        fun add(name: String, go: GameObject) {
            if (!prefabs.add(name)) return
            refs += collect(go)
            (go.getAllChildren() + go).mapNotNull { it.getComponent<DestructibleComponent>()?.brokenPrefab }
                .filter { it.isNotBlank() }
                .forEach { broken -> templates[broken].onSuccess { add(broken, service.decodeTemplate(it)) } }
        }
        add(reference, service.decodeTemplate(templates[reference].getOrThrow()))
        return Plan(refs, prefabs)
    }
}
