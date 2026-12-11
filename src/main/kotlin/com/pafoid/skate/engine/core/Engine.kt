package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.animation.FrustumVisibility
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.SceneCheckSystem
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationSystem
import com.pafoid.skate.engine.ecs.systems.FlickRestoreSystem
import com.pafoid.skate.engine.ecs.systems.FlickSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.IkSetupSystem
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.DayNightCycleSystem
import com.pafoid.skate.engine.ecs.systems.DestructionDustSystem
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.DirectionalLightSystem
import com.pafoid.skate.engine.ecs.systems.EnvironmentClockSystem
import com.pafoid.skate.engine.ecs.systems.EnvironmentSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainScatterEntitySystem
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.CameraControlSystem
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.ecs.systems.TakeControlSystem
import com.pafoid.skate.engine.ecs.systems.storedChunks
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.net.LoopbackPredictionSystem
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.ReaderFlyInputSource
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.ecs.systems.NavAgentSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.InputContextSystem
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.SwimSystem
import com.pafoid.skate.engine.ecs.systems.TraversalSystem
import com.pafoid.skate.engine.ecs.systems.TrailStampSystem
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.RagdollSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.api.NoScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.runtime.ScriptFacadeEnv
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import com.pafoid.skate.engine.ui.GameLocale
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.InventoryScreenSystem
import com.pafoid.skate.engine.ui.ContainerScreenSystem
import com.pafoid.skate.engine.ui.PauseMenuActions
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.SpawnLoadingSystem
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiMapSystem
import com.pafoid.skate.engine.render.terrain.TerrainStatsOverlaySystem
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.glfw.GlfwInputBackend
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.RenderResourcesFactory
import com.pafoid.skate.engine.render.renderer.Renderer
import com.pafoid.skate.engine.render.renderer.SkinningUbo
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import com.pafoid.skate.engine.ui.readFontImportSettings
import com.pafoid.skate.engine.gameplay.CharacterConfigs

class Engine {
    private val nativeLibraryLoader = NativeLibraryLoader()

    val serializer = Serializer()
    val logger = LoggerService()
    val jobSystem = JobSystem(logger = logger)
    val eventSystem = EventSystem(logger)

    val assetsManager = AssetsManager(serializer, logger)
    /** Editor/tool text. Runtime UI never reads it: see [gameStrings] (GUI-10). */
    val stringManager = StringManager(logger)

    /** Runtime UI text (pause menu, HUD, game widgets) with the game's own locale, never the editor's. */
    val gameStrings = StringManager(logger, logSource = "game")
    val gameLocale = GameLocale(gameStrings)

    /** Game-defined pause menu options (GPL-21); hosts install the game's at startup. */
    val gameOptions = GameOptions().also(EngineWiring::registerFrameRate)
    init { assetsManager.attachAsyncLoading(jobSystem, eventSystem) }
    // GPL-26: character configs (`engine:Data/...` and project overrides, packed in exports) read through the assets.
    init { CharacterConfigs.reader = { assetsManager.readText(it) } }
    val audioEngine = AudioEngine(logger)
    /** The desktop input backend (INP-24); the window is given to it in [start]. */
    private val inputBackend = GlfwInputBackend()
    val inputProvider = InputProvider(logger, inputBackend)
    val cameraManager = CameraManager(eventSystem)
    val systemManager = SystemManager()
    val sceneManager = SceneManager(assetsManager, eventSystem, serializer, systemManager, logger).also { manager ->
        // ECS-25: scene files are written on a worker; the result comes back on the main thread.
        manager.mainThreadPoster = { block -> jobSystem.runOnMain { block() } }
    }
    val gameObjectManager = GameObjectManager()

    /** Item definitions shared by the inventory, appearance and health systems (ECS-20); reloaded per scene from `ItemSets`. */
    val items = ItemDatabase()

    /** Seeded random streams (ECS-14), shared by systems and scripts; the project sets the seed when it opens. */
    val random get() = systemManager.random
    val prefabsGenerator = PrefabsGenerator(this)

    val engineState = AtomicReference(EngineState.BOOTING)
    @Volatile
    var runtimePlaying = false

