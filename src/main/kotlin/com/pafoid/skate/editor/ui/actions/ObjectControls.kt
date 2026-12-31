package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.utils.ExportOptions
import org.joml.Vector3f
import java.io.File

@Suppress("TooManyFunctions") // one verb per object edit the editor offers
interface ObjectControls {
    fun duplicate(gameObject: GameObject) = Unit

    fun delete(gameObject: GameObject, scene: Scene) = Unit

    fun deleteNow(gameObjects: List<GameObject>, scene: Scene) = Unit

    fun cut(gameObject: GameObject) = Unit

    fun copy(gameObject: GameObject) = Unit

    fun paste(parent: GameObject? = null) = Unit

    fun rename(gameObject: GameObject, name: String) = Unit

    fun setTag(gameObject: GameObject, tag: String) = Unit

    fun reparent(child: GameObject, parent: GameObject) = Unit

    fun reorder(moved: GameObject, sibling: GameObject, after: Boolean) = Unit

    fun setEnabled(gameObject: GameObject, enabled: Boolean) = Unit

    fun setVisible(gameObject: GameObject, visible: Boolean) = Unit

    fun setLocked(gameObject: GameObject, locked: Boolean) = Unit

    fun resetTransform(gameObject: GameObject) = Unit

    fun addComponentTo(gameObject: GameObject, create: () -> Component) = Unit

    fun deleteComponent(component: Component) = Unit

    fun setComponentEnabled(component: Component, enabled: Boolean) = Unit

    fun spawnPrefab(type: PrefabType, position: Vector3f? = null, material: MaterialType? = null) = Unit

    fun placePrefab(path: String, position: Vector3f? = null) = Unit

    fun createPrefab(gameObject: GameObject) = Unit

    fun dropModel(path: String, position: Vector3f?) = Unit

    fun dropTexture(path: String, targets: List<GameObject>, position: Vector3f? = null) = Unit

    fun dropSound(path: String, targets: List<GameObject>) = Unit

    fun applyAnimation(animation: Animation, targets: List<GameObject>) = Unit

    fun applyClip(clip: Animation, targets: List<GameObject>, skipMissingBones: Boolean) = Unit

    object None : ObjectControls
}

interface HierarchyControls {
    fun startRename(gameObject: GameObject) = Unit

    object None : HierarchyControls
}

@Suppress("TooManyFunctions") // one verb per scene command the editor offers
interface SceneControls {
    fun create() = Unit

    fun openFile(file: File) = Unit

    fun select(scene: Scene) = Unit

    fun save(scene: Scene) = Unit

    fun saveAs(scene: Scene) = Unit

    fun rename(scene: Scene, newName: String) = Unit

    fun setTest(scene: Scene, test: Boolean) = Unit

    fun duplicateAsTest(scene: Scene) = Unit

    fun delete(scene: Scene) = Unit

    fun close(scene: Scene) = Unit

    fun closeOthers(keep: Scene) = Unit

    fun closeAll() = Unit

    object None : SceneControls
}

@Suppress("TooManyFunctions") // one verb per project command the editor offers
interface ProjectControls {
    fun open(path: String) = Unit

    fun openWithDialog() = Unit

    fun create(project: NewProject) = Unit

    fun closeProject() = Unit

    fun save() = Unit

    fun openAtStartup(launchFile: File? = null) = Unit

    fun export(
        options: ExportOptions = ExportOptions(),
        keystorePasswords: KeystorePasswords? = null,
        androidFormat: AndroidFormat = AndroidFormat.APK,
    ) = Unit

    fun cancelExport() = Unit

    fun installAndroid(apk: File) = Unit

    fun createFile(path: String, isDirectory: Boolean, content: String? = null) = Unit

    fun renameFile(path: String, newName: String) = Unit

    fun moveFile(path: String, targetDir: String) = Unit

    fun deleteFile(path: String) = Unit

    fun <A> edit(op: Operation<A>, args: A): OpResult? = null

    fun setMsaaSamples(samples: Int) = Unit

    object None : ProjectControls
}
