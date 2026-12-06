package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import java.io.File

class SceneManager(
    private val assetsManager: AssetsManager,
    private val eventSystem: EventSystem,
    private val serializer: Serializer,
    private val systemManager: SystemManager,
    private val logger: LoggerService,
) {

    val openScenes = mutableListOf<Scene>()
    var activeSceneIndex: Int = -1

    val currentScene: Scene?
        get() = openScenes.getOrNull(activeSceneIndex)

    fun openScene(scene: Scene, forceSingle: Boolean = false) {
        if (forceSingle) {
            closeAllScenes()
        }

        logger.log("Loading scene: ${scene.name}", LogLevel.INFO)
        resolveSceneReferences(scene)
        openScenes.add(scene)
        switchScene(scene)
        eventSystem.publish(SceneAction.Opened(scene))

        logger.log("Scene ${scene.name} loaded and started.", LogLevel.INFO)
    }

    fun openScenes(scenes: List<Scene>) {
        scenes.forEach { scene ->
            logger.log("Loading scenes: ${scene.name}", LogLevel.INFO)
            resolveSceneReferences(scene)
            openScenes.add(scene)
        }
        scenes.first().let { scene ->
            systemManager.loadScene(scene)
            eventSystem.publish(SceneAction.Opened(scene))
            switchScene(scene)
        }
    }

    fun resolveSceneReferences(scene: Scene) {
        val envComponent = scene.getComponent<EnvironmentComponent>()
        envComponent?.skyTexture?.filePath?.let { filePath ->
            envComponent.skyTexture = assetsManager.getTexture(filePath)
        }
        // Parent links are not serialized: top-level objects point at the scene, nested ones at their parent.
        scene.linkChildren()
        scene.children.forEach { obj ->
            try {
                obj.components.forEach { it.init(obj) }
                resolveObjectReferences(obj)
            } catch (e: Exception) {
                logger.log("Error while loading object: ${obj.name}. ${e.message}", LogLevel.ERROR)
            }
        }
        scene.components.forEach { it.init(scene) }
    }

    /**
     * Loads the models, animations and sprites referenced in [obj]'s tree, whose components are already initialised
     * (ECS-28: a prefab instance rebuilt in place by `PrefabService.update`).
     */
    fun resolveReferences(obj: GameObject) {
        resolveAssets(obj)
        obj.children.forEach(::resolveReferences)
    }

    private fun resolveAssets(obj: GameObject) {
        obj.getComponent<RenderComponent>()?.resolveModelFromPath(assetsManager)
        addBindPoseSkeleton(obj)
        obj.getComponent<Animator>()?.let {
            it.resolveAnimationsFromPaths(assetsManager, logger)
            it.resolveController(logger, read = { path -> assetsManager.readText(path)?.ifEmpty { null } })
        }
        obj.getComponent<SpriteRenderer>()?.resolveTextureFromPaths(assetsManager, logger)
    }

    /**
     * Gives an animated, skinned object without a [SkeletonComponent] one at its model's bind pose (ECS-33): scene
     * generation keeps models as path references (GPL-37), so the skeleton is built once the model is loaded. An
     * existing [SkeletonComponent] is kept; a model without bones is not skinned and gets none.
     */
    private fun addBindPoseSkeleton(obj: GameObject) {
        if (obj.getComponent<Animator>() == null || obj.getComponent<SkeletonComponent>() != null) return
        val skeleton = obj.getComponent<RenderComponent>()?.model?.skeleton ?: return
        if (skeleton.boneCount <= 0) return
        obj.addComponent(SkeletonComponent(SkeletonPose(skeleton)))
    }

    private fun resolveObjectReferences(obj: GameObject) {
        resolveAssets(obj)

        obj.children.forEach { child ->
            child.components.forEach { it.init(child) }
            resolveObjectReferences(child)
        }
    }

    fun switchScene(scene: Scene) {
        val sceneIndex = openScenes.indexOf(scene)
        if (sceneIndex < 0) return

        activeSceneIndex = sceneIndex
        systemManager.loadScene(scene)

        logger.log("Switched to scene: ${currentScene?.name}", LogLevel.ACTION)
        currentScene?.let { eventSystem.publish(SceneAction.Changed(it)) }
    }

    /**
     * Puts [new] in [old]'s tab, at the same position, and destroys [old] (Play's Stop/Reset, EDT-45). Systems are
     * loaded once, and only when [old] was the active scene. The tab stays, so the only event is one
     * [SceneAction.Changed], published for the active scene. Returns false when [old] is not open.
     */
    fun replaceScene(old: Scene, new: Scene): Boolean {
        val index = openScenes.indexOf(old)
        if (index < 0) return false
        resolveSceneReferences(new)
        openScenes[index] = new
        old.destroyScene()
        if (index == activeSceneIndex) {
            systemManager.loadScene(new)
            eventSystem.publish(SceneAction.Changed(new))
        }
        logger.log("Replaced scene: ${new.name}", LogLevel.INFO)
        return true
    }

    fun closeScene(scene: Scene) {
        val index = openScenes.indexOf(scene)
        if (index < 0) return

        val sceneToClose = openScenes[index]
        logger.log("Destroying scene: ${sceneToClose.name}", LogLevel.ACTION)

        eventSystem.publish(SceneAction.Closing(scene))
        sceneToClose.destroyScene()
        openScenes.removeAt(index)
        eventSystem.publish(SceneAction.Closed(scene))

        // Adjust active index
        if (openScenes.isEmpty()) {
            activeSceneIndex = -1
            logger.log("All scenes closed. Clearing resource cache.", LogLevel.INFO)
        } else if (activeSceneIndex >= index) {
            activeSceneIndex = (activeSceneIndex - 1).coerceAtLeast(0)
            switchScene(openScenes[activeSceneIndex])
        }
    }

    fun destroy() {
        openScenes.forEach { it.destroyScene() }
        openScenes.clear()
        activeSceneIndex = -1
    }

    fun renameScene(scene: Scene, newName: String, dirPath: String): Boolean {
        if (!openScenes.contains(scene)) return false
        if (newName.isBlank()) return false

        scene.name = newName
        saveScene(scene, dirPath)
        logger.log("Scene renamed: '${scene.name}'", LogLevel.ACTION)
        return true
    }

    fun closeOtherScenes(keepScene: Scene) {
        if (!openScenes.contains(keepScene)) return

        val scenesToClose = openScenes.filter { it != keepScene }
        scenesToClose.forEach { closeScene(it) }
        switchScene(keepScene)
    }

    fun closeAllScenes() {
        val scenesToClose = openScenes.toList()
        scenesToClose.forEach { closeScene(it) }
    }

    fun createNewScene(name: String, dirPath: String): Scene {
        // Every new scene starts lit (environment ambient, day/night cycle and a "Sun" entity, REN-26) and with a
        // default camera looking at the origin (ECS-22).
        val newScene = SceneCamera.addDefault(SceneSun.addDefaults(Scene(name)))
        val dir = File(dirPath)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "$name.scene")
        try {
            file.writeText(serializer.encodeFile(FileKind.SCENE, newScene))
            logger.log("Scene created: '$name'", LogLevel.ACTION)
        } catch (e: Exception) {
            logger.logEditor("Failed to create scene file ${file.absolutePath}: ${e.message}")
        }
        return newScene
    }

    fun saveScene(scene: Scene, dirPath: String): Boolean {
        val dir = File(dirPath)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "${scene.name}.scene")
        return try {
            file.writeText(serializer.encodeFile(FileKind.SCENE, scene))
            scene.isDirty = false
            logger.logEditor("Scene saved to ${file.absolutePath}")
            true
        } catch (e: Exception) {
            logger.logEditor("Failed to save scene to ${file.absolutePath}: ${e.message}", LogLevel.ERROR)
            false
        }
    }

    fun deleteScene(projectPath: String, scene: Scene): Boolean {
        if (!openScenes.contains(scene)) return false
        val filePath = projectPath + "/" + scene.name + ".scene"
        val file = File(filePath)
        if (file.exists()) {
            file.delete()
            logger.logEditor("Deleted scene file: $filePath")
        }

        closeScene(scene)
        return true
    }
}
