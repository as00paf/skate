package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.assets.loading.AssetCodec
import com.pafoid.skate.engine.assets.loading.AssetLoadService
import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.loading.AssetResult
import com.pafoid.skate.engine.assets.loading.AssetTicket
import com.pafoid.skate.engine.assets.loading.LoaderAssetCodec
import com.pafoid.skate.engine.assets.loading.ResourceCache
import com.pafoid.skate.engine.assets.loading.SceneAssetRefs
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.render.shader.ShaderHotReloader
import com.pafoid.skate.engine.render.material.MaterialSchema
import com.pafoid.skate.engine.render.material.MaterialShaders
import com.pafoid.skate.engine.render.shader.ShaderLibrary
import com.pafoid.skate.engine.render.shader.ShaderLoadException
import com.pafoid.skate.engine.render.shader.ShaderSourceResolver
import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.events.AssetEvent
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import java.io.File
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class AssetsManager(
    private val serializer: Serializer,
    private val logger: LoggerService,
    /** Decodes and uploads files; null uses the STB/Assimp loaders (tests pass a fake, AST-47). */
    codec: AssetCodec? = null,
) {
    val vaoLoader: VAOLoader = VAOLoader()

    val assetsResolver = AssetsResolver(serializer, logger)

    /** Resolves project-relative references (editor) and packed ones (exported game); see [AssetPaths]. */
    val paths: AssetPaths get() = serializer.assetPaths

    /** Text of the asset at [path] from the pack or the project, or null. */
    fun readText(path: String): String? = paths.readText(path)

    // Shaders (AST-26 §5, REN-31): engine:Shaders/... with project overrides, includes resolved against their
    // includer, one reference-keyed cache, and hot reload of the files each program was built from.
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
        // A material shader that failed is tried again once one of its files changed
        if (failedMaterialShaders.values.removeIf { deps -> deps.any { it in changed } }) failedVersion++
    }
    private var watchedShaderVersion = -1
    private var watchedFailedVersion = -1
    private var failedVersion = 0
    /** Material shaders that failed to load, with the files they read (watched, so a fix retries them). */
    private val failedMaterialShaders = HashMap<String, Set<String>>()
    private val checkedMaterialShaders = HashSet<String>()
    private val textureLoader = TextureLoader()
    private val assimpLoader = AssimpLoader(textureLoader, vaoLoader)
    private val animationLoader = AnimationLoader()
    private val modelBuilder = ModelBuilder(textureLoader, vaoLoader)
    private val soundLoader = SoundLoader(logger)
    private val codec: AssetCodec = codec ?: LoaderAssetCodec(textureLoader, assimpLoader, animationLoader, modelBuilder)

    // AST-47: decoded on a worker by prefetch, waiting for the main thread to upload them. Keyed like the caches.
    private val prefetchedTextures = ConcurrentHashMap<String, Result<TextureData>>()
    private val prefetchedModels = ConcurrentHashMap<String, Result<DecodedModel>>()
    private val failedAnimations = ConcurrentHashMap<String, Throwable>()

    private val textures = ResourceCache<Texture> { textureLoader.delete(it) }
    private val models = ResourceCache<`3dModel`> { model -> model.mesh.forEach { vaoLoader.deleteVAO(it.vaoId) } }
    private val sounds = ResourceCache<SoundBuffer> { soundLoader.delete(it) }
    private val animations = ResourceCache<Animation> { }

    private var loadService: AssetLoadService? = null
    private var jobSystem: JobSystem? = null
    private var eventSystem: EventSystem? = null
    private val reloader = AssetReloader { key, e -> logger.log("Hot reload failed for $key: ${e.message}", LogLevel.ERROR) }
    private var lastPollNanos = 0L

    /** Enables the async API. Call once from the main thread; [JobSystem.update] must run every frame. */
    fun attachAsyncLoading(jobSystem: JobSystem, eventSystem: EventSystem?) {
        this.jobSystem = jobSystem
        this.eventSystem = eventSystem
        loadService = AssetLoadService(jobSystem, eventSystem) { logger.log(it, LogLevel.ERROR) }
    }

    /**
     * Hot reload: call every frame from the main thread. At most once per [intervalMs] it checks the files behind
     * cached textures, models and sounds and reloads changed ones in place (same object, new GPU payload),
     * publishing [AssetEvent.Reloaded]. Returns the keys whose reload was started.
     */
    fun pollHotReload(intervalMs: Long = 500, nowNanos: Long = System.nanoTime()): List<String> {
        if (nowNanos - lastPollNanos < intervalMs * 1_000_000) return emptyList()
        lastPollNanos = nowNanos
        syncWatches()
        FractureAssets.poll()
        FoliageAssets.poll(paths)
        NavAssets.poll(paths)
        AiProfiles.poll(paths)
        if (ProjectSurfaces.sync(paths)) ProjectSurfaces.failures.forEach { logger.log("Surface ${it.path}: ${it.reason}", LogLevel.WARN) }
        return reloader.poll()
    }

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

    /**
     * Reloads [file] when it is a loaded texture, so new import settings (AST-45) apply to every user of the same
     * texture object: decoded on a worker with async loading attached, else right away. False when it is not loaded.
     */
    fun reimportTexture(file: File): Boolean {
        val key = file.absolutePath
        val texture = textures[key] ?: return false
        if (jobSystem != null) reloadTexture(key, file) else textureLoader.replace(texture, codec.decodeTexture(file.path))
        return true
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
                if (texture == null) codec.discardTexture(data) else {
                    textureLoader.replace(texture, data)
                    eventSystem?.publish(AssetEvent.Reloaded(key))
                }
            }
        }
    }

    /**
     * Reloads [file] when it is a loaded model, so new import settings (AST-46: scale, up axis) apply to every user of
     * the same model object: decoded on a worker with async loading attached, else right away. False when it is not loaded.
     */
    fun reimportModel(file: File): Boolean {
        val key = file.absolutePath
        val model = models[key] ?: return false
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

    /** Non-blocking texture request; the ticket yields the default texture until ready. Release when done. */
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

    /** Non-blocking model request: the file import runs on a worker, VAO/texture creation on the main thread. */
    fun requestModel(requested: String): AssetTicket<`3dModel`> {
        val path = paths.localPath(requested)
        val absolutePath = File(path).absolutePath
        val placeholder = runCatching { loadModel(Assets.Models.CUBE) }.getOrNull()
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
     * AST-47: decodes on the calling (worker) thread every texture, model and animation in [refs] that is not cached
     * yet, so opening the scene on the main thread only uploads. References resolve with [resolver] (pass the paths
     * of a project that is not open yet). Animations are cached directly (no GPU data); textures and models wait for
     * [getTexture]/[loadModel] (or [uploadPrefetched]) on the main thread. A failed decode is kept and reported there,
     * not retried. [onProgress] gets (done, total). Returns how many assets were decoded.
     */
    fun prefetch(
        refs: SceneAssetRefs,
        resolver: AssetPaths = paths,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int {
        fun keyed(refs: Set<String>) = refs.map { resolver.localPath(it) }.associateBy { File(it).absolutePath }
        val textureJobs = keyed(refs.textures).filterKeys { textures[it] == null && !prefetchedTextures.containsKey(it) }
        val modelJobs = keyed(refs.models).filterKeys { models[it] == null && !prefetchedModels.containsKey(it) }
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
                runCatching { codec.decodeAnimation(path) }
                    .onSuccess { if (animations[key] == null) animations[key] = it }
                    .onFailure { failedAnimations[key] = it }
            }
            step()
        }
        return total
    }

    /** Decoded textures and models waiting for the main thread (failed decodes not counted). */
    val prefetchedCount: Int
        get() = prefetchedTextures.values.count { it.isSuccess } + prefetchedModels.values.count { it.isSuccess }

    /**
     * Main thread: uploads up to [maxItems] prefetched assets into the caches, for per-frame batches behind a loading
     * screen. Failed decodes stay for [getTexture]/[loadModel] to report. Returns how many are left.
     */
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

    /** Frees every prefetched asset not uploaded yet (the scene did not open, or the project closed). */
    fun discardPrefetched() {
        prefetchedTextures.keys.toList().forEach { key -> prefetchedTextures.remove(key)?.onSuccess(codec::discardTexture) }
        prefetchedModels.keys.toList().forEach { key -> prefetchedModels.remove(key)?.onSuccess(codec::discardModel) }
        failedAnimations.clear()
    }

    /** The prefetched texture for [key], uploaded, or null when none was prefetched; throws a failed decode. */
    private fun takePrefetchedTexture(key: String): Texture? =
        prefetchedTextures.remove(key)?.getOrThrow()?.let(codec::uploadTexture)

    private fun takePrefetchedModel(key: String): `3dModel`? =
        prefetchedModels.remove(key)?.getOrThrow()?.let { codec.buildModel(it, key) }

    private fun decodeTextureNow(path: String): Texture = codec.uploadTexture(codec.decodeTexture(path))

    private fun decodeModelNow(key: String): `3dModel` = codec.buildModel(codec.decodeModel(key), key)

    fun initAssetsResolver(assetsAtlas: Atlas, binData: ByteArray, headerOffset: Int) = initAssetsResolver(assetsAtlas, ByteArrayPackSource(binData), headerOffset)

    /** [source] gives random access to the pack (AST-40), so only the entries that are used get read. */
    fun initAssetsResolver(assetsAtlas: Atlas, source: PackSource, headerOffset: Int) {
        assetsResolver.initialize(assetsAtlas, source, headerOffset)
        paths.pack = assetsResolver
    }

    inline fun <reified T> resolve(path: String): T? {
        return assetsResolver.resolve<T>(path)
    }

    /** The packed model at [path]: its cooked `.skmodel` (AST-72, no Assimp) when the pack has one, else the source file. */
    fun resolveModel(path: String): `3dModel`? {
        models[path]?.let { return it }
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

    private fun resolveCooked(path: String): CookedModel? =
        packedBytes(CookedModelFormat.cookedPath(path))?.let { CookedModelFormat.decode(it, path) }

    /** The packed entry at [path], or null without logging (an optional companion). */
    private fun packedBytes(path: String): ByteArray? =
        assetsResolver.takeIf { it.initialized }?.find(path)?.let(assetsResolver::read)

    /** A packed model's import settings, from its packed `.meta` (the cooked data already has them applied). */
    private fun packedModelSettings(path: String): ModelImportSettings =
        packedBytes(PackedImportSettings.sidecarPath(path))
            ?.let { AssetMeta.decode(it.toString(Charsets.UTF_8)) }
            ?.let { ModelImportSettings.from(it.settings) } ?: ModelImportSettings()

    fun resolveTexture(path: String): Texture? {
        textures[path]?.let { return it }
        // AST-73: a pack with only the cooked `.ktx2` (ASTC, else ETC2, AST-76) of an image (the desktop decodes it; a
        // packed image wins).
        val cooked = if (assetsResolver.takeIf { it.initialized }?.find(path) == null) TextureCooker.cookedPaths(path).firstNotNullOfOrNull(::packedBytes) else null
        val data = cooked?.let { NativeMemory.alloc(it.size).put(it).flip() } ?: assetsResolver.resolveData(path) ?: return null
        val texture = textureLoader.loadFromBuffer(data)
        textures[path] = texture
        return texture
    }

    fun resolveAnimation(path: String): Animation? {
        animations[path]?.let { return it }
        resolveCooked(path)?.clips?.firstOrNull()?.let { clip -> animations[path] = clip; return clip }
        val data = assetsResolver.resolveData(path) ?: return null
        val animation = animationLoader.loadAnimations(data, path)
        animations[path] = animation[0]
        return animation[0]
    }

    fun getTexture(requested: String): Texture {
        val path = paths.localPath(requested)
        val absolutePath = File(path).absolutePath
        textures[absolutePath]?.let { return it }

        val texture = try {
            takePrefetchedTexture(absolutePath) ?: decodeTextureNow(path)
        } catch (e: Exception) {
            logger.log("Failed to load texture : $path. Error: ${e.message}. Loading default texture.", LogLevel.ERROR)
            getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE)
        }
        textures[absolutePath] = texture
        return texture
    }

    fun getBundledTexture(path: String): Texture {
        textures[path]?.let { return it }
        val result = AssetsManager::class.java.getResourceAsStream(path)?.readAllBytes()
            ?: throw (MissingResourceException("Missing $path resource", "Texture", path))
        val data = NativeMemory.alloc(result.size)
        data.put(result)
        data.flip()

        val texture = textureLoader.loadFromBuffer(data)
        textures[path] = texture
        return texture
    }

    // Result-returning variants: no silent fallback to default assets.
    fun loadTextureResult(path: String): AssetResult<Texture> = AssetResult.attempt(path) {
        @Suppress("NAME_SHADOWING") val path = paths.localPath(path)
        val key = File(path).absolutePath
        textures[key] ?: (takePrefetchedTexture(key) ?: decodeTextureNow(path)).also { textures[key] = it }
    }

    fun loadModelResult(path: String): AssetResult<`3dModel`> = AssetResult.attempt(path) {
        @Suppress("NAME_SHADOWING") val path = paths.localPath(path)
        val key = File(path).absolutePath
        models[key] ?: (takePrefetchedModel(key) ?: decodeModelNow(key)).also { models[key] = it }
    }

    fun loadSoundResult(path: String): AssetResult<SoundBuffer> = AssetResult.attempt(path) {
        @Suppress("NAME_SHADOWING") val path = paths.localPath(path)
        val key = File(path).absolutePath
        sounds[key] ?: soundLoader.load(path).also { sounds[key] = it }
    }

    fun loadShaderResult(path: String): AssetResult<Shader> = AssetResult.attempt(path) { shaders.get(path) }

    // Unloading frees the native resources (GL textures/VAOs/programs, AL buffers).
    fun unloadTexture(path: String): Boolean = textures.unload(File(path).absolutePath) || textures.unload(path)
    fun unloadModel(path: String): Boolean = models.unload(File(path).absolutePath) || models.unload(path)
    fun unloadSound(path: String): Boolean = sounds.unload(File(path).absolutePath) || sounds.unload(path)
    fun unloadShader(path: String): Boolean = shaders.unload(path)
    fun unloadAnimation(path: String): Boolean = animations.unload(File(path).absolutePath) || animations.unload(path)

    /** Frees everything this manager owns. Call on shutdown or full project unload, on the GL/AL thread. */
    fun unloadAll() {
        discardPrefetched()
        textures.clear(); models.clear(); sounds.clear(); animations.clear()
        shaders.disposeAll()
    }

    fun hasTexture(path: String): Boolean {
        return textures[path] != null
    }

    /**
     * The permutation of shader [path] compiled with [features], compiled on first use. [path] is an engine shader
     * (`engine:Shaders/x.glsl`, or the legacy `/shaders/x.glsl`) or a project shader path (AST-26 §5.3).
     */
    fun getShaderVariant(path: String, features: Collection<ShaderFeature>): Shader =
        shaders.get(path, features.mapTo(sortedSetOf()) { it.name })

    /**
     * Checks the files the loaded shaders were built from and recompiles, in place, the programs whose sources
     * changed (AST-26 §5.5). Call once per frame on the GL thread; it does its file checks at most every 500 ms. An
     * exported game reads its shaders from the pack and does not watch.
     */
    fun pollShaderChanges() {
        if (paths.pack?.initialized == true) return
        if (watchedShaderVersion != shaders.dependencyVersion || watchedFailedVersion != failedVersion) {
            val ids = shaders.dependencies() + failedMaterialShaders.values.flatten()
            shaderReloader.retain(ids)
            shaderReloader.watch(ids)
            watchedShaderVersion = shaders.dependencyVersion
            watchedFailedVersion = failedVersion
        }
        shaderReloader.poll()
    }

    /** Re-resolves and recompiles every loaded shader in place (a project was opened: its overrides changed). */
    fun reloadShaders() {
        paths.engineDefaults.invalidate()
        shaders.reloadAll()
    }

    /**
     * The shader [path] (see [getShaderVariant]). A broken engine shader override falls back to the engine's version
     * of the same shader, with an error in the log; a missing or broken project shader throws.
     */
    fun getShader(path: String): Shader = shaders.get(path)

    /**
     * The program of a material's custom shader [reference] (AST-26 §5.6), or null when it can't be used: the colour
     * pass then draws with the schema's shader. Failures are logged once and retried when the shader's files change.
     * The first successful load warns about schema uniforms the shader does not declare.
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

    /** True when engine shader [path] runs the engine's version because its project override failed or is stale. */
    fun shaderUsesEngineFallback(path: String): Boolean = shaders.usesFallback(path)

    /** `.meta` files in the project's `Assets/Shaders`: a new one may be a new override (no registry events yet). */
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

        return try {
            val sound = soundLoader.load(path)
            sounds[absolutePath] = sound
            sound
        } catch (e: Exception) {
            logger.log("Failed to load sound: $path. Error: ${e.message}", LogLevel.ERROR)
            throw e // Sounds might not have a good default fallback yet
        }
    }

    fun hasSound(path: String): Boolean {
        return sounds[path] != null
    }

    fun loadModel(modelData: ByteArray, filePath: String): `3dModel` {
        return try {
            val model = assimpLoader.loadModel(modelData, filePath)
            models[model.path] = model
            model
        } catch (e: Exception) {
            logger.log("Failed to load model from byte data. Error: ${e.message}", LogLevel.ERROR)
            loadModel(EngineDefaults.Models.CUBE)
        }
    }

    fun loadModel(requested: String): `3dModel` {
        val path = paths.localPath(requested)
        val file = File(path)
        val absolutePath = file.absolutePath

        models[absolutePath]?.let { return it }
        
        return try {
            val model = takePrefetchedModel(absolutePath) ?: decodeModelNow(absolutePath)
            models[absolutePath] = model
            model
        } catch (e: Exception) {
            logger.log("Failed to load model: $path. Error: ${e.message}", LogLevel.ERROR)
            // Compare resolved files: `requested` may be the engine: reference, the legacy path or a project copy.
            val cubeFile = File(paths.localPath(EngineDefaults.Models.CUBE)).absolutePath
            if (absolutePath == cubeFile || requested == EngineDefaults.Models.CUBE || requested == Assets.Models.CUBE) {
                throw RuntimeException("Critical Error: Default CUBE model not found!", e)
            }
            logger.log("Loading default CUBE model instead of $path", LogLevel.ERROR)
            loadModel(EngineDefaults.Models.CUBE)
        }
    }

    fun getModel(path: String): `3dModel`? {
        return models[File(paths.localPath(path)).absolutePath]
    }

    fun loadAnimationSync(requested: String): Animation {
        val path = paths.localPath(requested)
        val file = File(path)
        val absolutePath = file.absolutePath

        animations[absolutePath]?.let { return it }
        return try {
            failedAnimations.remove(absolutePath)?.let { throw it }
            val loadedAnimation = codec.decodeAnimation(path)
            animations[absolutePath] = loadedAnimation
            loadedAnimation
        } catch (e: Exception) {
            logger.log("Failed to load animations from: $path. Error: ${e.message}", LogLevel.ERROR)
            throw e
        }
    }

    fun getAnimation(filePath: String): Animation? {
        val absolutePath = File(paths.localPath(filePath)).absolutePath
        return animations[absolutePath]
    }

    fun hasAnimation(filePath: String): Boolean {
        return animations[filePath] != null
    }

    fun getTextures(): List<Texture> = textures.values.toList()
    fun getAnimations(): List<Animation> = animations.values.toList()
    fun get3dModels(): List<`3dModel`> = models.values.toList()
    fun getShaders(): List<Shader> = shaders.programs()
}