    /**
     * Runtime pause (pause menu, GUI-09): the scene stays in Play while simulation, animation and audio are frozen.
     * Only meaningful while [runtimePlaying]; stopping Play clears it.
     */
    val paused: Boolean get() = systemManager.paused

    fun setPaused(value: Boolean) {
        systemManager.paused = value && runtimePlaying
    }

    /** Restart/Quit of the pause menu, set by the host (the exported game or the editor). */
    val pauseActions = PauseMenuActions().apply {
        // GUI-28: the pause menu's Save and Load use the same slots as scripts' ctx.saves.
        useSaves { gameSaves }
    }

    /** Work queued during the frame's system update, run once the frame is done (see [PauseMenuSystem]). */
    private val afterFrame = ArrayDeque<() -> Unit>()

    /** Set by the editor: UI is being edited, so modal canvases only react while the scene runs. */
    @Volatile
    var uiAuthoring = false
    val screens: MutableList<Screen> = CopyOnWriteArrayList()
    lateinit var renderer: Renderer

    /** The graphics device of the window's context (REN-12 RHI); set by [start]. */
    lateinit var device: RhiDevice
        private set

    fun start(glfwWindow: Long, device: RhiDevice) {
        this.device = device
        MainThread.bind()
        MainThread.violationHandler = { logger.log(it, LogLevel.ERROR) }
        initCallbacks(glfwWindow)

        val resources = RenderResourcesFactory(this@Engine).create(1920, 1080)
        renderer = Renderer(resources, cameraManager)

        engineState.set(EngineState.LOADING)

        nativeLibraryLoader.loadNativeLibrary()
        audioEngine.init()

        engineState.set(EngineState.RUNNING)
        initializeSystems()
        eventSystem.subscribe<EngineAction.SetRuntimePlaying> { event ->
            runtimePlaying = event.playing
            if (!event.playing) systemManager.paused = false
        }
        logger.log("Engine initialization complete.")
    }

    private fun initCallbacks(glfwWindow: Long) {
        inputBackend.window = glfwWindow
        inputProvider.attach()
    }

    /**
     * The engine's [InputSystem] (ECS-26): project actions (INP-11) are read through [assetsManager], so they come from
     * the project folder in the editor and from the pack in an exported game.
     */
    /** Active device family (INP-20), shared with the game's pause menu option. */
    val inputSchemes = InputSchemeTracker()

    internal fun createInputSystem(): InputSystem = InputSystem(
        inputProvider,
        eventSystem,
        readText = assetsManager::readText,
        warn = { logger.log(it, LogLevel.WARN) },
        schemes = inputSchemes,
        activeCamera = { cameraManager.camera },
    )

    /**
     * The audio system: splashes on PHY-16's `WaterEntered` from [eventSystem] (AUD-01), and surface sounds from
     * [physicsSystem]'s `surfaceQueries`, refreshed every fixed step (AUD-19, AUD-20).
     */
    internal fun createAudioSystem(physicsSystem: PhysicsSystem): AudioSystem =
        AudioSystem(audioEngine, logger, assetsManager, cameraManager, assetsManager.paths::localPath, eventSystem)
            .also { it.surfaceQueries = physicsSystem.surfaceQueries }

    /**
     * Save slots of the open project, in `defaultSaveDirectory(<project name>)`: one instance shared by scripts
     * (`ctx.saves`) and the pause menu (GUI-27). Set by [openGameSaves] when a project opens, null while none is open.
     */
    @Volatile
    var gameSaves: GameSaves? = null
        private set

    /**
     * Points [gameSaves] at [gameName]'s save folder; the host calls it when a project opens or is created. Reopening
     * the same game keeps the instance, so its registered participants stay.
     */
    fun openGameSaves(gameName: String, directory: java.io.File = defaultSaveDirectory(gameName)): GameSaves {
        gameSaves?.takeIf { it.store.directory == directory }?.let { return it }
        closeGameSaves()
        return GameSaves(SaveGameStore(directory)).also { saves ->
            saveParticipants.forEach(saves::register)
            gameSaves = saves
        }
    }

