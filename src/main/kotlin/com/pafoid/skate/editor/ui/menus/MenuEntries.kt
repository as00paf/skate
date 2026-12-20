package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.engine.assets.prefab.PrefabCatalog
import com.pafoid.skate.engine.assets.prefab.PrefabCategory
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.render.data.LightType
import com.pafoid.skate.engine.ui.UiKind
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f

/** What a menu entry acts on: the open [scene], and the right-clicked [parent] in the Hierarchy. */
data class MenuTarget(val scene: Scene?, val parent: GameObject? = null)

/**
 * One Create/Hierarchy menu entry: its [id], the operation it runs ([operation] with the fixed [args]; the scene and
 * parent come from the target), and the [event] the editor publishes for it. The menus and `editor.menu` both read
 * [MenuEntries].
 */
data class MenuEntry(
    val id: String,
    val labelKey: String,
    val tooltipKey: String,
    val operation: String,
    val args: JsonObject,
    val event: (MenuTarget) -> Event?,
)

object MenuEntries {
    const val CREATE_EMPTY = "create.empty"
    const val CREATE_CAMERA = "create.camera"
    const val CREATE_EMPTY_CHILD = "hierarchy.create_empty_child"
    const val GROUP_3D = "create.3d"
    const val GROUP_LIGHT = "create.light"
    const val GROUP_UI = "create.ui"
    const val GROUP_PREFAB = "create.prefab"

    private val primitives = listOf(
        Triple("cube", PrimitiveType.CUBE, "0.5,0.5,0.5"),
        Triple("sphere", PrimitiveType.SPHERE, "0.5,0.5,0.5"),
        Triple("cylinder", PrimitiveType.CYLINDER, "0.5,1,0.5"),
        Triple("plane", PrimitiveType.PLANE, "5,0,5"),
    )

    private val lights = listOf(
        Triple("directional", LightType.DIRECTIONAL, "DirectionalLight"),
        Triple("point", LightType.POINT, "PointLight"),
        Triple("spot", LightType.SPOT, "SpotLight"),
    )

    val all: List<MenuEntry> = buildList {
        add(
            MenuEntry(
                CREATE_EMPTY, "context.viewport.create_empty", "context.viewport.create_empty",
                "entity.create", JsonObject(emptyMap()),
            ) { t -> t.scene?.let { ViewportAction.CreateEmpty(it) } },
        )
        primitives.forEach { (name, type, extents) ->
            val key = "context.viewport.create_3d_object.$name"
            val label = name.replaceFirstChar(Char::uppercase)
            val half = extents.split(',').map { it.toFloat() }
            add(
                MenuEntry(
                    "$GROUP_3D.$name", key, key, "entity.createPrimitive",
                    JsonObject(
                        mapOf(
                            "type" to JsonPrimitive(type.name),
                            "name" to JsonPrimitive(label),
                            "halfExtents" to JsonPrimitive(extents),
                        ),
                    ),
                ) { ViewportAction.CreatePrimitive(label, type, Vector3f(half[0], half[1], half[2])) },
            )
        }
        lights.forEach { (name, type, objectName) ->
            val key = "context.viewport.create_light.$name"
            add(
                MenuEntry(
                    "$GROUP_LIGHT.$name", key, key, "entity.createLight",
                    JsonObject(mapOf("type" to JsonPrimitive(type.name), "name" to JsonPrimitive(objectName))),
                ) { ViewportAction.CreateLight(objectName, type) },
            )
        }
        UiKind.entries.forEach { kind ->
            val key = "context.create_ui.${kind.name.lowercase()}"
            add(
                MenuEntry(
                    "$GROUP_UI.${kind.name.lowercase()}", key, key, "entity.createUi",
                    JsonObject(mapOf("kind" to JsonPrimitive(kind.name))),
                ) { t -> ViewportAction.CreateUi(kind, t.parent) },
            )
        }
        add(
            MenuEntry(
                CREATE_CAMERA, "context.viewport.create_camera", "context.viewport.create_camera", "component.add",
                JsonObject(mapOf("type" to JsonPrimitive("CameraComponent"))),
            ) { t -> t.scene?.let { ViewportAction.CreateCamera(it) } },
        )
        PrefabCategory.entries.filter { it != PrefabCategory.PLAYER }.forEach { category ->
            PrefabCatalog.inCategory(category).forEach { entry ->
                add(
                    MenuEntry(
                        "$GROUP_PREFAB.${category.name.lowercase()}.${entry.type.name.lowercase()}", entry.type.nameKey,
                        "context.viewport.spawn_prefab.tooltip", "prefab.spawn",
                        JsonObject(mapOf("prefab" to JsonPrimitive(entry.type.name))),
                    ) { ViewportAction.SpawnPrefab(entry.type) },
                )
            }
        }
        add(
            MenuEntry(
                CREATE_EMPTY_CHILD, "lbl.gameobject.empty", "lbl.gameobject.empty",
                "entity.create", JsonObject(emptyMap()),
            ) { t -> t.parent?.let { ViewportAction.CreateEmptyChild(it) } },
        )
    }

    private val byId = all.associateBy { it.id }

    fun entry(id: String): MenuEntry = byId.getValue(id)

    fun group(prefix: String): List<MenuEntry> = all.filter { it.id.startsWith("$prefix.") }
}
