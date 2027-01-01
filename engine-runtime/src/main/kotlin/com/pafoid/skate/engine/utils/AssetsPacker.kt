package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.cooked.CookCache
import com.pafoid.skate.engine.assets.cooked.CookedFontFormat
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.loaders.ModelCooker
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.pack.PackResult
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.pack.ReferenceCollector
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.project.FileTypes
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.prettyJson
import com.pafoid.skate.engine.assets.surface.SurfaceAsset
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.SCRIPT_CACHE_DIR
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.scripting.host.KotlinScriptCooker
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.engine.scripting.modules.CodeCompileResult
import com.pafoid.skate.engine.scripting.modules.ProjectCodeCompiler
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.ui.isFontFile
import com.pafoid.skate.engine.ui.readFontImportSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors

typealias AssetType = String
typealias Atlas = LinkedHashMap<AssetType, List<AssetInfo>>

@Serializable
data class AssetInfo(
    val type: FileType,
    val path: String,
    var position: Int = 0,
    var size: Int = 0,
    val rawSize: Int = -1,
    val compressed: Boolean = false,
    val sha256: String = "",
)
private val serializer: Serializer = Serializer()

/** Pack paths. [iconPath] is blank only when even the engine icon is unreadable; [splashPath] is blank for no splash. */
data class ExportArt(val iconPath: String, val splashPath: String, val splashSeconds: Float, val notices: List<ExportNotice>)

/** Size on disk, before compression. */
data class PackEstimate(val assetCount: Int, val bytes: Long)

/**
 * The engine's game string tables are always shipped so the exported game shows its UI text. Engine defaults are
 * packed under their `engine:` reference, read from the project's override when it has one.
 */
