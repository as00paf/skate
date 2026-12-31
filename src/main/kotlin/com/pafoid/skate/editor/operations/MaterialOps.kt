package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.asOneStep
import com.pafoid.skate.editor.commands.objects.AssignMaterialCommand
import com.pafoid.skate.editor.commands.objects.EditMaterialCommand
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.commands.objects.SaveMaterialAssetCommand
import com.pafoid.skate.editor.commands.objects.SetRenderModelCommand
import com.pafoid.skate.editor.commands.project.SaveMaterialFileCommand
import com.pafoid.skate.editor.operations.QueryOps.EntityRef
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

private val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
private val ENTITY = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Entity path in the scene, Parent/Child")

private fun OpArgs.entityRef() = EntityRef(string("scene"), string("entity"))

private fun EditorSession.render(ref: EntityRef): RenderComponent =
    entity(scene(ref.scene), ref.path).getComponent<RenderComponent>() ?: throw OpFailure("'${ref.path}' has no RenderComponent")

private fun EditorSession.projectFileOf(path: String): File =
    File(path).takeIf { it.isAbsolute } ?: File(projects.getProjectDirectory() ?: throw OpFailure("No project is open"), path)

private fun EditorSession.materialFileOf(path: String): File {
    if (!EngineDefaults.isReference(path)) return projectFileOf(path).absoluteFile
    return engine.assetsManager.paths.engineDefaults.resolve(path) ?: throw OpFailure("No engine material '$path'")
}

private fun EditorSession.linkedMaterialFile(component: RenderComponent, wayOut: String): File {
    val path = component.materialPath ?: throw OpFailure("Not linked to a file: give 'path'")
    val file = materialFileOf(path)
    val root = projects.getProjectDirectory()?.absoluteFile?.normalize()
    val inProject = root != null && file.normalize().startsWith(root)
    val saved = engine.assetsManager.paths.relativize(file.path)
    if (!inProject && EngineDefaults.isReference(saved)) {
        throw OpFailure("Linked to the engine's $saved: $wayOut")
    }
    return file
}

private fun partMaterial(component: RenderComponent): Material =
    component.model?.mesh?.firstOrNull()?.material ?: Material()

internal fun MaterialAsset.withValues(state: MaterialState, name: String = this.name): MaterialAsset {
    val values = MaterialAsset.from(state.validated().toMaterial(), name)
    return values.copy(schema = schema)
}

private fun copyOf(material: Material): Material = MaterialState.of(material).toMaterial()

object MaterialOps {

    data class Edit(
        val ref: EntityRef? = null,
        val values: JsonObject? = null,
        val material: Material? = null,
        val before: MaterialState? = null,
        val after: MaterialState? = null,
        val targetName: String? = null,
    )

    val edit = object : Operation<Edit>(
        "material.edit", "Sets values of an entity's material override (colour, PBR factors, alpha, textures by path). " +
            "A linked material is edited in its .skmat file, for every entity linked to it: the file is written " +
            "at once, the answer names it and undo restores it. Refused when linked to an engine material: " +
            "material.save with 'path' links a project copy, material.assign with kind unlink edits this entity alone",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam(
                "values", OpParamType.JSON, required = true,
                doc = "Any of baseColor [r,g,b,a], baseColorFactor, metallic, roughness, emissive [r,g,b], doubleSided, " +
                    "alphaMode (${AlphaMode.entries.joinToString("|")}), alphaCutoff, " +
                    "transmission (glass, 0..1, alphaMode BLEND only), shader, surface, and the texture paths " +
                    "baseColorTexture, normalMap, metallicRoughnessTexture, aoTexture, emissiveTexture (null clears)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Edit {
            val values = args.json("values") as? JsonObject ?: throw OpFailure("'values' must be an object")
            return Edit(args.entityRef(), values)
        }

        override fun run(session: EditorSession, args: Edit): OpResult {
            val target = args.ref?.let { session.render(it) }
            val values = args.values ?: JsonObject(emptyMap())
            return if (target?.materialPath != null) {
                editLinked(session, target, values)
            } else {
                editOverride(session, args, target, values)
            }
        }

        private fun editOverride(
            session: EditorSession,
            args: Edit,
            target: RenderComponent?,
            values: JsonObject,
        ): OpResult {
            val material = args.material ?: target?.material
                ?: throw OpFailure("'${args.ref?.path}' has no material override: run material.assign with kind override first")
            val before = args.before ?: MaterialState.of(material)
            val after = args.after ?: patch(before, values, session.engine.assetsManager::getTexture)
            val command = EditMaterialCommand(material, before, after, args.targetName ?: target?.gameObject?.name)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }

        private fun editLinked(session: EditorSession, component: RenderComponent, values: JsonObject): OpResult {
            val file = session.linkedMaterialFile(
                component,
                "run material.save with 'path' to link a copy in the project, or material.assign with kind unlink, " +
                    "then edit",
            )
            val assets = session.engine.assetsManager
            val (asset, before) = runCatching {
                MaterialAsset.load(file).let { it to MaterialState.of(it.toMaterial(assets::getTexture)) }
            }.getOrElse {
                throw OpFailure(
                    "Linked to ${file.path}, which cannot be read (${it.message}): run material.assign with kind " +
                        "load for another file, or with kind unlink, then edit",
                )
            }
            val after = patch(before, values, assets::getTexture).validated()
            val changed = before != after
            if (changed) saveFile.run(session, MaterialFile(file, asset.withValues(after).toJson()))
            return OpResult.Ok(
                buildJsonObject {
                    put("changed", changed)
                    put("file", assets.paths.relativize(file.path))
                },
            )
        }
    }

