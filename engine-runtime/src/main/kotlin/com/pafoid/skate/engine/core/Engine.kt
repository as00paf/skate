package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.animation.FrustumVisibility
import com.pafoid.skate.engine.animation.cutscene.CutsceneActions
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.AreaEffectSystem
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraControlSystem
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationSystem
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.ecs.systems.CutsceneSystem
import com.pafoid.skate.engine.ecs.systems.DayNightCycleSystem
import com.pafoid.skate.engine.ecs.systems.DeathSystem
import com.pafoid.skate.engine.ecs.systems.DestructionDustSystem
import com.pafoid.skate.engine.ecs.systems.DirectionalLightSystem
import com.pafoid.skate.engine.ecs.systems.EnvironmentClockSystem
import com.pafoid.skate.engine.ecs.systems.EnvironmentSystem
import com.pafoid.skate.engine.ecs.systems.FlickRestoreSystem
import com.pafoid.skate.engine.ecs.systems.FlickSystem
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.IkSetupSystem
import com.pafoid.skate.engine.ecs.systems.InputContextSystem
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.ecs.systems.NavAgentSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.RagdollSystem
import com.pafoid.skate.engine.ecs.systems.ReaderFlyInputSource
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SceneCheckSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SwimSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TakeControlSystem
import com.pafoid.skate.engine.ecs.systems.TerrainScatterEntitySystem
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.ecs.systems.TrailStampSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.TraversalSystem
import com.pafoid.skate.engine.ecs.systems.WeaponPickupSystem
import com.pafoid.skate.engine.ecs.systems.WeaponPlacementSystem
import com.pafoid.skate.engine.ecs.systems.WeaponPoseSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.ecs.systems.compileThread
import com.pafoid.skate.engine.ecs.systems.storedChunks
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.DebugDrawSettings
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.camera.StaticCeilings
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.gameplay.combat.ExplosionEffectsSystem
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestState
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillsSystem
import com.pafoid.skate.engine.gameplay.stats.StatsSaves
import com.pafoid.skate.engine.gameplay.weapons.ImpactEffectsSystem
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.Weapons
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputBackends
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.net.LoopbackPredictionSystem
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformServices
import com.pafoid.skate.engine.render.RenderResourcesFactory
import com.pafoid.skate.engine.render.cloth.ClothSheetSystem
import com.pafoid.skate.engine.render.renderer.Renderer
import com.pafoid.skate.engine.render.renderer.SkinningUbo
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.terrain.TerrainStatsOverlaySystem
import com.pafoid.skate.engine.render.text.WorldTextSystem
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.UiFonts
import com.pafoid.skate.engine.scripting.api.NoScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.SceneScriptSpawner
import com.pafoid.skate.engine.scripting.runtime.ScriptControlServices
import com.pafoid.skate.engine.scripting.runtime.ScriptFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.scripting.runtime.ScriptPauseControl
import com.pafoid.skate.engine.scripting.runtime.ScriptSaveData
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSkillServices
import com.pafoid.skate.engine.ui.AchievementToastSystem
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.ContainerScreenSystem
import com.pafoid.skate.engine.ui.CurrencyUiSystem
import com.pafoid.skate.engine.ui.GameLocale
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.InventoryScreenSystem
import com.pafoid.skate.engine.ui.PauseMenuActions
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.PauseRequested
import com.pafoid.skate.engine.ui.PauseSource
import com.pafoid.skate.engine.ui.PlayerSettings
import com.pafoid.skate.engine.ui.QuestUiSystem
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import com.pafoid.skate.engine.ui.ScreenOverlaySystem
import com.pafoid.skate.engine.ui.SpawnLoadingSystem
import com.pafoid.skate.engine.ui.UI_KEY_BACKSPACE
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiDisplay
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiMapSystem
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.WeaponUiSystem
import com.pafoid.skate.engine.ui.readFontImportSettings
import com.pafoid.skate.engine.ui.replay.EngineReplayPasses
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import com.pafoid.skate.engine.ui.replay.ReplayScreenSources
import com.pafoid.skate.engine.ui.replay.ReplayScreenSystem
import com.pafoid.skate.engine.ui.replay.ReplayVideoExport
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/**
 * [referenceOnlyAssets]: a headless session (CLI, MCP) whose assets stay path references and never reach GL.
 * [audioDevice]: what the game's sound plays on; an offline render gives a loopback device.
 */
class Engine(referenceOnlyAssets: Boolean = false, audioDevice: AudioDevice = AudioDevices.default) {
    init { BuiltInFeatures.register() }

    private val nativeLibraryLoader = NativeLibraryLoader()

    val serializer = Serializer()
    val logger = LoggerService()
    val jobSystem = JobSystem(logger = logger)
    val eventSystem = EventSystem(logger)