class AssetsPacker(
    private val logger: LoggerService,
    private val gameStringsDir: File = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS),
    private val engineRoot: File = EngineRoot.dir,
    private val textureCache: CookCache<Map<TextureCooker.Format, ByteArray>> = COOKED_TEXTURES,
    /**
     * The disk tier behind [textureCache], per project: cooks kept across sessions in `.skate/cache/import`. Null
     * cooks every model, font and (on an in-memory miss) texture from source.
     */
    private val importCache: (projectDir: File) -> ImportCache? = ::sharedImportCache,
    /** Shared, so the compiler warms up once per JVM. */
    private val codeCompiler: () -> ProjectCodeCompiler = { CODE_COMPILER },
) {
    var atlas = Atlas()
    var lastManifest: PackManifest? = null
        private set

    /** What export credits are matched against. */
    var lastPackedIds: Set<String> = emptySet()
        private set

    /** Everything else is packed only when referenced from scenes, prefabs, scripts, `Code/` or the project. */
    private val alwaysPacked = setOf(FileType.PROJECT_FILE, FileType.SCENE, FileType.SCRIPT_KOTLIN, FileType.SCRIPT_JAVA, FileType.CONFIG, FileType.SHADER)
    private val packable = alwaysPacked + setOf(
        FileType.TEXTURE, FileType.MODEL_3D, FileType.ANIMATION, FileType.SOUND, FileType.PREFAB, FileType.JSON,
        FileType.SHADER, FileType.MATERIAL, FileType.FONT, FileType.TEXT
    )

    fun sceneFiles(project: Project, outputDir: File = defaultOutputDir(project)): List<File> =
        projectFiles(project, outputDir).filter { FileTypes.resolve(it) == FileType.SCENE }.sortedBy { it.path }

    /** [excludedScenes] are absolute paths; the default scene is never left out. */
    fun selectFiles(
        project: Project,
        onlyReferenced: Boolean = true,
        outputDir: File = defaultOutputDir(project),
        excludedScenes: Set<String> = emptySet(),
    ): List<File> = select(project, onlyReferenced, outputDir, excludedScenes).files

    class Selection(val files: List<File>, val engineReferences: List<String>)

    fun select(
        project: Project,
        onlyReferenced: Boolean = true,
        outputDir: File = defaultOutputDir(project),
        excludedScenes: Set<String> = emptySet(),
        onProgress: (Float, String) -> Unit = { _, _ -> },
    ): Selection {
        val projectDir = File(project.projectPath).parentFile
        val excluded = excludedScenes.map { File(it).canonicalFile }.toSet() - File(project.defaultScene).canonicalFile
        val all = projectFiles(project, outputDir).filter { it.canonicalFile !in excluded }

        val roots = (if (onlyReferenced) all.filter { FileTypes.resolve(it) in alwaysPacked || isScriptSource(it) } else all).toMutableList()
        val art = art(project)
        val artPaths = listOf(art.iconPath, art.splashPath).filter { it.isNotBlank() }
        artPaths.filterNot(EngineDefaults::isReference).forEach { roots += File(projectDir, it) }
        project.gameplaySettings.inputMappings.actionsPath?.takeIf { it.isNotBlank() }
            ?.let { File(projectDir, it) }?.takeIf { it.isFile }?.let { roots += it }
        val itemsDir = ProjectLayout.typeDir(projectDir, AssetFolder.ITEMS).canonicalPath + File.separator
        all.filter { it.name.endsWith(ItemDatabase.EXTENSION) && it.canonicalPath.startsWith(itemsDir) }.forEach { roots += it }
        all.filter { it.extension.equals(SurfaceAsset.EXTENSION, ignoreCase = true) }.forEach { roots += it }
        all.filter { it.extension.equals(AiProfile.EXTENSION, ignoreCase = true) }.forEach { roots += it }
        all.filter { it.extension.lowercase() in LOADED_BY_NAME }.forEach { roots += it }
        onProgress(FILES_LISTED, "")
        val registry = AssetRegistry(projectDir).also { it.scan() }
        onProgress(ASSETS_SCANNED, "")
        val resolver = EngineDefaultResolver(engineRoot) { projectDir }
        val collector = referenceCollector(projectDir, registry, resolver)
        val root = projectDir.canonicalFile
        val referenced = collector.collect(roots + moduleSources(projectDir)) { done, found, file ->
            val path = file.relativeToOrSelf(root).invariantSeparatorsPath
            onProgress(ASSETS_SCANNED + (1f - ASSETS_SCANNED) * done / found, path)
        }
        val engineRefs = LinkedHashSet(collector.engineReferences)
        engineRefs += artPaths.filter(EngineDefaults::isReference)
        val files = if (onlyReferenced) {
            val allowed = all.map { it.canonicalFile }.toSet()
            (referenced + roots.map { it.canonicalFile }).filter { it in allowed }.distinct().sortedBy { it.path }
        } else {
            all.sortedBy { it.path }
        }
        return Selection(files, engineRefs.filter { resolver.resolve(it) != null }.sorted())
    }

    /** A blank or unreadable icon falls back to the engine's; so does an unreadable splash. [Project.splashSeconds] 0 means none. */
    fun art(project: Project): ExportArt {
        val projectDir = File(project.projectPath).parentFile.canonicalFile
        val resolver = EngineDefaultResolver(engineRoot) { projectDir }
        val notices = mutableListOf<ExportNotice>()
        fun default(reference: String, unavailable: ExportWarning): String =
            if (resolver.resolve(reference) != null) reference else "".also { notices += ExportNotice(unavailable) }

        val icon = when {
            project.iconPath.isBlank() -> { notices += ExportNotice(ExportWarning.ICON_NOT_SET); null }
            else -> packPath(project.iconPath, projectDir, resolver)
                ?: null.also { notices += ExportNotice(ExportWarning.ICON_NOT_FOUND, listOf(project.iconPath)) }
        } ?: default(EngineDefaults.Textures.APP_ICON, ExportWarning.ICON_DEFAULT_MISSING)

        val seconds = Project.normalizedSplashSeconds(project.splashSeconds)
        val splash = when {
            seconds <= 0f -> ""
            project.splashPath.isBlank() -> default(EngineDefaults.Textures.SPLASH_SCREEN, ExportWarning.SPLASH_DEFAULT_MISSING)
            else -> packPath(project.splashPath, projectDir, resolver) ?: run {
                notices += ExportNotice(ExportWarning.SPLASH_NOT_FOUND, listOf(project.splashPath))
                default(EngineDefaults.Textures.SPLASH_SCREEN, ExportWarning.SPLASH_DEFAULT_MISSING)
            }
        }
        return ExportArt(icon, splash, if (splash.isBlank()) 0f else seconds, notices)
    }

    fun artFile(project: Project, packPath: String): File? {
        if (packPath.isBlank()) return null
        val projectDir = File(project.projectPath).parentFile.canonicalFile
        if (EngineDefaults.isReference(packPath)) return EngineDefaultResolver(engineRoot) { projectDir }.resolve(packPath)
        return File(projectDir, packPath).takeIf { it.isFile }
    }

    /** So the game needs no Assimp, image codec or font rasterizer. A file that fails to cook is logged and skipped. */
    private fun cookedInputs(
        inputs: List<PackInput>,
        cookTextures: Boolean,
        disk: ImportCache?,
        onFile: (Float, String) -> Unit,
    ): List<PackInput> {
        val cookable = inputs.filter { TextureCooker.isCookable(File(it.path).name) }
        val onTexture = { f: Float, path: String -> onFile(f * TEXTURES_SHARE, path) }
        val textures = if (cookTextures) cookedTextures(cookable, disk, onTexture) else emptyList()
        val cooked = inputs.withIndex().mapNotNull { (index, input) ->
            val file = File(input.path)
            val (path, cook) = when {
                ModelCooker.canCook(file) -> CookedModelFormat.cookedPath(input.relativePath) to {
                    val settings = ModelCooker.cacheSettings(file)
                    disk.cached(ModelCooker.importKind, file, settings, { CookedModelFormat.decode(it, file.path) }) {
                        ModelCooker.cook(file)
                    }
                }
                isFontFile(file) -> CookedFontFormat.cookedPath(input.relativePath) to {
                    val settings = readFontImportSettings(file)
                    disk.cached(ImportCache.Kind.FONT, file, settings.toSettings(), CookedFontFormat::decode) {
                        CookedFontFormat.encode(SdfFont.generate(file, settings))
                    }
                }
                else -> return@mapNotNull null
            }
            onFile(TEXTURES_SHARE + (1f - TEXTURES_SHARE) * index / inputs.size, input.relativePath)
            cook(input.relativePath, path, input.path, input.type, cook)
        }
        val defaultFont = cook(DEFAULT_FONT_SOURCE, CookedFontFormat.DEFAULT_PATH, DEFAULT_FONT_SOURCE, FileType.FONT.name) {
            DEFAULT_FONT.getOrCook(DEFAULT_FONT_SOURCE) { CookedFontFormat.encode(SdfFont.generate(null)) }
        }
        return textures + cooked + listOfNotNull(defaultFont)
    }

    /** Cooked side by side on a small pool (bounded, since each one holds its decoded mip chain); output keeps input order. */
    private fun cookedTextures(
        inputs: List<PackInput>,
        disk: ImportCache?,
        onFile: (Float, String) -> Unit,
    ): List<PackInput> {
        if (inputs.size <= 1) return inputs.flatMap { cookedTexture(it, disk) }
        val threads = minOf(inputs.size, Runtime.getRuntime().availableProcessors().coerceIn(1, MAX_COOK_THREADS))
        val pool = Executors.newFixedThreadPool(threads) { r -> Thread(r, "texture-cook").apply { isDaemon = true } }
        val jobs = inputs.map { input -> pool.submit<List<PackInput>> { cookedTexture(input, disk) } }
        try {
            return jobs.flatMapIndexed { index, job ->
                onFile(index.toFloat() / jobs.size, inputs[index].relativePath)
                job.get()
            }
        } finally {
            jobs.forEach { it.cancel(false) }
            pool.shutdown()
        }
    }

    /** One decode and mip chain for every format. */
    private fun cookedTexture(input: PackInput, disk: ImportCache?): List<PackInput> {
        val file = File(input.path)
        val cooked = runCatching {
            val settings = TextureImportSettings.read(file)
            val key = CookCache.contentKey("texture", file, settings.cookingSettings())
            textureCache.getOrCook(key) { diskTexture(disk, file, settings) }
                ?: error("not a decodable image")
        }
            .onFailure { logger.logEngine("Could not cook ${input.relativePath}: ${it.message}", LoggerService.LogLevel.WARN) }
            .getOrNull() ?: return emptyList()
        return cooked.map { (format, bytes) -> PackInput(input.path, TextureCooker.cookedPath(input.relativePath, format), input.type, bytes) }
    }

    /** Both formats from the disk tier, in [TextureCooker.Format] order as [TextureCooker.cookAll] returns them. */
    private fun diskTexture(
        disk: ImportCache?,
        file: File,
        settings: TextureImportSettings,
    ): Map<TextureCooker.Format, ByteArray>? {
        if (disk == null) return TextureCooker.cookAll(file, settings)
        val source = importSource(file, settings.cookingSettings())
        val bySuffix = disk.getOrCookAll(ImportCache.Kind.TEXTURE, source, { _, bytes -> Ktx2.decode(bytes) }) {
            TextureCooker.cookAll(file, settings)?.mapKeys { (format, _) -> format.suffix }
        }
        return bySuffix?.let { cooked -> TextureCooker.Format.entries.associateWith { cooked.getValue(it.suffix) } }
    }

    private fun cook(source: String, path: String, from: String, type: String, cook: () -> ByteArray?): PackInput? {
        val bytes = runCatching(cook)
            .onFailure { logger.logEngine("Could not cook $source: ${it.message}", LoggerService.LogLevel.WARN) }
            .getOrNull() ?: return null
        return PackInput(from, path, type, bytes)
    }

    private fun packPath(path: String, projectDir: File, resolver: EngineDefaultResolver): String? {
        if (EngineDefaults.isReference(path)) return path.takeIf { resolver.resolve(it) != null }
        val file = File(path).let { if (it.isAbsolute) it else File(projectDir, path) }.canonicalFile
        if (!file.isFile) return null
        resolver.referenceFor(file)?.let { return it }
        return file.takeIf { it.startsWith(projectDir) }?.relativeTo(projectDir)?.invariantSeparatorsPath
    }

    fun estimate(
        project: Project,
        onlyReferenced: Boolean = true,
        outputDir: File = defaultOutputDir(project),
        excludedScenes: Set<String> = emptySet(),
    ): PackEstimate {
        val selection = select(project, onlyReferenced, outputDir, excludedScenes)
        val resolver = EngineDefaultResolver(engineRoot) { File(project.projectPath).parentFile.canonicalFile }
        val engineFiles = selection.engineReferences.mapNotNull(resolver::resolve)
        val files = selection.files + engineFiles
        return PackEstimate(files.size, files.sumOf { it.length() })
    }

    private fun projectFiles(project: Project, outputDir: File): List<File> {
        val projectDir = File(project.projectPath).parentFile
        val skipped = outputDir.canonicalFile
        return projectDir.walkTopDown()
            .onEnter {
                (it == projectDir || (!it.name.startsWith(".") && !AssetRegistry.isRootNonAssetDir(it, projectDir))) &&
                    it.canonicalFile != skipped
            }
            .filter { it.isFile && !it.name.startsWith(".") && !AssetMeta.isSidecar(it) && !isRawOsmSnapshot(it) }
            .filterNot { AssetRegistry.isNeverPacked(it, projectDir) }
            .filter { FileTypes.resolve(it) in packable || isModelCompanion(it) || isEngineData(it) || isScriptSource(it) }
            .filterNot { isModuleSource(it, projectDir) }
            .toList()
    }

    /** `Code/**/*.kt` ships compiled, as [PackedGameModule.JAR_PATH]. */
    private fun isModuleSource(file: File, projectDir: File): Boolean =
        file.extension.equals(MODULE_SOURCE_EXTENSION, ignoreCase = true) &&
            file.canonicalPath.startsWith(File(projectDir, CODE_DIR).canonicalPath + File.separator)

    private fun moduleSources(projectDir: File): List<File> =
        File(projectDir, CODE_DIR).walkTopDown().filter { it.isFile && isModuleSource(it, projectDir) }.toList()

    private fun isScriptSource(file: File): Boolean = file.extension.lowercase() in ScriptLanguage.ALL_EXTENSIONS

    private fun isModelCompanion(file: File): Boolean =
        file.extension.lowercase() in MODEL_COMPANIONS && file.name != BIN_FILE

    /** Whatever its editor file type. */
    private fun isEngineData(file: File): Boolean = file.extension.lowercase() in ENGINE_DATA

    /**
     * [writeDir] differs from [outputDir] when the pack goes into the game jar; [outputDir] is still the folder the
     * project scan skips. The packed project carries the export's resolved icon, splash and frame cap, so the game needs
     * no fallback logic.
     */
    fun pack(
        project: Project,
        compress: Boolean = true,
        onlyReferenced: Boolean = true,
        outputDir: File = defaultOutputDir(project),
        excludedScenes: Set<String> = emptySet(),
        writeReport: Boolean = true,
        writeDir: File = outputDir,
        cookTextures: Boolean = true,
        onProgress: (ExportStep, Float, String) -> Unit = { _, _, _ -> },
    ): Boolean {
        atlas = Atlas()
        val projectDir = File(project.projectPath).parentFile.canonicalFile
        val packing = { from: Float, to: Float ->
            { f: Float, path: String -> onProgress(ExportStep.PACKING, from + (to - from) * f, path) }
        }
        val reading = packing(0f, FILES_READ)
        onProgress(ExportStep.COMPILING, 0f, "")
        val module = gameModuleInputs(projectDir)
        onProgress(ExportStep.COLLECTING, 0f, "")
        val selection = select(project, onlyReferenced, outputDir, excludedScenes) { f, path ->
            onProgress(ExportStep.COLLECTING, f, path)
        }
        val files = selection.files.sortedBy { FileTypes.resolve(it) }
        val art = art(project)
        val projectFile = File(project.projectPath).canonicalFile
        val total = (files.size + selection.engineReferences.size).coerceAtLeast(1)
        val projectInputs = files.mapIndexed { index, file ->
            val relative = file.canonicalFile.relativeTo(projectDir).invariantSeparatorsPath
            reading(index.toFloat() / total, relative)
            val bytes = file.readBytes().let { if (file.canonicalFile == projectFile) packedProject(it, project, art) else it }
            PackInput(file.absolutePath, relative, FileTypes.resolve(file).name, bytes)
        }
        val resolver = EngineDefaultResolver(engineRoot) { projectDir }
        val engineInputs = selection.engineReferences.mapIndexedNotNull { index, reference ->
            val file = resolver.resolve(reference) ?: return@mapIndexedNotNull null
            reading((files.size + index).toFloat() / total, reference)
            PackInput(file.absolutePath, reference, FileTypes.resolve(file).name, file.readBytes())
        }
        val guids = files.mapNotNull { file ->
            AssetMeta.read(file)?.guid?.let { it.value to file.canonicalFile.relativeTo(projectDir).invariantSeparatorsPath }
        }.toMap() + folderAssetGuids(files, projectDir)
        lastPackedIds = guids.keys
        val importSidecars = (projectInputs + engineInputs).mapNotNull { PackedImportSettings.input(File(it.path), it.relativePath) }
        val disk = importCache(projectDir)
        val cooked = cookedInputs(projectInputs + engineInputs, cookTextures, disk, packing(FILES_READ, FILES_COOKED))
        val inputs = projectInputs + engineInputs + importSidecars + cooked + gameStringInputs(projectDir, projectInputs) + PackedGuids.input(guids) +
            cookedScripts(projectDir, projectInputs) { onProgress(ExportStep.PACKING, FILES_COOKED, it) } + module
        val compressing = packing(FILES_COOKED, 1f)
        val result = PackBuilder.build(project.name, inputs, compress, project.graphicsBackend) { index ->
            compressing(index.toFloat() / inputs.size, inputs[index].relativePath)
        }
        writePack(inputs, result, writeDir, writeReport)
        onProgress(ExportStep.PACKING, 1f, "")
        return true
    }

    private fun writePack(inputs: List<PackInput>, result: PackResult, writeDir: File, writeReport: Boolean) {
        inputs.zip(result.manifest.entries).forEach { (input, entry) ->
            val type = FileType.valueOf(input.type)
            val extension = File(input.relativePath).extension
            val info = AssetInfo(type, input.relativePath, entry.position, entry.storedSize, entry.rawSize, entry.compressed, entry.sha256)
            atlas[extension] = atlas[extension].orEmpty() + info
        }

        writeDir.mkdirs()
        val atlasData = serializer.encode(atlas)
        val encodedAtlas = atlasData.toByteArray(Charsets.UTF_8)
        val encodedAtlasSize = ByteBuffer.allocate(Int.SIZE_BYTES).putInt(encodedAtlas.size).array()

        File(writeDir, BIN_FILE).writeBytes(encodedAtlasSize + encodedAtlas + result.data)
        File(writeDir, MANIFEST_FILE).writeText(serializer.json.encodeToString(PackManifest.serializer(), result.manifest))
        lastManifest = result.manifest

        val raw = result.manifest.entries.sumOf { it.rawSize }
        val firstAt = HashMap<Int, String>()
        val report = "Packed ${inputs.size} assets: $raw bytes -> ${result.data.size} bytes (atlas ${encodedAtlas.size} bytes)\n" +
            result.manifest.entries.joinToString("\n") { e ->
                val shared = firstAt.putIfAbsent(e.position, e.path)?.let { " (shared with $it)" }.orEmpty()
                "  ${e.path} ${e.rawSize}->${e.storedSize} ${e.sha256.take(12)}$shared"
            }
        val reportFile = File(writeDir, REPORT_FILE)
        if (writeReport) reportFile.writeText(report) else reportFile.delete() // a release build lists no packed paths
        logger.logEngine(report, LoggerService.LogLevel.INFO)
    }

    /** Empty without `Code/**/*.kt`; throws [ModuleCompileException] when the module does not compile. */
    private fun gameModuleInputs(projectDir: File): List<PackInput> = when (val result = codeCompiler().compile(projectDir)) {
        is CodeCompileResult.NoCode -> emptyList()
        is CodeCompileResult.Failure -> {
            result.errors.forEach { logger.logEngine("Game module: ${ModuleCompileException.describe(it)}", LoggerService.LogLevel.ERROR) }
            throw ModuleCompileException(result.errors)
        }
        is CodeCompileResult.Success -> {
            logger.logEngine("Game module ${result.entry} ${if (result.cached) "from the cache" else "compiled in ${result.millis} ms"}", LoggerService.LogLevel.INFO)
            PackedGameModule.inputs(result.jar.readBytes(), PackedGameModule.Info(result.entry, result.key))
        }
    }

    /** So the game needs no Kotlin compiler (Android has none). A script that does not compile is left to the runtime compiler, which reports the same errors. */
    private fun cookedScripts(projectDir: File, projectInputs: List<PackInput>, onScript: (String) -> Unit): List<PackInput> {
        val scripts = projectInputs.associate { it.relativePath to it.bytes }
        val result = KotlinScriptCooker(File(projectDir, SCRIPT_CACHE_DIR)).cook(scripts, onScript)
        result.errors.forEach { e ->
            logger.logEngine("Script ${e.path} not precompiled: ${e.line?.let { "line $it: " }.orEmpty()}${e.message}", LoggerService.LogLevel.WARN)
        }
        return result.inputs
    }

    /** GUID to the folder's pack path. */
    private fun folderAssetGuids(files: List<File>, projectDir: File): Map<String, String> =
        files.mapNotNull { f -> generateSequence(f.canonicalFile.parentFile) { it.parentFile }.takeWhile { it != projectDir }.firstOrNull(AssetRegistry::isFolderAsset) }
            .distinct()
            .mapNotNull { dir -> AssetMeta.read(dir)?.guid?.let { it.value to dir.canonicalFile.relativeTo(projectDir).invariantSeparatorsPath } }
            .toMap()

    /**
     * The engine's game string tables, then the project's own (`Assets/strings.properties`, [ProjectStrings]); a
     * project file at the same pack path wins.
     */
    private fun gameStringInputs(projectDir: File, projectInputs: List<PackInput>): List<PackInput> {
        val strings = PackedStrings.inputs(gameStringsDir) + ProjectStrings.packInputs(projectDir)
        if (strings.isEmpty()) {
            logger.logEngine("No game string tables in ${gameStringsDir.absolutePath}; the exported game will show raw keys", LoggerService.LogLevel.WARN)
        }
        val taken = projectInputs.map { it.relativePath }.toSet()
        return strings.filter { it.relativePath !in taken }
    }

    companion object {
        const val BIN_FILE = "game.bin"
        private const val MODULE_SOURCE_EXTENSION = "kt"
        private val CODE = ScriptLanguage.ALL_EXTENSIONS + MODULE_SOURCE_EXTENSION
        private val CODE_COMPILER by lazy { ProjectCodeCompiler() }
        const val REPORT_FILE = "atlas_report.txt"
        const val MANIFEST_FILE = "manifest.json"
        const val BUILDS_DIR = ProjectLayout.BUILDS_DIR
        private val MODEL_COMPANIONS = setOf("mtl", "bin")
        private const val DEFAULT_FONT_SOURCE = "default UI font"
        private const val MAX_COOK_THREADS = 4
        private const val FILES_LISTED = 0.3f
        private const val ASSETS_SCANNED = 0.5f
        private const val FILES_READ = 0.2f
        private const val FILES_COOKED = 0.7f
        private const val TEXTURES_SHARE = 0.7f
        private val COOKED_TEXTURES = CookCache<Map<TextureCooker.Format, ByteArray>>(256L shl 20) { m -> m.values.sumOf { it.size.toLong() } }
        private val DEFAULT_FONT = CookCache<ByteArray>(Long.MAX_VALUE) { it.size.toLong() }
        private val LOADED_BY_NAME = setOf(
            AchievementSet.EXTENSION, QuestSet.EXTENSION, CurrencySet.EXTENSION, ShopSet.EXTENSION, WeaponSet.EXTENSION,
            SkillSet.EXTENSION,
        )
        private val ENGINE_DATA = setOf(
            FractureData.EXTENSION, SurfaceAsset.EXTENSION,
            FoliageType.EXTENSION, NavFormat.EXTENSION, AiProfile.EXTENSION,
        ) + LOADED_BY_NAME

        /** Reads references as the pack does. */
        fun referenceCollector(
            projectDir: File,
            registry: AssetRegistry,
            engineDefaults: EngineDefaultResolver? = null,
        ): ReferenceCollector {
            val scanned = ReferenceCollector.SCANNED + LOADED_BY_NAME + SurfaceAsset.EXTENSION
            return ReferenceCollector(projectDir, registry, scanned, engineDefaults, CODE)
        }

        /** ODbL: never packed, referenced or not. */
        const val OSM_SNAPSHOT_SUFFIX = ".osm.json"

        fun isRawOsmSnapshot(file: File): Boolean = file.name.lowercase().endsWith(OSM_SNAPSHOT_SUFFIX)

        /**
         * A file that is not a JSON object is packed unchanged. The scenes are written as pack paths, not the GUIDs the
         * project file saves, so the game reads them without a GUID table.
         */
        fun packedProject(bytes: ByteArray, project: Project, art: ExportArt): ByteArray {
            val root = runCatching { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject }.getOrNull() ?: return bytes
            val projectDir = File(project.projectPath).absoluteFile.parentFile
            fun scene(path: String) =
                JsonPrimitive(AssetPaths.relativize(AssetPaths.resolveProjectReference(path, projectDir), projectDir))
            val patched = JsonObject(root + mapOf(
                "defaultScene" to scene(project.defaultScene),
                "scenesPath" to JsonArray(project.scenesPath.map(::scene)),
                "iconPath" to JsonPrimitive(art.iconPath),
                "splashPath" to JsonPrimitive(art.splashPath),
                "splashSeconds" to JsonPrimitive(art.splashSeconds),
                "targetFps" to JsonPrimitive(Project.normalizedTargetFps(project.targetFps)),
            ))
            return prettyJson.encodeToString(JsonObject.serializer(), patched).toByteArray(Charsets.UTF_8)
        }

        /** Drops the in-memory textures of earlier exports, which would otherwise answer before the [ImportCache]. */
        fun forgetCookedTextures() = COOKED_TEXTURES.clear()

        fun defaultOutputDir(project: Project): File = File(File(project.projectPath).parentFile, BUILDS_DIR)

        /** [ImportCache.shared]: the editor and export use one instance per project. */
        fun sharedImportCache(projectDir: File): ImportCache = ImportCache.shared(projectDir)
    }
}

/** The GUID only names the index row; the key comes from the bytes and [settings]. */
private fun importSource(file: File, settings: Map<String, String>) =
    ImportCache.Source(file, settings, AssetMeta.read(file)?.guid)

/**
 * The single-file entry of [file] from this disk tier, [validate]d on a hit, or [cook]ed and written on a miss.
 * Without a disk tier, always [cook]s.
 */
private fun ImportCache?.cached(
    kind: ImportCache.Kind,
    file: File,
    settings: Map<String, String>,
    validate: (ByteArray) -> Unit,
    cook: () -> ByteArray?,
): ByteArray? {
    if (this == null) return cook()
    return getOrCookAll(kind, importSource(file, settings), { _, bytes -> validate(bytes) }) {
        cook()?.let { mapOf(kind.suffix to it) }
    }?.get(kind.suffix)
}
