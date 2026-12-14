package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.assetstore.Author
import com.pafoid.skate.editor.assetstore.ImportEntry
import com.pafoid.skate.editor.assetstore.ImportPlan
import com.pafoid.skate.editor.assetstore.LicenseCatalog
import com.pafoid.skate.editor.assetstore.MaterialSpec
import com.pafoid.skate.editor.assetstore.SourceFormat
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetRef
import com.pafoid.skate.editor.assetstore.StoreAssetSummary
import com.pafoid.skate.editor.assetstore.StoreImportRequest
import com.pafoid.skate.editor.assetstore.StoreImporter
import com.pafoid.skate.editor.assetstore.StorePaths
import com.pafoid.skate.editor.assetstore.StoreVariant
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.assetstore.ImportRunner
import com.pafoid.skate.editor.commands.assetstore.ImportStoreAssetCommand
import com.pafoid.skate.editor.commands.project.CopyEngineAssetCommand
import com.pafoid.skate.editor.commands.project.ReplaceWithEngineVersionCommand
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.commands.project.SaveFontImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveModelImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveSoundImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveTextureImportSettingsCommand
import com.pafoid.skate.editor.commands.scene.AddCityCommand
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.isSoundFile
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.audio.soundImportSettingsOf
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.engine.ui.fontImportSettingsFrom
import com.pafoid.skate.engine.ui.isFontFile
import com.pafoid.skate.engine.ui.readFontImportSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * Assets and import: the Properties window's import settings and config file inspectors, engine default copies,
 * asset store imports and OpenStreetMap cities. Tools address files by project-relative path; the editor passes the
 * files and its own collaborators (job runner, registry hooks) in the typed arguments.
 */
object AssetOps {
    /** [path] relative to the project folder (or absolute), refused outside it. */
    internal fun EditorSession.projectFile(path: String): File {
        val root = projectFile.parentFile.canonicalFile
        val file = File(path).let { if (it.isAbsolute) it else File(root, path) }.canonicalFile
        if (file != root && !file.path.startsWith(root.path + File.separator)) throw OpFailure("'$path' is outside the project")
        return file
    }

    /**
     * [file] relative to [dir], `/`-separated. Falls back to canonical forms when the two spell the root differently
     * (an 8.3 short name like `RUNNER~1` against the long name a canonical lookup returns, a symlink or junction).
     */
    internal fun relativePath(file: File, dir: File, canonical: (File) -> File = { it.canonicalFile }): String {
        fun escapes(relative: String) = relative == ".." || relative.startsWith("../")
        val plain = runCatching { file.absoluteFile.relativeTo(dir.absoluteFile).invariantSeparatorsPath }.getOrNull()
        if (plain != null && !escapes(plain)) return plain
        val resolved = runCatching { canonical(file).relativeTo(canonical(dir)).invariantSeparatorsPath }.getOrNull()
        return resolved?.takeUnless { escapes(it) } ?: plain ?: file.absoluteFile.invariantSeparatorsPath
    }

    private fun EditorSession.existing(path: String): File =
        projectFile(path).also { if (!it.isFile) throw OpFailure("File not found: $path") }

    /** The `.meta` keys of one importer: [changes] over the file's current settings, unknown keys refused. */
    class ImportSettingsKind<S>(
        val name: String,
        val handles: (File) -> Boolean,
        val read: (File) -> S,
        val from: (Map<String, String>) -> S,
        val keys: (S) -> Map<String, String>,
        val command: (EditorSession, File, S) -> Command,
    )

    /** [value] (the editor) or [changes] (tools: `.meta` keys over the current settings). */
    data class ImportSettings<S>(val path: String?, val file: File? = null, val value: S? = null, val changes: Map<String, String> = emptyMap())

