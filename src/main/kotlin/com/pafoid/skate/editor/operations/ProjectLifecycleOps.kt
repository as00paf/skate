package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CloseProjectCommand
import com.pafoid.skate.editor.commands.project.CreateFileCommand
import com.pafoid.skate.editor.commands.project.CreateProjectCommand
import com.pafoid.skate.editor.commands.project.DeleteFileCommand
import com.pafoid.skate.editor.commands.project.MoveFileCommand
import com.pafoid.skate.editor.commands.project.OpenProjectFileCommand
import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.RenameFileCommand
import com.pafoid.skate.editor.events.ProjectEvent.CreateProjectRequested
import com.pafoid.skate.editor.project.AdbInstaller
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.AndroidPackaging
import com.pafoid.skate.editor.project.ExportDetailText
import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.utils.BuildMode
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameLauncher
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateRegistry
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

/** Opening, creating and closing projects (the editor's project wizard and File menu). */
object ProjectLifecycleOps {
    /** [prepared]: the editor reads the project behind its loading screen first; tools leave it null. */
    data class Open(val file: File, val prepared: PreparedProject? = null)

    val open = object : Operation<Open>(
        "project.load", "Loads another project into this session; the open one is closed first", OpKind.FILE,
        listOf(OpParam("path", OpParamType.PATH, required = true, doc = "A .skateproject file or its folder")),
    ) {
        override fun parse(args: OpArgs) = Open(findProjectFile(File(args.string("path"))))
        override fun run(session: EditorSession, args: Open): OpResult {
            session.execute(OpenProjectFileCommand(session.projects, args.file, args.prepared))
            return session.opened()
        }
    }

    val close = object : Operation<Unit>("project.unload", "Closes the session's project; unsaved changes are lost", OpKind.FILE) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            session.execute(CloseProjectCommand(session.projects))
            return OpResult.Ok()
        }
    }

    /** [preparedDir] and [prepared]: the editor builds the project behind its loading screen first. */
    data class Create(val request: CreateProjectRequested, val preparedDir: File? = null, val prepared: PreparedProject? = null)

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
            return Create(CreateProjectRequested(args.string("name"), args.string("folder"), settings))
        }

        override fun run(session: EditorSession, args: Create): OpResult {
            session.execute(CreateProjectCommand(args.request, session.projects, args.preparedDir, args.prepared))
            return session.opened()
        }
    }

    val all: List<Operation<*>> = listOf(open, close, create)
}

/**
 * Project files (the Asset Browser): create, rename, move, delete. Tools give paths relative to the project folder and
 * cannot reach outside it; the editor passes the browser's own paths.
 */
object ProjectFileOps {
    /** [checked]: a tool path, resolved against the project folder and kept inside it. */
    data class Target(val path: String, val checked: Boolean = false)

    private fun EditorSession.resolve(target: Target): String {
        if (!target.checked) return target.path
        val root = projects.getProjectDirectory()?.canonicalFile ?: throw OpFailure("No project is open")
        val file = File(target.path).let { if (it.isAbsolute) it else File(root, target.path) }.canonicalFile
        if (file == root || !file.startsWith(root)) throw OpFailure("'${target.path}' is not inside the project folder")
        return file.path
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
            session.execute(RenameFileCommand(path, args.newName, session.engine.logger, session.projects.assetRegistry()))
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
            session.execute(MoveFileCommand(path, dir, session.engine.logger, session.projects.assetRegistry()))
            return session.fileResult(path)
        }
    }

    val delete = object : Operation<Target>(
        "file.delete", "Deletes a file or folder from the project (undo restores it)", OpKind.FILE, listOf(PATH),
    ) {
        override fun parse(args: OpArgs) = Target(args.string("path"), checked = true)
        override fun run(session: EditorSession, args: Target): OpResult {
            val path = session.resolve(args)
            session.execute(DeleteFileCommand(path, session.engine.logger, session.projects.assetRegistry()))
            return session.fileResult(path)
        }
    }

    val all: List<Operation<*>> = listOf(create, rename, move, delete)
}

/** Export (the editor's Export dialog): validate, pack and build the game; for Android, assemble the APK or App Bundle and install the APK. */
object ExportOps {
    /**
     * [save]: write the project first (the editor saves on its main thread before exporting in the background).
     * [gameJarPath]: the editor's configured game jar. [onResult] receives the full result (the editor's dialog).
     * [androidSdkPath]: the SDK preference (null or blank finds it); [keystorePasswords]: null reads the environment.
     * [androidFormat]: an APK, or an App Bundle for Google Play (signed with the project's upload key, never the debug one).
     */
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
        val excludedScenesGiven: Boolean = true,
    )

    val export = object : Operation<Export>(
        "project.export", "Saves, validates, packs and exports the game", OpKind.FILE,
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
            OpParam("excludedScenes", OpParamType.STRING, required = false,
                doc = "Comma-separated scene paths left out (default: the test scenes; empty leaves none out)",
            ),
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
            return Export(ExportOptions(
                target = args.optString("target")?.let { args.enum<ExportTarget>("target") } ?: d.target,
                excludedScenes = args.optString("excludedScenes")?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)?.toSet() ?: d.excludedScenes,
                compress = args.bool("compress", d.compress),
                onlyReferenced = args.bool("onlyReferenced", d.onlyReferenced),
                outputDir = args.optString("outputDir") ?: d.outputDir,
                mode = args.optString("mode")?.let { args.enum<BuildMode>("mode") } ?: d.mode,
                launcher = args.optString("launcher")?.let { args.enum<GameLauncher>("launcher") } ?: d.launcher,
                embedPack = args.bool("embedPack", d.embedPack),
                server = args.bool("server", d.server),
            ), androidSdkPath = { sdk }, androidFormat = format, excludedScenesGiven = args.optString("excludedScenes") != null)
        }

        override fun run(session: EditorSession, args: Export): OpResult {
            val project = session.project
            if (args.save && !session.projects.saveProject()) throw OpFailure(session.projects.lastError ?: "Could not save the project")
            val locator = ExportWizard.gameJarLocator(args.gameJarPath)
            // A relative output folder is the project's: jpackage runs in a work folder, where it would resolve twice.
            val resolved = args.options.outputDir?.takeIf { it.isNotBlank() && !File(it).isAbsolute }
                ?.let { args.options.copy(outputDir = File(session.projectFile.parentFile, it).normalize().path) }
                ?: args.options
            val options = if (args.excludedScenesGiven) {
                resolved
            } else {
                val dir = project.getProjectDirectory()
                val tests = project.testScenes.map { ProjectSceneList.resolve(it, dir).absolutePath }.toSet()
                resolved.copy(excludedScenes = tests)
            }
            val android = options.target == ExportTarget.ANDROID
            // The pack's DONE is not the end of an Android export: the APK or bundle comes next.
            val packProgress: (ExportProgress) -> Unit = { if (!android || it.step != ExportStep.DONE) args.onProgress(it) }
            val packed = ProjectExporter(session.engine.logger, gameJarSearch = locator::locate)
                .export(project, options, packProgress)
            val result = if (android && packed.success) {
                val passwords = args.keystorePasswords ?: KeystorePasswords.fromEnvironment()
                args.android.assemble(project, packed, args.androidSdkPath(), passwords, session.engine.logger, args.androidFormat, args.onProgress)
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

    /** [apk]: null installs the project's last Android export. [installer] runs adb. */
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
            val apk = args.apk ?: defaultApk(project)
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

    /** Where an Android export with the default output folder writes its APK. */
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
