package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.ApplyPrefabOverridesCommand
import com.pafoid.skate.editor.commands.objects.RevertPrefabOverrideCommand
import com.pafoid.skate.editor.commands.scene.SpawnPrefabCommand
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Vector3fSerializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabType
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f

/** Spawning catalog prefabs, and applying or reverting a prefab instance's overrides. */
object PrefabOps {
    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    private val instanceParam = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Path of the prefab instance, Parent/Child")
    private val keysParam = OpParam(
        "keys", OpParamType.JSON, required = false,
        doc = "Override keys as listed by the instance's PrefabInstance overrides ([\"|Transform#0|translation\"] or {\"keys\": [...]}); omit for all",
    )

    private fun changed(value: Boolean) = OpResult.Ok(buildJsonObject { put("changed", value) })

    /** The editor passes its own [scene] (a prefab tab may share a name); tools name it. */
    data class Spawn(val sceneName: String, val prefab: PrefabType, val position: Vector3f? = null, val material: MaterialType? = null, val scene: Scene? = null)

    val spawn = object : Operation<Spawn>(
        "prefab.spawn", "Spawns a prefab of the built-in catalog (ledge, rail, skater, ...) into a scene", OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam("prefab", OpParamType.STRING, required = true, doc = PrefabType.entries.joinToString("|") { it.name }),
            OpParam("position", OpParamType.JSON, required = false, doc = "World position, as a scene file stores a vector; omit for the prefab's default"),
            OpParam("material", OpParamType.STRING, required = false, doc = MaterialType.entries.joinToString("|") { it.name }),
        ),
    ) {
        override fun parse(args: OpArgs) = Spawn(
            args.string("scene"),
            enumValue<PrefabType>(args.string("prefab")),
            args.json("position")?.let { position ->
                try {
                    Json.decodeFromJsonElement(Vector3fSerializer, position)
                } catch (e: SerializationException) {
                    throw OpFailure("'position' must be {\"x\": .., \"y\": .., \"z\": ..}: ${e.message}")
                } catch (e: IllegalArgumentException) {
                    throw OpFailure("'position' must be {\"x\": .., \"y\": .., \"z\": ..}: ${e.message}")
                }
            },
            args.optString("material")?.let { enumValue<MaterialType>(it) },
        )

        override fun run(session: EditorSession, args: Spawn): OpResult {
            val scene = args.scene ?: session.scene(args.sceneName)
            val engine = session.engine
            val before = scene.children.toSet()
            session.execute(SpawnPrefabCommand(args.prefab, args.position, args.material, engine.prefabsGenerator, engine.gameObjectManager, scene))
            // The command adds to the object manager's scene, which a headless session has not started.
            val spawned = scene.children.firstOrNull { it !in before } ?: run {
                session.undo()
                throw OpFailure("The spawned ${args.prefab.name} did not reach scene '${scene.name}': its object manager runs another scene")
            }
            scene.isDirty = true
            return OpResult.Ok(buildJsonObject { put("changed", true); put("entity", spawned.name) })
        }
    }

    private inline fun <reified E : Enum<E>> enumValue(name: String): E =
        enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: throw OpFailure("'$name' is not one of ${enumValues<E>().joinToString("|") { it.name }}")

    /** [keys] null: every override the instance has. [asset] null: found by the instance's prefab id. */
    data class Overrides(val instance: ComponentOps.Owner, val keys: List<String>? = null, val asset: PrefabAsset? = null)

    private fun OpArgs.overrides(): Overrides {
        val value = json("keys")
        val list = (value as? JsonObject)?.get("keys") ?: value
        val keys = list?.let { v ->
            (v as? JsonArray)?.map { (it as? JsonPrimitive)?.content ?: throw OpFailure("'keys' holds strings") }
                ?: throw OpFailure("'keys' must be a list of strings")
        }
        return Overrides(ComponentOps.OwnerAt(string("scene"), string("entity")), keys)
    }

    private class Resolved(val instance: GameObject, val asset: PrefabAsset, val keys: List<String>, val service: PrefabService)

    private fun EditorSession.resolve(args: Overrides): Resolved {
        val instance = args.instance.resolve(this)
        val serializer = engine.serializer
        val asset = args.asset ?: run {
            val marker = instance.getComponent<PrefabInstance>() ?: throw OpFailure("'${instance.name}' is not a prefab instance")
            PrefabLibrary(serializer).find(serializer.assetPaths.projectRoot, marker.prefabId)
                ?: throw OpFailure("Prefab '${marker.prefabId}' not found in the project")
        }
        val service = PrefabService(serializer)
        return Resolved(instance, asset, args.keys ?: service.liveOverrides(instance, asset).keys.toList(), service)
    }

    val applyOverrides = object : Operation<Overrides>(
        "prefab.applyOverrides", "Writes an instance's overrides into its prefab file; the other instances follow", OpKind.EDIT,
        listOf(sceneParam, instanceParam, keysParam),
    ) {
        override fun parse(args: OpArgs) = args.overrides()
        override fun run(session: EditorSession, args: Overrides): OpResult {
            val r = session.resolve(args)
            val engine = session.engine
            val command = ApplyPrefabOverridesCommand(r.instance, r.keys, r.asset, r.service, PrefabStore(engine.serializer), engine.sceneManager)
            if (r.keys.isEmpty() || command.isNoOp) return changed(false)
            session.execute(command)
            return changed(true)
        }
    }

    val revertOverrides = object : Operation<Overrides>(
        "prefab.revertOverrides", "Sets an instance's overridden properties back to the prefab's values", OpKind.EDIT,
        listOf(sceneParam, instanceParam, keysParam),
    ) {
        override fun parse(args: OpArgs) = args.overrides()
        override fun run(session: EditorSession, args: Overrides): OpResult {
            val r = session.resolve(args)
            val command = RevertPrefabOverrideCommand(r.instance, r.keys, r.asset, r.service, session.engine.sceneManager::resolveReferences)
            if (r.keys.isEmpty() || command.isNoOp) return changed(false)
            session.execute(command)
            return changed(true)
        }
    }

    val all: List<Operation<*>> = listOf(spawn, applyOverrides, revertOverrides)
}
