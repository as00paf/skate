package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.render.data.RenderMode
import com.pafoid.skate.engine.render.material.MaterialAsset
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.nio.charset.StandardCharsets

@Serializable
data class RenderComponent(
    var model: `3dModel`? = null,
    /** Overrides the material of every mesh part; null renders the model's own part materials. */
    var material: Material? = null,
    var textureScale: Float = 1.0f,
    var renderMode: RenderMode = RenderMode.MESH,
    var castShadow: Boolean = true,
    var receiveShadow: Boolean = true,
    /** `.skmat` asset [material] comes from (EDT-17); reloaded from that file when the scene loads. */
    var materialPath: String? = null,
) : Component() {

    /**
     * Mesh part names ([com.pafoid.skate.engine.assets.data.models.MeshPart.name]) that no pass draws: geometry,
     * shadows, picking and the selection outline (GPL-24 §6.3 `hidesParts`, REN-32). Runtime state, rebuilt by the
     * systems that set it (equipment) when a scene loads, so not saved.
     */
    @Transient
    val hiddenParts: MutableSet<String> = HashSet()

    /**
     * Materials replacing a part's material by its name ([Material.name]; GPL-24 §6.4, REN-32): a tinted lens, a shirt
     * colour, a composited skin. Wins over [material]; unnamed materials can't be overridden. Runtime state, not saved.
     */
    @Transient
    val materialOverrides: MutableMap<String, Material> = HashMap()

    /**
     * Replaces [material] with the `.skmat` at [materialPath], reading it with [readText] and resolving its texture
     * paths with [resolveTexture]. Keeps the scene's inline copy and returns the error when the file can't be used.
     */
    fun resolveMaterialAsset(readText: (String) -> String?, resolveTexture: (String) -> Texture?): Throwable? {
        val path = materialPath ?: return null
        return runCatching {
            val text = readText(path) ?: throw java.io.FileNotFoundException(path)
            material = MaterialAsset.fromJson(text).toMaterial(resolveTexture)
        }.exceptionOrNull()
    }

    fun resolveModelFromPath(assetsManager: AssetsManager) {
        model = model?.path?.let { assetsManager.loadModel(it) }
        // Project-relative or packed .skmat (AST-09); its texture paths are project-relative too.
        resolveMaterialAsset({ path ->
            assetsManager.readText(path)?.ifEmpty { null } ?: java.io.File(path).takeIf { it.isFile }?.readText()
        }, assetsManager::getTexture)
        material?.baseColorTexture?.let {
            it.adopt(assetsManager.getTexture(it.filePath.orEmpty()))
        }
        material?.normalMap?.let {
            it.adopt(assetsManager.getTexture(it.filePath.orEmpty()))
        }
        material?.metallicRoughnessTexture?.let {
            it.adopt(assetsManager.getTexture(it.filePath.orEmpty()))
        }
        material?.aoTexture?.let {
            it.adopt(assetsManager.getTexture(it.filePath.orEmpty()))
        }
        material?.emissiveTexture?.let {
            it.adopt(assetsManager.getTexture(it.filePath.orEmpty()))
        }
    }

    fun resolveModelFromByteArray(
        assetsManager: AssetsManager,
    ) {
        model?.path?.let { path ->
            model = assetsManager.resolveModel(path)
            resolveMaterialAsset(
                { p ->
                    assetsManager.assetsResolver.resolveData(p)?.let { data ->
                        try { StandardCharsets.UTF_8.decode(data).toString() } finally { NativeMemory.free(data) }
                    }
                },
                assetsManager::resolveTexture,
            )
            material?.baseColorTexture?.let {
                it.texId = assetsManager.resolveTexture(it.filePath.orEmpty())?.texId ?: -1
            }
            material?.normalMap?.let {
                it.texId = assetsManager.resolveTexture(it.filePath.orEmpty())?.texId ?: -1
            }
            material?.metallicRoughnessTexture?.let {
                it.texId = assetsManager.resolveTexture(it.filePath.orEmpty())?.texId ?: -1
            }
            material?.aoTexture?.let {
                it.texId = assetsManager.resolveTexture(it.filePath.orEmpty())?.texId ?: -1
            }
            material?.emissiveTexture?.let {
                it.texId = assetsManager.resolveTexture(it.filePath.orEmpty())?.texId ?: -1
            }
        }
    }

}
