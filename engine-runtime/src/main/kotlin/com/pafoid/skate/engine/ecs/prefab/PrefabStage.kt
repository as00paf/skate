package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import java.io.File

data class PrefabSource(val file: File, val id: String) {
    fun isFile(other: File): Boolean = file.canonicalFile == other.canonicalFile
}

/**
 * The stage holds one saved top-level object, the prefab's root ([PrefabService.decodeTemplate]: same guids, so saving
 * an unchanged prefab writes the same template), and runtime-only lighting: a neutral sky on the scene and a sun
 * entity, neither ever written to the prefab.
 */
object PrefabStage {
    const val SUFFIX = " (Prefab)"

    fun create(asset: PrefabAsset, file: File, service: PrefabService): Scene {
        val scene = Scene(file.nameWithoutExtension + SUFFIX)
        scene.addChild(service.decodeTemplate(asset))
        scene.addComponent(EnvironmentComponent())
        scene.addChild(SceneSun.create().also { it.isRuntimeOnly = true })
        scene.prefabSource = PrefabSource(file, asset.id)
        return scene
    }

    fun toAsset(stage: Scene, service: PrefabService): PrefabAsset? {
        val source = stage.prefabSource ?: return null
        val root = stage.prefabRoot ?: return null
        return service.createAsset(source.id, root)
    }
}
