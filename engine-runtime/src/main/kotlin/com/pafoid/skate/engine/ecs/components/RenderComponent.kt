package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.loading.LookRequests
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.data.RenderMode
import com.pafoid.skate.engine.render.material.MaterialAsset
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.File
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets

@Serializable
data class RenderComponent(
    var model: `3dModel`? = null,
    /** Null renders the model's own part materials. */
    var material: Material? = null,
    var textureScale: Float = 1.0f,
    var renderMode: RenderMode = RenderMode.MESH,
    var castShadow: Boolean = true,
    var receiveShadow: Boolean = true,
    /** Reloaded from that file when the scene loads. */
    var materialPath: String? = null,
    /**
     * Wheels, feet and falls press trails into it, as into terrain. Only where its material's surface can be pressed,
     * and only while it stays in place and opaque.
     */
    var receiveTrails: Boolean = false,
) : Component() {

    /** Part names no pass draws. Runtime state rebuilt by the systems that set it (equipment), so not saved. */
    @Transient
    val hiddenParts: MutableSet<String> = HashSet()

    /** By [Material.name]; wins over [material]. Runtime state, not saved. */
    @Transient
    val materialOverrides: MutableMap<String, Material> = HashMap()

    /** What was asked of [com.pafoid.skate.engine.assets.loading.LookLoader]. Runtime state, not saved. */
    @Transient
    internal var lookRequests: LookRequests? = null

    @Transient
    private var materialFileUnusable = false

    /** Keeps the scene's inline copy and returns the error when the file can't be used. */
    fun resolveMaterialAsset(readText: (String) -> String?, resolveTexture: (String) -> Texture?): Throwable? {
        val path = materialPath ?: return null
        return runCatching {
            val text = readText(path) ?: throw FileNotFoundException(path)
            material = MaterialAsset.fromJson(text).toMaterial(resolveTexture)
        }.exceptionOrNull().also { materialFileUnusable = it != null }
    }

    /** Without [material] when [materialPath] names its file, unless that file could not be used. */
    override fun savedForm(): Component {
        if (materialPath == null || materialFileUnusable) return this
        val saved = copy(material = null)
        saved.enabled = enabled
        saved.name = name
        return saved
    }

    fun resolveModelFromPath(assetsManager: AssetsManager) {
        model = model?.path?.let { assetsManager.loadModel(it) }
        resolveMaterialAsset({ path ->
            assetsManager.readText(path)?.ifEmpty { null } ?: File(path).takeIf { it.isFile }?.readText()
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
                { reference -> assetsManager.resolveTexture(assetsManager.paths.resolveReference(reference)) },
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
