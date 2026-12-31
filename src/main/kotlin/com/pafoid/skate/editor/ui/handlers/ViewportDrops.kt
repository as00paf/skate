package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.blender.ModelDrop
import com.pafoid.skate.editor.data.PrefabData
import com.pafoid.skate.editor.gizmos.PickResolver
import com.pafoid.skate.editor.systems.skeletonOf
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import org.joml.Vector3f
import java.io.File

interface ViewportPointer {
    fun drawnObject(scene: Scene): GameObject?
    fun icon(scene: Scene): GameObject?
    fun ground(): Vector3f?
}

class ViewportDrops(private val pointer: ViewportPointer, private val onMissed: () -> Unit) {
    fun file(path: String) {
        if (File(path).extension.lowercase() in FileType.PREFAB.extensions) {
            return EditorViews.objects.placePrefab(path, pointer.ground())
        }
        ModelDrop.modelFor(path)?.let { EditorViews.objects.dropModel(it, pointer.ground()) }
    }

    fun prefab(data: PrefabData) {
        pointer.ground()?.let { EditorViews.objects.spawnPrefab(data.type, it, data.material) }
    }

    fun texture(scene: Scene, path: String) =
        EditorViews.objects.dropTexture(path, listOfNotNull(pointer.drawnObject(scene)), pointer.ground())

    fun sound(scene: Scene, path: String) {
        val target = targetIn(scene) ?: return onMissed()
        EditorViews.objects.dropSound(path, listOf(target))
    }

    fun animation(scene: Scene, animation: Animation) {
        val drawn = pointer.drawnObject(scene)
        val rigged = drawn?.let { listOf(it) + it.ancestors() }
            ?.firstOrNull { skeletonOf(it) != null }
        val target = rigged ?: targetIn(scene) ?: return onMissed()
        EditorViews.objects.applyAnimation(animation, listOf(target))
    }

    private fun targetIn(scene: Scene): GameObject? =
        pointer.drawnObject(scene)?.let { PickResolver.dropTarget(it, scene.selectedGameObject) } ?: pointer.icon(scene)
}