    val assetsManager = AssetsManager(serializer, logger, referenceOnly = referenceOnlyAssets)
    /** Editor/tool text. Runtime UI never reads it: see [gameStrings]. */
    val stringManager = StringManager(logger)

    /** Runtime UI text (pause menu, HUD, game widgets) with the game's own locale, never the editor's. */
    val gameStrings = StringManager(logger, logSource = "game")
    val gameLocale = GameLocale(gameStrings)

    val gameOptions = GameOptions().also(EngineWiring::registerFrameRate)

    /** What the pause menu and the scripts' `ctx.game` read and change. */
    val playerSettings = PlayerSettings(
        gameOptions,
        store = { gameLocale.store },
        volume = { systemManager.getSystem<AudioSystem>()?.masterVolume },
        setVolume = { v -> systemManager.getSystem<AudioSystem>()?.masterVolume = v },
    )
    init { assetsManager.attachAsyncLoading(jobSystem, eventSystem) }
    /** Kept to clear in [destroy]: they capture this engine, and the statics outlive it. */
    private val characterReader: (String) -> String? = { assetsManager.readText(it) }
    private val violationHandler: (String) -> Unit = { logger.log(it, LogLevel.ERROR) }
    init { CharacterConfigs.reader = characterReader }
    val audioEngine = AudioEngine(logger, audioDevice)
    private val inputBackend = InputBackends.create()
    val inputProvider = InputProvider(logger, inputBackend)
    val cameraManager = CameraManager(eventSystem)

    /** The active camera's world position, written each fixed step for LoopbackPredictionSystem (no allocation). */
    private val cameraEye = org.joml.Vector3f()
    val systemManager = SystemManager()
    val sceneManager = SceneManager(assetsManager, eventSystem, serializer, systemManager, logger).also { manager ->
        manager.mainThreadPoster = { block -> jobSystem.runOnMain { block() } }
    }
    val gameObjectManager = GameObjectManager()

    val items = ItemDatabase()

    val random get() = systemManager.random
    val prefabsGenerator = PrefabsGenerator(this)

    val engineState = AtomicReference(EngineState.BOOTING)

    /** Starting Play (editor Play, `scene.run`, the exported game) empties the scripts' `ctx.saves.data`. */
    @Volatile
    var runtimePlaying = false
        set(value) {
            if (value && !field) scriptSaveData.clear()
            field = value
        }

    /** The scene stays in Play while simulation, animation and audio are frozen. Stopping Play clears it. */
    val paused: Boolean get() = systemManager.paused

    private var pausedByPlayer = false

    /** The loading screen, not the player, a menu or a script, holds the game (see [SpawnLoadingSystem]). */
    val isHeldForLoading: Boolean get() = paused && !pausedByPlayer

    /** An online game never pauses, so a menu on one computer does not stop the others: true is then ignored. */
    fun setPaused(value: Boolean) {
        pausedByPlayer = value
        systemManager.paused = value && runtimePlaying && !playsOnline()
    }

    private fun playsOnline(): Boolean = netSession()?.isActive == true

    /** A game that goes online while it is paused resumes. */
    private fun resumeOnlineGame() {
        if (pausedByPlayer && playsOnline()) setPaused(false)
    }

    /**
     * The loading screen holds an online game too: there is no ground to play on yet. A game the player paused
     * meanwhile stays paused when the screen goes.
     */
    private fun holdWhileLoading(value: Boolean, isMenuOpen: Boolean) {
        if (value && !paused) pausedByPlayer = false
        val staysPaused = !value && !playsOnline() && (isMenuOpen || pausedByPlayer)
        if (!staysPaused) systemManager.paused = value && runtimePlaying
    }

    val pauseActions = PauseMenuActions().apply {
        useSaves { gameSaves }
    }

    /**
     * Scripts hear [PauseRequested] even when the scene has no pause menu; then the scene's menu opens, if any. While a
     * script waits for a press to bind, the device's Back only cancels that.
     */
    fun requestPause(source: PauseSource) {
        if (!runtimePlaying) return
        val listener = systemManager.getSystem<InputSystem>()?.bindingListener
        if (source == PauseSource.BACK && listener?.isListening == true) return listener.cancel()
        eventSystem.publish(PauseRequested(source))
        systemManager.getSystem<PauseMenuSystem>()?.openOnPause()
    }

    /** The open project's replay settings, normalized. */
    var replayOptions = ReplayOptions()

    /** Exports replays to videos; a host that has a videos folder sets its [ReplayVideoExport.store]. */
    val replayVideo = ReplayVideoExport(
        EngineReplayPasses(this),
        isWatched = { runtimePlaying && sceneManager.currentScene?.replay === it },
        log = { message, cause -> logger.logError(message, cause, source = "replay") },
    )

