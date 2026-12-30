package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CloseProjectCommand
import com.pafoid.skate.editor.commands.project.CreateFileCommand
import com.pafoid.skate.editor.commands.project.CreateProjectCommand
import com.pafoid.skate.editor.commands.project.DeleteFileCommand
import com.pafoid.skate.editor.commands.project.MoveFileCommand
import com.pafoid.skate.editor.commands.project.OpenProjectFileCommand
import com.pafoid.skate.editor.commands.project.RenameFileCommand
import com.pafoid.skate.editor.commands.project.SceneFileMoves
import com.pafoid.skate.editor.project.AdbInstaller
import com.pafoid.skate.editor.project.AndroidBuild
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.AndroidPackaging
import com.pafoid.skate.editor.project.AssetUsers
import com.pafoid.skate.editor.project.ExportDetailText
import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.project.OpenSceneFiles
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.utils.BuildMode
import com.pafoid.skate.engine.utils.ExportCancellation
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameLauncher
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.io.IOException

private fun EditorSession.opened(): OpResult = OpResult.Ok(buildJsonObject {
    put("name", project.name)
    put("projectFile", projectFile.path)
})

object ProjectLifecycleOps {
    data class Open(val file: File, val prepared: PreparedProject? = null)

    val open = object : Operation<Open>(
        "project.load", "Loads another project into this session; the open one is closed first", OpKind.FILE,
        listOf(OpParam("path", OpParamType.PATH, required = true, doc = "A .skateproject file or its folder")),
    ) {
        override fun parse(args: OpArgs) = Open(findProjectFile(File(args.string("path"))))
        override fun run(session: EditorSession, args: Open): OpResult {
            session.disk.refuseIfChanged(session.scenes.filter { it.isDirty })
            session.execute(OpenProjectFileCommand(session.projects, args.file, args.prepared))
            return session.opened()
        }
    }

    val close = object : Operation<Unit>("project.unload", "Closes the session's project; unsaved changes are lost", OpKind.FILE) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            session.disk.refuseIfChanged(session.scenes.filter { it.isDirty })
            session.execute(CloseProjectCommand(session.projects))
            return OpResult.Ok()
        }
    }

    data class Create(val request: NewProject, val preparedDir: File? = null, val prepared: PreparedProject? = null)

    val create = object : Operation<Create>(
        "project.create", "Creates a project from a template and opens it in this session", OpKind.FILE,
        listOf(
            OpParam("name", OpParamType.STRING, required = true, doc = "Project name; also its folder name"),
            OpParam("folder", OpParamType.PATH, required = true, doc = "Folder the project folder is created in"),
            OpParam("template", OpParamType.STRING, required = false, doc = "Template id (default ${TemplateRegistry.DEFAULT_ID})"),
            OpParam("targetFps", OpParamType.INT, required = false, doc = "Frame cap, 0 = uncapped"),
            OpParam("physicsBackend", OpParamType.STRING, required = false, doc = PhysicsBackend.entries.joinToString("|")),
            OpParam("graphicsBackend", OpParamType.STRING, required = false, doc = GraphicsBackend.entries.joinToString("|")),
            OpParam("copyEngineDefaults", OpParamType.BOOL, required = false, doc = "Copy the engine defaults into the project (default true)"),
            OpParam("includeAiFiles", OpParamType.BOOL, required = false, doc = "Add the AI files: AGENTS.md, skills, agents and the MCP config (default true, as in the editor's New Project wizard)"),
            OpParam("versionControl", OpParamType.BOOL, required = false, doc = "Start a git repository"),
            OpParam("splashImage", OpParamType.PATH, required = false, doc = "PNG or JPG splash image"),
        ),
    ) {
        override fun parse(args: OpArgs): Create {
            val defaults = NewProjectSettings()
            val settings = NewProjectSettings(
                template = args.optString("template") ?: defaults.template,
                targetFps = args.int("targetFps", defaults.targetFps),
                physicsBackend = args.optString("physicsBackend")?.let { args.enum<PhysicsBackend>("physicsBackend") } ?: defaults.physicsBackend,
                graphicsBackend = args.optString("graphicsBackend")?.let { args.enum<GraphicsBackend>("graphicsBackend") } ?: defaults.graphicsBackend,
                includeAiFiles = args.bool("includeAiFiles", true),
                splashImage = args.optString("splashImage")?.let(::File),
                copyEngineDefaults = args.bool("copyEngineDefaults", defaults.copyEngineDefaults),
                versionControl = args.bool("versionControl", defaults.versionControl),
            )
            settings.problems().firstOrNull()?.let { throw OpFailure(it) }
            return Create(NewProject(args.string("name"), args.string("folder"), settings))
        }

        override fun run(session: EditorSession, args: Create): OpResult {
            session.disk.refuseIfChanged(session.scenes.filter { it.isDirty })
            session.execute(CreateProjectCommand(args.request, session.projects, args.preparedDir, args.prepared))
            return session.opened()
        }
    }

    val all: List<Operation<*>> = listOf(open, close, create)
}

