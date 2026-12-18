package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.commandForEach
import com.pafoid.skate.editor.commands.editor.TogglePhysicsDebugCommand
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.commands.scene.DuplicateGameObjectCommand
import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.events.ViewportAction.AddComponent
import com.pafoid.skate.editor.events.ViewportAction.ApplyAnimation
import com.pafoid.skate.editor.events.ViewportAction.CreateCamera
import com.pafoid.skate.editor.events.ViewportAction.CreateEmpty
import com.pafoid.skate.editor.events.ViewportAction.CreateEmptyChild
import com.pafoid.skate.editor.events.ViewportAction.CreateLight
import com.pafoid.skate.editor.events.ViewportAction.CreatePrimitive
import com.pafoid.skate.editor.events.ViewportAction.Delete
import com.pafoid.skate.editor.events.ViewportAction.DropSound
import com.pafoid.skate.editor.events.ViewportAction.DropTexture
import com.pafoid.skate.editor.events.ViewportAction.Duplicate
import com.pafoid.skate.editor.events.ViewportAction.FocusSelected
import com.pafoid.skate.editor.events.ViewportAction.FrameAll
import com.pafoid.skate.editor.events.ViewportAction.GameObjectSelected
import com.pafoid.skate.editor.events.ViewportAction.PasteClipboard
import com.pafoid.skate.editor.events.ViewportAction.RemoveComponent
import com.pafoid.skate.editor.events.ViewportAction.RenameGameObject
import com.pafoid.skate.editor.events.ViewportAction.Reparent
import com.pafoid.skate.editor.events.ViewportAction.ResetCamera
import com.pafoid.skate.editor.events.ViewportAction.ResetTransform
import com.pafoid.skate.editor.events.ViewportAction.ScreenshotRequested
import com.pafoid.skate.editor.events.ViewportAction.SelectionCleared
import com.pafoid.skate.editor.events.ViewportAction.SetGameObjectEnabled
import com.pafoid.skate.editor.events.ViewportAction.SetSimulationTimeScale
import com.pafoid.skate.editor.events.ViewportAction.SpawnPrefab
import com.pafoid.skate.editor.events.ViewportAction.ToggleGizmo
import com.pafoid.skate.editor.events.ViewportAction.ToggleLock
import com.pafoid.skate.editor.events.ViewportAction.TogglePhysicsDebug
import com.pafoid.skate.editor.events.ViewportAction.ToggleVisibility
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.editor.operations.AudioOps
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.PrefabOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.systems.ClipboardService
import com.pafoid.skate.editor.systems.DuplicateRepeat
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.SelectionLogic
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ModelColliders
import com.pafoid.skate.engine.render.data.LightType
import org.joml.Vector3f
import java.io.File

