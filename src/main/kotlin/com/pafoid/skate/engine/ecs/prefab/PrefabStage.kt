package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import java.io.File

/** The `.prefab` a prefab stage edits (ECS-23): the file it was read from and saves to, and the prefab id it keeps. */
data class PrefabSource(val file: File, val id: String) {
    /** True when this source edits [other], compared by canonical path. */
    fun isFile(other: File): Boolean = file.canonicalFile == other.canonicalFile
}

/**
 * Builds the isolated scene a `.prefab` is edited in (ECS-23 §3). It holds one saved top-level object, the prefab's
 * root ([PrefabService.decodeTemplate]: same guids, so saving an unchanged prefab writes the same template), and
 * runtime-only lighting (decision Q2): a neutral sky on the scene and a sun entity, neither ever written to the prefab.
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

    /** The prefab [stage] edits, as an asset with the stage's id: what saving the stage writes. */
    fun toAsset(stage: Scene, service: PrefabService): PrefabAsset? {
        val source = stage.prefabSource ?: return null
        val root = stage.prefabRoot ?: return null
        return service.createAsset(source.id, root)
    }
}
