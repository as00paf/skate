package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.ApplyPrefabOverridesCommand
import com.pafoid.skate.editor.commands.objects.RevertPrefabOverrideCommand
import com.pafoid.skate.editor.commands.scene.CreateGameObjectCommand
import com.pafoid.skate.editor.commands.scene.SpawnPrefabCommand
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Vector3fSerializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.prefab.saveChanged
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import java.io.File
import java.io.IOException

object PrefabOps {
    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    private val instanceParam = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Path of the prefab instance, Parent/Child")
    private val keysParam = OpParam(
        "keys", OpParamType.JSON, required = false,
        doc = "Override keys as listed by the instance's PrefabInstance overrides ([\"|Transform#0|translation\"] or {\"keys\": [...]}); omit for all",
    )

    sealed interface Source {
        data class BuiltIn(val type: PrefabType) : Source

        data class Named(val name: String) : Source
    }

    data class Spawn(
        val sceneName: String,
        val prefab: Source,
        val position: Vector3f? = null,
        val material: MaterialType? = null,
        val scene: Scene? = null,
    )

    val spawn = object : Operation<Spawn>(
        "prefab.spawn",
        "Places a prefab in a scene: one of the project's, as an instance linked to its .prefab file, or one of the " +
            "built-in catalog (ledge, rail, skater, ...)",
        OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam(
                "prefab", OpParamType.STRING, required = true,
                doc = "A project prefab's file (Assets/Prefabs/Crate.prefab) or its id (Crate), or a built-in one, in " +
                    "any case: ${PrefabType.entries.joinToString("|") { it.name }}. A project prefab with exactly " +
                    "that id comes before the built-in one",
            ),
            OpParam("position", OpParamType.JSON, required = false, doc = "World position, as a scene file stores a vector; omit for the prefab's default"),
            OpParam(
                "material", OpParamType.STRING, required = false,
                doc = "Built-in prefabs only: ${MaterialType.entries.joinToString("|") { it.name }}",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = Spawn(
            args.string("scene"),
            Source.Named(args.string("prefab")),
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
            val spawned = when (val source = args.prefab) {
                is Source.BuiltIn -> spawnBuiltIn(session, scene, source.type, args)
                is Source.Named -> when (val asset = session.projectPrefab(source.name)) {
                    null -> spawnBuiltIn(session, scene, builtIn(source.name), args)
                    else -> placeInstance(session, scene, asset, args)
                }
            }
            return OpResult.Ok(buildJsonObject { put("changed", true); put("entity", spawned.name) })
        }
    }

    private fun builtIn(name: String): PrefabType = enumOrNull<PrefabType>(name)
        ?: throw OpFailure("'$name' is not one of ${names<PrefabType>()}, nor the id or file of a project prefab")

    private fun spawnBuiltIn(session: EditorSession, scene: Scene, type: PrefabType, args: Spawn): GameObject {
        val engine = session.engine
        val before = scene.children.toSet()
        session.execute(SpawnPrefabCommand(type, args.position, args.material, engine.prefabsGenerator, engine.gameObjectManager, scene))
        val spawned = scene.children.firstOrNull { it !in before } ?: run {
            session.undo()
            throw OpFailure("The spawned ${type.name} did not reach scene '${scene.name}'")
        }
        scene.isDirty = true
        return spawned
    }

    private fun placeInstance(session: EditorSession, scene: Scene, asset: PrefabAsset, args: Spawn): GameObject {
        if (args.material != null) throw OpFailure("'material' is for the built-in prefabs only")
        if (scene.prefabSource != null) {
            throw OpFailure("A prefab cannot hold an instance of another one: place '${asset.id}' in a scene")
        }
        val engine = session.engine
        val instance = PrefabService(engine.serializer).instantiate(asset)
        args.position?.let { instance.getComponent<Transform>()?.translation?.set(it) }
        engine.sceneManager.resolveReferences(instance)
        session.execute(CreateGameObjectCommand(instance, scene, engine.gameObjectManager))
        return instance
    }

    private fun EditorSession.projectPrefab(name: String): PrefabAsset? {
        val root = projectFile.parentFile
        val library = PrefabLibrary(engine.serializer)
        if (!name.endsWith(".${PrefabStore.EXTENSION}", ignoreCase = true)) return library.find(root, name)
        val file = File(name).let { if (it.isAbsolute) it else File(root, name) }
        if (!file.isFile) throw OpFailure("File not found: $name")
        val id = try {
            PrefabStore(engine.serializer).load(file).id
        } catch (e: IllegalStateException) {
            throw OpFailure("${file.name} is not a prefab: ${e.message}")
        } catch (e: IllegalArgumentException) {
            throw OpFailure("${file.name} is not a prefab: ${e.message}")
        } catch (e: IOException) {
            throw OpFailure("Cannot read ${file.name}: ${e.message}")
        }
        val owner = library.fileOf(root, id)
            ?: throw OpFailure("${file.name} is not in the project's ${ProjectLayout.ASSETS_DIR} folder")
        if (owner.canonicalFile != file.canonicalFile) {
            val used = owner.relativeTo(root).invariantSeparatorsPath
            throw OpFailure("${file.name} has the id '$id', which $used has too: instances would follow that file")
        }
        return library.find(root, id)
    }

    private inline fun <reified E : Enum<E>> names(): String = enumValues<E>().joinToString("|") { it.name }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? =
        enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) }

    private inline fun <reified E : Enum<E>> enumValue(name: String): E =
        enumOrNull<E>(name) ?: throw OpFailure("'$name' is not one of ${names<E>()}")

    data class Overrides(
        val instance: ComponentOps.Owner,
        val keys: List<String>? = null,
        val asset: PrefabAsset? = null,
    )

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
            if (r.keys.isEmpty() || command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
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
            if (r.keys.isEmpty() || command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    data class Create(
        val source: ComponentOps.Owner,
        val path: String? = null,
        val id: String? = null,
        val overwrite: Boolean = false,
    )

    val create = object : Operation<Create>(
        "prefab.create",
        "Writes an entity and its children as a project prefab (.prefab under Assets/) that ctx.scene.spawn, " +
            "terrain scatter and prefab instances use; the entity itself is not changed",
        OpKind.FILE,
        listOf(
            sceneParam,
            OpParam("entity", OpParamType.ENTITY, required = true, doc = "Path of the entity to save, Parent/Child"),
            OpParam(
                "path", OpParamType.PATH, required = false,
                doc = "Target .prefab file in the project's Assets folder (Assets/Prefabs/Crate.prefab); a relative " +
                    "path is in the project folder. Default: Assets/Prefabs/<entity name>.prefab, with a number when " +
                    "that is taken. The result's 'path' is what ctx.scene.spawn takes",
            ),
            OpParam(
                "id", OpParamType.STRING, required = false,
                doc = "Prefab id, unique in the project (default: the file's name)",
            ),
            OpParam("overwrite", OpParamType.BOOL, required = false, doc = "Replace an existing file (default false)"),
        ),
    ) {
        override fun parse(args: OpArgs) = Create(
            ComponentOps.OwnerAt(args.string("scene"), args.string("entity")),
            args.optString("path"),
            args.optString("id")?.trim()?.also { if (it.isEmpty()) throw OpFailure("'id' must not be blank") },
            args.bool("overwrite", false),
        )

        override fun run(session: EditorSession, args: Create): OpResult {
            val source = args.source.resolve(session)
            if (source is Scene) throw OpFailure("'entity' must name an entity of the scene, not the scene")
            val projectDir = session.projectFile.parentFile.absoluteFile.normalize()
            val library = PrefabLibrary(session.engine.serializer)
            val target = File(args.path ?: freePath(projectDir, source.name, library))
                .let { if (it.isAbsolute) it else File(projectDir, it.path) }.absoluteFile.normalize()
            val extension = PrefabStore.EXTENSION
            val file = if (target.extension == extension) target else File(target.path + "." + extension)
            if (!file.startsWith(ProjectLayout.assetsDir(projectDir))) {
                throw OpFailure(
                    "A prefab goes in the project's ${ProjectLayout.ASSETS_DIR} folder, as Assets/Prefabs/${file.name}",
                )
            }
            val reference = file.relativeTo(projectDir).invariantSeparatorsPath
            if (file.exists() && !args.overwrite) throw OpFailure("$reference exists; pass overwrite to replace it")
            val id = args.id ?: file.nameWithoutExtension
            val serializer = session.engine.serializer
            val owner = library.fileOf(projectDir, id)?.absoluteFile?.normalize()
            if (owner != null && owner != file) {
                val used = owner.relativeTo(projectDir).invariantSeparatorsPath
                throw OpFailure("Prefab id '$id' is already used by $used")
            }
            PrefabStore(serializer).saveChanged(PrefabService(serializer).createAsset(id, source), file)
            runCatching { session.projects.assetRegistry()?.register(file) }
            session.engine.eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(file.path))
            return OpResult.Ok(buildJsonObject { put("path", reference); put("id", id) })
        }
    }

    private fun freePath(projectDir: File, entityName: String, library: PrefabLibrary): String {
        val base = entityName.replace(NOT_IN_FILE_NAMES, "_").trimEnd('.', ' ').ifBlank { "Prefab" }
        val folder = ProjectLayout.typeDir(projectDir, AssetFolder.PREFABS)
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }
            .first { library.fileOf(projectDir, it) == null && !File(folder, "$it.${PrefabStore.EXTENSION}").exists() }
            .let { File(folder, "$it.${PrefabStore.EXTENSION}").path }
    }

    private val NOT_IN_FILE_NAMES = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

    val all: List<Operation<*>> = listOf(create, spawn, applyOverrides, revertOverrides)
}
