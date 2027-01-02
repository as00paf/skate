package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.PathOps
import com.pafoid.skate.editor.operations.PrefabOps
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.PlayModeGuards
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabCatalog
import com.pafoid.skate.engine.assets.prefab.PrefabCategory
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.render.data.LightType
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiKind
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val OVAL_POINTS = 8
private const val OVAL_HALF_WIDTH = 20f
private const val OVAL_HALF_LENGTH = 30f

internal object EditActions {
    private val hasSelection: (ActionContext) -> Boolean = { it.selectedOrNull != null }
    private val hasScene: (ActionContext) -> Boolean = { it.sceneOrNull != null }
    private val canSave: (ActionContext) -> Boolean = { hasScene(it) && it.play.mode == PlayMode.EDIT }

    val edit: List<EditorAction> = listOf(
        EditorAction("edit.undo", "menu.edit.undo", Icons.UNDO, shortcuts = listOf(EditorShortcuts.UNDO)) {
            it.session.undoRedo.undo()
        },
        EditorAction(
            "edit.redo", "menu.edit.redo", Icons.REDO,
            shortcuts = listOf(EditorShortcuts.REDO, EditorShortcuts.REDO_ALT),
        ) { it.session.undoRedo.redo() },
        EditorAction(
            "edit.cut", "menu.edit.cut", Icons.CUT,
            shortcuts = listOf(EditorShortcuts.CUT), enabled = hasSelection,
        ) {
            EditorViews.objects.cut(it.selected)
        },
        EditorAction(
            "edit.copy", "menu.edit.copy", Icons.COPY,
            shortcuts = listOf(EditorShortcuts.COPY), enabled = hasSelection,
        ) {
            EditorViews.objects.copy(it.selected)
        },
        EditorAction(
            "edit.paste", "menu.edit.paste", Icons.PASTE,
            shortcuts = listOf(EditorShortcuts.PASTE), enabled = hasScene,
        ) {
            it.requireScene()
            EditorViews.objects.paste()
        },
        EditorAction(
            "edit.duplicate", "search.action.duplicate", Icons.CLONE,
            keywords = listOf("duplicate", "copy", "clone", "replicate"),
            descriptionKey = "search.action.duplicate.desc",
            shortcuts = listOf(EditorShortcuts.DUPLICATE), enabled = hasSelection,
        ) { EditorViews.objects.duplicate(it.selected) },
        EditorAction(
            EditorActions.CREATE_PREFAB, "context.hierarchy.create_prefab", Icons.CUBE,
            keywords = listOf("create", "make", "save", "prefab", "object"),
            descriptionKey = "context.hierarchy.create_prefab.tooltip", enabled = hasSelection,
        ) { EditorViews.objects.createPrefab(it.selected) },
        EditorAction(
            "edit.delete", "search.action.delete", Icons.TRASH,
            keywords = listOf("delete", "remove", "destroy", "trash", "kill"),
            descriptionKey = "search.action.delete.desc",
            shortcuts = listOf(EditorShortcuts.DELETE), enabled = hasSelection,
        ) { EditorViews.objects.delete(it.selected, it.scene) },
        EditorAction(
            "edit.rename", "search.action.rename_gameobject", Icons.EDIT,
            keywords = listOf("rename", "object", "gameobject", "name", "title"),
            descriptionKey = "search.action.rename_gameobject.desc",
            shortcuts = listOf(EditorShortcuts.RENAME), enabled = hasSelection,
        ) { EditorViews.hierarchy.startRename(it.selected) },
        EditorAction(
            "edit.reset_transform", "search.action.reset_transform", Icons.ARROW_ROTATE,
            keywords = listOf("reset", "transform", "position", "rotation", "scale", "identity", "zero"),
            descriptionKey = "search.action.reset_transform.desc", enabled = hasSelection,
        ) { EditorViews.objects.resetTransform(it.selected) },
        EditorAction(
            "edit.toggle_visibility", "lbl.hierarchy.toggle_visibility", Icons.EYE,
            shortcuts = listOf(EditorShortcuts.TOGGLE_VISIBILITY), enabled = hasSelection,
        ) { it.selected.let { go -> EditorViews.objects.setVisible(go, !go.isVisible) } },
        EditorAction(
            "edit.toggle_lock", "lbl.hierarchy.toggle_lock", Icons.LOCK,
            shortcuts = listOf(EditorShortcuts.TOGGLE_LOCK), enabled = hasSelection,
        ) { it.selected.let { go -> EditorViews.objects.setLocked(go, !go.isLocked) } },
        EditorAction(
            "edit.deselect", "lbl.keybindings.deselect", Icons.MOUSE_POINTER,
            shortcuts = listOf(EditorShortcuts.DESELECT), enabled = { hasSelection(it) && !deselectClaimedByGame(it) },
        ) { it.scene.selectedGameObject = null },
    )

