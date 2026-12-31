package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.FileVersion
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.writeFailureReason
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.ecs.prefab.PrefabStage
import com.pafoid.skate.engine.ecs.prefab.saveChanged
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class SceneManager(
    private val assetsManager: AssetsManager,
    private val eventSystem: EventSystem,
    private val serializer: Serializer,
    private val systemManager: SystemManager,
    private val logger: LoggerService,
) {

    val openScenes = mutableListOf<Scene>()

    internal var sceneWriter = SceneWriter()
    private val scenesBeingWritten = AtomicInteger()
    private val failedWrites = ConcurrentHashMap<File, String>()

    /** Why the last [saveScene] that returned false did, naming the file. */
    var saveError: String? = null
        private set

    /** True from a [saveScene] until its [SceneAction.Saved] or [SceneAction.SaveFailed]: the write may still fail. */
    val isWritingScenes: Boolean get() = scenesBeingWritten.get() > 0

    /**
     * Runs a save's completion (log, dirty flag, [SceneAction.Saved] or [SceneAction.SaveFailed]) on the main thread. The engine sets it to its
     * job system's main queue; unset (unit tests, tools) it runs on the writer's thread.
     */
    var mainThreadPoster: (() -> Unit) -> Unit = { it() }

    private val prefabService = PrefabService(serializer)
    private val prefabStore = PrefabStore(serializer)
    private val prefabLibrary = PrefabLibrary(serializer, ::warnUnreadablePrefab)
    private val projectRoot: File? get() = serializer.assetPaths.projectRoot

    /** The template each prefab stage was read from or last saved as. */
    private val stageTemplates = WeakHashMap<Scene, PrefabAsset>()
    var activeSceneIndex: Int = -1

    /**
     * Set while a scene plays outside an exported game: puts an open scene back as it was before the play touched it, in
     * the same tab, and returns the scene now there. Null when the play has not touched that scene.
     */
    var restoreForPlay: ((Scene) -> Scene?)? = null

    val currentScene: Scene?
        get() = openScenes.getOrNull(activeSceneIndex)

    fun openScene(scene: Scene, forceSingle: Boolean = false) {
        if (forceSingle) {
            closeAllScenes()
        }

        logger.log("Loading scene: ${scene.name}", LogLevel.INFO)
        resolveSceneReferences(scene)
        scene.builderThread = null
        openScenes.add(scene)
        switchScene(scene)
        eventSystem.publish(SceneAction.Opened(scene))

        logger.log("Scene ${scene.name} loaded and started.", LogLevel.INFO)
    }

    fun openScenes(scenes: List<Scene>) {
        scenes.forEach { scene ->
            logger.log("Loading scenes: ${scene.name}", LogLevel.INFO)
            resolveSceneReferences(scene)
            scene.builderThread = null
            openScenes.add(scene)
        }
        scenes.first().let { scene ->
            systemManager.loadScene(scene)
            eventSystem.publish(SceneAction.Opened(scene))
            switchScene(scene)
        }
    }

    /**
     * Makes a decoded scene ready to open: [prepareScene] (unless done already, e.g. on a loader thread), then the
     * main-thread part: the sky texture and the models, animations and sprites (GPU uploads).
     */
    fun resolveSceneReferences(scene: Scene) {
        if (!scene.isPrepared) prepareScene(scene)
        val envComponent = scene.getComponent<EnvironmentComponent>()
        envComponent?.skyTexture?.filePath?.let { filePath ->
            envComponent.skyTexture = assetsManager.getTexture(filePath)
        }
        scene.children.forEach { obj ->
            try {
                resolveReferences(obj)
            } catch (e: Exception) {
                logger.log("Error while loading object: ${obj.name}. ${e.message}", LogLevel.ERROR)
            }
        }
    }

    /**
     * The CPU part of opening [scene], safe on a loader thread while the scene is not open yet: parent links, prefab
     * instances brought up to date with their prefabs, and every component initialised. Loads no asset and touches no
     * open scene. [paths] are where the scene's references resolve when its project is not open yet (Open Project
     * prepares before it switches); null uses the open project's.
     */
    fun prepareScene(scene: Scene, paths: AssetPaths? = null) {
        scene.isPreparing = true
        try {
            scene.linkChildren()
            if (scene.prefabSource == null) {
                if (paths == null) {
                    refreshPrefabInstances(scene, projectRoot, prefabService, prefabLibrary)
                } else {
                    val own = Serializer(paths)
                    refreshPrefabInstances(scene, paths.projectRoot, PrefabService(own), PrefabLibrary(own, ::warnUnreadablePrefab))
                }
            }
            scene.children.forEach { obj ->
                try {
                    initTree(obj)
                } catch (e: Exception) {
                    logger.log("Error while loading object: ${obj.name}. ${e.message}", LogLevel.ERROR)
                }
            }
            scene.components.forEach { it.init(scene) }
            scene.isPrepared = true
        } finally {
            scene.isPreparing = false
        }
    }

    private fun initTree(obj: GameObject) {
        obj.components.forEach { it.init(obj) }
        obj.children.forEach(::initTree)
    }

    /** [obj]'s components are already initialised (a prefab instance rebuilt in place by `PrefabService.update`). */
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
        obj.getComponent<SpriteRenderer>()?.resolveTextureFromPaths(assetsManager)
    }

    /**
     * Scenes hold models as path references, so the skeleton is built once the model is loaded. An existing
     * [SkeletonComponent] is kept; a model without bones is not skinned and gets none.
     */
    private fun addBindPoseSkeleton(obj: GameObject) {
        if (obj.getComponent<Animator>() == null && obj.getComponent<RagdollComponent>() == null) return
        if (obj.getComponent<SkeletonComponent>() != null) return
        val skeleton = obj.getComponent<RenderComponent>()?.model?.skeleton ?: return
        if (skeleton.boneCount <= 0) return
        obj.addComponent(SkeletonComponent(SkeletonPose(skeleton)))
    }

    fun findPrefab(id: String): PrefabAsset? = prefabLibrary.find(projectRoot, id)

    fun prefabFileOf(id: String): File? = prefabLibrary.fileOf(projectRoot, id)

    /**
     * Prefab stages excluded. Runtime-only objects are skipped: the system that spawned them owns them (terrain scatter
     * entities are not rebuilt).
     */
    fun prefabInstancesOf(id: String): List<GameObject> {
        val out = mutableListOf<GameObject>()
        fun walk(node: GameObject) {
            node.children.forEach { child ->
                if (child.isRuntimeOnly) return@forEach
                if (child.getComponent<PrefabInstance>()?.prefabId == id) out += child
                walk(child)
            }
        }
        openScenes.filter { it.prefabSource == null }.forEach(::walk)
        return out
    }

    /**
     * Rebuilds [instance] from [asset] with its stored overrides (`PrefabService.update`), loads what the new
     * components reference and marks its scene dirty. Overrides the prefab no longer has a place for are dropped and
     * reported.
     */
    fun rebuildPrefabInstance(instance: GameObject, asset: PrefabAsset, capturedFrom: PrefabAsset? = null) {
        val dropped = prefabService.update(instance, asset, capturedFrom).droppedOverrides
        warnDropped(instance, dropped)
        resolveReferences(instance)
        sceneOf(instance)?.isDirty = true
    }

    /** Switches to the stage already editing [file] if there is one. Null when the file cannot be read (reported). */
    fun openPrefab(file: File): Scene? {
        openScenes.firstOrNull { it.prefabSource?.isFile(file) == true }?.let {
            switchScene(it)
            return it
        }
        val stage = try {
            readPrefab(file)
        } catch (e: Exception) {
            logger.log("Could not open prefab ${file.name}: ${e.message}", LogLevel.ERROR)
            return null
        }
        return stage.also { openScene(it) }
    }

    /** A new stage for [file], not open yet. Throws when the file cannot be read. */
    fun readPrefab(file: File): Scene {
        val text = file.readText()
        val asset = prefabStore.decode(text, file)
        return PrefabStage.create(asset, file, prefabService).also {
            it.fileVersion = FileVersion(text)
            stageTemplates[it] = asset
        }
    }

    /**
     * Puts [fresh], read again from the prefab file of the open stage [old], in its tab, and rebuilds the open
     * instances of the prefab that were built from another version. Returns those instances.
     */
    fun replacePrefab(old: Scene, fresh: Scene): List<GameObject> {
        val known = stageTemplates[old]
        replaceScene(old, fresh)
        val asset = stageTemplates[fresh] ?: return emptyList()
        return prefabInstancesOf(asset.id)
            .filter { it.getComponent<PrefabInstance>()?.templateHash != asset.hash }
            .onEach { rebuildKeepingOverrides(it, asset, listOfNotNull(known)) }
    }

    /** What [instance] changed is captured against the one of [known] it was built from, else against the first. */
    private fun rebuildKeepingOverrides(instance: GameObject, asset: PrefabAsset, known: List<PrefabAsset>) {
        val hash = instance.getComponent<PrefabInstance>()?.templateHash
        val builtFrom = known.firstOrNull { it.hash == hash } ?: known.firstOrNull()
        if (builtFrom != null) prefabService.captureOverrides(instance, builtFrom)
        rebuildPrefabInstance(instance, asset, builtFrom)
    }

    /**
     * Writes the prefab [stage] edits to its file, then rebuilds every open instance of it from the new template,
     * each keeping its own overrides (captured against the template it was built from).
     */
    private fun savePrefabStage(stage: Scene, source: PrefabSource): Boolean {
        val asset = PrefabStage.toAsset(stage, prefabService) ?: run {
            saveError = "${source.file.absolutePath}: ${stage.name} has no object to save"
            logger.log("Prefab stage ${stage.name} has no object to save", LogLevel.ERROR)
            return false
        }
        val known = listOfNotNull(findPrefab(source.id), stageTemplates[stage])
        val text = try {
            prefabStore.saveChanged(asset, source.file)
        } catch (e: Exception) {
            val reason = "${source.file.absolutePath}: ${writeFailureReason(e)}"
            saveError = reason
            logger.log("Failed to save prefab to $reason", LogLevel.ERROR)
            return false
        }
        stage.isDirty = false
        stage.fileVersion?.record(text) ?: run { stage.fileVersion = FileVersion(text) }
        stageTemplates[stage] = asset
        logger.logEditor("Prefab saved to ${source.file.absolutePath}")
        prefabInstancesOf(source.id).forEach { rebuildKeepingOverrides(it, asset, known) }
        eventSystem.publish(SceneAction.Saved(stage))
        return true
    }

    private fun warnUnreadablePrefab(file: File, e: Throwable) =
        logger.log("Could not read prefab ${file.name}: ${e.message}", LogLevel.WARN)

    /** Each instance whose prefab changed since its overrides were captured is rebuilt from the prefab. */
    private fun refreshPrefabInstances(scene: Scene, root: File?, service: PrefabService, library: PrefabLibrary) {
        if (root == null) return
        forEachInstance(scene, find = { id -> library.find(root, id) }) { instance, asset ->
            val result = service.refresh(instance, asset)
            warnDropped(instance, result.droppedOverrides)
            if (result.changed) scene.isDirty = true
        }
    }

    /**
     * Stores each instance's live changes as its overrides. An instance stamped with another template than the one on
     * disk keeps its stored overrides: diffing against a prefab it was not built from would bake the old prefab in.
     */
    private fun captureInstanceOverrides(scene: Scene) {
        if (projectRoot == null) return
        forEachInstance(scene, action = ::captureOverrides)
    }

    private fun captureOverrides(instance: GameObject, asset: PrefabAsset) {
        val hash = instance.getComponent<PrefabInstance>()?.templateHash
        if (hash == null || hash == asset.hash) prefabService.captureOverrides(instance, asset)
    }

    /**
     * Nested instances before their parent, whose overrides hold them. Runtime-only objects are skipped: never saved,
     * owned by their spawner.
     */
    private fun forEachInstance(
        scene: Scene,
        find: (String) -> PrefabAsset? = ::findPrefab,
        action: (GameObject, PrefabAsset) -> Unit,
    ) {
        fun walk(node: GameObject) {
            node.children.toList().forEach { child ->
                if (child.isRuntimeOnly) return@forEach
                walk(child)
                val id = child.getComponent<PrefabInstance>()?.prefabId
                val asset = id?.let(find)
                if (asset != null) action(child, asset)
            }
        }
        walk(scene)
    }

    private fun warnDropped(instance: GameObject, dropped: List<String>) {
        if (dropped.isEmpty()) return
        logger.log(
            "Prefab instance ${instance.name}: overrides no longer in the prefab were dropped: " +
                dropped.joinToString {
                    "${PrefabOverrideKey.label(it)} (${PrefabOverrideKey.changeOf(it).name.lowercase()})"
                },
            LogLevel.WARN,
        )
    }

    private fun sceneOf(go: GameObject): Scene? = generateSequence(go) { it.parent }.filterIsInstance<Scene>().firstOrNull()

    fun switchScene(scene: Scene) {
        val sceneIndex = openScenes.indexOf(scene)
        if (sceneIndex < 0) return

        activeSceneIndex = sceneIndex
        systemManager.loadScene(scene)

        logger.log("Switched to scene: ${currentScene?.name}", LogLevel.ACTION)
        currentScene?.let { eventSystem.publish(SceneAction.Changed(it)) }
    }

    /**
     * Systems are loaded once, and only when [old] was the active scene. The tab stays, so the only event is one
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
        logger.log("Scene restored: ${new.name}", LogLevel.INFO)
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

        if (openScenes.isEmpty()) {
            activeSceneIndex = -1
            logger.log("All scenes closed. Clearing resource cache.", LogLevel.INFO)
        } else if (activeSceneIndex >= index) {
            activeSceneIndex = (activeSceneIndex - 1).coerceAtLeast(0)
            switchScene(openScenes[activeSceneIndex])
        }
    }

    fun destroy() {
        flushSaves()
        openScenes.forEach { it.destroyScene() }
        openScenes.clear()
        activeSceneIndex = -1
    }

    /**
     * Names an open [scene] [newName] and writes it to [file], which the caller has checked with [isTaken]. The file it
     * had before is the caller's to move.
     */
    fun renameScene(scene: Scene, newName: String, file: File): Boolean {
        if (!openScenes.contains(scene) || newName.isBlank()) return false

        scene.name = newName
        scene.sourceFile = file
        saveScene(scene, file.parent)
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

    /**
     * True when [file] is not [scene]'s own file and writing it would replace something: a file on disk, or the file of
     * another open scene.
     */
    fun isTaken(file: File, scene: Scene?): Boolean {
        val target = file.absoluteFile.normalize()
        if (scene != null && target == scene.sourceFile) return false
        return isOpenElsewhere(target, scene) || target.exists() || isBeingWritten(target)
    }

    private fun isBeingWritten(file: File): Boolean {
        flushSaves()
        return file.exists()
    }

    /** True when an open scene other than [scene] was read from, or saves to, [file]. */
    fun isOpenElsewhere(file: File, scene: Scene?): Boolean {
        val target = file.absoluteFile.normalize()
        return openScenes.any { it !== scene && it.sourceFile == target }
    }

    /** A new scene written to `<name>.scene` in [dirPath], or null when that file is taken ([isTaken]). */
    fun createNewScene(name: String, dirPath: String): Scene? {
        val dir = File(dirPath)
        val file = File(dir, "$name.scene")
        if (isTaken(file, null)) {
            logger.logEditor("Scene not created: ${file.absolutePath} already exists", LogLevel.ERROR)
            return null
        }
        val newScene = SceneCamera.addDefault(SceneSun.addDefaults(Scene(name)))
        if (!dir.exists()) dir.mkdirs()
        try {
            val text = serializer.encodeFile(FileKind.SCENE, newScene)
            file.writeText(text)
            newScene.sourceFile = file
            newScene.fileVersion = FileVersion(text)
            logger.log("Scene created: '$name'", LogLevel.ACTION)
        } catch (e: Exception) {
            logger.logEditor("Failed to create scene file ${file.absolutePath}: ${e.message}")
        }
        return newScene
    }

    /**
     * Each prefab instance's overrides are captured first, so the file holds what to re-apply when the prefab
     * changes. A prefab stage writes its `.prefab` instead.
     *
     * The scene goes to its own file ([Scene.sourceFile]). One without a file gets `<name>.scene` in [dirPath], and is
     * not saved when that file is taken ([isTaken]).
     *
     * The scene is read here; the file's text is built and written in the background. False means the scene was
     * refused or could not be encoded. [SceneAction.Saved] is published on the main thread once the file is complete. A failed write logs an
     * error, marks the scene dirty again and publishes [SceneAction.SaveFailed] on the main thread. Use [flushSaves]
     * before reading the file back.
     *
     * [prepared] is a complete [snapshotForSave] of the scene as it is now; without one the whole scene is read here.
     */
    fun saveScene(scene: Scene, dirPath: String, prepared: SceneSnapshot? = null): Boolean {
        val prefab = scene.prefabSource
        return if (prefab != null) savePrefabStage(scene, prefab) else saveToFile(scene, File(dirPath), prepared)
    }

    private fun saveToFile(scene: Scene, newSceneDir: File, prepared: SceneSnapshot?): Boolean {
        val file = scene.saveFile(newSceneDir)
        if (isTaken(file, scene)) {
            val reason = "${file.path} already exists and is not the file of ${scene.name}"
            saveError = reason
            logger.logEditor("Scene not saved: $reason", LogLevel.ERROR)
            return false
        }
        val snapshot = prepared?.root ?: readForSave(scene, file)
        return snapshot != null && write(scene, file, snapshot)
    }

    /**
     * Writes [scene] to [file], replacing what is there, before returning; the file becomes the scene's own and gives it
     * its name. Throws when it cannot be written, and the scene then keeps its file and name.
     */
    fun saveSceneAs(scene: Scene, file: File) {
        flushSaves()
        val oldName = scene.name
        scene.name = file.nameWithoutExtension
        try {
            captureInstanceOverrides(scene)
            val text = serializer.fileText(FileKind.SCENE, serializer.snapshot(scene))
            SceneWriter.writeAtomically(file, text)
            scene.fileVersion = FileVersion(text)
        } catch (e: Exception) {
            scene.name = oldName
            throw e
        }
        scene.sourceFile = file
        scene.isDirty = false
        logger.logEditor("Scene saved to ${file.path}")
        eventSystem.publish(SceneAction.Saved(scene))
    }

    private fun readForSave(scene: Scene, file: File): JsonObject? = try {
        captureInstanceOverrides(scene)
        serializer.snapshot(scene)
    } catch (e: Exception) {
        val reason = "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
        saveError = reason
        logger.logEditor("Failed to save scene to $reason", LogLevel.ERROR)
        null
    }

    private fun write(scene: Scene, file: File, snapshot: JsonObject): Boolean {
        scene.sourceFile = file
        scene.isDirty = false
        scenesBeingWritten.incrementAndGet()
        var text = ""
        sceneWriter.submit(file) {
            serializer.fileText(FileKind.SCENE, snapshot).also { text = it }
        }.whenComplete { _, error ->
            val reason = error?.let { "${file.absolutePath}: ${writeFailureReason(it.cause ?: it)}" }
            if (reason == null) scene.fileVersion?.record(text) ?: run { scene.fileVersion = FileVersion(text) }
            if (reason == null) failedWrites.remove(file) else failedWrites[file] = reason
            mainThreadPoster { onSceneWritten(scene, file, reason) }
        }
        return true
    }

    /** A snapshot of [scene] for [saveScene], still to be read: call [SceneSnapshot.advance] until it is complete. */
    fun snapshotForSave(scene: Scene): SceneSnapshot = SceneSnapshot(
        sequence {
            val objects = ArrayList<GameObject>()
            fun collect(node: GameObject) {
                PersistentChildrenSerializer.saved(node.children).forEach {
                    objects += it
                    collect(it)
                }
            }
            collect(scene)
            yield(null)
            val prefabs = HashMap<String, PrefabAsset?>()
            objects.takeIf { projectRoot != null }.orEmpty().asReversed().forEach { instance ->
                val id = instance.getComponent<PrefabInstance>()?.prefabId ?: return@forEach
                if (id !in prefabs) {
                    prefabs[id] = findPrefab(id)
                    yield(null)
                }
                prefabs[id]?.let { captureOverrides(instance, it) }
                yield(null)
            }
            val read = HashMap<GameObject, JsonObject>()
            fun withChildren(node: GameObject, own: JsonObject): JsonObject {
                val children = PersistentChildrenSerializer.saved(node.children)
                return JsonObject(own + ("children" to JsonArray(children.map { read[it] ?: serializer.snapshot(it) })))
            }
            objects.asReversed().forEach { node ->
                read[node] = withChildren(node, WithoutChildren.use { serializer.snapshot<GameObject>(node) })
                yield(null)
            }
            yield(withChildren(scene, WithoutChildren.use { serializer.snapshot(scene) }))
        },
    )

    private fun onSceneWritten(scene: Scene, file: File, failure: String?) {
        scenesBeingWritten.decrementAndGet()
        if (failure == null) {
            logger.logEditor("Scene saved to ${file.absolutePath}")
            eventSystem.publish(SceneAction.Saved(scene))
            return
        }
        logger.logEditor("Failed to save scene to $failure", LogLevel.ERROR)
        scene.isDirty = true
        eventSystem.publish(SceneAction.SaveFailed(scene, file, failure))
    }

    fun flushSaves() = sceneWriter.flush()

    /** Waits for the queued saves. Returns why [scene]'s last write failed, naming the file, or null. */
    fun awaitSave(scene: Scene): String? {
        flushSaves()
        return scene.sourceFile?.let { failedWrites[it] }
    }

    /** Deletes [scene]'s own file, if it has one, and closes it. */
    fun deleteScene(scene: Scene): Boolean {
        if (!openScenes.contains(scene)) return false
        scene.sourceFile?.takeIf { it.exists() }?.let {
            it.delete()
            logger.logEditor("Deleted scene file: ${it.path}")
        }

        closeScene(scene)
        return true
    }
}