    private fun <S> importSettingsOp(id: String, kind: ImportSettingsKind<S>) = object : Operation<ImportSettings<S>>(
        id, "Writes a ${kind.name}'s import settings into its .meta sidecar and reimports it", OpKind.EDIT,
        listOf(
            OpParam("path", OpParamType.PATH, required = true, doc = "The ${kind.name} file, relative to the project"),
            OpParam("settings", OpParamType.JSON, required = true, doc = "The .meta keys to change, e.g. ${kind.keys(kind.from(emptyMap())).keys.first()}; the others are kept"),
        ),
    ) {
        override fun parse(args: OpArgs): ImportSettings<S> {
            val settings = args.json("settings") as? JsonObject ?: throw OpFailure("'settings' must be an object of .meta keys")
            val changes = settings.mapValues { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull ?: throw OpFailure("'$key' must be a string, number or boolean")
            }
            return ImportSettings(args.string("path"), changes = changes)
        }

        override fun run(session: EditorSession, args: ImportSettings<S>): OpResult {
            val file = args.file ?: session.existing(args.path ?: throw OpFailure("$id requires 'path'"))
            if (!kind.handles(file)) throw OpFailure("${file.name} is not a ${kind.name}")
            val value = args.value ?: run {
                val known = kind.keys(kind.from(emptyMap())).keys
                args.changes.keys.firstOrNull { it !in known }?.let { throw OpFailure("Unknown ${kind.name} setting '$it' (known: ${known.joinToString()})") }
                kind.from(kind.keys(kind.read(file)) + args.changes)
            }
            val changed = AssetMeta.read(file) == null || kind.read(file) != value
            session.execute(kind.command(session, file, value))
            return OpResult.Ok(buildJsonObject {
                put("changed", changed)
                put("settings", JsonObject(kind.keys(value).mapValues { JsonPrimitive(it.value) }))
            })
        }
    }

    val setTextureImport = importSettingsOp(
        "asset.setTextureImport",
        ImportSettingsKind("texture", TextureImportSettings::isTexture, TextureImportSettings::read, TextureImportSettings::from, TextureImportSettings::toSettings) { s, file, value ->
            SaveTextureImportSettingsCommand(file, value, s.projects.assetRegistry(), s.engine.assetsManager::reimportTexture)
        },
    )

    val setModelImport = importSettingsOp(
        "asset.setModelImport",
        ImportSettingsKind("model", ModelImportSettings::isModel, ModelImportSettings::read, ModelImportSettings::from, ModelImportSettings::toSettings) { s, file, value ->
            SaveModelImportSettingsCommand(file, value, s.projects.assetRegistry(), s.engine.assetsManager::reimportModel)
        },
    )

    val setSoundImport = importSettingsOp(
        "asset.setSoundImport",
        ImportSettingsKind("sound", ::isSoundFile, ::readSoundImportSettings, ::soundImportSettingsOf, SoundImportSettings::toSettings) { s, file, value ->
            SaveSoundImportSettingsCommand(file, value.sanitized(), s.projects.assetRegistry())
        },
    )

    val setFontImport = importSettingsOp(
        "asset.setFontImport",
        ImportSettingsKind("font", ::isFontFile, ::readFontImportSettings, ::fontImportSettingsFrom, FontImportSettings::toSettings) { s, file, value ->
            SaveFontImportSettingsCommand(file, value.sanitized(), s.projects.assetRegistry())
        },
    )

    data class ConfigFile(val path: String?, val text: String, val file: File? = null)

    val saveConfigFile = object : Operation<ConfigFile>(
        "asset.saveConfigFile", "Writes a JSON data file (config, item, damage types, AI profile, fracture data), as its inspector's Apply does", OpKind.EDIT,
        listOf(
            OpParam("path", OpParamType.PATH, required = true, doc = "The file, relative to the project"),
            OpParam("text", OpParamType.STRING, required = true, doc = "The file's new content"),
        ),
    ) {
        override fun parse(args: OpArgs) = ConfigFile(args.string("path"), args.string("text"))

        override fun run(session: EditorSession, args: ConfigFile): OpResult {
            val file = args.file ?: session.projectFile(args.path ?: throw OpFailure("$id requires 'path'"))
            val changed = !file.isFile || file.readText() != args.text
            session.execute(SaveConfigFileCommand(file, args.text))
            return edited(changed)
        }
    }

    /**
     * The same write as [saveConfigFile], on no history: for an inspector built without an editor session (previews,
     * tests). True when the file was written.
     */
    fun writeConfigFile(file: File, text: String): Boolean = SaveConfigFileCommand(file, text).run { execute(); wasSuccessful() }

    /** Where engine copies go and what reacts to them; null fields use the session's project and registry. */
    class EngineCopyHooks(
        val projectDir: File? = null,
        val copier: EngineAssetCopier = EngineAssetCopier(),
        val register: ((File) -> Unit)? = null,
        val delete: ((File) -> Unit)? = null,
        val changed: (() -> Unit)? = null,
    )

    private fun EditorSession.register(hooks: EngineCopyHooks): (File) -> Unit =
        hooks.register ?: { file -> projects.assetRegistry()?.register(file) }

    private fun EditorSession.delete(hooks: EngineCopyHooks): (File) -> Unit =
        hooks.delete ?: { file -> projects.assetRegistry()?.delete(file) ?: file.delete() }