    private fun deselectClaimedByGame(ctx: ActionContext): Boolean {
        val engine = ctx.engine
        val actions = engine.systemManager.getSystem<InputSystem>()?.actionMap
        val bindings = actions?.let { it.bindings(UiNavigationActions.CANCEL) + it.bindings(UiActions.PAUSE) }.orEmpty()
        return PlayModeGuards.deselectClaimedByGame(
            engine.runtimePlaying, EditorShortcuts.DESELECT.combo().key, bindings,
        )
    }

    val scene: List<EditorAction> = listOf(
        EditorAction(
            "scene.new", "search.action.create_scene", Icons.PLUS,
            keywords = listOf("create", "new", "scene", "add", "empty"),
            descriptionKey = "search.action.create_scene.desc",
            shortcuts = listOf(EditorShortcuts.NEW_SCENE),
        ) { EditorViews.scenes.create() },
        EditorAction(
            "scene.save", "search.action.save_scene", Icons.SAVE,
            keywords = listOf("save", "scene", "disk", "write", "store"),
            descriptionKey = "search.action.save_scene.desc",
            shortcuts = listOf(EditorShortcuts.SAVE_SCENE), enabled = canSave,
        ) { EditorViews.scenes.save(it.scene) },
        EditorAction(
            "scene.save_as", "search.action.save_scene_as", Icons.SAVE,
            keywords = listOf("save", "as", "scene", "export", "copy"),
            descriptionKey = "search.action.save_scene_as.desc",
            shortcuts = listOf(EditorShortcuts.SAVE_SCENE_AS), enabled = canSave,
        ) { EditorViews.scenes.saveAs(it.scene) },
        EditorAction(
            "scene.rename", "search.action.rename_scene", Icons.EDIT,
            keywords = listOf("rename", "scene", "name", "title"), descriptionKey = "search.action.rename_scene.desc",
            enabled = hasScene,
        ) { EditorViews.sceneRename.prompt(it.scene) },
        EditorAction(
            "scene.close", "search.action.close_scene", Icons.WINDOW_CLOSE,
            keywords = listOf("close", "scene", "remove", "exit"), descriptionKey = "search.action.close_scene.desc",
            enabled = ::hasOtherScenes,
        ) { EditorViews.scenes.close(it.scene) },
        EditorAction(
            "scene.close_others", "search.action.close_other_scenes", Icons.WINDOW_CLOSE,
            keywords = listOf("close", "others", "scenes", "remove"),
            descriptionKey = "search.action.close_other_scenes.desc",
            enabled = hasScene,
        ) { EditorViews.scenes.closeOthers(it.scene) },
        EditorAction(
            "scene.delete", "search.action.delete_scene", Icons.TRASH,
            keywords = listOf("delete", "scene", "remove", "destroy", "file"),
            descriptionKey = "search.action.delete_scene.desc",
            enabled = ::hasOtherScenes,
        ) { EditorViews.scenes.delete(it.scene) },
        EditorAction(
            "project.open", "menu.file.open_project_menu", Icons.FOLDER_OPEN,
            shortcuts = listOf(EditorShortcuts.OPEN_PROJECT),
        ) { EditorViews.project.openWithDialog() },
        EditorAction(
            "project.save", "menu.file.save_project", Icons.SAVE,
            enabled = { EditorViews.session?.projects?.hasProject() == true },
        ) { EditorViews.project.save() },
    )