    /** Work queued during the frame's system update, run once the frame is done (see [PauseMenuSystem]). */
    private val afterFrame = ArrayDeque<() -> Unit>()

    private val destroyActions = ArrayList<() -> Unit>()

    /** Runs [action] once in [destroy], to undo a registration in a static that would keep this engine alive. */
    fun onDestroy(action: () -> Unit) {
        destroyActions += action
    }

    /** Set by the editor: UI is being edited, so modal canvases only react while the scene runs. */
    @Volatile
    var uiAuthoring = false

    /** Safe area and DPI scale of the display; the host writes them, the UI layout reads them each frame. */
    val uiDisplay = UiDisplay()
    val screens: MutableList<Screen> = CopyOnWriteArrayList()
    lateinit var renderer: Renderer

    lateinit var device: RhiDevice
        private set

    fun start(glfwWindow: Long, device: RhiDevice) {
        this.device = device
        MainThread.bind()
        MainThread.violationHandler = violationHandler
        initCallbacks(glfwWindow)

        val resources = RenderResourcesFactory(this@Engine).create(1920, 1080)
        renderer = Renderer(resources, cameraManager)

        engineState.set(EngineState.LOADING)

        nativeLibraryLoader.loadNativeLibrary()
        audioEngine.init()

        engineState.set(EngineState.RUNNING)
        initializeSystems()
        followRuntimePlaying()
        logger.log("Engine initialization complete.")
    }

    /** True after [startHeadless]: no window, renderer or audio device. */
    var headless = false
        private set

    /**
     * Starts the engine with no window, GL or audio device, for a headless tool playing a scene (`scene.run`): every
     * simulation system of [start] (physics, gameplay, animation, AI, scripts, UI logic) but no renderer, no audio and
     * no render systems. Scripts compile on the thread that updates the engine, so the first frame already runs them.
     */
    fun startHeadless() {
        headless = true
        engineState.set(EngineState.LOADING)
        nativeLibraryLoader.loadNativeLibrary()
        engineState.set(EngineState.RUNNING)
        initializeSystems()
        followRuntimePlaying()
    }

    private fun followRuntimePlaying() {
        eventSystem.subscribe<EngineAction.SetRuntimePlaying> { event ->
            runtimePlaying = event.playing
            if (!event.playing) systemManager.paused = false
        }
    }

    private fun initCallbacks(glfwWindow: Long) {
        inputBackend.bindWindow(glfwWindow)
        inputProvider.attach()
    }

    val inputSchemes = InputSchemeTracker()

    internal fun createInputSystem(): InputSystem = InputSystem(
        inputProvider,
        eventSystem,
        readText = assetsManager::readText,
        warn = { logger.log(it, LogLevel.WARN) },
        schemes = inputSchemes,
        activeCamera = { cameraManager.camera },
    ).also { input ->
        input.isGameLoading = { isHeldForLoading }
        input.playerBindingStore = { gameLocale.store }
        gameLocale.onStoreChanged { input.playerBindings.storeChanged() }
    }

    internal fun createAudioSystem(physicsSystem: PhysicsSystem): AudioSystem =
        AudioSystem(audioEngine, logger, assetsManager, cameraManager, assetsManager.paths::localPath, eventSystem)
            .also {
                it.surfaceQueries = physicsSystem.surfaceQueries
                it.weapons = weapons
            }

    /**
     * This engine's online session for the scripts (`ctx.net`), read at each call: the run's global session
     * ([Platform.session]) by default. A tool running several engines in one process (`scene.run --clients`) gives each
     * its own.
     */
    @Volatile
    var netSession: () -> NetSession? = { Platform.session }

    /** Shared by scripts (`ctx.saves`) and the pause menu; null while no project is open. */
    @Volatile
    var gameSaves: GameSaves? = null
        private set

    /** Reopening the same game keeps the instance, so its registered participants stay. */
    fun openGameSaves(gameName: String, directory: File = defaultSaveDirectory(gameName)): GameSaves {
        gameSaves?.takeIf { it.store.directory == directory }?.let { return it }
        closeGameSaves()
        val onSaveFailed = { slot: String, e: Throwable ->
            logger.logError("Could not save '$slot' in ${directory.path}", e, source = "game")
        }
        return GameSaves(SaveGameStore(directory), onSaveFailed).also { saves ->
            saveParticipants.forEach(saves::register)
            gameSaves = saves
        }
    }

    fun closeGameSaves() {
        gameSaves?.let { saves -> saveParticipants.forEach(saves::unregister) }
        gameSaves = null
    }