    data class Assign(
        val kind: AssignMaterialCommand.Kind,
        val ref: EntityRef? = null,
        val path: String? = null,
        val component: RenderComponent? = null,
        val resolveTexture: ((String) -> Texture?)? = null,
    )

    val assign = object : Operation<Assign>(
        "material.assign", "Creates, removes, loads, links or unlinks an entity's material override", OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("kind", OpParamType.STRING, required = true, doc = "override|removeOverride|unlink|load|link"),
            OpParam(
                "path", OpParamType.PATH, required = false,
                doc = "load and link: the .skmat file, absolute, relative to the project or engine:Materials/...",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Assign {
            val kind = when (args.string("kind").lowercase()) {
                "override" -> AssignMaterialCommand.Kind.OVERRIDE
                "removeoverride" -> AssignMaterialCommand.Kind.REMOVE_OVERRIDE
                "unlink" -> AssignMaterialCommand.Kind.UNLINK
                "load" -> AssignMaterialCommand.Kind.LOAD
                "link" -> AssignMaterialCommand.Kind.LINK
                else -> throw OpFailure("'kind' must be override, removeOverride, unlink, load or link")
            }
            return Assign(kind, args.entityRef(), args.optString("path"))
        }

        override fun run(session: EditorSession, args: Assign): OpResult {
            val component = args.component ?: session.render(args.ref ?: throw OpFailure("No entity given"))
            fun file(): File {
                val path = args.path ?: throw OpFailure("${args.kind.name.lowercase()} requires 'path'")
                return session.materialFileOf(path)
            }
            val (material, path) = when (args.kind) {
                AssignMaterialCommand.Kind.OVERRIDE ->
                    copyOf(partMaterial(component)) to null
                AssignMaterialCommand.Kind.REMOVE_OVERRIDE -> null to null
                AssignMaterialCommand.Kind.UNLINK -> component.material to null
                AssignMaterialCommand.Kind.LOAD -> {
                    val file = file()
                    val resolve = args.resolveTexture ?: { p: String -> session.engine.assetsManager.getTexture(p) }
                    val loaded = try {
                        MaterialAsset.load(file).toMaterial(resolve)
                    } catch (e: Exception) {
                        throw OpFailure("${file.path}: ${e.message ?: e.javaClass.simpleName}")
                    }
                    loaded to file.path
                }
                AssignMaterialCommand.Kind.LINK -> (component.material ?: throw OpFailure("No material override to link")) to file().path
                AssignMaterialCommand.Kind.ASSIGN, AssignMaterialCommand.Kind.TEXTURE ->
                    throw OpFailure("Use override, load or link")
            }
            val command = AssignMaterialCommand(component, material, path, args.kind)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    data class Save(
        val ref: EntityRef? = null,
        val path: String? = null,
        val link: Boolean = path != null,
        val component: RenderComponent? = null,
    )

    val save = object : Operation<Save>(
        "material.save", "Writes an entity's material override to a .skmat file; with 'path', links the override to it", OpKind.FILE,
        listOf(
            SCENE, ENTITY,
            OpParam("path", OpParamType.PATH, required = false, doc = "Target .skmat (Save As); omitted: the file it is linked to"),
        ),
    ) {
        override fun parse(args: OpArgs) = Save(args.entityRef(), args.optString("path"))

        override fun run(session: EditorSession, args: Save): OpResult {
            val component = args.component ?: session.render(args.ref ?: throw OpFailure("No entity given"))
            val material = component.material ?: throw OpFailure("No material override to save")
            val file = args.path?.let { session.projectFileOf(it).absoluteFile }
                ?: session.linkedMaterialFile(component, "give 'path' to save a copy in the project")
            session.execute(SaveMaterialAssetCommand(material, file, session.engine.assetsManager.paths))
            if (args.link) assign.run(session, Assign(AssignMaterialCommand.Kind.LINK, path = file.path, component = component))
            return OpResult.Ok(buildJsonObject { put("file", file.path) })
        }
    }

    data class Model(
        val ref: EntityRef? = null,
        val path: String? = null,
        val component: RenderComponent? = null,
        val model: `3dModel`? = null,
        val clear: Boolean = false,
    )

    val setModel = object : Operation<Model>(
        "material.setModel", "Changes the model an entity's RenderComponent draws", OpKind.EDIT,
        listOf(
            SCENE,
            ENTITY,
            OpParam("model", OpParamType.PATH, required = true, doc = "Model file path; empty for no model"),
        ),
    ) {
        override fun parse(args: OpArgs) = args.string("model").let {
            Model(args.entityRef(), it, clear = it.isEmpty())
        }

        override fun run(session: EditorSession, args: Model): OpResult {
            val component = args.component ?: session.render(args.ref ?: throw OpFailure("No entity given"))
            val model = if (args.clear) null else args.model ?: load(session, args.path)
            val command = SetRenderModelCommand(component, model)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }

        private fun load(session: EditorSession, path: String?): `3dModel` {
            path ?: throw OpFailure("No model given")
            return runCatching { session.engine.assetsManager.loadModel(path) }
                .getOrElse { throw OpFailure("Cannot load model $path: ${it.message}") }
        }
    }

    data class TextureDrop(val texture: String, val ref: EntityRef? = null, val gameObjects: List<GameObject> = emptyList(), val scene: Scene? = null)

    val applyTexture = object : Operation<TextureDrop>(
        "material.applyTexture", "Shows an image on an entity (as dropping a texture on it): the base colour texture of its material override, made if there is none", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("texture", OpParamType.PATH, required = true, doc = "Texture file path")),
    ) {
        override fun parse(args: OpArgs) = TextureDrop(args.string("texture"), args.entityRef())

        override fun run(session: EditorSession, args: TextureDrop): OpResult {
            val scene = args.scene ?: args.ref?.let { session.scene(it.scene) }
            val gameObjects = args.gameObjects.ifEmpty {
                val ref = args.ref ?: throw OpFailure("No entity given")
                listOf(session.entity(scene ?: throw OpFailure("No scene given"), ref.path))
            }
            val components = gameObjects.map {
                it.getComponent<RenderComponent>() ?: throw OpFailure("'${it.name}' has no RenderComponent")
            }
            val texture = session.engine.assetsManager.getTexture(args.texture)
            val commands = components.filter { it.material?.baseColorTexture != texture }.map { component ->
                val material = copyOf(component.material ?: partMaterial(component))
                material.baseColorTexture = texture
                AssignMaterialCommand(component, material, null, AssignMaterialCommand.Kind.TEXTURE)
            }
            if (commands.isEmpty()) return edited(false)
            session.execute(commands.asOneStep("command.CompositeCommand.apply_texture"))
            scene?.isDirty = true
            return edited(true)
        }
    }

    data class MaterialFile(val file: File, val text: String)

    val saveFile = object : Operation<MaterialFile>(
        "material.saveFile",
        "Writes a .skmat file, its project textures as GUIDs, and reloads every open object linked to it", OpKind.EDIT,
        listOf(
            OpParam("file", OpParamType.PATH, required = true, doc = ".skmat file, absolute or relative to the project"),
            OpParam(
                "material", OpParamType.JSON, required = true,
                doc = "The whole .skmat content; textures by path or GUID",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): MaterialFile {
            val material = args.json("material") as? JsonObject ?: throw OpFailure("'material' must be an object")
            val text = material.toString()
            try {
                MaterialAsset.fromJson(text)
            } catch (e: Exception) {
                throw OpFailure("'material' is not a valid .skmat: ${e.message}")
            }
            return MaterialFile(File(args.string("file")), text)
        }

        override fun run(session: EditorSession, args: MaterialFile): OpResult {
            val file = session.projectFileOf(args.file.path)
            val assets = session.engine.assetsManager
            val text = withTextureReferences(args.text, assets.paths)
            session.execute(SaveMaterialFileCommand(file, text) {
                reloadLinkedMaterials(session.engine.sceneManager.openScenes, file, assets.paths::absolute, { f -> runCatching { f.readText() }.getOrNull() }, assets::getTexture)
            })
            return OpResult.Ok(buildJsonObject { put("file", file.path) })
        }
    }

    private fun withTextureReferences(text: String, paths: AssetPaths): String {
        val asset = MaterialAsset.fromJson(text)
        val textures = asset.textures.mapValues { (_, path) -> paths.reference(path) }
        return if (textures == asset.textures) text else asset.copy(textures = textures).toJson()
    }

    val all: List<Operation<*>> = listOf(edit, assign, save, setModel, applyTexture, saveFile)

    internal fun patch(before: MaterialState, values: JsonObject, texture: (String) -> Texture?): MaterialState {
        var s = before
        for ((key, value) in values) {
            s = when (key) {
                "baseColor" -> s.copy(baseColor = floats(key, value, 3, 4).let { Vector4f(it[0], it[1], it[2], it.getOrElse(3) { s.baseColor.w }) })
                "baseColorFactor" -> s.copy(baseColorFactor = number(key, value))
                "metallic" -> s.copy(metallic = number(key, value))
                "roughness" -> s.copy(roughness = number(key, value))
                "emissive" -> s.copy(emissive = floats(key, value, 3, 3).let { Vector3f(it[0], it[1], it[2]) })
                "doubleSided" -> s.copy(doubleSided = (value as? JsonPrimitive)?.booleanOrNull ?: throw OpFailure("'$key' must be true or false"))
                "alphaMode" -> s.copy(alphaMode = text(key, value)?.let { m -> AlphaMode.entries.firstOrNull { it.name.equals(m, true) } }
                    ?: throw OpFailure("'$key' must be one of ${AlphaMode.entries.joinToString()}"))
                "alphaCutoff" -> s.copy(alphaCutoff = number(key, value))
                "transmission" -> s.copy(transmission = number(key, value).also {
                    if (it !in 0f..1f) throw OpFailure("'$key' must be between 0 and 1")
                })
                "shader" -> s.copy(shader = text(key, value))
                "surface" -> s.copy(surface = text(key, value) ?: throw OpFailure("'$key' must be a surface name"))
                "baseColorTexture" -> s.copy(baseColorTexture = text(key, value)?.let(texture))
                "normalMap" -> s.copy(normalMap = text(key, value)?.let(texture))
                "metallicRoughnessTexture" -> s.copy(metallicRoughnessTexture = text(key, value)?.let(texture))
                "aoTexture" -> s.copy(aoTexture = text(key, value)?.let(texture))
                "emissiveTexture" -> s.copy(emissiveTexture = text(key, value)?.let(texture))
                else -> throw OpFailure("Unknown material value '$key'")
            }
        }
        if ("transmission" in values && s.transmission > 0f && s.alphaMode != AlphaMode.BLEND) {
            throw OpFailure(
                "'transmission' needs alphaMode BLEND (it is ${s.alphaMode}): add \"alphaMode\": \"BLEND\"",
            )
        }
        return s
    }

    private fun number(key: String, value: JsonElement): Float =
        (value as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: throw OpFailure("'$key' must be a number")

    private fun text(key: String, value: JsonElement): String? = when (value) {
        is JsonNull -> null
        is JsonPrimitive -> value.contentOrNull
        else -> throw OpFailure("'$key' must be a string or null")
    }

    private fun floats(key: String, value: JsonElement, min: Int, max: Int): List<Float> {
        val list = (value as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: throw OpFailure("'$key' holds numbers") }
        if (list == null || list.size !in min..max) throw OpFailure("'$key' must be an array of $min${if (max > min) " or $max" else ""} numbers")
        return list
    }
}

internal fun reloadLinkedMaterials(scenes: List<Scene>, file: File, absolute: (String) -> String, readText: (File) -> String?, resolveTexture: (String) -> Texture?): Int {
    val target = file.absoluteFile.normalize()
    val values by lazy { readText(file)?.let { text -> runCatching { MaterialAsset.fromJson(text).toMaterial(resolveTexture) }.getOrNull() } }
    var count = 0
    fun walk(obj: GameObject) {
        obj.getComponent<RenderComponent>()?.let { render ->
            val path = render.materialPath
            val loaded = values
            if (path != null && loaded != null && File(absolute(path)).absoluteFile.normalize() == target) {
                val material = render.material ?: Material().also { render.material = it }
                MaterialState.of(loaded).applyTo(material)
                count++
            }
        }
        obj.children.forEach(::walk)
    }
    scenes.forEach { scene -> scene.children.forEach(::walk) }
    return count
}