    private fun hasOtherScenes(ctx: ActionContext): Boolean =
        ctx.sceneOrNull != null && (EditorViews.engine?.sceneManager?.openScenes?.size ?: 0) > 1

    private val primitives = listOf(
        Triple("cube", PrimitiveType.CUBE, Vector3f(0.5f, 0.5f, 0.5f)),
        Triple("sphere", PrimitiveType.SPHERE, Vector3f(0.5f, 0.5f, 0.5f)),
        Triple("cylinder", PrimitiveType.CYLINDER, Vector3f(0.5f, 1f, 0.5f)),
        Triple("plane", PrimitiveType.PLANE, Vector3f(5f, 0f, 5f)),
    )

    private val lights = listOf(
        Triple("directional", LightType.DIRECTIONAL, "DirectionalLight"),
        Triple("point", LightType.POINT, "PointLight"),
        Triple("spot", LightType.SPOT, "SpotLight"),
    )

    private fun ActionContext.sceneRef() = EntityOps.SceneRef.of(scene)

    private val primitiveWords = listOf("create", "primitive", "cube", "box", "3d", "object")
    private val textWords = listOf("create", "3d", "text", "label", "sign", "world", "object")
    private val lightWords = listOf("create", "light", "directional", "point", "spot", "lamp")
    private val pathWords = listOf("create", "driving", "path", "road", "race", "circuit", "car", "driver")
    private val prefabWords = listOf("spawn", "prefab", "ledge", "rail", "kicker", "ramp", "obstacle")

    val create: List<EditorAction> = buildList {
        add(
            EditorAction(
                EditorActions.CREATE_EMPTY, "context.viewport.create_empty", Icons.PLUS,
                keywords = listOf("create", "empty", "gameobject", "new", "add"),
                descriptionKey = "search.action.create_empty.desc",
                shortcuts = listOf(EditorShortcuts.CREATE_EMPTY), enabled = hasScene,
            ) { it.session.run(EntityOps.create, EntityOps.Create(it.sceneRef(), listOf(at(it, emptyObject())))) },
        )
        primitives.forEach { (name, type, half) ->
            val label = name.replaceFirstChar(Char::uppercase)
            val palette = type == PrimitiveType.CUBE
            add(
                EditorAction(
                    "${EditorActions.GROUP_3D}.$name", "context.viewport.create_3d_object.$name", Icons.CUBE,
                    keywords = if (palette) primitiveWords else emptyList(),
                    descriptionKey = if (palette) "search.action.create_primitive.desc" else null, enabled = hasScene,
                ) {
                    val args = EntityOps.CreatePrimitive(it.sceneRef(), label, type, Vector3f(half), place = it.place)
                    it.session.run(EntityOps.createPrimitive, args)
                },
            )
        }
        add(
            EditorAction(
                EditorActions.CREATE_3D_TEXT, "context.viewport.create_3d_object.text", Icons.FILE_FONT,
                keywords = textWords, descriptionKey = "search.action.create_3d_text.desc", enabled = hasScene,
            ) { it.session.run(EntityOps.create, EntityOps.Create(it.sceneRef(), listOf(at(it, worldText(it))))) },
        )
        lights.forEach { (name, type, objectName) ->
            val palette = type == LightType.DIRECTIONAL
            add(
                EditorAction(
                    "${EditorActions.GROUP_LIGHT}.$name", "context.viewport.create_light.$name", Icons.SUN,
                    keywords = if (palette) lightWords else emptyList(),
                    descriptionKey = if (palette) "search.action.create_light.desc" else null, enabled = hasScene,
                ) {
                    val args = EntityOps.CreateLight(it.sceneRef(), objectName, type, it.place)
                    it.session.run(EntityOps.createLight, args)
                },
            )
        }
        UiKind.entries.forEach { kind ->
            val key = "context.create_ui.${kind.name.lowercase()}"
            add(
                EditorAction(
                    "${EditorActions.GROUP_UI}.${kind.name.lowercase()}", key, Icons.PLUS,
                    enabled = hasScene,
                ) {
                    val parent = it.target?.parent ?: UiParents.forNew(kind, it.selectedOrNull)
                    it.session.run(EntityOps.createUi, EntityOps.CreateUi(it.sceneRef(), kind, parent))
                },
            )
        }
        add(
            EditorAction(
                EditorActions.CREATE_CAMERA, "context.viewport.create_camera", Icons.CAMERA,
                enabled = hasScene,
            ) {
                val camera = at(it, SceneCamera.create(isDefault = false))
                it.session.run(EntityOps.create, EntityOps.Create(it.sceneRef(), listOf(camera)))
            },
        )
        add(
            EditorAction(
                EditorActions.CREATE_DRIVING_PATH, "context.viewport.create_driving_path", Icons.ROUTE,
                keywords = pathWords, descriptionKey = "search.action.create_driving_path.desc", enabled = hasScene,
            ) { it.session.run(PathOps.create, PathOps.Create(it.sceneRef(), oval(it.place ?: Vector3f()))) },
        )
        PrefabCategory.entries.filter { it != PrefabCategory.PLAYER }.forEach { category ->
            PrefabCatalog.inCategory(category).forEach { entry -> add(prefab(category, entry.type)) }
        }
        add(
            EditorAction(
                EditorActions.CREATE_EMPTY_CHILD, "lbl.gameobject.empty", Icons.PLUS,
                params = mapOf("parent" to "the Hierarchy row (context menus only)"),
                enabled = { it.target?.parent != null },
            ) {
                val parent = it.target?.parent ?: throw ActionFailure("No parent object")
                it.session.run(EntityOps.create, EntityOps.Create(it.sceneRef(), listOf(emptyObject()), parent))
            },
        )
    }

