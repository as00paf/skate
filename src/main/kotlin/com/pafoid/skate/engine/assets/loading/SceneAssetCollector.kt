package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import java.io.File

/** The asset references a scene loads when it opens, as written in the scene (unresolved). */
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

/**
 * Lists what `SceneManager.resolveSceneReferences` will load for decoded scenes (AST-47): the sky, models and their
 * material textures (inline or from the `.skmat`), sprites and animation clips. Reads no GPU state, so it runs on a
 * worker; feed the result to [AssetsManager.prefetch].
 */
object SceneAssetCollector {

    fun collect(
        scenes: Iterable<Scene>,
        readText: (String) -> String? = { path -> File(path).takeIf { it.isFile }?.readText() },
    ): SceneAssetRefs {
        val textures = LinkedHashSet<String>()
        val models = LinkedHashSet<String>()
        val animations = LinkedHashSet<String>()

        fun texture(t: Texture?) { t?.filePath?.takeIf { it.isNotBlank() }?.let(textures::add) }

        fun visit(obj: GameObject) {
            obj.getComponent<RenderComponent>()?.let { render ->
                render.model?.path?.takeIf { it.isNotBlank() }?.let(models::add)
                render.materialPath?.let { path ->
                    // The .skmat replaces the inline material when the scene opens; a broken one keeps the inline copy.
                    runCatching {
                        readText(path)?.ifEmpty { null }?.let { text ->
                            MaterialAsset.fromJson(text).toMaterial { ref -> textures.add(ref); null }
                        }
                    }
                }
                render.material?.let { m ->
                    texture(m.baseColorTexture); texture(m.normalMap); texture(m.metallicRoughnessTexture)
                    texture(m.aoTexture); texture(m.emissiveTexture)
                }
            }
            obj.getComponent<Animator>()?.animations?.forEach { a -> a.path.takeIf { it.isNotBlank() }?.let(animations::add) }
            obj.getComponent<SpriteRenderer>()?.let { texture(it.sprite.texture) }
            obj.children.forEach(::visit)
        }

        for (scene in scenes) {
            texture(scene.getComponent<EnvironmentComponent>()?.skyTexture)
            scene.children.forEach(::visit)
        }
        return SceneAssetRefs(textures, models, animations)
    }
}