    /** No project open: scripts' saves fail with a warning until [openGameSaves]. Unregisters the engine's participants. */
    fun closeGameSaves() {
        gameSaves?.let { saves -> saveParticipants.forEach(saves::unregister) }
        gameSaves = null
    }

    /**
     * Places foliage patches' cells (REN-38). The host that loads a scene sets its `scenePath`, so the scene's density
     * masks load: the exported game in `GameStartup.useScenePath` (ECS-44), the editor on scene open (EDT-160).
     */
    lateinit var foliageSystem: FoliageSystem
        private set

    /** Engine systems whose state goes into every save game (ECS-42: the destruction system's broken props). */
    private val saveParticipants = CopyOnWriteArrayList<SaveParticipant>()

    /** Registers [participant] with the open [gameSaves] now and with every one [openGameSaves] opens later. */
    fun addSaveParticipant(participant: SaveParticipant) {
        if (saveParticipants.addIfAbsent(participant)) gameSaves?.register(participant)
    }

    /**
     * What the scripting system gets from the engine: queries and teleports go to [physicsSystem], and `ctx.saves`
     * follows [gameSaves] as projects open and close.
     */
    internal fun scriptServices(inputSystem: InputSystem, physicsSystem: PhysicsSystem, navigationSystem: NavigationSystem): ScriptServices {
        val teleport: (GameObject) -> Unit = physicsSystem::teleport
        val physics = SceneScriptPhysics(physicsSystem.queries, ScriptFacadeEnv(teleport)) { physicsSystem.gravity }
        return scriptServices(ReaderScriptInput(inputSystem.reader), physics, teleport, inputSystem, SceneScriptNavigation(navigationSystem::navigationAt))
    }