    private fun at(ctx: ActionContext, made: GameObject): GameObject = made.also {
        ctx.place?.let { place -> it.getComponent<Transform>()?.translation?.add(place) }
    }

    private fun oval(center: Vector3f): List<Vector3f> = List(OVAL_POINTS) { i ->
        val angle = 2.0 * PI * i / OVAL_POINTS
        Vector3f(OVAL_HALF_WIDTH * cos(angle).toFloat(), 0f, -OVAL_HALF_LENGTH * sin(angle).toFloat()).add(center)
    }

    private fun emptyObject() = GameObject("GameObject").addComponent(Transform())

    private fun worldText(ctx: ActionContext): GameObject {
        val sample = ctx.session.engine.stringManager.getString("context.viewport.create_3d_object.text.sample")
        return GameObject("3D Text")
            .addComponent(Transform(Vector3f(0f, 1f, 0f)))
            .addComponent(WorldTextComponent(text = sample))
    }

    private fun prefab(category: PrefabCategory, type: PrefabType): EditorAction {
        val palette = type == PrefabType.LEDGE
        return EditorAction(
            "${EditorActions.GROUP_PREFAB}.${category.name.lowercase()}.${type.name.lowercase()}",
            type.nameKey,
            Icons.GEAR,
            keywords = if (palette) prefabWords else emptyList(),
            descriptionKey = if (palette) "search.action.spawn_prefab.desc" else null, enabled = hasScene,
        ) {
            val spawn = PrefabOps.Spawn(it.scene.name, PrefabOps.Source.BuiltIn(type), it.place, scene = it.scene)
            it.session.run(PrefabOps.spawn, spawn)
        }
    }

    val operations: Map<String, String> by lazy {
        create.associate { action ->
            action.id to when {
                action.id == EditorActions.CREATE_3D_TEXT -> EntityOps.create.id
                action.id == EditorActions.CREATE_DRIVING_PATH -> PathOps.create.id
                action.id.startsWith("${EditorActions.GROUP_3D}.") -> EntityOps.createPrimitive.id
                action.id.startsWith("${EditorActions.GROUP_LIGHT}.") -> EntityOps.createLight.id
                action.id.startsWith("${EditorActions.GROUP_UI}.") -> EntityOps.createUi.id
                action.id.startsWith("${EditorActions.GROUP_PREFAB}.") -> PrefabOps.spawn.id
                else -> EntityOps.create.id
            }
        }
    }
}