object ProjectFileOps {
    data class Target(val path: String, val checked: Boolean = false)

    private fun EditorSession.resolve(target: Target): String {
        if (!target.checked) return target.path
        val opened = projects.getProjectDirectory()?.absoluteFile?.normalize() ?: throw OpFailure("No project is open")
        val root = opened.canonicalFile
        val file = File(target.path).let { if (it.isAbsolute) it else File(root, target.path) }.canonicalFile
        if (file == root || !file.startsWith(root)) throw OpFailure("'${target.path}' is not inside the project folder")
        return File(opened, file.relativeTo(root).path).path
    }

    private fun EditorSession.followScenes(): (File, File) -> Unit {
        val files = OpenSceneFiles(engine).also { it.flushSaves() }
        return { from, to ->
            SceneFileMoves.moved(from, to, projects, engine.sceneManager)
            files.moved(from, to)
        }
    }

    private val PATH = OpParam("path", OpParamType.PATH, required = true, doc = "Path relative to the project folder")

    private fun EditorSession.fileResult(path: String) = OpResult.Ok(buildJsonObject { put("path", path) })

    data class Create(val target: Target, val directory: Boolean, val content: String? = null)

    val create = object : Operation<Create>(
        "file.create", "Creates a file (with optional text) or a folder in the project", OpKind.FILE,
        listOf(
            PATH,
            OpParam("directory", OpParamType.BOOL, required = false, doc = "Create a folder (default false)"),
            OpParam("content", OpParamType.STRING, required = false, doc = "Text of the new file"),
        ),
    ) {
        override fun parse(args: OpArgs) = Create(Target(args.string("path"), checked = true), args.bool("directory", false), args.optString("content"))
        override fun run(session: EditorSession, args: Create): OpResult {
            val path = session.resolve(args.target)
            session.execute(CreateFileCommand(path, args.directory, session.engine.logger, args.content))
            return session.fileResult(path)
        }
    }

    data class Rename(val target: Target, val newName: String)

    val rename = object : Operation<Rename>(
        "file.rename", "Renames a file or folder in place; its asset GUID is kept", OpKind.FILE,
        listOf(PATH, OpParam("newName", OpParamType.STRING, required = true, doc = "New file name, without a folder")),
    ) {
        override fun parse(args: OpArgs): Rename {
            val name = args.string("newName")
            if (name.isBlank() || name.contains('/') || name.contains('\\') || name == "." || name == "..") throw OpFailure("'newName' must be a plain file name")
            return Rename(Target(args.string("path"), checked = true), name)
        }
        override fun run(session: EditorSession, args: Rename): OpResult {
            val path = session.resolve(args.target)
            val registry = session.projects.assetRegistry()
            val logger = session.engine.logger
            session.execute(RenameFileCommand(path, args.newName, logger, registry, session.followScenes()))
            return session.fileResult(path)
        }
    }

    data class Move(val target: Target, val targetDir: Target)

    val move = object : Operation<Move>(
        "file.move", "Moves a file or folder into another project folder; its asset GUID is kept", OpKind.FILE,
        listOf(PATH, OpParam("targetDir", OpParamType.PATH, required = true, doc = "Destination folder, relative to the project folder")),
    ) {
        override fun parse(args: OpArgs) = Move(Target(args.string("path"), checked = true), Target(args.string("targetDir"), checked = true))
        override fun run(session: EditorSession, args: Move): OpResult {
            val path = session.resolve(args.target)
            val dir = session.resolve(args.targetDir)
            val registry = session.projects.assetRegistry()
            session.execute(MoveFileCommand(path, dir, session.engine.logger, registry, session.followScenes()))
            return session.fileResult(path)
        }
    }

    data class Delete(val target: Target, val onlyUnused: Boolean = false, val findUsers: Boolean = true)