    private fun EditorSession.changed(hooks: EngineCopyHooks): () -> Unit = hooks.changed ?: {
        engine.assetsManager.paths.engineDefaults.invalidate()
        engine.eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(null))
    }

    data class CopyEngineAsset(val reference: String, val hooks: EngineCopyHooks = EngineCopyHooks())

    val copyEngineAsset = object : Operation<CopyEngineAsset>(
        "asset.copyEngineAsset", "Copies an engine default into the project, where it overrides its engine: reference", OpKind.EDIT,
        listOf(OpParam("reference", OpParamType.STRING, required = true, doc = "The engine reference, e.g. engine:data/skater.character.json")),
    ) {
        override fun parse(args: OpArgs) = CopyEngineAsset(args.string("reference"))

        override fun run(session: EditorSession, args: CopyEngineAsset): OpResult {
            val hooks = args.hooks
            val dir = hooks.projectDir ?: session.projectFile.parentFile
            val command = CopyEngineAssetCommand(args.reference, { hooks.copier.copy(dir, args.reference) }, session.register(hooks), session.delete(hooks), session.changed(hooks))
            session.execute(command)
            val file = command.file ?: throw OpFailure("${args.reference} was not copied")
            return OpResult.Ok(buildJsonObject {
                put("file", relativePath(file, dir))
                put("absolutePath", file.absolutePath)
            })
        }
    }

    data class ReplaceWithEngine(val paths: List<String>, val files: List<File>? = null, val hooks: EngineCopyHooks = EngineCopyHooks())

    val replaceWithEngine = object : Operation<ReplaceWithEngine>(
        "asset.replaceWithEngine", "Overwrites project copies of engine defaults with the engine's version", OpKind.EDIT,
        listOf(OpParam("files", OpParamType.JSON, required = true, doc = "[\"Assets/...\"] or {\"files\": [...]}: the project copies, relative to the project")),
    ) {
        override fun parse(args: OpArgs): ReplaceWithEngine {
            val value = args.json("files")
            val list = (value as? JsonObject)?.get("files") ?: value
            val paths = (list as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull ?: throw OpFailure("'files' holds paths") }
                ?: throw OpFailure("'files' must be a list of paths")
            if (paths.isEmpty()) throw OpFailure("'files' is empty")
            return ReplaceWithEngine(paths)
        }

        override fun run(session: EditorSession, args: ReplaceWithEngine): OpResult {
            val hooks = args.hooks
            val files = args.files ?: args.paths.map { session.existing(it) }
            val command = ReplaceWithEngineVersionCommand(files, hooks.copier::replaceWithEngine, session.changed(hooks))
            session.execute(command)
            val dir = hooks.projectDir ?: session.projectFile.parentFile
            return OpResult.Ok(buildJsonObject {
                put("replaced", buildJsonArray { command.replaced.forEach { add(JsonPrimitive(relativePath(it, dir))) } })
            })
        }
    }

    /** Copies on the caller's thread, then commits: a headless session has no main loop to post to. */
    private val inlineRunner = ImportRunner { io, main ->
        io()
        main()
        Job().apply { complete() }
    }

    /**
     * [runner] and [onChange] are the editor's (a worker, then the main thread; its events). Tools leave them out and
     * [wait] for the import to finish.
     */
    data class StoreImport(
        val request: StoreImportRequest,
        val runner: ImportRunner? = null,
        val onChange: (ImportStoreAssetCommand, ImportStoreAssetCommand.Change) -> Unit = { _, _ -> },
        val wait: Boolean = false,
        val timeoutMillis: Long = 10 * 60_000L,
    )

    @Serializable
    private data class StoreRequestJson(
        val providerId: String,
        val sourceId: String,
        val revision: String? = null,
        val title: String,
        val kind: StoreAssetKind = StoreAssetKind.MODEL,
        val sourceUrl: String = "",
        val license: String? = null,
        val authors: List<String> = emptyList(),
        val variant: String,
        val format: SourceFormat,
        val stagingDir: String,
        val entries: List<EntryJson>,
        val material: MaterialJson? = null,
        val modifications: List<String> = emptyList(),
    )

    @Serializable
    private data class EntryJson(val stagedPath: String, val targetPath: String)

    @Serializable
    private data class MaterialJson(val name: String, val textures: Map<String, String>)

    val importStoreAsset = object : Operation<StoreImport>(
        "asset.importStoreAsset", "Imports a downloaded asset store variant from the project's staging folder into Assets (undoable)", OpKind.ASYNC,
        listOf(
            OpParam(
                "request", OpParamType.JSON, required = true,
                doc = "{providerId, sourceId, revision?, title, kind?, sourceUrl?, license? (SPDX or alias), authors?, variant, format, " +
                    "stagingDir (under .skate/cache/store/), entries: [{stagedPath, targetPath}], material?: {name, textures}, modifications?}",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): StoreImport {
            val r = args.decode("request", StoreRequestJson.serializer())
            val license = LicenseCatalog.lookup(r.license)
            val summary = StoreAssetSummary(StoreAssetRef(r.providerId, r.sourceId, r.revision), r.title, r.kind, null, license, r.authors)
            val variant = StoreVariant(r.variant, r.format, null, null)
            val details = StoreAssetDetails(summary, null, r.sourceUrl, r.authors.map { Author(it) }, license, listOf(variant))
            val plan = ImportPlan(r.entries.map { ImportEntry(it.stagedPath, it.targetPath) }, r.material?.let { MaterialSpec(it.name, it.textures) })
            return StoreImport(StoreImportRequest(details, variant, File(r.stagingDir), plan, r.modifications), wait = true)
        }

        override fun run(session: EditorSession, args: StoreImport): OpResult {
            val projectDir = session.projectFile.parentFile.absoluteFile
            val registry = session.projects.assetRegistry() ?: throw OpFailure("No project is open")
            val staging = args.request.stagingDir.let { if (it.isAbsolute) it else File(projectDir, it.path) }
            if (!StorePaths.isProjectStaging(projectDir, staging)) throw OpFailure("The download belongs to another project")
            val request = args.request.copy(stagingDir = staging)
            val command = ImportStoreAssetCommand(
                StoreImporter(projectDir, registry), request, args.runner ?: inlineRunner,
                projectStillOpen = { session.projects.getProjectDirectory()?.canonicalFile == projectDir.canonicalFile },
                onChange = args.onChange,
            )
            session.undoRedo.executeCommand(command)
            if (!args.wait) return OpResult.Ok()
            val job = command.getCompletionJob() ?: throw OpFailure("The import did not start")
            runBlocking { withTimeoutOrNull(args.timeoutMillis) { job.join() } } ?: throw OpFailure("The import did not finish in ${args.timeoutMillis / 1000} s")
            if (!command.didCompleteSuccessfully()) throw OpFailure(command.getFailureReason() ?: "The import failed")
            return OpResult.Ok(buildJsonObject {
                command.importedFolder?.let { put("folder", relativePath(it, projectDir)) }
            })
        }
    }

    /**
     * [result] is the editor's freshly generated city; tools name a generated city prefab by [prefabPath]. The other
     * fields are the editor's collaborators, null for the session's own.
     */
    data class AddCity(
        val sceneName: String?,
        val prefabPath: String?,
        val result: CityResult? = null,
        val scene: Scene? = null,
        val register: ((File) -> Unit)? = null,
        val resolve: ((GameObject) -> Unit)? = null,
        val gameObjects: GameObjectManager? = null,
        val serializer: Serializer? = null,
    )

    val addCity = object : Operation<AddCity>(
        "scene.addCity", "Adds an instance of a generated OpenStreetMap city prefab to a scene", OpKind.EDIT,
        listOf(
            OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name"),
            OpParam("prefab", OpParamType.PATH, required = true, doc = "The city's .prefab file, relative to the project"),
        ),
    ) {
        override fun parse(args: OpArgs) = AddCity(args.string("scene"), args.string("prefab"))

        override fun run(session: EditorSession, args: AddCity): OpResult {
            val register = args.register ?: { file -> session.projects.assetRegistry()?.register(file) }
            val serializer = args.serializer ?: session.engine.serializer
            val prefab: PrefabAsset = args.result?.let { result ->
                result.files.forEach { runCatching { register(it) } }
                result.prefab
            } ?: session.existing(args.prefabPath ?: throw OpFailure("$id requires 'prefab'")).let { file ->
                runCatching { register(file) }
                try {
                    PrefabStore(serializer).load(file)
                } catch (e: Exception) {
                    throw OpFailure("${file.name} is not a prefab: ${e.message}")
                }
            }
            val target = args.scene ?: session.scene(args.sceneName ?: throw OpFailure("$id requires 'scene'"))
            val city = PrefabService(serializer).instantiate(prefab)
            (args.resolve ?: session.engine.sceneManager::resolveReferences)(city)
            session.execute(AddCityCommand(city, target, args.gameObjects ?: session.engine.gameObjectManager))
            return OpResult.Ok(buildJsonObject {
                put("entity", city.name)
                put("prefab", prefab.id)
            })
        }
    }

    val all: List<Operation<*>> = listOf(
        setTextureImport, setModelImport, setSoundImport, setFontImport, saveConfigFile,
        copyEngineAsset, replaceWithEngine, importStoreAsset, addCity,
    )
}

/** For an editor caller that only needs to know whether the operation succeeded. */
internal val OpResult.succeeded: Boolean get() = this is OpResult.Ok
