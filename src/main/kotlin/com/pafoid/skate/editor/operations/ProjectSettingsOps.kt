package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.project.AddProjectSceneCommand
import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.SetAndroidSettingsCommand
import com.pafoid.skate.editor.commands.project.SetCollisionLayersCommand
import com.pafoid.skate.editor.commands.project.SetDefaultSceneCommand
import com.pafoid.skate.editor.commands.project.SetDisplaySettingsCommand
import com.pafoid.skate.editor.commands.project.SetGameLanguageCommand
import com.pafoid.skate.editor.commands.project.SetGraphicsBackendCommand
import com.pafoid.skate.editor.commands.project.SetNetConfigCommand
import com.pafoid.skate.editor.commands.project.SetOnlineSettingsCommand
import com.pafoid.skate.editor.commands.project.SetPauseMenuEntryShownCommand
import com.pafoid.skate.editor.commands.project.SetPauseMenuOptionShownCommand
import com.pafoid.skate.editor.commands.project.SetPhysicsRateCommand
import com.pafoid.skate.editor.commands.project.SetPhysicsSolverIterationsCommand
import com.pafoid.skate.editor.commands.project.SetProjectDisplayModeCommand
import com.pafoid.skate.editor.commands.project.SetProjectGraphicsQualityCommand
import com.pafoid.skate.editor.commands.project.SetProjectIconCommand
import com.pafoid.skate.editor.commands.project.SetProjectLanguagesCommand
import com.pafoid.skate.editor.commands.project.SetProjectLodCommand
import com.pafoid.skate.editor.commands.project.SetProjectMetadataCommand
import com.pafoid.skate.editor.commands.project.SetProjectMsaaSamplesCommand
import com.pafoid.skate.editor.commands.project.SetProjectPhysicsBackendCommand
import com.pafoid.skate.editor.commands.project.SetProjectShadowQualityCommand
import com.pafoid.skate.editor.commands.project.SetProjectSplashCommand
import com.pafoid.skate.editor.commands.project.SetProjectTargetFpsCommand
import com.pafoid.skate.editor.commands.project.SetProjectTextureQualityCommand
import com.pafoid.skate.editor.commands.project.SetRandomSeedCommand
import com.pafoid.skate.editor.commands.project.SetSceneTestFlagCommand
import com.pafoid.skate.editor.commands.project.SetSteamSettingsCommand
import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.editor.project.ProjectImages
import com.pafoid.skate.editor.project.ProjectWizard
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.AspectMode
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.FullscreenOption
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File

internal fun edited(changed: Boolean): OpResult = OpResult.Ok(buildJsonObject { put("changed", changed) })

val OpResult.changed: Boolean
    get() = ((this as? OpResult.Ok)?.data as? JsonObject)?.get("changed")
        ?.let { (it as? JsonPrimitive)?.booleanOrNull } == true

internal fun EditorSession.edit(command: Command?): OpResult {
    if (command != null) execute(command)
    return edited(command != null)
}

private val opJson = Json

internal inline fun <reified E : Enum<E>> OpArgs.enum(name: String): E {
    val raw = string(name)
    return enumValues<E>().firstOrNull { it.name.equals(raw, ignoreCase = true) }
        ?: throw OpFailure("'$name' must be one of ${enumValues<E>().joinToString { it.name }}")
}

internal fun <T> OpArgs.decode(name: String, serializer: KSerializer<T>): T {
    val value = json(name) ?: throw OpFailure("Missing '$name'")
    return try {
        opJson.decodeFromJsonElement(serializer, value)
    } catch (e: IllegalArgumentException) {
        throw OpFailure("'$name' is not valid: ${e.message}")
    }
}

internal fun OpArgs.optFloat(name: String): Float? = (json(name) as? JsonPrimitive)?.let {
    it.contentOrNull?.toFloatOrNull() ?: throw OpFailure("'$name' must be a number")
}

internal fun OpArgs.optBool(name: String): Boolean? = (json(name) as? JsonPrimitive)?.let {
    it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() ?: throw OpFailure("'$name' must be true or false")
}