    /** The host that loads a scene sets its `scenePath`, so the scene's density masks load. */
    lateinit var foliageSystem: FoliageSystem
        private set

    private val saveParticipants = CopyOnWriteArrayList<SaveParticipant>()

    fun addSaveParticipant(participant: SaveParticipant) {
        if (saveParticipants.addIfAbsent(participant)) gameSaves?.register(participant)
    }

    /** The game's achievements; a game host gives it an [AchievementSet]. Progress is kept in every save slot. */
    val achievements = AchievementService(
        publish = { eventSystem.publish(it) },
        warn = { logger.log(it, LogLevel.WARN) },
    ).also { addSaveParticipant(it) }

    /** Base values and timed modifiers of the active scene's `StatsComponent`s, kept in every save slot. */
    val statsSaves = StatsSaves({ sceneManager.currentScene }) { logger.log(it, LogLevel.WARN) }
        .also { addSaveParticipant(it) }

    /** The game's quests; a game host gives it a [QuestSet]. State and progress are kept in every save slot. */
    val quests = QuestService(
        publish = { eventSystem.publish(it) },
        warn = { logger.log(it, LogLevel.WARN) },
    )

    /**
     * The game's skills; a game host gives it a `SkillSet`. Every profile's progress is kept in every save slot. It
     * loads before [quests]: a quest that completes while loading pays into the progress already loaded.
     */
    val skills = SkillService(
        publish = { eventSystem.publish(it) },
        warn = { logger.log(it, LogLevel.WARN) },
        questCompleted = { quests.state(it) == QuestState.COMPLETED },
    ).also {
        addSaveParticipant(it)
        addSaveParticipant(quests)
    }

    /** The game's currencies; a game host gives it a `CurrencySet`. Balances are kept in every save slot. */
    val currency = CurrencyService(
        publish = { eventSystem.publish(it) },
        warn = { logger.log(it, LogLevel.WARN) },
    ).also { addSaveParticipant(it) }

    /** The game's weapons; a game host gives it a `WeaponSet`. */
    val weapons = WeaponLibrary { logger.log(it, LogLevel.WARN) }

    /** The game's shops; a game host gives it a `ShopSet`. Remaining stock is kept in every save slot. */
    val shops = ShopService(
        currency,
        publish = { eventSystem.publish(it) },
        warn = { logger.log(it, LogLevel.WARN) },
    ).also { addSaveParticipant(it) }

    /** The scripts' `ctx.saves.data`, kept in every save slot. */
    val scriptSaveData = ScriptSaveData { logger.log(it, LogLevel.WARN) }.also { addSaveParticipant(it) }

    internal fun scriptServices(inputSystem: InputSystem, physicsSystem: PhysicsSystem, navigationSystem: NavigationSystem): ScriptServices {
        val teleport: (GameObject) -> Unit = physicsSystem::teleport
        val physics = SceneScriptPhysics(physicsSystem.queries, ScriptFacadeEnv(teleport)) { physicsSystem.gravity }
        val input = ReaderScriptInput(inputSystem.reader, inputSystem.players)
        val navigation = SceneScriptNavigation(navigationSystem::navigationAt)
        return scriptServices(input, physics, teleport, inputSystem, navigation)
    }

    internal fun scriptServices(
        input: ScriptInput,
        physics: ScriptPhysics,
        teleport: (GameObject) -> Unit = {},
        inputSystem: InputSystem? = null,
        navigation: ScriptNavigation = NoScriptNavigation,
    ): ScriptServices = ScriptServices(
        input = input,
        physics = physics,
        random = random,
        inputContexts = inputSystem?.contexts,
        saves = { gameSaves },
        teleport = teleport,
        projectContext = { id -> inputSystem?.projectActions?.context(id) },
        navigation = navigation,
        restart = { afterFrame.addLast { pauseActions.restart() } },
        game = ScriptGameControls(
            player = playerSettings,
            language = { gameStrings.locale },
            setLanguage = gameLocale::set,
            quit = { afterFrame.addLast { pauseActions.quit() } },
            pause = ScriptPauseControl({ paused }, ::setPaused),
        ),
        saveData = scriptSaveData,
        controls = inputSystem?.let { input ->
            ScriptControlServices(input.actionMap, input.playerBindings, input.bindingListener) { key ->
                if (gameStrings.hasString(key)) gameStrings.getString(key) else null
            }
        },
        achievements = achievements,
        quests = quests,
        currency = currency,
        shops = shops,
        items = items,
        weapons = weapons,
        skills = ScriptSkillServices(skills) { systemManager.getSystem<SkillsSystem>() },
        publish = eventSystem::publish,
        spawner = scriptSpawner,
        net = { netSession() },
        replay = { systemManager.getSystem<ReplayRequestSystem>() },
    )