class ViewportActionHandler(
    private val engine: Engine,
    private val undoRedoManager: UndoRedoManager,
    private val clipboardService: ClipboardService,
    private val editorCamera: EditorCamera,
    private val viewportRenderer: ViewportRenderer,
    private val gizmoSystem: GizmoSystem,
    /** The editor's one session (Editor.kt): object edits run the entity operations on it. */
    private val session: EditorSession,
) {
    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    private val sceneManager = engine.sceneManager
    private val gameObjectManager = engine.gameObjectManager
    private val assetsManager = engine.assetsManager
    private val duplicateRepeat = DuplicateRepeat()

    fun init() {
        eventSystem.subscribe<GameObjectSelected> { event ->
            sceneManager.currentScene?.selectedGameObject = event.gameObject
        }

        eventSystem.subscribe<ViewportAction.MultiSelectionChanged> { event ->
            sceneManager.currentScene?.setSelection(event.selectedObjects)
        }

        eventSystem.subscribe<SelectionCleared> {
            sceneManager.currentScene?.selectedGameObject = null
        }

        eventSystem.subscribe<ScreenshotRequested> {
            viewportRenderer.captureScreenshot()
        }

        eventSystem.subscribe<CreateEmpty> { event ->
            handleCreateEmpty(event.scene)
        }
        eventSystem.subscribe<CreatePrimitive> { event ->
            handleCreatePrimitive(event.name, event.type, event.halfExtents)
        }
        eventSystem.subscribe<CreateLight> { event ->
            handleCreateLight(event.name, event.type)
        }
        eventSystem.subscribe<CreateCamera> { event ->
            handleCreateCamera(event.scene)
        }

        eventSystem.subscribe<SpawnPrefab> { event ->
            sceneManager.currentScene?.let { handleSpawnPrefab(event.prefabType, event.position, event.material, it) }
        }

        eventSystem.subscribe<ViewportAction.DropModel> { event ->
            sceneManager.currentScene?.let { handleDropModel(event.modelPath, event.dropPosition, it) }
        }
        eventSystem.subscribe<DropTexture> { event ->
            handleDropTexture(event.texturePath, event.targetObject, event.dropPosition)
        }
        eventSystem.subscribe<DropSound> { event ->
            addSoundToObject(event.targetObject, event.soundPath)
        }
        eventSystem.subscribe<ApplyAnimation> { event ->
            handleApplyAnimation(event.animation, event.targetObject)
        }

        eventSystem.subscribe<Duplicate> { event ->
            handleDuplicate(event.gameObject)
        }
        // A user delete asks first (DeleteObjectsDialog); Cut deletes right away.
        eventSystem.subscribe<Delete> { event ->
            if (!event.confirm) handleDelete(SelectionLogic.targets(event.scene, event.gameObject), event.scene)
        }
        eventSystem.subscribe<ViewportAction.DeleteConfirmed> { event ->
            handleDelete(event.gameObjects, event.scene)
        }
        eventSystem.subscribe<RenameGameObject> { event ->
            handleRename(event.gameObject, event.newName)
        }
        eventSystem.subscribe<SetGameObjectEnabled> { event ->
            flag(EntityOps.setEnabled, event.gameObject, event.enabled)
        }
        eventSystem.subscribe<ViewportAction.RenameComponent> { event ->
            ComponentOps.rename.runInEditor(session, ComponentOps.Rename(ComponentOps.LiveComponent(event.component), event.newName))
        }
        eventSystem.subscribe<ViewportAction.SetComponentEnabled> { event ->
            ComponentOps.setEnabled.runInEditor(session, ComponentOps.Enable(ComponentOps.LiveComponent(event.component), event.enabled))
        }
        eventSystem.subscribe<AddComponent> { event ->
            ComponentOps.add.runInEditor(session, ComponentOps.Add(ComponentOps.LiveOwner(event.gameObject), event.create) { added ->
                DrawDistance.afterAdding(added, listOf(DrawDistance.sceneCamera(sceneManager.currentScene), editorCamera.camera))
            })
        }
        eventSystem.subscribe<RemoveComponent> { event ->
            ComponentOps.remove.runInEditor(session, ComponentOps.LiveComponent(event.component))
        }
        eventSystem.subscribe<ToggleVisibility> { event ->
            if (flag(EntityOps.setVisible, event.gameObject, event.visible)) sceneManager.currentScene?.isDirty = true
        }
        eventSystem.subscribe<ToggleLock> { event ->
            flag(EntityOps.setLocked, event.gameObject, event.locked)
        }
        eventSystem.subscribe<Reparent> { event ->
            val scene = sceneManager.currentScene ?: return@subscribe
            handleReparent(SelectionLogic.targets(scene, event.child), event.newParent, scene)
        }
        eventSystem.subscribe<ViewportAction.CreateUi> { event ->
            val scene = sceneManager.currentScene ?: return@subscribe
            EntityOps.createUi.runInEditor(session, EntityOps.CreateUi(EntityOps.SceneRef.of(scene), event.kind, event.parent ?: scene.selectedGameObject))
        }
        eventSystem.subscribe<CreateEmptyChild> { event ->
            handleCreateEmptyChild(event.parent)
        }
        eventSystem.subscribe<ViewportAction.CutClipboard> { event ->
            handleCutClipboard(event.gameObject)
        }
        eventSystem.subscribe<ViewportAction.CopyClipboard> { event ->
            clipboardService.copy(SelectionLogic.targets(sceneManager.currentScene, event.gameObject))
        }
        eventSystem.subscribe<PasteClipboard> { event ->
            handlePasteClipboard(event.parent)
        }
        eventSystem.subscribe<EngineAction.SetRuntimePlaying> { event ->
            handleSetRuntimePlaying(event.playing)
        }
        eventSystem.subscribe<SetSimulationTimeScale> { event ->
            handleSetSimulationTimeScale(event.timeScale)
        }
        eventSystem.subscribe<ResetTransform> { event ->
            handleResetTransform(event.gameObject)
        }
        eventSystem.subscribe<TogglePhysicsDebug> {
            undoRedoManager.executeCommand(TogglePhysicsDebugCommand(engine.systemManager))
        }
        eventSystem.subscribe<ToggleGizmo> { event ->
            gizmoSystem.toggleGizmo(event.gizmoId)
        }

        eventSystem.subscribe<FocusSelected> {
            handleFocusSelected()
        }
        eventSystem.subscribe<FrameAll> {
            val scene = sceneManager.currentScene
            if (scene != null && !editorCamera.frameAll(scene)) logger.logEditor("Frame All: nothing visible to frame")
        }
        eventSystem.subscribe<ResetCamera> {
            handleResetCamera()
        }
    }

    private fun handleCreateEmpty(scene: Scene) {
        val newObj = GameObject("GameObject")
        add(scene, listOf(newObj))
        logger.logEditor("Created empty GameObject: ${newObj.name}")
    }

    private fun handleCreatePrimitive(name: String, type: PrimitiveType, halfExtents: Vector3f) {
        val scene = sceneManager.currentScene ?: return
        EntityOps.createPrimitive.runInEditor(session, EntityOps.CreatePrimitive(EntityOps.SceneRef.of(scene), name, type, halfExtents))
        logger.logEditor("Created primitive: $name")
    }

    private fun handleCreateLight(name: String, type: LightType) {
        val scene = sceneManager.currentScene ?: return
        EntityOps.createLight.runInEditor(session, EntityOps.CreateLight(EntityOps.SceneRef.of(scene), name, type))
        logger.logEditor("Created light: $name")
    }

    private fun handleCreateCamera(scene: Scene) {
        val add = ComponentOps.Add(ComponentOps.LiveOwner(scene), { CameraComponent.editorDefault() })
        ComponentOps.add.runInEditor(session, add)
        logger.logEditor("Created camera: ${CameraComponent::class.simpleName}")
    }

    private fun handleSpawnPrefab(prefabType: PrefabType, position: Vector3f?, material: MaterialType?, scene: Scene) {
        PrefabOps.spawn.runInEditor(session, PrefabOps.Spawn(scene.name, prefabType, position, material, scene))
        logger.logEditor("Spawned prefab: ${prefabType.name}")
    }

    private fun handleDropTexture(texturePath: String, targetObject: GameObject?, dropPosition: Vector3f?) {
        targetObject?.let { obj ->
            applyTextureToObject(obj, texturePath)
        } ?: run {
            dropPosition?.let { pos ->
                createTexturedPlane(pos, texturePath)
            }
        }
    }

    private fun handleApplyAnimation(animation: Animation, targetObject: GameObject) {
        applyAnimationToObject(targetObject, animation)
    }

    /** Runs a flag operation on [gameObject] in the current scene; true when it ran. */
    private fun flag(op: Operation<EntityOps.Flag>, gameObject: GameObject, value: Boolean): Boolean {
        val scene = sceneManager.currentScene ?: return false
        return op.runInEditor(session, EntityOps.Flag(EntityOps.Targets.of(scene, listOf(gameObject)), value)) is OpResult.Ok
    }

    /** Adds [objects] the editor built (a drop, the clipboard) under [parent], or the scene root. */
    private fun add(scene: Scene, objects: List<GameObject>, parent: GameObject? = null) {
        EntityOps.create.runInEditor(session, EntityOps.Create(EntityOps.SceneRef.of(scene), objects, parent))
    }

    private fun handleDuplicate(gameObject: GameObject) {
        val scene = sceneManager.currentScene ?: return
        val targets = SelectionLogic.targets(scene, gameObject)
        val steps = duplicateRepeat.stepsFor(targets)
        if (steps == null) {
            EntityOps.duplicate.runInEditor(session, EntityOps.Targets.of(scene, targets))
        } else {
            // A moved copy duplicated again: the next copy goes the same step further.
            repeatDuplicate(scene, targets, steps)
        }
        duplicateRepeat.record(targets, scene.selectedGameObjects)
        logger.logEditor("Duplicated ${targets.joinToString { it.name }}")
    }

    private fun repeatDuplicate(scene: Scene, targets: List<GameObject>, steps: List<DuplicateRepeat.Step>) {
        val stepOf = targets.zip(steps).toMap()
        val copiesOf = { cmds: List<Command> -> cmds.mapNotNull { (it as? DuplicateGameObjectCommand)?.gameObject } }
        val key = "command.CompositeCommand.duplicate"
        val command = commandForEach(key, "Duplicate", targets, scene, copiesOf) { go ->
            val step = stepOf.getValue(go)
            DuplicateGameObjectCommand(go, scene, gameObjectManager, step.offset, step.rotation)
        } ?: return
        undoRedoManager.executeCommand(command)
    }

    private fun handleDelete(gameObjects: List<GameObject>, scene: Scene) {
        // A prefab stage keeps its root: delete what is under it, never the prefab itself.
        val targets = gameObjects.filter { it !== scene.prefabRoot }
        if (targets.size < gameObjects.size) logger.logEditor("The prefab's root object cannot be deleted", LogLevel.WARN)
        if (targets.isEmpty()) return
        if (EntityOps.delete.runInEditor(session, EntityOps.Targets.of(scene, targets)) !is OpResult.Ok) return
        eventSystem.publish(SelectionCleared)
        logger.logEditor("Deleted ${targets.joinToString { it.name }}")
    }

    /** Moves [children] under [newParent] as one step; moves that would do nothing or make a cycle are skipped. */
    private fun handleReparent(children: List<GameObject>, newParent: GameObject, scene: Scene) {
        EntityOps.reparent.runInEditor(session, EntityOps.Reparent(EntityOps.Targets.of(scene, children), newParent))
    }

    private fun handleRename(gameObject: GameObject, newName: String) {
        val scene = sceneManager.currentScene ?: return
        EntityOps.rename.runInEditor(session, EntityOps.Rename(EntityOps.Targets.of(scene, listOf(gameObject)), newName))
    }

    private fun handleCreateEmptyChild(parent: GameObject) {
        val scene = sceneManager.currentScene ?: return
        val childObj = GameObject("GameObject")
        childObj.addComponent(Transform())
        add(scene, listOf(childObj), parent)
    }

    private fun handleCutClipboard(go: GameObject) {
        val scene = sceneManager.currentScene ?: return
        val targets = SelectionLogic.targets(scene, go)
        clipboardService.copy(targets)
        handleDelete(targets, scene)
    }

    private fun handlePasteClipboard(parent: GameObject?) {
        val scene = sceneManager.currentScene ?: return
        val pasted = clipboardService.pasteAll()
        if (pasted.isEmpty()) return
        val offset = pasted.first().getComponent<Transform>()?.translation?.let { Vector3f(it).negate() } ?: Vector3f()
        pasted.forEach { it.getComponent<Transform>()?.translation?.add(offset) }
        add(scene, pasted, parent)
    }

    /** Camera and play speed follow Play; the pre-play snapshot is [PlayModeHandler]'s. */
    private fun handleSetRuntimePlaying(playing: Boolean) {
        if (!playing) {
            // Only the play-mode speed resets, on every scene that may have played; the saved timeScale stays
            sceneManager.openScenes.forEach { it.getComponent<DayNightCycleComponent>()?.playTimeScale = 1.0f }
            eventSystem.publish(CameraAction.SetCamera(editorCamera.camera, editorCamera.transform))
        } else {
            val sceneCameras = sceneManager.currentScene?.getAllComponents<CameraComponent>().orEmpty()
            val sceneCamera = sceneCameras.firstOrNull { it.isDefault } ?: sceneCameras.firstOrNull()
            sceneCamera?.let {
                eventSystem.publish(
                    CameraAction.SetCamera(
                        it,
                        it.gameObject?.getComponent<Transform>()
                    )
                )
            }
        }
    }

    private fun handleSetSimulationTimeScale(timeScale: Float) {
        sceneManager.currentScene?.getComponent<DayNightCycleComponent>()?.playTimeScale = timeScale
    }

    private fun handleResetTransform(gameObject: GameObject) {
        val transform = gameObject.getComponent<Transform>() ?: return
        val oldTransform = Transform().apply { copyFrom(transform) }
        val newTransform = Transform().apply {
            translation.set(0f, 0f, 0f)
            rotation.set(0f, 0f, 0f)
            scale.set(1f, 1f, 1f)
        }
        EntityOps.transform.runInEditor(session, EntityOps.TransformEdit(entries = listOf(TransformCommand.Entry(gameObject, oldTransform, newTransform))))
    }

    private fun handleFocusSelected() {
        val selected = sceneManager.currentScene?.selectedGameObject ?: return
        val transform = selected.getComponent<Transform>() ?: return
        val pos = transform.translation

        val offset = Vector3f(5f, 5f, 5f)
        editorCamera.transform.translation.set(Vector3f(pos).add(offset))
        editorCamera.transform.lookAt(pos)
        logger.logEditor("Focused on: ${selected.name}")
    }

    private fun handleResetCamera() {
        editorCamera.transform.translation.set(0f, 5f, 20f) // Should be initial values from scene file
        editorCamera.transform.rotation.set(0f, 0f, 0f)
        logger.logEditor("Reset camera")
    }

    private fun applyTextureToObject(gameObject: GameObject, texturePath: String) {
        if (gameObject.getComponent<RenderComponent>() == null) {
            logger.logEditor("Object has no RenderComponent")
            return
        }

        val result = MaterialOps.applyTexture.runInEditor(
            session, MaterialOps.TextureDrop(texturePath, gameObject = gameObject, scene = sceneManager.currentScene),
        )
        if (result is OpResult.Ok) logger.logEditor("Applied texture to ${gameObject.name}: $texturePath")
    }

    private fun handleDropModel(path: String, position: Vector3f?, scene: Scene) {
        val model = runCatching { engine.assetsManager.loadModel(path) }.getOrElse {
            logger.logEditor("Cannot load model $path: ${it.message}", LogLevel.ERROR)
            return
        }
        val obj = GameObject(File(path).nameWithoutExtension)
            .addComponent(Transform().apply { position?.let { translation.set(it) } })
            .addComponent(RenderComponent(model))
        ModelColliders.applyTo(obj, model)
        add(scene, listOf(obj))
        logger.logEditor("Added model ${File(path).name}")
    }

    private fun createTexturedPlane(position: Vector3f, texturePath: String) {
        val scene = sceneManager.currentScene ?: return

        engine.jobSystem.runAsync {
            val planeObj = GameObject("TexturedPlane")
            val transform = Transform()
            transform.translation.set(position)
            transform.scale.set(10f, 0.1f, 10f)
            planeObj.addComponent(transform)

            val texture = engine.assetsManager.getTexture(texturePath)
            val baseModel = engine.assetsManager.loadModel(EngineDefaults.Models.CUBE)
            val model = `3dModel`(path = EngineDefaults.Models.CUBE, mesh = baseModel.mesh)

            engine.jobSystem.runOnMain {
                val renderComponent =
                    RenderComponent(model, castShadow = false, receiveShadow = true, material = Material(texture))
                planeObj.addComponent(renderComponent)
                planeObj.addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = 0.5f; })
                planeObj.addComponent(BoxCollider3D(Vector3f(5f, 0.05f, 5f)))
                add(scene, listOf(planeObj))
                logger.logEditor("Created textured plane at ${position.x}, ${position.y}, ${position.z}")
            }
        }
    }

    private fun addSoundToObject(gameObject: GameObject, soundPath: String) {
        val audioComponent = gameObject.getComponent<AudioComponent>()
        if (audioComponent?.soundFilePath == soundPath) return

        AudioOps.addComponent(gameObject, soundPath, bus = null, engine.assetsManager.paths, undoRedoManager::executeCommand)
        sceneManager.currentScene?.isDirty = true

        if (audioComponent != null) {
            logger.logEditor("Updated sound for ${gameObject.name}: $soundPath")
        } else {
            logger.logEditor("Added AudioComponent to ${gameObject.name}: $soundPath")
        }
    }

    private fun applyAnimationToObject(gameObject: GameObject, animation: Animation) {
        // The command adds an Animator when the object has none; undo removes it again.
        AnimationOps.applyAnimation(gameObject, animation, logger, undoRedoManager::executeCommand)
        sceneManager.currentScene?.isDirty = true
    }
}
