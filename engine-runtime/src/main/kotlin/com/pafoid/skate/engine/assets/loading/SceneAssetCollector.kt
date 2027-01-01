package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import java.io.File
import java.io.FileNotFoundException

/** As written in the scene (unresolved). */
data class SceneAssetRefs(
    val textures: Set<String> = emptySet(),
    val models: Set<String> = emptySet(),
    val animations: Set<String> = emptySet(),
) {
    val size: Int get() = textures.size + models.size + animations.size
    fun isEmpty(): Boolean = size == 0

    operator fun plus(other: SceneAssetRefs) =
        SceneAssetRefs(textures + other.textures, models + other.models, animations + other.animations)
}

/** Reads no GPU state, so it runs on a worker; feed the result to [AssetsManager.prefetch]. */
object SceneAssetCollector {

    fun collect(
        scenes: Iterable<Scene>,
        readText: (String) -> String? = { path -> File(path).takeIf { it.isFile }?.readText() },
    ): SceneAssetRefs {
        val found = Found(readText)
        for (scene in scenes) {
            found.texture(scene.getComponent<EnvironmentComponent>()?.skyTexture?.filePath)
            scene.children.forEach(found::visit)
        }
        return found.refs
    }

    /** What [root] and its children use. */
    fun collectFrom(root: GameObject, readText: (String) -> String?): SceneAssetRefs =
        Found(readText).apply { visit(root) }.refs

    /** The textures of the `.skmat` at [path]; throws when it cannot be read. */
    fun collectMaterial(path: String, readText: (String) -> String?): SceneAssetRefs =
        Found(readText).apply { if (!materialFile(path)) throw FileNotFoundException(path) }.refs

    private class Found(private val readText: (String) -> String?) {
        private val textures = LinkedHashSet<String>()
        private val models = LinkedHashSet<String>()
        private val animations = LinkedHashSet<String>()
        val refs get() = SceneAssetRefs(textures, models, animations)

        fun texture(path: String?) = add(textures, path)

        private fun add(to: MutableSet<String>, path: String?) {
            path?.takeIf { it.isNotBlank() }?.let(to::add)
        }

        /** False when there is no such file. */
        fun materialFile(path: String): Boolean {
            val text = readText(path)?.ifEmpty { null } ?: return false
            MaterialAsset.fromJson(text).toMaterial { texture(it); null }
            return true
        }

        fun visit(obj: GameObject) {
            obj.getComponent<RenderComponent>()?.let(::looks)
            obj.getComponent<Animator>()?.let(::clips)
            obj.getComponent<SpriteRenderer>()?.let { texture(it.sprite.texture?.filePath) }
            obj.getComponent<ParticleEmitter>()?.let { texture(it.texturePath) }
            obj.children.forEach(::visit)
        }

        private fun looks(render: RenderComponent) {
            add(models, render.model?.path)
            render.materialPath?.let { runCatching { materialFile(it) } }
            render.material?.let { m ->
                listOf(m.baseColorTexture, m.normalMap, m.metallicRoughnessTexture, m.aoTexture, m.emissiveTexture)
                    .forEach { texture(it?.filePath) }
            }
        }

        private fun clips(animator: Animator) {
            animator.animations.forEach { add(animations, it.path) }
            val controller = animator.controllerPath ?: return
            runCatching { readText(controller)?.ifEmpty { null }?.let(::animationControllerFromJson) }.getOrNull()
                ?.clips?.forEach { add(animations, it) }
        }
    }
}