    /** Project prefabs by asset path (read from the pack in an exported game), engine prefabs by id. */
    val scriptSpawner: SceneScriptSpawner by lazy {
        SceneScriptSpawner(
            PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
                logger.logError("Prefab '$ref' could not be loaded", e)
            },
            enginePrefab = { type -> PrefabsGenerator(this).spawn(type) },
            resolveAssets = { go -> sceneManager.resolveReferences(go) },
        )
    }

    /**
     * A run's online session (`ctx.net`) over [platform]: the host's scene loads go through the scripts' scene loading,
     * replicated prefabs spawn like `ctx.scene.spawn` into the current scene, and the local player's input is the
     * input system's. Join codes go through the project's online service when its Online settings configure one
     * (`OnlineJoinCodes`), so `visibility = "code"` works without Steam. Pass it to `PlatformRuntime(net = ...)`, which
     * steps it while the run lasts.
     */
    fun newNetSession(platform: PlatformServices): NetSession = onlineSession(this, platform)

    private fun initializeSystems() {
        val debugRenderer = if (headless) null else renderer.renderResources.renderers.debug
        val physicsSystem = PhysicsSystem(debugRenderer, eventSystem)
        val inputSystem = createInputSystem()
        CharacterActions.register(inputSystem.actionMap)
        EngineWiring.registerInteraction()
        ActionPresets.applyTo(inputSystem.actionMap)
        val destructionDust = DestructionDustSystem(eventSystem)
        val respawnSystem = EngineWiring.connectWater(RespawnSystem(), eventSystem)
        val inputSampleSystem = InputSampleSystem(
            inputSystem.reader,
            contexts = inputSystem.contexts,
            actionMap = inputSystem.actionMap,
            projectContext = inputSystem.projectActions::context,
            playerReader = inputSystem.players::readerOrNull,
        )
        val navigationSystem = NavigationSystem(assetPaths = { assetsManager.paths }) { physicsSystem.queries }
        val combatSystem = EngineWiring.combat(eventSystem, physicsSystem)
        Weapons.register()
        val projectilePrefabs = PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
            logger.logError("Projectile prefab '$ref' could not be loaded", e)
        }
        val impactSurface = EngineWiring.impactSurface(physicsSystem)
        val weaponSystem = WeaponSystem(
            eventSystem, { physicsSystem.queries }, weapons, combatSystem, impactSurface,
        ) {
            projectilePrefabs.instantiate(it)
        }
            .also(::addSaveParticipant)
        val debugLines = DebugDrawSettings.sink(DebugLines { from, to, color -> debugRenderer?.addLine3D(from, to, color) })
        val debrisSystem = EngineWiring.debris { out -> cameraManager.transform.worldMatrix.getTranslation(out) }
        val destructionSystem = EngineWiring.destruction(
            eventSystem, physicsSystem,
            prefabs = PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
                logger.logError("Broken prefab '$ref' could not be loaded", e)
            }::instantiate,
            warn = { logger.log(it, LogLevel.WARN) },
            debris = debrisSystem,
            models = assetsManager::resolveModel,
        ).also(::addSaveParticipant)
        val animationVisibility = FrustumVisibility { cameraManager.camera.projection to cameraManager.camera.view }
        val clothGravity = org.joml.Vector3f()
        val engineSystems = listOfNotNull(
            gameObjectManager,
            TransformSystem(),
            SceneCheckSystem { logger.log(it, LogLevel.WARN) },
            cameraManager,
            inputSystem,
            inputSampleSystem,
            InputContextSystem(inputSystem.contexts, inputSystem.projectActions::context),
            if (headless) null else createAudioSystem(physicsSystem),
            EnvironmentSystem(),
            EnvironmentClockSystem(),
            TerrainSystem({ logger.log(it, LoggerService.LogLevel.ERROR) }),
            FoliageSystem(physicsQueries = { physicsSystem.queries }, assetPaths = { assetsManager.paths }).also { foliageSystem = it },
            TerrainStreamingSystem(
                cameraPosition = { cameraManager.transform.worldMatrix.getTranslation(org.joml.Vector3f()) },
                source = ::storedChunks,
                report = { logger.log(it, LoggerService.LogLevel.WARN) },
            ),
            TerrainScatterEntitySystem(
                PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
                    logger.logError("Scatter prefab '$ref' could not be loaded", e)
                },
                cameraPosition = { cameraManager.transform.worldMatrix.getTranslation(org.joml.Vector3f()) },
            ),
            physicsSystem,
            destructionSystem,
            debrisSystem,
            combatSystem,
            weaponSystem,
            ProjectileSystem(eventSystem, impactSurface, projectilePrefabs::instantiate) { physicsSystem.queries },
            AreaEffectSystem(eventSystem) { physicsSystem.queries },
            EngineWiring.flashes(eventSystem, physicsSystem, cameraManager) { systemManager.getSystem() },
            WeaponPickupSystem(eventSystem, weapons, items),
            navigationSystem,
            AiSystem(eventSystem, navigationSystem, combatSystem, { physicsSystem.queries }, { assetsManager.paths }, debugLines),
            GroundProbeSystem(physicsSystem.groundQueries),
            TrailStampSystem(physicsSystem.queries, physicsSystem.surfaceQueries, eventSystem),
            PhysicsFrameSystem(physicsSystem),
            DayNightCycleSystem(),
            DirectionalLightSystem(cameraManager),
            respawnSystem,
            TraversalSystem(cameraManager, inputSampleSystem, physicsSystem.queries, debugLines),
            SwimSystem(cameraManager, inputSampleSystem, { physicsSystem.waterQueries }, events = eventSystem,
                outOfBreath = { respawnSystem.forceBail(it) },
                splash = { point -> destructionDust.burst(point, SwimSystem.splashPreset()) }),
            NavAgentSystem(navigationSystem, debugLines) { out ->
                cameraManager.transform.worldMatrix.getTranslation(out)
            },
            LocomotionSystem(cameraManager, inputSampleSystem, eventSystem),
            CharacterAnimationSystem(),
            WeaponPoseSystem(eventSystem, weaponSystem::stateOf),
            WeaponPlacementSystem { cameraManager.camera },
            CharacterMotionSystem(),
            DeathSystem(eventSystem),
            MountSystem(eventSystem) { point -> destructionDust.burst(point, "dirt") },
            MountFollowSystem(),
            FlickRestoreSystem(),
            FlickSystem(),
            FollowCameraSystem(
                CameraProbe(physicsSystem::sphereCast),
                eventSystem,
                waterQueries = { physicsSystem.waterQueries },
                ceilings = StaticCeilings(physicsSystem.groundQueries),
            ),
            IkSetupSystem(),
            AnimationSystem(animationVisibility).also {
                it.eventSystem = eventSystem
                it.ikDebugSink = DebugDrawSettings.sink(IkDebugSink { from, to, color -> debugRenderer?.addLine3D(from, to, color) })
            },
            FootIkSystem(physicsSystem.groundQueries).also {
                it.debugSink = DebugDrawSettings.sink(IkDebugSink { from, to, color -> debugRenderer?.addLine3D(from, to, color) })
            },
            ClothSystem(animationVisibility, gravity = { physicsSystem.gravity(clothGravity) }),
            RagdollSystem(),
            destructionDust,
            ImpactEffectsSystem(eventSystem),
            ExplosionEffectsSystem(eventSystem, impactSurface, weapons::all, projectilePrefabs::instantiate) {
                physicsSystem.queries
            },
            ParticleSystem(),
        ) + EngineWiring.itemSystems(
            eventSystem, items,
            loadModel = assetsManager::loadModel,
            projectRoot = { assetsManager.paths.projectRoot },
            interactPressed = { inputSystem.reader.wasActionPressed(Interaction.ACTION) },
            packedItems = { ItemSets.packedItems(assetsManager.paths) },
            loadTexture = assetsManager::getTexture,
            clothing = EngineWiring.clothingMeshes(assetsManager.vaoLoader),
        ) + listOfNotNull(
            LoopbackPredictionSystem { cameraManager.transform.worldMatrix.getTranslation(cameraEye) },
            CameraControlSystem(ReaderFlyInputSource(inputSystem.reader)),
            CameraCycleSystem(inputSystem.reader, { cameraManager.camera }, eventSystem) { camera, transform ->
                eventSystem.publish(CameraAction.SetCamera(camera, transform))
            },
            CutsceneSystem(inputSystem.reader, eventSystem, { cameraManager.camera }) { camera, transform ->
                eventSystem.publish(CameraAction.SetCamera(camera, transform))
            },
            TakeControlSystem(inputSystem.reader, { cameraManager.camera }) { camera, transform ->
                eventSystem.publish(CameraAction.SetCamera(camera, transform))
            },
            ScriptingSystem(
                logger, eventSystem,
                scriptServices(inputSystem, physicsSystem, navigationSystem),
                sceneManager = sceneManager,
                projectRoot = { serializer.assetPaths.projectRoot },
                readBytes = serializer.assetPaths::readBytes,
                compileExecutor = if (headless) Executor(Runnable::run) else compileThread,
            ),
        ) + uiSystems(inputSystem)

        engineSystems.forEach {
            systemManager.addSystem(it)
        }
        BuiltInFeatures.install(this)
        systemManager.start()
    }

    /**
     * Editor Play and the exported game differ only in [pauseActions]. [defer] defaults to the end of the frame; tests
     * run the work at once.
     */
    fun createPauseMenu(defer: (() -> Unit) -> Unit = { afterFrame.addLast(it) }) = PauseMenuSystem(
        setFrozen = ::setPaused,
        actions = pauseActions,
        toggleLanguage = { gameLocale.toggle() },
        defer = defer,
        options = gameOptions,
        settings = { gameLocale.store },
        inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
    ).also { it.player = playerSettings }

    private val replaySources = ReplayScreenSources(
        recording = { systemManager.getSystem<SceneReplaySystem>() },
        cameras = { systemManager.getSystem<ReplayCameraSystem>() },
        inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
        scheme = { inputSchemes.active },
        options = { replayOptions },
    )

    private fun createReplayScreen(pauseMenu: PauseMenuSystem) =
        ReplayScreenSystem(pauseMenu, replayVideo, replaySources).also { pauseMenu.replay = it }

    private fun loadFont(path: String?): SdfFontData {
        if (path == null) return SdfFont.load(null, paths = assetsManager.paths)
        val file = File(assetsManager.paths.localPath(path))
        require(file.isFile) { "file not found" }
        return SdfFont.load(file, readFontImportSettings(file))
    }

    private fun bindDefaultActions(actions: ActionMap) {
        UiActions.bindDefaults(actions)
        CameraCycle.bindDefaults(actions)
        CutsceneActions.bindDefaults(actions)
        TakeControl.bindDefaults(actions)
    }

    private fun uiSystems(inputSystem: InputSystem): List<System> {
        val framebuffer = if (headless) null else renderer.frameBuffer
        val uiScreen = {
            framebuffer?.let { UiScreenSize(it.width, it.height, uiDisplay.safeArea) } ?: HEADLESS_SCREEN
        }
        val actionMap = (inputSystem.reader as? ActionInputReader)?.actions
        actionMap?.let(::bindDefaultActions)
        val pauseMenu = createPauseMenu()
        gameLocale.onStoreChanged { pauseMenu.settingsChanged() }
        val replayScreen = createReplayScreen(pauseMenu)
        return listOf(
            pauseMenu,
            replayScreen,
            ReplayRequestSystem(replayScreen, replayVideo, replaySources),
            InventoryScreenSystem(
                eventSystem, items,
                slotsOf = { owner -> systemManager.getSystem<InventorySystem>()?.slotsOf?.invoke(owner) },
                openPressed = { inputSystem.reader.wasActionPressed(InventoryScreen.ACTION) },
                setFrozen = ::setPaused,
                inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
                nameOf = { gameStrings.getString(it) },
            ).also { screen ->
                screen.defineAction = { actionMap?.let(InventoryScreen::bindDefaults) }
            },
            ContainerScreenSystem(
                eventSystem, items,
                inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
                nameOf = { gameStrings.getString(it) },
            ),
            SpawnLoadingSystem(
                playing = { runtimePlaying },
                setFrozen = { frozen -> holdWhileLoading(frozen, pauseMenu.freezesGame) },
                prefetch = { systemManager.getSystem<TerrainStreamingSystem>()?.prefetchFocuses() },
                loadScripts = { systemManager.getSystem<ScriptingSystem>()?.loadScripts() != false },
                report = { logger.log(it, LoggerService.LogLevel.WARN) },
            ),
            AchievementToastSystem(eventSystem, achievements),
            QuestUiSystem(eventSystem, quests),
            CurrencyUiSystem(eventSystem, currency, shops, items, text = { gameStrings.getString(it) }),
            WeaponUiSystem(eventSystem),
            ScreenOverlaySystem(eventSystem, forward = { cameraManager.camera.camForward }),
            UiMapSystem(),
            UiLayoutSystem(
                screen = uiScreen,
                dpiScale = { uiDisplay.dpiScale },
            ),
            UiInputSystem(
                uiInputSource(inputSystem)
            ).also {
                it.events = eventSystem
                it.screen = uiScreen
                it.authoring = { uiAuthoring && !runtimePlaying }
                it.onPause = { requestPause(PauseSource.KEY) }
                inputSystem.typing = it::typing
            },
        ) + if (headless) emptyList() else uiRenderSystems(inputSystem, replayScreen::shows)
    }

    /**
     * Typed text and Backspace reach game text inputs unless an editor overlay (ImGui) owns the keyboard or a rebind
     * takes the press.
     */
    private fun uiInputSource(inputSystem: InputSystem): ReaderUiInputSource {
        val provider = inputSystem.inputProvider
        val typingElsewhere = { provider.keyListener.captureKeyboard() || inputSystem.bindingListener.isBlocking }
        return ReaderUiInputSource(
            inputSystem.reader,
            typed = { provider.consumeTypedText().takeUnless { typingElsewhere() }.orEmpty() },
            erase = {
                !typingElsewhere() &&
                    (provider.keyBeginPress(UI_KEY_BACKSPACE) || provider.isKeyRepeated(UI_KEY_BACKSPACE))
            },
            gamepad = { inputSystem.schemes.active == InputScheme.GAMEPAD },
        )
    }

    /** The UI and overlay drawing, which a headless engine has none of. */
    private fun uiRenderSystems(inputSystem: InputSystem, draws: (GameObject) -> Boolean): List<System> {
        val geometry = renderer.renderResources.renderPasses.geometry
        val fonts = UiFonts(::loadFont, warn = { logger.log(it, LoggerService.LogLevel.WARN) })
        return listOf(
            UiRenderSystem(
                drawList = { geometry.renderer2D.ui },
                strings = gameStrings,
                font = { fonts.default },
                fontFor = fonts::fontFor,
                textures = { assetsManager.getTexture(it) },
                actions = ActionPlaceholders(
                    actions = { inputSystem.actionMap },
                    scheme = { inputSchemes.active },
                    lookup = { if (gameStrings.hasString(it)) gameStrings.getString(it) else null },
                    locale = { gameStrings.locale },
                ),
            ).also { it.draws = draws },
            ClothSheetSystem(),
            WorldTextSystem({ geometry.renderer2D.worldText }, gameStrings, fonts),
            TerrainStatsOverlaySystem(
                drawList = { geometry.renderer2D.ui },
                font = { fonts.default },
                terrainLines = { systemManager.getSystem<TerrainStreamingSystem>()?.statsLines().orEmpty() },
            ),
        )
    }

    fun update(dt: Float) {
        if (engineState.get() == EngineState.RUNNING) {
            updateRunningState(replayVideo.beforeFrame(dt))
        }

        jobSystem.update()
        assetsManager.pollHotReload()
        if (!headless) assetsManager.pollShaderChanges()
    }

    /** One simulation frame of the current scene without drawing it, for an operation that plays inside the editor. */
    fun stepSimulation(dt: Float) {
        val scene = sceneManager.currentScene ?: return
        resumeOnlineGame()
        systemManager.update(dt)
        scene.isRunning = runtimePlaying
        inputProvider.endFrame()
        while (afterFrame.isNotEmpty()) afterFrame.removeFirst().invoke()
    }

    private fun updateRunningState(dt: Float) {
        if (dt < 0f) return

        sceneManager.currentScene?.let { scene ->
            resumeOnlineGame()
            systemManager.update(dt)
            scene.isRunning = runtimePlaying

            systemManager.render()
            if (!headless) renderer.render(scene)
        }
        if (!replayVideo.isRendering) screens.forEach { it.update(dt) }
        inputProvider.endFrame()
        while (afterFrame.isNotEmpty()) afterFrame.removeFirst().invoke()
    }

    fun resizeFrameBuffer(width: Int, height: Int) {
        inputProvider.mouseListener.setTargetSize(width, height)
        renderer.resize(width, height)
    }

    /**
     * Releases everything that was created, whatever state the engine reached (also after a failed
     * [start]). Each step is isolated so one failure cannot leak the rest; safe to call twice.
     */
    fun destroy() {
        if (engineState.getAndSet(EngineState.DESTROYED) == EngineState.DESTROYED) return

        destroyActions.forEach { release("registration", it) }
        destroyActions.clear()
        release("replay video") { replayVideo.close() }
        release("screens") { screens.forEach { it.destroy() }; screens.clear() }
        if (::renderer.isInitialized) {
            release("renderer") { renderer.destroy() }
            release("skinning UBO") { SkinningUbo.destroy() }
        }
        release("scenes") { sceneManager.destroy() }
        release("systems") { systemManager.destroy() }
        release("audio") { audioEngine.close() }
        release("input") { inputProvider.detach() }
        release("events") { eventSystem.destroy() }
        release("jobs") { jobSystem.destroy() }
        release("statics") {
            if (CharacterConfigs.reader === characterReader) CharacterConfigs.reader = null
            if (MainThread.violationHandler === violationHandler) MainThread.violationHandler = {}
            SceneSun.forget()
        }
        if (!headless) MainThread.unbind()
    }

    private fun release(what: String, action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            logger.logError("Engine.destroy: failed to release $what", e)
        }
    }
}

/** The UI layout size of a headless engine, which has no framebuffer. */
private val HEADLESS_SCREEN = UiScreenSize(1920, 1080)
