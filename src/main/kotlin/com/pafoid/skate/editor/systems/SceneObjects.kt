package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.editor.operations.AudioOps
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.PrefabOps
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.ui.actions.ObjectControls
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loading.SceneAssetRefs
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ModelColliders
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import java.io.File

@Suppress("TooManyFunctions") // one verb per object edit the editor offers
class SceneObjects(
    private val session: EditorSession,
    private val clipboard: ClipboardService,
    private val editorCamera: () -> CameraComponent?,
    private val askAnimation: (List<AnimationOps.ClipOffer>) -> Unit = {},
    private val askDelete: (List<GameObject>, Scene) -> Unit =
        { objects, scene -> deleteNowIn(session, objects, scene) },
) : ObjectControls {
    private val engine get() = session.engine
    private val logger get() = engine.logger
    private val currentScene: Scene? get() = engine.sceneManager.currentScene
    private val duplicateRepeat = DuplicateRepeat()

    private fun <A> run(op: Operation<A>, args: A): OpResult = session.run(op, args)

    override fun duplicate(gameObject: GameObject) {
        val scene = currentScene ?: return
        val targets = SelectionLogic.targets(scene, gameObject)
        val steps = duplicateRepeat.stepsFor(targets)
            ?.let { found -> targets.zip(found) { go, s -> go to EntityOps.Step(s.offset, s.rotation) }.toMap() }
            .orEmpty()
        run(EntityOps.duplicate, EntityOps.Duplicate(EntityOps.Targets.of(scene, targets), stepOf = steps))
        duplicateRepeat.record(targets, scene.selectedGameObjects)
        logger.logEditor("Duplicated ${targets.joinToString { it.name }}")
    }

    override fun delete(gameObject: GameObject, scene: Scene) =
        askDelete(SelectionLogic.targets(scene, gameObject), scene)

    override fun deleteNow(gameObjects: List<GameObject>, scene: Scene) = deleteNowIn(session, gameObjects, scene)

    override fun cut(gameObject: GameObject) {
        val scene = currentScene ?: return
        val targets = SelectionLogic.targets(scene, gameObject)
        clipboard.copy(targets)
        deleteNow(targets, scene)
    }

    override fun copy(gameObject: GameObject) = clipboard.copy(SelectionLogic.targets(currentScene, gameObject))

    override fun paste(parent: GameObject?) {
        val scene = currentScene ?: return
        val pasted = clipboard.pasteAll(scene, parent)
        if (pasted.isEmpty()) return
        pasted.forEach(engine.sceneManager::resolveReferences)
        add(scene, pasted, parent)
    }

    override fun rename(gameObject: GameObject, name: String) {
        val scene = currentScene ?: return
        run(EntityOps.rename, EntityOps.Rename(EntityOps.Targets.of(scene, listOf(gameObject)), name))
    }

    override fun setTag(gameObject: GameObject, tag: String) {
        val scene = currentScene ?: return
        run(EntityOps.setTag, EntityOps.SetTag(EntityOps.Targets.of(scene, listOf(gameObject)), tag))
    }

    override fun reparent(child: GameObject, parent: GameObject) {
        val scene = currentScene ?: return
        val targets = EntityOps.Targets.of(scene, SelectionLogic.targets(scene, child))
        run(EntityOps.reparent, EntityOps.Reparent(targets, parent))
    }

    override fun reorder(moved: GameObject, sibling: GameObject, after: Boolean) {
        val scene = currentScene ?: return
        val targets = EntityOps.Targets.of(scene, SelectionLogic.targets(scene, moved))
        run(EntityOps.reorder, EntityOps.Reorder(targets, sibling, after = after))
    }

    override fun setEnabled(gameObject: GameObject, enabled: Boolean) {
        flag(EntityOps.setEnabled, gameObject, enabled)
    }

    override fun setVisible(gameObject: GameObject, visible: Boolean) {
        if (flag(EntityOps.setVisible, gameObject, visible)) currentScene?.isDirty = true
    }

    override fun setLocked(gameObject: GameObject, locked: Boolean) {
        flag(EntityOps.setLocked, gameObject, locked)
    }

    private fun flag(op: Operation<EntityOps.Flag>, gameObject: GameObject, value: Boolean): Boolean {
        val scene = currentScene ?: return false
        return run(op, EntityOps.Flag(EntityOps.Targets.of(scene, listOf(gameObject)), value)) is OpResult.Ok
    }

    override fun resetTransform(gameObject: GameObject) {
        val transform = gameObject.getComponent<Transform>() ?: return
        val before = Transform().apply { copyFrom(transform) }
        val identity = Transform().apply {
            translation.set(0f, 0f, 0f)
            rotation.set(0f, 0f, 0f)
            scale.set(1f, 1f, 1f)
        }
        val entry = TransformCommand.Entry(gameObject, before, identity)
        run(EntityOps.transform, EntityOps.TransformEdit(entries = listOf(entry)))
    }

    override fun addComponentTo(gameObject: GameObject, create: () -> Component) {
        run(ComponentOps.add, ComponentOps.Add(ComponentOps.LiveOwner(gameObject), create) { added ->
            DrawDistance.afterAdding(added, listOf(DrawDistance.sceneCamera(currentScene), editorCamera()))
        })
    }

    override fun deleteComponent(component: Component) {
        run(ComponentOps.remove, ComponentOps.LiveComponent(component))
    }

    override fun setComponentEnabled(component: Component, enabled: Boolean) {
        run(ComponentOps.setEnabled, ComponentOps.Enable(ComponentOps.LiveComponent(component), enabled))
    }

    override fun spawnPrefab(type: PrefabType, position: Vector3f?, material: MaterialType?) {
        val scene = currentScene ?: return
        run(PrefabOps.spawn, PrefabOps.Spawn(scene.name, PrefabOps.Source.BuiltIn(type), position, material, scene))
        logger.logEditor("Spawned prefab: ${type.name}")
    }

    override fun placePrefab(path: String, position: Vector3f?) {
        val scene = currentScene ?: return
        val spawn = PrefabOps.Spawn(scene.name, PrefabOps.Source.Named(path), position, scene = scene)
        if (run(PrefabOps.spawn, spawn) is OpResult.Ok) logger.logEditor("Placed prefab: ${File(path).name}")
    }

    override fun createPrefab(gameObject: GameObject) {
        val result = run(PrefabOps.create, PrefabOps.Create(ComponentOps.LiveOwner(gameObject)))
        val path = ((result as? OpResult.Ok)?.data as? JsonObject)?.get("path")?.jsonPrimitive?.content ?: return
        EditorToast.show(engine.stringManager.getString("hierarchy.prefab_created", path))
        logger.logEditor("Created prefab $path from ${gameObject.name}")
    }

    override fun dropModel(path: String, position: Vector3f?) {
        val scene = currentScene ?: return
        val model = runCatching { engine.assetsManager.loadModel(path) }.getOrElse {
            logger.logEditor("Cannot load model $path: ${it.message}", LogLevel.ERROR)
            return
        }
        val obj = GameObject(File(path).nameWithoutExtension)
            .addComponent(Transform().apply { position?.let { translation.set(it) } })
            .addComponent(RenderComponent(model))
        ModelColliders.applyTo(obj, model)
        add(scene, listOf(obj))
        if (engine.assetsManager.getModel(path) == null) {
            val message = engine.stringManager.getString("viewport.drop.broken_model", File(path).name)
            EditorToast.show(message, error = true)
        }
        logger.logEditor("Added model ${File(path).name}")
    }

    override fun dropTexture(path: String, target: GameObject?, position: Vector3f?) {
        when {
            target != null -> applyTexture(target, path)
            position != null -> createTexturedPlane(position, path)
        }
    }

    private fun applyTexture(gameObject: GameObject, texturePath: String) {
        if (gameObject.getComponent<RenderComponent>() == null) {
            logger.logEditor("Object has no RenderComponent")
            return
        }
        val args = MaterialOps.TextureDrop(texturePath, gameObject = gameObject, scene = currentScene)
        if (run(MaterialOps.applyTexture, args) is OpResult.Ok) {
            logger.logEditor("Applied texture to ${gameObject.name}: $texturePath")
        }
    }

    private fun createTexturedPlane(position: Vector3f, texturePath: String) {
        val scene = currentScene ?: return
        val jobs = engine.jobSystem
        val assets = engine.assetsManager
        jobs.runAsync {
            assets.prefetch(SceneAssetRefs(textures = setOf(texturePath), models = setOf(EngineDefaults.Models.CUBE)))
            jobs.runOnMain {
                val plane = GameObject("TexturedPlane")
                plane.addComponent(Transform().apply {
                    translation.set(position)
                    scale.set(PLANE_SIZE, PLANE_THICKNESS, PLANE_SIZE)
                })
                val texture = assets.getTexture(texturePath)
                val baseModel = assets.loadModel(EngineDefaults.Models.CUBE)
                val model = `3dModel`(path = EngineDefaults.Models.CUBE, mesh = baseModel.mesh)
                val material = Material(texture)
                val render = RenderComponent(model, castShadow = false, receiveShadow = true, material = material)
                plane.addComponent(render)
                plane.addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = PLANE_FRICTION })
                plane.addComponent(BoxCollider3D(Vector3f(PLANE_SIZE / 2, PLANE_THICKNESS / 2, PLANE_SIZE / 2)))
                add(scene, listOf(plane))
                logger.logEditor("Created textured plane at ${position.x}, ${position.y}, ${position.z}")
            }
        }
    }

    override fun dropSound(path: String, target: GameObject) {
        val had = target.getComponent<AudioComponent>()
        if (had?.soundFilePath == path) return
        if (run(AudioOps.addComponentOp, AudioOps.AddSource(Ref.live(target), path, bus = null)) !is OpResult.Ok) return
        currentScene?.isDirty = true
        val verb = if (had != null) "Updated sound for" else "Added AudioComponent to"
        logger.logEditor("$verb ${target.name}: $path")
    }

    override fun applyAnimation(animation: Animation, targets: List<GameObject>) {
        val clips = engine.assetsManager.getAnimations(animation.path).ifEmpty { listOf(animation) }
        val offers = AnimationOps.offers(targets, clips, logger)
        val only = offers.singleOrNull()
        when {
            offers.isEmpty() -> applyClip(animation, targets.take(1), skipMissingBones = false)
            only != null && only.missingBones.isEmpty() -> applyClip(only.clip, only.targets, skipMissingBones = false)
            else -> askAnimation(offers)
        }
    }

    override fun applyClip(clip: Animation, targets: List<GameObject>, skipMissingBones: Boolean) {
        val args = AnimationOps.Apply(Ref.live(targets), Ref.live(clip), skipMissingBones)
        if (run(AnimationOps.apply, args) is OpResult.Ok) currentScene?.isDirty = true
    }

    private fun add(scene: Scene, objects: List<GameObject>, parent: GameObject? = null) {
        run(EntityOps.create, EntityOps.Create(EntityOps.SceneRef.of(scene), objects, parent))
    }

    private companion object {
        const val PLANE_SIZE = 10f
        const val PLANE_THICKNESS = 0.1f
        const val PLANE_FRICTION = 0.5f

        fun deleteNowIn(session: EditorSession, gameObjects: List<GameObject>, scene: Scene) {
            val logger = session.engine.logger
            val targets = gameObjects.filter { it !== scene.prefabRoot }
            if (targets.size < gameObjects.size) {
                logger.logEditor("The prefab's root object cannot be deleted", LogLevel.WARN)
            }
            if (targets.isEmpty()) return
            if (session.run(EntityOps.delete, EntityOps.Targets.of(scene, targets)) !is OpResult.Ok) return
            scene.selectedGameObject = null
            logger.logEditor("Deleted ${targets.joinToString { it.name }}")
        }
    }
}