internal fun OpArgs.optInt(name: String): Int? = (json(name) as? JsonPrimitive)?.let {
    it.contentOrNull?.toIntOrNull() ?: throw OpFailure("'$name' must be an integer")
}

private fun enumDoc(values: Array<out Enum<*>>) = values.joinToString("|") { it.name }

private const val LISTED_SCENE =
    "Name or file (absolute or relative to the project, Scenes/Title.scene) of a scene in the project's scene list"

private fun required(name: String, type: OpParamType, doc: String) = OpParam(name, type, required = true, doc = doc)

internal fun EditorSession.gameSettings(): GameSettingsStore = engine.gameLocale.store
    ?: GameSettingsStore(gameSettingsFileIn(project.getProjectDirectory()), engine.logger).also(engine.gameLocale::attach)

object ProjectSettingsOps {
    val setGraphicsBackend = object : Operation<GraphicsBackend>(
        "project.setGraphicsBackend", "Rendering backend of the exported game", OpKind.EDIT,
        listOf(required("backend", OpParamType.STRING, enumDoc(GraphicsBackend.entries.toTypedArray()))),
    ) {
        override fun parse(args: OpArgs) = args.enum<GraphicsBackend>("backend")
        override fun run(session: EditorSession, args: GraphicsBackend) =
            session.edit(SetGraphicsBackendCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setIcon = object : Operation<String>(
        "project.setIcon", "Window and executable icon; an image outside the project is copied into Assets/Textures", OpKind.EDIT,
        listOf(required("path", OpParamType.PATH, "Image file, or an engine default reference")),
    ) {
        override fun parse(args: OpArgs) = args.string("path")
        override fun run(session: EditorSession, args: String): OpResult {
            val project = session.project
            val icon = ProjectImages.inProject(project.getProjectDirectory(), args)
            return session.edit(SetProjectIconCommand(project, icon).takeUnless { it.isNoOp })
        }
    }

    data class Splash(val path: String, val seconds: Float)

    val setSplash = object : Operation<Splash>(
        "project.setSplash", "Splash image shown at game start and how long", OpKind.EDIT,
        listOf(
            required("path", OpParamType.PATH, "Image file (copied into the project), or empty for none"),
            OpParam("seconds", OpParamType.FLOAT, required = false, doc = "Seconds on screen (default 2)"),
        ),
    ) {
        override fun parse(args: OpArgs) = Splash(args.string("path"), args.float("seconds", 2f))
        override fun run(session: EditorSession, args: Splash): OpResult {
            val project = session.project
            val splash = ProjectImages.inProject(project.getProjectDirectory(), args.path)
            return session.edit(SetProjectSplashCommand(project, splash, args.seconds).takeUnless { it.isNoOp })
        }
    }

    data class Metadata(val name: String?, val version: String?, val description: String?)

    val setMetadata = object : Operation<Metadata>(
        "project.setMetadata", "Name, version and description of the project", OpKind.EDIT,
        listOf(
            OpParam("name", OpParamType.STRING, required = false, doc = "Project name (a valid folder name)"),
            OpParam("version", OpParamType.STRING, required = false, doc = "Project version"),
            OpParam("description", OpParamType.STRING, required = false, doc = "Project description"),
        ),
    ) {
        override fun parse(args: OpArgs) = Metadata(args.optString("name"), args.optString("version"), args.optString("description"))
        override fun run(session: EditorSession, args: Metadata): OpResult {
            val project = session.project
            val name = args.name?.takeIf { it != project.name }?.trim() ?: project.name
            if (name != project.name) ProjectWizard.nameProblem(name)?.let { throw OpFailure(it) }
            val command = SetProjectMetadataCommand(
                project,
                name,
                args.version ?: project.version,
                args.description ?: project.description,
            )
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val setTargetFps = object : Operation<Int>(
        "project.setTargetFps", "Frame cap of the exported game (0: uncapped)", OpKind.EDIT,
        listOf(required("fps", OpParamType.INT, "Frames per second")),
    ) {
        override fun parse(args: OpArgs) = args.int("fps", 0)
        override fun run(session: EditorSession, args: Int) =
            session.edit(SetProjectTargetFpsCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setPhysicsBackend = object : Operation<PhysicsBackend>(
        "project.setPhysicsBackend", "Physics engine of the project", OpKind.EDIT,
        listOf(required("backend", OpParamType.STRING, enumDoc(PhysicsBackend.entries.toTypedArray()))),
    ) {
        override fun parse(args: OpArgs) = args.enum<PhysicsBackend>("backend")
        override fun run(session: EditorSession, args: PhysicsBackend) =
            session.edit(SetProjectPhysicsBackendCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setRandomSeed = object : Operation<Long>(
        "project.setRandomSeed", "Seed of the project's random streams (procedural content, gameplay)", OpKind.EDIT,
        listOf(required("seed", OpParamType.STRING, "64-bit integer (a string, so large seeds survive)")),
    ) {
        override fun parse(args: OpArgs) = args.string("seed").toLongOrNull() ?: throw OpFailure("'seed' must be an integer")
        override fun run(session: EditorSession, args: Long): OpResult {
            val random = session.engine.random
            return session.edit(SetRandomSeedCommand(session.project, args) { random.reseed(resolveSeed(it)) }.takeUnless { it.isNoOp })
        }
    }

    val setDefaultScene = object : Operation<String>(
        "project.setDefaultScene", "Scene the game starts with", OpKind.EDIT,
        listOf(required("scene", OpParamType.PATH, LISTED_SCENE)),
    ) {
        override fun parse(args: OpArgs) = args.string("scene")
        override fun run(session: EditorSession, args: String): OpResult {
            val project = session.project
            return session.edit(SetDefaultSceneCommand(project, listedScene(project, args)).takeUnless { it.isNoOp })
        }
    }

    private fun listedScene(project: Project, arg: String): String {
        val dir = project.getProjectDirectory()
        val files = project.scenesPath.associateWith { ProjectSceneList.resolve(it, dir).absoluteFile.normalize() }
        val target = SceneFileArguments.find(files.values, dir, arg)
        return files.entries.firstOrNull { it.value == target }?.key
            ?: throw OpFailure("Scene '$arg' is not in the project (${project.scenesPath.joinToString()})")
    }

    data class AddScene(val scene: String, val test: Boolean? = null)

    val addScene = object : Operation<AddScene>(
        "project.addScene",
        "Adds a scene file to the project's scene list, which the project opens " +
            "(the default scene if the list was empty); test flags it as a test scene, which exports leave out",
        OpKind.EDIT,
        listOf(
            required(
                "scene", OpParamType.PATH,
                "Scene file path (absolute or in the project), or the name of a scene in the scenes folder",
            ),
            OpParam(
                "test", OpParamType.BOOL, required = false,
                doc = "Flag (true) or unflag (false) the scene as a test scene",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = AddScene(args.string("scene"), args.optBool("test"))
        override fun run(session: EditorSession, args: AddScene): OpResult {
            val project = session.project
            val file = sceneFileArgument(project.getProjectDirectory(), args.scene)
            if (file.extension != "scene") throw OpFailure("'${args.scene}' is not a .scene file")
            if (!file.isFile) throw OpFailure("Scene file not found: ${file.path}")
            if (!file.startsWith(project.getProjectDirectory().absoluteFile.normalize())) {
                throw OpFailure("${file.path} is outside the project: copy it into ${ProjectLayout.SCENES_DIR}/ first")
            }
            runCatching { session.engine.serializer.decodeFile<Scene?>(FileKind.SCENE, file.readText()) }.onFailure {
                throw OpFailure("${file.name} is not a valid scene: ${it.message?.lineSequence()?.firstOrNull()}")
            }
            val command = AddProjectSceneCommand(project, file, args.test)
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    data class SetSceneTest(val scene: String, val test: Boolean)

    val setSceneTest = object : Operation<SetSceneTest>(
        "project.setSceneTest",
        "Flags (or unflags) a scene of the project's scene list as a test scene: " +
            "exports leave it out unless excludedScenes says otherwise",
        OpKind.EDIT,
        listOf(
            required("scene", OpParamType.PATH, LISTED_SCENE),
            required("test", OpParamType.BOOL, "true flags the scene, false unflags it"),
        ),
    ) {
        override fun parse(args: OpArgs) = SetSceneTest(args.string("scene"), args.bool("test", true))
        override fun run(session: EditorSession, args: SetSceneTest): OpResult {
            val project = session.project
            val file = ProjectSceneList.resolve(listedScene(project, args.scene), project.getProjectDirectory())
            if (TestScenes.isTest(project, file) == args.test) return edited(false)
            return session.edit(SetSceneTestFlagCommand(session.projects, file, args.test))
        }
    }

    private fun sceneFileArgument(projectDir: File, arg: String): File {
        if (arg.none { it == '/' || it == '\\' }) {
            val name = if (arg.endsWith(".scene")) arg else "$arg.scene"
            return File(ProjectLayout.scenesDir(projectDir), name).absoluteFile.normalize()
        }
        val file = File(arg)
        return (if (file.isAbsolute) file else File(projectDir, arg)).absoluteFile.normalize()
    }

    val setPhysicsRate = object : Operation<Int>(
        "project.setPhysicsRate", "Fixed physics steps per second", OpKind.EDIT,
        listOf(required("stepsPerSecond", OpParamType.INT, "One of ${PhysicsRates.CHOICES.joinToString()}")),
    ) {
        override fun parse(args: OpArgs) = args.int("stepsPerSecond", 60)
        override fun run(session: EditorSession, args: Int): OpResult {
            val systems = session.engine.systemManager
            val apply: (Int) -> Unit = { systems.fixedTimeStep = PhysicsRates.fixedStep(it) }
            return session.edit(SetPhysicsRateCommand(session.project, args, apply).takeUnless { it.isNoOp })
        }
    }

    val setSolverIterations = object : Operation<Int>(
        "project.setSolverIterations", "Physics constraint solver iterations per step", OpKind.EDIT,
        listOf(required("iterations", OpParamType.INT, "Iterations (clamped to the supported range)")),
    ) {
        override fun parse(args: OpArgs) = args.int("iterations", 10)
        override fun run(session: EditorSession, args: Int) =
            session.edit(SetPhysicsSolverIterationsCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setCollisionLayers = object : Operation<CollisionLayerTable>(
        "project.setCollisionLayers", "Collision layer names and which layers collide", OpKind.EDIT,
        listOf(required("table", OpParamType.JSON, "The whole table, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs) = args.decode("table", CollisionLayerTable.serializer())
        override fun run(session: EditorSession, args: CollisionLayerTable) =
            session.edit(SetCollisionLayersCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setNetConfig = object : Operation<NetConfig>(
        "project.setNetConfig",
        "Multiplayer settings: tick rate, snapshots, interpolation, players, owner limits, net actions",
        OpKind.EDIT,
        listOf(required("config", OpParamType.JSON, "The whole network block, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs) = args.decode("config", NetConfig.serializer())
        override fun run(session: EditorSession, args: NetConfig) =
            session.edit(SetNetConfigCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setSteamSettings = object : Operation<SteamSettings>(
        "project.setSteamSettings", "Steam app id and achievements", OpKind.EDIT,
        listOf(required("settings", OpParamType.JSON, "The whole steam block, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs) = args.decode("settings", SteamSettings.serializer())
        override fun run(session: EditorSession, args: SteamSettings) =
            session.edit(SetSteamSettingsCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setOnlineSettings = object : Operation<OnlineSettings>(
        "project.setOnlineSettings",
        "Skate online service: service URL, game id, leaderboards and the leaderboard backend; refused with its " +
            "problems when not usable",
        OpKind.EDIT,
        listOf(
            required(
                "settings", OpParamType.JSON,
                "The whole online block, as in the .skateproject file: serviceUrl, gameId, leaderboards[] " +
                    "({id, order: ascending|descending, minScore, maxScore, display: number|timeMs}), " +
                    "leaderboardBackend: service|steam",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): OnlineSettings {
            val settings = args.decode("settings", OnlineSettings.serializer())
            val issues = settings.issues()
            if (issues.isNotEmpty()) throw OpFailure("'settings' is not usable: ${issues.joinToString()}")
            return settings
        }
        override fun run(session: EditorSession, args: OnlineSettings) =
            session.edit(SetOnlineSettingsCommand(session.project, args).takeUnless { it.isNoOp })
    }

    data class DisplayAspect(val mode: AspectMode, val aspect: Float?, val barColor: String?)

    val setDisplayAspect = object : Operation<DisplayAspect>(
        "project.setDisplayAspect",
        "How the exported game fills its window: ADAPTIVE (the window's ratio) or a FIXED aspect with letterbox bars",
        OpKind.EDIT,
        listOf(
            required("mode", OpParamType.STRING, enumDoc(AspectMode.entries.toTypedArray())),
            OpParam(
                "aspect", OpParamType.STRING, required = false,
                doc = "FIXED ratio as 16:9, 21:9, 4:3 or a decimal (default: the current one, 16:9)",
            ),
            OpParam(
                "barColor", OpParamType.STRING, required = false,
                doc = "Colour of the bars as #RRGGBB (default: the current one, #000000)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = DisplayAspect(
            mode = args.enum<AspectMode>("mode"),
            aspect = args.optString("aspect")?.let {
                DisplaySettings.parseAspect(it)
                    ?: throw OpFailure("'aspect' must be a positive ratio such as 16:9 or 1.7778")
            },
            barColor = args.optString("barColor")?.let {
                DisplaySettings.normalizeColor(it) ?: throw OpFailure("'barColor' must be a colour as #RRGGBB")
            },
        )
        override fun run(session: EditorSession, args: DisplayAspect): OpResult {
            val project = session.project
            val after = DisplaySettings(
                aspectMode = args.mode,
                fixedAspect = args.aspect ?: project.display.fixedAspect,
                barColor = args.barColor ?: project.display.barColor,
            )
            return session.edit(SetDisplaySettingsCommand(project, after).takeUnless { it.isNoOp })
        }
    }

    data class DisplayMode(val fullscreen: Boolean?, val vsync: Boolean?)

    val setDisplay = object : Operation<DisplayMode>(
        "project.setDisplay",
        "Whether the exported game opens fullscreen (else windowed) and waits for vsync",
        OpKind.EDIT,
        listOf(
            OpParam(
                "fullscreen", OpParamType.BOOL, required = false,
                doc = "true: fullscreen, false: windowed (default: the current one)",
            ),
            OpParam(
                "vsync", OpParamType.BOOL, required = false,
                doc = "true: wait for vsync (default: the current one)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): DisplayMode {
            val mode = DisplayMode(args.optBool("fullscreen"), args.optBool("vsync"))
            if (mode.fullscreen == null && mode.vsync == null) throw OpFailure("Give 'fullscreen', 'vsync' or both")
            return mode
        }
        override fun run(session: EditorSession, args: DisplayMode): OpResult {
            val command = SetProjectDisplayModeCommand(session.project, args.fullscreen, args.vsync)
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val setAndroidSettings = object : Operation<AndroidSettings>(
        "project.setAndroidSettings", "Android export: package id, keystore and key alias (passwords are never saved)", OpKind.EDIT,
        listOf(required("settings", OpParamType.JSON, "The whole android block, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs) = args.decode("settings", AndroidSettings.serializer())
        override fun run(session: EditorSession, args: AndroidSettings) =
            session.edit(SetAndroidSettingsCommand(session.project, args).takeUnless { it.isNoOp })
    }

    data class PauseEntry(val entry: String, val shown: Boolean)

    val setPauseMenuEntryShown = object : Operation<PauseEntry>(
        "project.setPauseMenuEntryShown", "Shows or hides a built-in pause menu row (game.settings.json)", OpKind.EDIT,
        listOf(
            required("entry", OpParamType.STRING, PauseMenu.HIDEABLE_ENTRIES.joinToString("|")),
            required("shown", OpParamType.BOOL, "false hides the row"),
        ),
    ) {
        override fun parse(args: OpArgs): PauseEntry {
            val entry = args.string("entry")
            if (entry !in PauseMenu.HIDEABLE_ENTRIES) throw OpFailure("'entry' must be one of ${PauseMenu.HIDEABLE_ENTRIES.joinToString()}")
            return PauseEntry(entry, args.bool("shown", true))
        }
        override fun run(session: EditorSession, args: PauseEntry) =
            session.edit(SetPauseMenuEntryShownCommand(session.gameSettings(), args.entry, args.shown).takeUnless { it.isNoOp })
    }

    data class PauseOption(val option: String, val shown: Boolean)

    val setPauseMenuOptionShown = object : Operation<PauseOption>(
        "project.setPauseMenuOptionShown",
        "Shows or hides a game option row of the pause menu (game.settings.json hiddenOptions)",
        OpKind.EDIT,
        listOf(
            required(
                "option", OpParamType.STRING,
                "Option id: ${FrameRateOption.OPTION_ID}, ${FullscreenOption.OPTION_ID} or one the game registers",
            ),
            required("shown", OpParamType.BOOL, "false hides the row"),
        ),
    ) {
        override fun parse(args: OpArgs): PauseOption {
            val option = args.string("option").trim()
            if (option.isEmpty()) {
                throw OpFailure("'option' must name a game option id, e.g. ${FrameRateOption.OPTION_ID}")
            }
            return PauseOption(option, args.bool("shown", true))
        }
        override fun run(session: EditorSession, args: PauseOption): OpResult {
            val command = SetPauseMenuOptionShownCommand(session.gameSettings(), args.option, args.shown)
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val setGameLanguage = object : Operation<String>(
        "project.setGameLanguage", "Language the game's UI starts in (game.settings.json)", OpKind.EDIT,
        listOf(required("locale", OpParamType.STRING, "Locale code, e.g. en or fr")),
    ) {
        override fun parse(args: OpArgs): String {
            val locale = args.string("locale").trim()
            if (!LanguageCodes.isValid(locale)) {
                throw OpFailure("'locale': not a language code: '$locale' (use a code such as en, fr or pt-BR)")
            }
            return locale
        }

        override fun run(session: EditorSession, args: String): OpResult {
            val locale = session.engine.gameLocale
            val store = session.gameSettings()
            val wasChosen = store.settings.localeChosen
            val restore = { before: String ->
                locale.set(before)
                store.update { it.copy(localeChosen = wasChosen) }
            }
            val command = SetGameLanguageCommand(
                session.project.name, locale.strings.locale, args, restore, locale::set,
            )
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val setGraphicsQuality = object : Operation<GraphicsQuality>(
        "project.setGraphicsQuality", "Overall graphics quality preset", OpKind.EDIT,
        listOf(required("quality", OpParamType.STRING, enumDoc(GraphicsQuality.entries.toTypedArray()))),
    ) {
        override fun parse(args: OpArgs) = args.enum<GraphicsQuality>("quality")
        override fun run(session: EditorSession, args: GraphicsQuality) =
            session.edit(SetProjectGraphicsQualityCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setMsaaSamples = object : Operation<Int?>(
        "project.setMsaaSamples",
        "Anti-aliasing samples of the 3D scene; without 'samples' they follow the graphics quality",
        OpKind.EDIT,
        listOf(
            OpParam(
                "samples", OpParamType.INT, required = false,
                doc = "2, 4 or 8; 0 and 1 are off (default: from the quality, Low and Medium 0, High 2, Ultra 4)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = args.optInt("samples")?.also {
            if (it !in MSAA_CHOICES) throw OpFailure("'samples' must be one of ${MSAA_CHOICES.joinToString()}")
        }
        override fun run(session: EditorSession, args: Int?) =
            session.edit(SetProjectMsaaSamplesCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setTextureQuality = object : Operation<TextureQuality>(
        "project.setTextureQuality", "Texture resolution preset", OpKind.EDIT,
        listOf(required("quality", OpParamType.STRING, enumDoc(TextureQuality.entries.toTypedArray()))),
    ) {
        override fun parse(args: OpArgs) = args.enum<TextureQuality>("quality")
        override fun run(session: EditorSession, args: TextureQuality) =
            session.edit(SetProjectTextureQualityCommand(session.project, args).takeUnless { it.isNoOp })
    }

    val setShadowQuality = object : Operation<ShadowQuality>(
        "project.setShadowQuality", "Shadow quality preset", OpKind.EDIT,
        listOf(required("quality", OpParamType.STRING, enumDoc(ShadowQuality.entries.toTypedArray()))),
    ) {
        override fun parse(args: OpArgs) = args.enum<ShadowQuality>("quality")
        override fun run(session: EditorSession, args: ShadowQuality) =
            session.edit(SetProjectShadowQualityCommand(session.project, args).takeUnless { it.isNoOp })
    }

    data class Lod(val errorScale: Float?, val bias: Int?)

    val setLod = object : Operation<Lod>(
        "project.setLod", "Terrain and water LOD overrides; a missing value follows the graphics quality", OpKind.EDIT,
        listOf(
            OpParam("errorScale", OpParamType.FLOAT, required = false, doc = "LOD error scale"),
            OpParam("bias", OpParamType.INT, required = false, doc = "LOD bias"),
        ),
    ) {
        override fun parse(args: OpArgs) = Lod(args.optFloat("errorScale"), args.optInt("bias"))
        override fun run(session: EditorSession, args: Lod) =
            session.edit(SetProjectLodCommand(session.project, args.errorScale, args.bias).takeUnless { it.isNoOp })
    }

    data class Languages(val languages: List<String>, val startup: String?)

    val setLanguages = object : Operation<Languages>(
        "project.setLanguages", "Languages the exported game offers (supportedLanguages) and the one it starts in", OpKind.EDIT,
        listOf(
            required("languages", OpParamType.STRING, "Comma-separated language codes, e.g. en,fr or pt-BR"),
            OpParam(
                "startup", OpParamType.STRING, required = false,
                doc = "Start language, one of 'languages', or 'system' for the language of the player's PC; " +
                    "default: the current one when still offered, else the first",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Languages {
            val languages = args.string("languages").split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (languages.isEmpty()) throw OpFailure("'languages' needs at least one language code")
            val invalid = languages.filterNot(LanguageCodes::isValid)
            if (invalid.isNotEmpty()) {
                val names = invalid.joinToString { "'$it'" }
                throw OpFailure("'languages': not a language code: $names (use codes such as en, fr or pt-BR)")
            }
            val startup = args.optString("startup")?.trim()?.let { if (it == SYSTEM_LANGUAGE) "" else it }
            if (!startup.isNullOrEmpty() && startup !in languages) {
                throw OpFailure("'startup' must be one of ${languages.joinToString()}, or $SYSTEM_LANGUAGE")
            }
            return Languages(languages, startup)
        }
        override fun run(session: EditorSession, args: Languages): OpResult {
            val project = session.project
            val startup = args.startup
                ?: project.startupLanguage.takeIf { it.isEmpty() || it in args.languages }
                ?: args.languages.first()
            return session.edit(SetProjectLanguagesCommand(project, args.languages, startup).takeUnless { it.isNoOp })
        }
    }

    private const val SYSTEM_LANGUAGE = "system"

    private val MSAA_CHOICES = listOf(0, 1, 2, 4, 8)

    val all: List<Operation<*>> = listOf(
        setGraphicsBackend, setIcon, setSplash, setMetadata, setTargetFps, setPhysicsBackend, setRandomSeed,
        setDefaultScene,
        addScene, setSceneTest,
        setPhysicsRate, setSolverIterations, setCollisionLayers, setNetConfig, setSteamSettings, setOnlineSettings,
        setAndroidSettings, setDisplayAspect, setDisplay, setPauseMenuEntryShown, setPauseMenuOptionShown,
        setGameLanguage, setLanguages, setGraphicsQuality, setMsaaSamples, setTextureQuality, setShadowQuality, setLod,
    )
}
