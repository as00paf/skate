package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.loaders.named
import com.pafoid.skate.engine.assets.loading.AssetCodec
import com.pafoid.skate.engine.assets.loading.AssetLoadService
import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.loading.AssetTicket
import com.pafoid.skate.engine.assets.loading.LoaderAssetCodec
import com.pafoid.skate.engine.assets.loading.ResourceCache
import com.pafoid.skate.engine.assets.loading.SceneAssetRefs
import com.pafoid.skate.engine.assets.loading.TexturePlaceholders
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.events.AssetEvent
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.material.MaterialSchema
import com.pafoid.skate.engine.render.material.MaterialShaders
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.render.shader.ShaderHotReloader
import com.pafoid.skate.engine.render.shader.ShaderLibrary
import com.pafoid.skate.engine.render.shader.ShaderLoadException
import com.pafoid.skate.engine.render.shader.ShaderSourceResolver
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import java.io.File
import java.io.FileNotFoundException
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class AssetsManager(
    private val serializer: Serializer,
    private val logger: LoggerService,
    /** Null uses the STB/Assimp loaders. */
    codec: AssetCodec? = null,
    /**
     * For headless sessions: models, textures and sounds stay path references (models keep their skeleton) and
     * nothing reaches GL or OpenAL. Requested files that do not exist go to [missingReferences].
     */
    val referenceOnly: Boolean = false,
) {
    val vaoLoader: VAOLoader = VAOLoader()

    val assetsResolver = AssetsResolver(serializer, logger)

    val paths: AssetPaths get() = serializer.assetPaths

    fun readText(path: String): String? = paths.readText(path)

    private val shaderSources = ShaderSourceResolver(
        engineDefaults = { paths.engineDefaults },
        readPacked = { path -> paths.pack?.takeIf { it.initialized && it.find(path) != null }?.resolveBytes(path) },
        projectFile = { path -> File(paths.absolute(path)) },
        onError = { logger.log(it, LogLevel.ERROR) },
    )
    private val shaderLoader = ShaderLoader(false, logger, shaderSources)
    private val shaders = ShaderLibrary<Shader>(
        load = { ref, defines -> shaderLoader.load(ref, defines).let { ShaderLibrary.Loaded(it.shader, it.dependencies) } },
        loadEngine = { ref, defines -> shaderLoader.loadEngine(ref, defines).let { ShaderLibrary.Loaded(it.shader, it.dependencies) } },
        swap = { old, fresh -> old.replaceWith(fresh) },
        destroy = { it.destroy() },
        log = { logger.log(it, LogLevel.ERROR) },
    )
    private val shaderReloader = ShaderHotReloader(
        fingerprint = shaderSources::fingerprint,
        folderSignature = ::shaderOverrideFolderSignature,
        onFolderChanged = { paths.engineDefaults.invalidate() },
    ) { changed ->
        logger.log("Shader sources changed: ${changed.joinToString()}", LogLevel.INFO)
        shaders.reload(changed)
        if (failedMaterialShaders.values.removeIf { deps -> deps.any { it in changed } }) failedVersion++
    }
    private var watchedShaderVersion = -1
    private var watchedFailedVersion = -1
    private var failedVersion = 0
    private val failedMaterialShaders = HashMap<String, Set<String>>()
    private val checkedMaterialShaders = HashSet<String>()
    private val handledFeatures = HashMap<String, Pair<ShaderDesc, Boolean>>()
    private val textureLoader = TextureLoader()
    private val assimpLoader = AssimpLoader(textureLoader, vaoLoader)
    private val animationLoader = AnimationLoader()
    private val modelBuilder = ModelBuilder(textureLoader, vaoLoader)
    private val soundLoader = SoundLoader(logger)

    /** Models and clips of the open project come from its import cache; textures stay decoded from source. */
    private val cookedModels = CachedModelReader(cacheFor = { paths.projectRoot?.let(ImportCache::shared) })
    private val codec: AssetCodec =
        codec ?: LoaderAssetCodec(textureLoader, assimpLoader, animationLoader, modelBuilder, cookedModels)

    private val prefetchedTextures = ConcurrentHashMap<String, Result<TextureData>>()
    private val prefetchedModels = ConcurrentHashMap<String, Result<DecodedModel>>()
    private val failedAnimations = ConcurrentHashMap<String, Throwable>()

    private val placeholders = TexturePlaceholders()
    private val textures = ResourceCache<Texture> {
        placeholders.detach(it)
        textureLoader.delete(it)
    }
    private val models = ResourceCache<`3dModel`> { model -> model.mesh.forEach { vaoLoader.deleteVAO(it.vaoId) } }
    private val sounds = ResourceCache<SoundBuffer> { soundLoader.delete(it) }
    private val animations = ResourceCache<List<Animation>> { }

    private var loadService: AssetLoadService? = null
    private var jobSystem: JobSystem? = null
    private var eventSystem: EventSystem? = null
    private val reloader = AssetReloader { key, e -> logger.log("Hot reload failed for $key: ${e.message}", LogLevel.ERROR) }
    private var lastPollNanos = 0L

    private val missing = Collections.synchronizedList(ArrayList<String>())
    private val warnedMissing = ConcurrentHashMap.newKeySet<String>()

    /** Reference-only mode: each request for a file or pack entry that does not exist, in request order. */
    val missingReferences: List<String> get() = synchronized(missing) { missing.toList() }

    fun clearMissingReferences() = missing.clear()

    private fun reportMissing(reference: String) {
        missing += reference
        if (warnedMissing.add(reference)) logger.log("Missing asset: $reference", LogLevel.WARN)
    }

    fun attachAsyncLoading(jobSystem: JobSystem, eventSystem: EventSystem?) {
        this.jobSystem = jobSystem
        this.eventSystem = eventSystem
        loadService = AssetLoadService(jobSystem, eventSystem) { logger.log(it, LogLevel.ERROR) }
    }

    /**
     * Call every frame from the main thread; checks files at most once per [intervalMs]. Reloads in place (same object,
     * new GPU payload). Returns the keys whose reload was started. An exported game does not watch: its loaded files are
     * copies it took out of its pack.
     */
    fun pollHotReload(intervalMs: Long = 500, nowNanos: Long = System.nanoTime()): List<String> {
        if (nowNanos - lastPollNanos < intervalMs * 1_000_000) return emptyList()
        lastPollNanos = nowNanos
        if (!referenceOnly && !exported) syncWatches()
        FractureAssets.poll()
        FoliageAssets.poll(paths)
        NavAssets.poll(paths)
        AiProfiles.poll(paths)
        if (ProjectSurfaces.sync(paths)) ProjectSurfaces.failures.forEach { logger.log("Surface ${it.path}: ${it.reason}", LogLevel.WARN) }
        return if (exported) emptyList() else reloader.poll()
    }

    private val exported: Boolean get() = paths.pack?.initialized == true

    private fun syncWatches() {
        val live = HashSet<String>()
        fun track(keys: Set<String>, reload: (String, File) -> Unit) {
            for (key in keys) {
                val file = File(key)
                if (!file.isAbsolute || !file.isFile) continue
                live += key
                reloader.watch(key, file) { reload(key, it) }
            }
        }
        track(textures.keys, ::reloadTexture)
        track(models.keys, ::reloadModel)
        track(sounds.keys, ::reloadSound)
        reloader.watchedKeys.filter { it !in live }.forEach { reloader.unwatch(it) }
    }

    /** Reloads in place so new import settings apply to every user of the texture. False when it is not loaded. */
    fun reimportTexture(file: File): Boolean {
        val key = file.absolutePath
        val texture = textures[key] ?: return false
        if (referenceOnly) return true
        if (jobSystem != null) reloadTexture(key, file) else swapTexture(texture, codec.decodeTexture(file.path))
        return true
    }

    private fun swapTexture(texture: Texture, data: TextureData) {
        placeholders.detach(texture)
        textureLoader.replace(texture, data)
    }

    private fun reloadTexture(key: String, file: File) {
        val jobs = jobSystem ?: return
        jobs.runAsync {
            val data = try {
                codec.decodeTexture(file.path)
            } catch (e: Exception) {
                jobs.runOnMain { reloadFailed(key, e) }
                return@runAsync
            }
            jobs.runOnMain {
                val texture = textures[key]
                if (texture == null) {
                    codec.discardTexture(data)
                } else {
                    swapTexture(texture, data)
                    eventSystem?.publish(AssetEvent.Reloaded(key))
                }
            }
        }
    }

    /** Reloads in place so new import settings apply to every user of the model. False when it is not loaded. */
    fun reimportModel(file: File): Boolean {
        val key = file.absolutePath
        val model = models[key] ?: return false
        if (referenceOnly) return true
        if (jobSystem != null) reloadModel(key, file) else swapModel(model, codec.buildModel(codec.decodeModel(file.path), key))
        return true
    }

    private fun swapModel(model: `3dModel`, fresh: `3dModel`) {
        val old = model.mesh
        model.mesh = fresh.mesh
        model.skeleton = fresh.skeleton
        model.importSettings = fresh.importSettings
        old.forEach { vaoLoader.deleteVAO(it.vaoId) }
    }

    private fun reloadModel(key: String, file: File) {
        val jobs = jobSystem ?: return
        jobs.runAsync {
            val decoded = try {
                codec.decodeModel(file.path)
            } catch (e: Exception) {
                jobs.runOnMain { reloadFailed(key, e) }
                return@runAsync
            }
            jobs.runOnMain {
                val model = models[key]
                if (model == null) { codec.discardModel(decoded); return@runOnMain }
                try {
                    swapModel(model, codec.buildModel(decoded, key))
                    eventSystem?.publish(AssetEvent.Reloaded(key))
                } catch (e: Exception) {
                    reloadFailed(key, e)
                }
            }
        }
    }

    private fun reloadSound(key: String, file: File) {
        val sound = sounds[key] ?: return
        val fresh = soundLoader.load(file.path)
        val oldId = sound.bufferId
        sound.bufferId = fresh.bufferId
        sound.durationInSeconds = fresh.durationInSeconds
        soundLoader.deleteBuffer(oldId)
        eventSystem?.publish(AssetEvent.Reloaded(key))
    }

    private fun reloadFailed(key: String, e: Throwable) {
        logger.log("Hot reload failed for $key: ${e.message}", LogLevel.ERROR)
        eventSystem?.publish(AssetEvent.Failed(key, e.message ?: e::class.java.simpleName))
    }

    private fun service(): AssetLoadService =
        loadService ?: throw IllegalStateException("attachAsyncLoading() was not called")

    fun requestTexture(requested: String): AssetTicket<Texture> {
        val path = paths.localPath(requested)
        val absolutePath = File(path).absolutePath
        val placeholder = runCatching { getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE) }.getOrNull()
        return service().request(
            key = absolutePath,
            placeholder = placeholder,
            decode = { codec.decodeTexture(absolutePath) },
            upload = { codec.uploadTexture(it) },
            dispose = { textureLoader.delete(it) },
            discard = { codec.discardTexture(it) }
        )
    }

    /** The file import runs on a worker, VAO/texture creation on the main thread. */
    fun requestModel(requested: String): AssetTicket<`3dModel`> {
        val path = paths.localPath(requested)
        val absolutePath = File(path).absolutePath
        val placeholder = runCatching { loadModel(EngineDefaults.Models.CUBE) }.getOrNull()
        return service().request(
            key = absolutePath,
            placeholder = placeholder,
            decode = { codec.decodeModel(absolutePath) },
            upload = { codec.buildModel(it, absolutePath) },
            dispose = { model -> model.mesh.forEach { vaoLoader.deleteVAO(it.vaoId) } },
            discard = { codec.discardModel(it) }
        )
    }

    fun <T : Any> release(ticket: AssetTicket<T>) = service().release(ticket)

    /**
     * Decodes on the calling worker thread every asset in [refs] not cached yet, so opening the scene on the main thread
     * only uploads. A failed decode is kept and reported by [getTexture]/[loadModel], not retried.
     */
    fun prefetch(
        refs: SceneAssetRefs,
        resolver: AssetPaths = paths,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int {
        resolver.findReferences(refs.textures + refs.models + refs.animations)
        fun keyed(refs: Set<String>) = refs.map { resolver.localPath(it) }.associateBy { File(it).absolutePath }
        val textureJobs = if (referenceOnly) emptyMap() else keyed(refs.textures).filterKeys { textures[it] == null && !prefetchedTextures.containsKey(it) }
        val modelJobs = if (referenceOnly) emptyMap() else keyed(refs.models).filterKeys { models[it] == null && !prefetchedModels.containsKey(it) }
        val animationJobs = keyed(refs.animations).filterKeys { animations[it] == null && !failedAnimations.containsKey(it) }
        val total = textureJobs.size + modelJobs.size + animationJobs.size
        var done = 0
        fun step() = onProgress(++done, total)

        for ((key, path) in textureJobs) {
            val decoded = runCatching { codec.decodeTexture(path) }
            if (prefetchedTextures.putIfAbsent(key, decoded) != null) decoded.onSuccess(codec::discardTexture)
            step()
        }
        for (key in modelJobs.keys) {
            val decoded = runCatching { codec.decodeModel(key) }
            if (prefetchedModels.putIfAbsent(key, decoded) != null) decoded.onSuccess(codec::discardModel)
            step()
        }
        for ((key, path) in animationJobs) {
            if (File(path).isFile) {
                runCatching { codec.decodeAnimations(path) }
                    .onSuccess { if (animations[key] == null) animations[key] = it }
                    .onFailure { failedAnimations[key] = it }
            }
            step()
        }
        return total
    }

    val prefetchedCount: Int
        get() = prefetchedTextures.values.count { it.isSuccess } + prefetchedModels.values.count { it.isSuccess }

    /** Main thread. Failed decodes stay for [getTexture]/[loadModel] to report. Returns how many are left. */
    fun uploadPrefetched(maxItems: Int = Int.MAX_VALUE): Int {
        var budget = maxItems
        for (key in prefetchedTextures.filterValues { it.isSuccess }.keys) {
            if (budget <= 0) break
            val data = prefetchedTextures.remove(key)?.getOrNull() ?: continue
            if (textures[key] != null) { codec.discardTexture(data); continue }
            budget--
            runCatching { codec.uploadTexture(data) }
                .onSuccess { textures[key] = it }
                .onFailure { logger.log("Failed to upload texture $key: ${it.message}", LogLevel.ERROR) }
        }
        for (key in prefetchedModels.filterValues { it.isSuccess }.keys) {
            if (budget <= 0) break
            val decoded = prefetchedModels.remove(key)?.getOrNull() ?: continue
            if (models[key] != null) { codec.discardModel(decoded); continue }
            budget--
            runCatching { codec.buildModel(decoded, key) }
                .onSuccess { models[key] = it }
                .onFailure { logger.log("Failed to build model $key: ${it.message}", LogLevel.ERROR) }
        }
        return prefetchedCount
    }

    fun discardPrefetched() {
        prefetchedTextures.keys.toList().forEach { key -> prefetchedTextures.remove(key)?.onSuccess(codec::discardTexture) }
        prefetchedModels.keys.toList().forEach { key -> prefetchedModels.remove(key)?.onSuccess(codec::discardModel) }
        failedAnimations.clear()
    }

    private fun takePrefetchedTexture(key: String): Texture? =
        prefetchedTextures.remove(key)?.getOrThrow()?.let(codec::uploadTexture)

    private fun takePrefetchedModel(key: String): `3dModel`? =
        prefetchedModels.remove(key)?.getOrThrow()?.let { codec.buildModel(it, key) }

    private fun decodeTextureNow(path: String): Texture = codec.uploadTexture(codec.decodeTexture(path))

    private fun decodeModelNow(key: String): `3dModel` = codec.buildModel(codec.decodeModel(key), key)

    /** [source] gives random access, so only the entries used get read. */
    fun initAssetsResolver(assetsAtlas: Atlas, source: PackSource, headerOffset: Int) {
        assetsResolver.initialize(assetsAtlas, source, headerOffset)
        paths.pack = assetsResolver
    }

    inline fun <reified T> resolve(path: String): T? {
        return assetsResolver.resolve<T>(path)
    }

    /** Prefers the cooked `.skmodel` (no Assimp) when the pack has one. */
    fun resolveModel(path: String): `3dModel`? {
        models[path]?.let { return it }
        if (referenceOnly) return resolveReferenceModel(path)
        val model = resolveCooked(path)?.let { cooked ->
            val decoded = modelBuilder.decode(CookedModels.model(cooked, path), path, ::packedBytes)
            modelBuilder.build(decoded, path, packedModelSettings(path))
        } ?: run {
            val data = assetsResolver.resolveData(path) ?: return null
            assimpLoader.loadModel(data, path)
        }
        models[path] = model
        return model
    }

    private fun resolveReferenceModel(path: String): `3dModel`? {
        val model = resolveCooked(path)?.let { modelBuilder.reference(CookedModels.model(it, path), path, packedModelSettings(path)) }
            ?: packedBytes(path)?.let { referenceModelFrom(it, path, packedModelSettings(path)) }
            ?: run { reportMissing(path); return null }
        return model.also { models[path] = it }
    }

    private fun referenceModelFrom(modelData: ByteArray, filePath: String, settings: ModelImportSettings = ModelImportSettings.forPath(filePath)): `3dModel` {
        val buffer = NativeMemory.alloc(modelData.size).put(modelData).flip()
        return try { modelBuilder.reference(AssimpLoader.readMemory(buffer, filePath), filePath, settings) } finally { NativeMemory.free(buffer) }
    }

    private fun resolveCooked(path: String): CookedModel? =
        packedBytes(CookedModelFormat.cookedPath(path))?.let { CookedModelFormat.decode(it, path) }

    private fun packedBytes(path: String): ByteArray? =
        assetsResolver.takeIf { it.initialized }?.find(path)?.let(assetsResolver::read)

    private fun packedModelSettings(path: String): ModelImportSettings =
        packedBytes(PackedImportSettings.sidecarPath(path))
            ?.let { AssetMeta.decode(it.toString(Charsets.UTF_8)) }
            ?.let { ModelImportSettings.from(it.settings) } ?: ModelImportSettings()

    fun resolveTexture(path: String): Texture? {
        textures[path]?.let { return it }
        if (referenceOnly) {
            val packed = assetsResolver.takeIf { it.initialized }
                ?.let { pack -> (listOf(path) + TextureCooker.cookedPaths(path)).any { pack.find(it) != null } } == true
            if (!packed) { reportMissing(path); return null }
            return Texture(filePath = path).also { textures[path] = it }
        }
        val cooked = packedBlocks(path)
            ?: if (assetsResolver.takeIf { it.initialized }?.find(path) == null) TextureCooker.cookedPaths(path).firstNotNullOfOrNull(::packedBytes) else null
        val data = cooked?.let { NativeMemory.alloc(it.size).put(it).flip() } ?: assetsResolver.resolveData(path) ?: return null
        val texture = textureLoader.loadFromBuffer(data).also { it.filePath = path }
        textures[path] = texture
        return texture
    }

    private fun packedBlocks(path: String): ByteArray? {
        val formats = textureLoader.blockFormats()
        if (formats.isEmpty() || !TextureCooker.isCookable(path)) return null
        return packedBytes(TextureCooker.cookedPathFor(path, BlockFormat.ASTC_4X4 in formats))
    }

    /** The clip called [clip] of the packed file at [path], else its first one. */
    fun resolveAnimation(path: String, clip: String = ""): Animation? = resolveAnimations(path)?.named(clip)

    private fun resolveAnimations(path: String): List<Animation>? {
        animations[path]?.let { return it }
        val clips = resolveCooked(path)?.clips?.takeIf { it.isNotEmpty() } ?: readPackedAnimations(path)
        return clips?.also { animations[path] = it }
    }

    private fun readPackedAnimations(path: String): List<Animation>? {
        if (referenceOnly && assetsResolver.takeIf { it.initialized }?.find(path) == null) {
            reportMissing(path)
            return null
        }
        return assetsResolver.resolveData(path)?.let { animationLoader.loadAnimations(it, path) }
    }

    /** A file that cannot be read gives the default image under the [requested] reference. */
    fun getTexture(requested: String): Texture {
        val path = paths.localPath(requested)
        val absolutePath = File(path).absolutePath
        val cached = textures[absolutePath]
        if (cached != null && !placeholders.isOutdated(absolutePath)) return cached
        if (referenceOnly) return referenceTexture(requested, path, absolutePath) ?: Texture(filePath = requested)

        val texture = try {
            val loaded = takePrefetchedTexture(absolutePath) ?: decodeTextureNow(path)
            cached?.also { placeholders.fill(it, loaded) } ?: loaded
        } catch (e: Exception) {
            logger.log("Failed to load texture : $path. Error: ${e.message}. Loading default texture.", LogLevel.ERROR)
            placeholders.create(absolutePath, requested, getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE))
        }
        textures[absolutePath] = texture
        return texture
    }

    fun getBundledTexture(path: String): Texture {
        textures[path]?.let { return it }
        if (referenceOnly && AssetsManager::class.java.getResource(path) != null) return Texture(filePath = path).also { textures[path] = it }
        val result = AssetsManager::class.java.getResourceAsStream(path)?.readAllBytes()
            ?: throw (MissingResourceException("Missing $path resource", "Texture", path))
        val data = NativeMemory.alloc(result.size)
        data.put(result)
        data.flip()

        val texture = textureLoader.loadFromBuffer(data)
        textures[path] = texture
        return texture
    }

    private fun referenceTexture(requested: String, path: String, key: String): Texture? {
        textures[key]?.let { return it }
        if (!File(path).isFile) { reportMissing(requested); return null }
        return Texture(filePath = path).also { textures[key] = it }
    }

    /** A cooked `.skmodel` beside the file is read without Assimp, as [LoaderAssetCodec] does. */
    private fun referenceModel(requested: String, key: String): `3dModel`? {
        models[key]?.let { return it }
        if (!File(key).isFile) { reportMissing(requested); return null }
        val data = cookedModels.read(key)?.let { CookedModels.model(it, key) } ?: AssimpLoader.readFile(key)
        return modelBuilder.reference(data, key).also { models[key] = it }
    }

    private fun referenceSound(requested: String, path: String, key: String): SoundBuffer? {
        sounds[key]?.let { return it }
        if (!File(path).isFile) { reportMissing(requested); return null }
        return SoundBuffer(path).also { sounds[key] = it }
    }

    /**
     * Call after project files moved: what was loaded from a path that [target] maps to another one belongs to the new
     * path from now on, without being read again. [target] gets and gives absolute paths. Main thread.
     */
    fun filesMoved(target: (String) -> String?) {
        textures.moveKeys(target) { texture, _ -> texture.filePath = texture.filePath?.let { target(it) ?: it } }
        models.moveKeys(target) { model, path -> model.path = path }
        animations.moveKeys(target) { clips, _ -> clips.forEach { it.path = target(it.path) ?: it.path } }
        paths.filesMoved()
    }

    fun unloadTexture(path: String): Boolean = textures.unload(File(path).absolutePath) || textures.unload(path)
    fun unloadShader(path: String): Boolean = shaders.unload(path)

    fun unloadAll() {
        discardPrefetched()
        textures.clear(); models.clear(); sounds.clear(); animations.clear()
        shaders.disposeAll()
    }

    fun hasTexture(path: String): Boolean {
        return textures[path] != null
    }

    /** [path] is an engine shader (`engine:Shaders/x.glsl`, or legacy `/shaders/x.glsl`) or a project shader path. */
    fun getShaderVariant(path: String, features: Collection<ShaderFeature>): Shader =
        shaders.get(path, features.mapTo(sortedSetOf()) { it.name })

    /** Call once per frame on the GL thread; file checks run at most every 500 ms. An exported game does not watch. */
    fun pollShaderChanges() {
        if (exported) return
        if (watchedShaderVersion != shaders.dependencyVersion || watchedFailedVersion != failedVersion) {
            val ids = shaders.dependencies() + failedMaterialShaders.values.flatten()
            shaderReloader.retain(ids)
            shaderReloader.watch(ids)
            watchedShaderVersion = shaders.dependencyVersion
            watchedFailedVersion = failedVersion
        }
        shaderReloader.poll()
    }

    /** A broken engine shader override falls back to the engine's version; a missing or broken project shader throws. */
    fun getShader(path: String): Shader = shaders.get(path)

    /**
     * Null when the shader can't be used: the colour pass then draws with the schema's shader. Failures are logged once
     * and retried when the shader's files change.
     */
    fun materialShader(reference: String, schema: MaterialSchema = MaterialSchema.PBR): Shader? {
        if (reference in failedMaterialShaders) return null
        val shader = try {
            shaders.get(reference)
        } catch (e: Exception) {
            failedMaterialShaders[reference] = (e as? ShaderLoadException)?.dependencies ?: setOf(ShaderSourceResolver.canonical(reference))
            failedVersion++
            logger.log("Material shader $reference can't be used (${e.message}); drawing with the material's schema shader.", LogLevel.ERROR)
            return null
        }
        if (checkedMaterialShaders.add(reference)) {
            val desc = shader.rhi?.desc
            if (desc != null) {
                val missing = MaterialShaders.missingSchemaUniforms(schema, MaterialShaders.declaredUniforms(desc.vertexSource, desc.fragmentSource))
                if (missing.isNotEmpty()) {
                    logger.log("Material shader $reference does not declare the ${schema.id} uniforms ${missing.joinToString()}: those material settings have no effect.", LogLevel.WARN)
                }
            }
        }
        return shader
    }

    /** Null when [reference]'s shader does not handle [feature], or fails to compile with it (logged once). */
    fun materialShaderVariant(reference: String, feature: ShaderFeature): Shader? {
        val variant = "$reference?${feature.name}"
        val desc = materialShader(reference)?.rhi?.desc
        if (desc == null || variant in failedMaterialShaders || !handles(desc, variant, feature)) return null
        return try {
            getShaderVariant(reference, setOf(feature))
        } catch (e: ShaderLoadException) {
            failedMaterialShaders[variant] = e.dependencies
            failedVersion++
            logger.log("Material shader $reference can't be used with ${feature.name} (${e.message}).", LogLevel.ERROR)
            null
        }
    }

    private fun handles(desc: ShaderDesc, variant: String, feature: ShaderFeature): Boolean {
        val known = handledFeatures[variant]
        if (known != null && known.first === desc) return known.second
        val handles = listOf(desc.vertexSource, desc.fragmentSource).any { MaterialShaders.handles(it, feature) }
        handledFeatures[variant] = desc to handles
        return handles
    }

    fun shaderUsesEngineFallback(path: String): Boolean = shaders.usesFallback(path)

    /** A new `.meta` may be a new override, and the registry sends no events for it. */
    private fun shaderOverrideFolderSignature(): String {
        val dir = paths.projectRoot?.let { File(ProjectLayout.assetsDir(it), ShaderSourceResolver.SHADERS_DIR) } ?: return ""
        val metas = dir.listFiles { f -> f.isFile && AssetMeta.isSidecar(f) } ?: return ""
        return metas.sortedBy { it.name }.joinToString("|") { "${it.name}@${it.lastModified()}" }
    }

    fun getSound(requested: String): SoundBuffer {
        val path = paths.localPath(requested)
        val file = File(path)
        val absolutePath = file.absolutePath

        sounds[absolutePath]?.let { return it }
        if (referenceOnly) return referenceSound(requested, path, absolutePath) ?: SoundBuffer(path)

        return try {
            val sound = soundLoader.load(path)
            sounds[absolutePath] = sound
            sound
        } catch (e: Exception) {
            logger.log("Failed to load sound: $path. Error: ${e.message}", LogLevel.ERROR)
            throw e // Sounds might not have a good default fallback yet
        }
    }

    /** A file that cannot be read gives the default cube under the [requested] reference. */
    fun loadModel(requested: String): `3dModel` {
        val path = paths.localPath(requested)
        val file = File(path)
        val absolutePath = file.absolutePath

        models[absolutePath]?.let { return it }
        if (referenceOnly) {
            return try {
                referenceModel(requested, absolutePath) ?: `3dModel`(path = requested)
            } catch (e: Exception) {
                logger.log("Failed to load model: $path. Error: ${e.message}", LogLevel.ERROR)
                `3dModel`(path = requested)
            }
        }

        return try {
            readModel(absolutePath)
        } catch (e: Exception) {
            logger.log("Failed to load model: $path. Error: ${e.message}", LogLevel.ERROR)
            val cubeFile = File(paths.localPath(EngineDefaults.Models.CUBE)).absolutePath
            if (absolutePath == cubeFile || requested == EngineDefaults.Models.CUBE) {
                throw RuntimeException("Critical Error: Default CUBE model not found!", e)
            }
            logger.log("Loading default CUBE model instead of $path", LogLevel.ERROR)
            val cube = loadModel(EngineDefaults.Models.CUBE)
            `3dModel`(path = requested, mesh = cube.mesh, skeleton = cube.skeleton)
        }
    }

    private fun readModel(key: String): `3dModel` =
        (takePrefetchedModel(key) ?: decodeModelNow(key)).also { models[key] = it }

    /** [loadModel], but a file that cannot be read is a failure (not logged) instead of the default cube. */
    fun tryLoadModel(requested: String): Result<`3dModel`> = runCatching {
        val key = File(paths.localPath(requested)).absolutePath
        val cached = models[key]
        when {
            cached != null -> cached.also { prefetchedModels.remove(key)?.onSuccess(codec::discardModel) }
            referenceOnly -> referenceModel(requested, key) ?: throw FileNotFoundException(requested)
            else -> readModel(key)
        }
    }

    fun getModel(path: String): `3dModel`? {
        return models[File(paths.localPath(path)).absolutePath]
    }

    /** The clip called [clip] of the file, else its first one. */
    fun loadAnimationSync(requested: String, clip: String = ""): Animation = loadAnimations(requested).named(clip)

    private fun loadAnimations(requested: String): List<Animation> {
        val path = paths.localPath(requested)
        val file = File(path)
        val absolutePath = file.absolutePath

        animations[absolutePath]?.let { return it }
        if (referenceOnly && !file.isFile) {
            reportMissing(requested)
            throw FileNotFoundException(path)
        }
        return runCatching {
            failedAnimations.remove(absolutePath)?.let { throw it }
            codec.decodeAnimations(path).also { animations[absolutePath] = it }
        }.onFailure {
            logger.log("Failed to load animations from: $path. Error: ${it.message}", LogLevel.ERROR)
        }.getOrThrow()
    }

    fun getAnimation(filePath: String): Animation? = getAnimations(filePath).firstOrNull()

    /** Every clip of the file, empty unless it is loaded. */
    fun getAnimations(filePath: String): List<Animation> =
        animations[File(paths.localPath(filePath)).absolutePath].orEmpty()

    fun getTextures(): List<Texture> = textures.values.toList()
    fun get3dModels(): List<`3dModel`> = models.values.toList()
}