    /** Scripts push their input contexts on [inputSystem]'s stack; `pushContext(id)` reads the project's defaults. */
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
    )

    private fun initializeSystems() {
        val debugRenderer = renderer.renderResources.renderers.debug
        val physicsSystem = PhysicsSystem(debugRenderer, eventSystem)
        val inputSystem = createInputSystem()
        // Generic character preset and the game's presets (INP-10); registered before any project loads its binding
        // profile. InputSampleSystem applies the presets again on scene load, for presets registered later.
        CharacterActions.register(inputSystem.actionMap)
        EngineWiring.registerInteraction() // GPL-27: the interact action, every game
        ActionPresets.applyTo(inputSystem.actionMap)
        // GPL-40b: the one writer of InputStateComponent, from the code and project (INP-11) actions.
        // REN-73 dust on breaks; GPL-71 also puffs it where a recalled mount leaves and arrives.
        val destructionDust = DestructionDustSystem(eventSystem)
        val respawnSystem = EngineWiring.connectWater(RespawnSystem(), eventSystem)
        val inputSampleSystem = InputSampleSystem(
            inputSystem.reader,
            contexts = inputSystem.contexts,
            actionMap = inputSystem.actionMap,
            projectContext = inputSystem.projectActions::context,
        )
        val navigationSystem = NavigationSystem(assetPaths = { assetsManager.paths }) { physicsSystem.queries }
        val combatSystem = EngineWiring.combat(eventSystem, physicsSystem)
        val debugLines = DebugLines { from, to, color -> debugRenderer.addLine3D(from, to, color) }
        val debrisSystem = EngineWiring.debris { out -> cameraManager.transform.worldMatrix.getTranslation(out) }
        val destructionSystem = EngineWiring.destruction(
            eventSystem, physicsSystem,
            prefabs = PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
                logger.logError("Broken prefab '$ref' could not be loaded", e)
            }::instantiate,
            warn = { logger.log(it, LogLevel.WARN) },
            debris = debrisSystem,
            models = assetsManager::resolveModel,
        ).also(::addSaveParticipant) // ECS-42: the pause menu's Save and Load keep broken props
        val engineSystems = listOf(
            gameObjectManager, // Core
            TransformSystem(),
            SceneCheckSystem { logger.log(it, LogLevel.WARN) }, // ECS-45: setup mistakes such as a second Ocean, in the Console
            cameraManager,
            inputSystem,
            inputSampleSystem,
            InputContextSystem(inputSystem.contexts, inputSystem.projectActions::context),
            createAudioSystem(physicsSystem),
            EnvironmentSystem(),
            EnvironmentClockSystem(), // wind/water clock, before physics (REN-29 §5.3)
            TerrainSystem({ logger.log(it, LoggerService.LogLevel.ERROR) }), // builds terrain chunks before physics and rendering read them (REN-28 task 3)
            FoliageSystem(physicsQueries = { physicsSystem.queries }, assetPaths = { assetsManager.paths }).also { foliageSystem = it }, // places foliage patches' cells before rendering reads them (REN-29 §4.4)
            TerrainStreamingSystem(
                cameraPosition = { cameraManager.transform.worldMatrix.getTranslation(org.joml.Vector3f()) },
                source = ::storedChunks,
                report = { logger.log(it, LoggerService.LogLevel.WARN) },
            ), // streams terrain chunks around the camera and StreamingFocus entities (REN-28 §15)
            // Prefab scatter items as hidden, unsaved children of their terrain (ECS-19).
            TerrainScatterEntitySystem(
                PrefabFileResolver(serializer, assetsManager.paths::localPath) { ref, e ->
                    logger.logError("Scatter prefab '$ref' could not be loaded", e)
                },
            ),
            physicsSystem,
            // PHY-29 (ECS-40, ECS-41): impacts and explosions damage and break destructible props, right after the
            // physics step; shattered props become debris pieces within the graphics quality's budget.
            destructionSystem,
            debrisSystem,
            combatSystem,
            navigationSystem,
            AiSystem(eventSystem, navigationSystem, combatSystem, { physicsSystem.queries }, { assetsManager.paths }, debugLines),
            GroundProbeSystem(physicsSystem.groundQueries),
            // GPL-50: wheel lines, footprints and bail craters pressed into sand and snow each fixed step.
            TrailStampSystem(physicsSystem.queries, physicsSystem.surfaceQueries, eventSystem),
            PhysicsFrameSystem(physicsSystem),
            DayNightCycleSystem(),
            DirectionalLightSystem(cameraManager),
            // GPL-40d: water bails and respawns, before the players move.
            respawnSystem,
            // GPL-55: parkour moves (the vault) start before on-foot movement and place the body while they play.
            TraversalSystem(cameraManager, inputSampleSystem, physicsSystem.queries),
            // GPL-67: swimming takes over from walking in deep water (WaterResponse.SWIM).
            // GPL-69: entering and leaving the water fast bursts REN-64's water_splash.
            SwimSystem(cameraManager, inputSampleSystem, { physicsSystem.waterQueries }, events = eventSystem,
                outOfBreath = { respawnSystem.forceBail(it) },
                splash = { point -> destructionDust.burst(point, SwimSystem.splashPreset()) }),
            // GPL-40c: on-foot movement of players, then every character's MotionIntent applied.
            NavAgentSystem(navigationSystem, debugLines) { out ->
                cameraManager.transform.worldMatrix.getTranslation(out)
            },
            LocomotionSystem(cameraManager, inputSampleSystem, eventSystem),
            // GPL-40f: every character's requested state, blend times and parameters reach its Animator.
            CharacterAnimationSystem(),
            CharacterMotionSystem(),
            // GPL-40d: riders step onto their mount, and a ridden mount is carried.
            MountSystem(eventSystem) { point -> destructionDust.burst(point, "dirt") },
            MountFollowSystem(),
            // GPL-46: flicks (a camera's step while walking) on top of the poses the systems above and the cameras set.
            FlickRestoreSystem(),
            FlickSystem(),
            FollowCameraSystem(
                CameraProbe { from, to, radius, exclude -> physicsSystem.sphereCast(from, to, radius, exclude.getComponent<RigidBody3D>()) },
                eventSystem,
                // GPL-70: the camera keeps out of the water's surface band.
                waterQueries = { physicsSystem.waterQueries },
            ),
            // ANI-28: characters' IK setups become IK constraints after gameplay sets goals, before animation solves.
            IkSetupSystem(),
            AnimationSystem(FrustumVisibility { cameraManager.camera.projection to cameraManager.camera.view }).also {
                it.eventSystem = eventSystem
                it.ikDebugSink = IkDebugSink { from, to, color -> debugRenderer.addLine3D(from, to, color) }
            },
            // GPL-40g: foot IK probes the ground under the animated feet (LATE_UPDATE) for the next solve.
            FootIkSystem(physicsSystem.groundQueries).also {
                it.debugSink = IkDebugSink { from, to, color -> debugRenderer.addLine3D(from, to, color) }
            },
            RagdollSystem(),
            // REN-73 (PHY-29 §8): a dust burst per surface where a destructible prop breaks
            destructionDust,
            ParticleSystem(),
            // ECS-20 (GPL-27): inventory, appearance, attachments, health and interaction share one item database.
            *EngineWiring.itemSystems(
                eventSystem, items,
                loadModel = assetsManager::loadModel,
                projectRoot = { assetsManager.paths.projectRoot },
                interactPressed = { inputSystem.reader.wasActionPressed(Interaction.ACTION) },
                packedItems = { ItemSets.packedItems(assetsManager.paths) },
                loadTexture = assetsManager::getTexture,
                clothing = EngineWiring.clothingMeshes(assetsManager.vaoLoader),
            ).toTypedArray(),
            LoopbackPredictionSystem(),
            // Look while a right-button press that started in the game view is held (INP-09 button rule).
            CameraControlSystem(ReaderFlyInputSource(inputSystem.reader)),
            // GPL-22: HUD Camera button / camera.cycle action, and first-person cameras.
            CameraCycleSystem(inputSystem.reader, { cameraManager.camera }) { camera, transform ->
                eventSystem.publish(CameraAction.SetCamera(camera, transform))
            },
            // GPL-62: Take control: a character gets WASD and its follow camera, then gives the free camera back.
            TakeControlSystem(inputSystem.reader, { cameraManager.camera }) { camera, transform ->
                eventSystem.publish(CameraAction.SetCamera(camera, transform))
            },
            ScriptingSystem(
                logger, eventSystem,
                scriptServices(inputSystem, physicsSystem, navigationSystem),
                sceneManager = sceneManager,
                projectRoot = { serializer.assetPaths.projectRoot },
                readBytes = serializer.assetPaths::readBytes,
            ),
        ) + uiSystems(inputSystem)

        engineSystems.forEach {
            systemManager.addSystem(it)
        }
        systemManager.start()
    }

    /**
     * The pause menu every host gets: editor Play and the exported game differ only in [pauseActions] (GUI-09, GUI-12).
     * [defer] defaults to the end of the frame; tests run the work at once.
     */
    fun createPauseMenu(defer: (() -> Unit) -> Unit = { afterFrame.addLast(it) }) = PauseMenuSystem(
        setFrozen = ::setPaused,
        actions = pauseActions,
        toggleLanguage = { gameLocale.toggle() },
        volume = { systemManager.getSystem<AudioSystem>()?.masterVolume ?: 1f },
        setVolume = { v -> systemManager.getSystem<AudioSystem>()?.masterVolume = v },
        defer = defer,
        // Game options (GPL-21) are saved next to the language choice.
        options = gameOptions,
        settings = { gameLocale.store },
        inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
    )

    /** The SDF font of the font asset at [path] with its import settings (GUI-22); null, logged, when it cannot load. */
    private fun loadFont(path: String): UiFont? {
        val file = java.io.File(assetsManager.paths.localPath(path)).takeIf { it.isFile }
        if (file == null) { logger.log("UI font not found: $path", LoggerService.LogLevel.WARN); return null }
        return runCatching { SdfFont.create(file, readFontImportSettings(file)) }
            .onFailure { logger.log("UI font $path failed to load: ${it.message}", LoggerService.LogLevel.WARN) }.getOrNull()
    }

    private fun uiSystems(inputSystem: InputSystem): List<System> {
        val framebuffer = renderer.frameBuffer
        val geometry = renderer.renderResources.renderPasses.geometry
        (inputSystem.reader as? ActionInputReader)?.let {
            UiActions.bindDefaults(it.actions)
            InventoryScreen.bindDefaults(it.actions)
            CameraCycle.bindDefaults(it.actions)
            TakeControl.bindDefaults(it.actions)
        }
        var font: UiFont? = null
        val customFonts = HashMap<String, UiFont?>() // a null entry: loaded and failed, not retried each frame
        val pauseMenu = createPauseMenu()
        // GPL-25: saved game options (control scheme) take effect as soon as the settings store attaches.
        gameLocale.onStoreChanged { pauseMenu.settingsChanged() }
        return listOf(
            pauseMenu,
            // GUI-18: the player's inventory and equipment screen, driven by inventory request/result events.
            InventoryScreenSystem(
                eventSystem, items,
                slotsOf = { owner -> systemManager.getSystem<InventorySystem>()?.slotsOf?.invoke(owner) },
                openPressed = { inputSystem.reader.wasActionPressed(InventoryScreen.ACTION) },
                setFrozen = ::setPaused,
                inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
                nameOf = { gameStrings.getString(it) },
            ),
            // GUI-29: a container's inventory next to the player's, opened by ContainerOpened (GPL-64).
            ContainerScreenSystem(
                eventSystem, items,
                inputContexts = { systemManager.getSystem<InputSystem>()?.contexts },
                nameOf = { gameStrings.getString(it) },
            ),
            // GUI-19: the first playing frame waits for the spawn area's terrain behind a loading screen.
            SpawnLoadingSystem(
                playing = { runtimePlaying },
                // Never lifts a pause the player chose in the pause menu meanwhile.
                setFrozen = { frozen -> if (frozen || !pauseMenu.isOpen) setPaused(frozen) },
                prefetch = { systemManager.getSystem<TerrainStreamingSystem>()?.prefetchFocuses() },
                report = { logger.log(it, LoggerService.LogLevel.WARN) },
            ),
            // Map markers are placed before layout (GUI-13).
            UiMapSystem(),
            UiLayoutSystem(screen = { UiScreenSize(framebuffer.width, framebuffer.height) }),
            UiInputSystem(
                // The reader's pointer: render-target pixels and game-view buttons, as for picking (INP-09).
                ReaderUiInputSource(inputSystem.reader)
            ).also {
                it.authoring = { uiAuthoring && !runtimePlaying }
                it.onUnhandledCancel = pauseMenu::open
            },
            UiRenderSystem(
                drawList = { geometry.renderer2D.ui },
                strings = gameStrings,
                font = { font ?: SdfFont.create(paths = assetsManager.paths).also { font = it } },
                fontFor = { path -> if (path in customFonts) customFonts[path] else loadFont(path).also { customFonts[path] = it } },
                textures = { assetsManager.getTexture(it) },
            ),
            // REN-67: the terrain streaming stats a scene switches on (EnvironmentComponent.streamingStatsOverlay).
            TerrainStatsOverlaySystem(
                drawList = { geometry.renderer2D.ui },
                font = { font ?: SdfFont.create(paths = assetsManager.paths).also { font = it } },
                terrainLines = { systemManager.getSystem<TerrainStreamingSystem>()?.statsLines().orEmpty() },
            ),
        )
    }

    fun update(dt: Float) {
        if (engineState.get() == EngineState.RUNNING) {
            updateRunningState(dt)
        }

        jobSystem.update()
        assetsManager.pollHotReload()
        assetsManager.pollShaderChanges()
    }

    private fun updateRunningState(dt: Float) {
        if (dt < 0f) return

        sceneManager.currentScene?.let { scene ->
            systemManager.update(dt)
            scene.isRunning = runtimePlaying
            if (runtimePlaying && !systemManager.paused) {
                scene.update(dt)
            }

            systemManager.render()
            renderer.render(scene)
        }
        screens.forEach { it.update(dt) }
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

        release("screens") { screens.forEach { it.destroy() }; screens.clear() }
        if (::renderer.isInitialized) {
            release("renderer") { renderer.destroy() }
            release("skinning UBO") { SkinningUbo.destroy() }
        }
        release("scenes") { sceneManager.destroy() }
        release("systems") { systemManager.destroy() }
        release("audio") { audioEngine.close() }
        release("events") { eventSystem.destroy() }
        release("jobs") { jobSystem.destroy() }
        MainThread.unbind()
    }

    private fun release(what: String, action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            logger.logError("Engine.destroy: failed to release $what", e)
        }
    }
}