    val delete = object : Operation<Delete>(
        "file.delete",
        "Deletes a file or folder from the project (undo restores it); 'usedBy' in the result lists the scenes and " +
            "other files that still use it",
        OpKind.FILE,
        listOf(
            PATH,
            OpParam(
                "onlyUnused", OpParamType.BOOL, required = false,
                doc = "Fail and name the users when a scene or another file uses it (default false)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) =
            Delete(Target(args.string("path"), checked = true), args.bool("onlyUnused", false))

        override fun run(session: EditorSession, args: Delete): OpResult {
            val path = session.resolve(args.target)
            val users = if (args.findUsers) AssetUsers.search(session, File(path))?.invoke().orEmpty() else emptyList()
            if (args.onlyUnused && users.isNotEmpty()) {
                throw OpFailure("'${args.target.path}' is used by ${users.joinToString()}: nothing was deleted")
            }
            session.execute(DeleteFileCommand(path, session.engine.logger, session.projects.assetRegistry()))
            return OpResult.Ok(
                buildJsonObject {
                    put("path", path)
                    if (users.isNotEmpty()) put("usedBy", JsonArray(users.map(::JsonPrimitive)))
                },
            )
        }
    }

    val all: List<Operation<*>> = listOf(create, rename, move, delete)
}

object ExportOps {
    data class Export(
        val options: ExportOptions,
        val save: Boolean = true,
        val gameJarPath: () -> String? = { null },
        val onProgress: (ExportProgress) -> Unit = {},
        val onResult: (ExportResult) -> Unit = {},
        val androidSdkPath: () -> String? = { null },
        val keystorePasswords: KeystorePasswords? = null,
        val android: AndroidPackaging = AndroidPackaging(),
        val androidFormat: AndroidFormat = AndroidFormat.APK,
        val excludedScenes: ProjectExporter.(Project, ExportOptions) -> Set<String> =
            { _, options -> options.excludedScenes },
        val cancellation: ExportCancellation = ExportCancellation(),
    )

    val export = object : Operation<Export>(
        "project.export", "Saves the session's edits, then validates, packs and exports the game", OpKind.FILE,
        listOf(
            OpParam("target", OpParamType.STRING, required = false, doc = "${ExportTarget.entries.joinToString("|")} (default ${ExportOptions().target})"),
            OpParam(
                "outputDir", OpParamType.PATH, required = false,
                doc = "Output folder; a relative one is in the project folder (default: the project's Builds folder)",
            ),
            OpParam("mode", OpParamType.STRING, required = false, doc = BuildMode.entries.joinToString("|")),
            OpParam("launcher", OpParamType.STRING, required = false, doc = GameLauncher.entries.joinToString("|")),
            OpParam("compress", OpParamType.BOOL, required = false, doc = "Compress the pack (default true)"),
            OpParam("onlyReferenced", OpParamType.BOOL, required = false, doc = "Pack only referenced assets (default true)"),
            OpParam("embedPack", OpParamType.BOOL, required = false, doc = "Put the pack inside the game jar"),
            OpParam(
                "server", OpParamType.BOOL, required = false,
                doc = "Also write server/ (dedicated server jar, start scripts, server.properties); desktop targets",
            ),
            SceneFileArguments.EXCLUDED,
            OpParam("androidSdk", OpParamType.PATH, required = false, doc = ANDROID_SDK_DOC),
            OpParam(
                "androidFormat", OpParamType.STRING, required = false,
                doc = "Android target only: ${AndroidFormat.entries.joinToString("|")} (default APK; AAB is the App Bundle for Google Play, needs the project's upload keystore)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Export {
            val d = ExportOptions()
            val sdk = args.optString("androidSdk")
            val format = args.optString("androidFormat")?.let { args.enum<AndroidFormat>("androidFormat") }
                ?: AndroidFormat.APK
            val leftOut = SceneFileArguments.parseExcluded(args)
            return Export(ExportOptions(
                target = args.optString("target")?.let { args.enum<ExportTarget>("target") } ?: d.target,
                compress = args.bool("compress", d.compress),
                onlyReferenced = args.bool("onlyReferenced", d.onlyReferenced),
                outputDir = args.optString("outputDir") ?: d.outputDir,
                mode = args.optString("mode")?.let { args.enum<BuildMode>("mode") } ?: d.mode,
                launcher = args.optString("launcher")?.let { args.enum<GameLauncher>("launcher") } ?: d.launcher,
                embedPack = args.bool("embedPack", d.embedPack),
                server = args.bool("server", d.server),
            ), androidSdkPath = { sdk }, androidFormat = format, excludedScenes = { project, options ->
                SceneFileArguments.leftOut(project, leftOut) { sceneFiles(project, options) }
            })
        }

        override fun run(session: EditorSession, args: Export): OpResult {
            val project = session.project
            if (args.save) session.save(waitForFiles = true)
            val locator = ExportWizard.gameJarLocator(args.gameJarPath)
            val resolved = args.options.outputDir?.takeIf { it.isNotBlank() && !File(it).isAbsolute }
                ?.let { args.options.copy(outputDir = File(session.projectFile.parentFile, it).normalize().path) }
                ?: args.options
            val exporter = ProjectExporter(session.engine.logger, gameJarSearch = locator::locate)
            val options = resolved.copy(excludedScenes = args.excludedScenes(exporter, project, resolved))
            val android = options.target == ExportTarget.ANDROID
            val packProgress: (ExportProgress) -> Unit = { if (!android || it.step != ExportStep.DONE) args.onProgress(it) }
            val packed = exporter.export(project, options, args.cancellation, packProgress)
            val result = if (android && packed.success) {
                val passwords = args.keystorePasswords ?: KeystorePasswords.fromEnvironment()
                val build = AndroidBuild(project, packed, args.androidSdkPath(), passwords, args.androidFormat)
                args.android.assemble(build, session.engine.logger, args.cancellation, args.onProgress)
            } else packed
            args.onResult(result)
            if (result.failure != null) {
                val why = result.detail?.let { ExportDetailText.english(it, result.detailArgs) }
                    ?: result.detailArgs.joinToString()
                throw OpFailure("Export failed: ${result.failure} ${result.detail ?: ""} $why".trim())
            }
            return OpResult.Ok(buildJsonObject {
                put("outputDir", result.outputDir.path)
                put("assets", result.assetCount)
                put("packedBytes", result.packedBytes)
                result.launcher?.let { put(launcherKey(android, it), it.path) }
                if (android && args.androidFormat == AndroidFormat.AAB) {
                    File(result.outputDir, AndroidExport.playIconName(project)).takeIf { it.isFile }?.let { put("playIcon", it.path) }
                }
                putJsonArray("warnings") {
                    result.warnings.forEach { add(JsonPrimitive(ExportDetailText.english(it))) }
                }
            })
        }
    }

    data class InstallAndroid(
        val apk: File? = null,
        val androidSdkPath: () -> String? = { null },
        val device: String? = null,
        val installer: AdbInstaller = AdbInstaller(),
    )

    val installAndroid = object : Operation<InstallAndroid>(
        "project.installAndroid", "Installs the Android export on the connected device or emulator (adb install)", OpKind.FILE,
        listOf(
            OpParam("apk", OpParamType.PATH, required = false, doc = "The APK (default: <project>/Builds/android/<name>.apk)"),
            OpParam("androidSdk", OpParamType.PATH, required = false, doc = ANDROID_SDK_DOC),
            OpParam("device", OpParamType.STRING, required = false, doc = "Device serial from `adb devices`; needed only when several are connected"),
        ),
    ) {
        override fun parse(args: OpArgs): InstallAndroid {
            val sdk = args.optString("androidSdk")
            return InstallAndroid(args.optString("apk")?.let(::File), androidSdkPath = { sdk }, device = args.optString("device"))
        }

        override fun run(session: EditorSession, args: InstallAndroid): OpResult {
            val project = session.project
            val apk = args.apk?.let { given ->
                File(session.projectFile.parentFile, given.path).takeIf { !given.isAbsolute && it.isFile } ?: given
            } ?: defaultApk(project)
            val sdkPath = args.androidSdkPath()
            val sdk = AndroidExport.sdkDir(sdkPath) ?: throw OpFailure("No Android SDK found in ${AndroidExport.sdkSearched(sdkPath)}")
            val output = try {
                args.installer.install(sdk, apk, args.device)
            } catch (e: IOException) {
                throw OpFailure(e.message ?: "adb install failed")
            }
            session.engine.logger.logEditor("Installed ${apk.path} on the device", LogLevel.INFO)
            return OpResult.Ok(buildJsonObject {
                put("apk", apk.path)
                put("packageId", AndroidExport.packageId(project))
                put("output", output)
            })
        }
    }

    fun defaultApk(project: Project): File =
        File(ProjectExporter.outputDir(project, ExportOptions(target = ExportTarget.ANDROID)), AndroidExport.apkName(project))

    private fun launcherKey(android: Boolean, file: File): String = when {
        !android -> "launcher"
        file.extension == "aab" -> "bundle"
        else -> "apk"
    }

    private const val ANDROID_SDK_DOC = "Android SDK folder (default: ANDROID_HOME, ANDROID_SDK_ROOT, then %LOCALAPPDATA%\\Android\\Sdk)"

    val all: List<Operation<*>> = listOf(export, installAndroid)
}
