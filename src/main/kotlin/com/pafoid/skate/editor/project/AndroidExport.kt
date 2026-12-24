package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.export.android.AabAssembler
import com.pafoid.skate.engine.export.android.AndroidApp
import com.pafoid.skate.engine.export.android.ApkAssembler
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.export.android.ApkTools
import com.pafoid.skate.engine.export.android.BundleSigner
import com.pafoid.skate.engine.export.android.D8
import com.pafoid.skate.engine.export.android.PlayListing
import com.pafoid.skate.engine.export.android.androidSdkDir
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.ExportCancellation
import com.pafoid.skate.engine.utils.ExportCancelledException
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportNotice
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ExportWarning
import com.pafoid.skate.engine.utils.GameJarLocator
import com.pafoid.skate.engine.utils.GameJarSearch
import com.pafoid.skate.engine.utils.JPackageLauncher
import com.pafoid.skate.engine.utils.steps
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

class KeystorePasswords(val store: CharArray, val key: CharArray = store) {
    companion object {
        fun fromEnvironment(env: (String) -> String? = System::getenv): KeystorePasswords? {
            val store = env(ApkTools.STORE_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: return null
            val key = env(ApkTools.KEY_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: store
            return KeystorePasswords(store.toCharArray(), key.toCharArray())
        }
    }
}

enum class AndroidFormat {
    APK, AAB;

    val templateName: String
        get() = if (this == AAB) AndroidExport.BUNDLE_TEMPLATE_NAME else GameJarLocator.ANDROID_TEMPLATE_NAME
}

object AndroidExport {
    const val SDK_SEARCH = "%ANDROID_HOME%; %ANDROID_SDK_ROOT%; %LOCALAPPDATA%\\Android\\Sdk"

    const val BUNDLE_TEMPLATE_NAME = "skate-player.aab"

    fun sdkDir(configured: String?, env: (String) -> String? = System::getenv): File? {
        val path = configured?.trim().orEmpty()
        return if (path.isNotEmpty()) File(path).takeIf { it.isDirectory } else androidSdkDir(env)
    }

    fun sdkSearched(configured: String?): String = configured?.trim()?.takeIf { it.isNotEmpty() } ?: SDK_SEARCH

    fun templateSearch(format: AndroidFormat = AndroidFormat.APK): GameJarSearch =
        ExportWizard.gameJarLocator { null }.locate(format.templateName)

    fun apkName(project: Project): String = JPackageLauncher.exeName(project.name) + ".apk"

    fun bundleName(project: Project): String = JPackageLauncher.exeName(project.name) + ".aab"

    fun playIconName(project: Project): String = JPackageLauncher.exeName(project.name) + "-play-icon.png"

    fun packageId(project: Project): String =
        project.android.packageId.trim().ifEmpty { AndroidApp.defaultPackageId(project.name) }

    fun app(project: Project, icon: ByteArray? = null): AndroidApp = AndroidApp.of(project, packageId(project), icon)

    fun keystoreFile(project: Project): File? {
        val path = project.android.keystorePath.trim().ifEmpty { return null }
        return File(path).takeIf { it.isAbsolute } ?: File(project.getProjectDirectory(), path)
    }

    fun signing(project: Project, passwords: KeystorePasswords?): ApkSigning {
        val keystore = keystoreFile(project) ?: return ApkSigning.debug()
        val alias = project.android.keyAlias.trim().ifEmpty { throw IOException("the project keystore has no key alias (Project Settings > Android)") }
        passwords ?: throw IOException("no password for the keystore ${keystore.path}: type it in the Export window, or set ${ApkTools.STORE_PASSWORD_ENV}")
        return ApkSigning(keystore, alias, passwords.store, passwords.key)
    }

    fun usesDebugKeystore(project: Project, debugKeystore: File = ApkSigning.debugKeystore()): Boolean {
        val keystore = keystoreFile(project) ?: return true
        return sameFile(keystore, debugKeystore) || project.android.keyAlias.trim() == ApkSigning.DEBUG_ALIAS
    }

    fun bundleSigning(project: Project, passwords: KeystorePasswords?, debugKeystore: File = ApkSigning.debugKeystore()): ApkSigning {
        if (usesDebugKeystore(project, debugKeystore)) throw AndroidExportException(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE)
        return signing(project, passwords)
    }

    private fun sameFile(a: File, b: File): Boolean =
        runCatching { a.canonicalFile == b.canonicalFile }.getOrDefault(a.absoluteFile == b.absoluteFile)
}

class AndroidExportException(val detail: ExportDetail, val args: List<String> = emptyList()) : IOException(detail.key)

fun interface ApkBuilder {
    fun build(template: File, pack: File, app: AndroidApp, signing: ApkSigning, output: File, sdk: File): File

    companion object {
        val Sdk = ApkBuilder { template, pack, app, signing, output, sdk ->
            val d8 = D8.fromSdk(sdk) ?: throw IOException("no build-tools with lib/d8.jar in ${sdk.path}")
            val tools = ApkTools.fromSdk(sdk) ?: throw IOException("no build-tools with zipalign and lib/apksigner.jar in ${sdk.path}")
            ApkAssembler(d8, tools).assemble(template, pack, app, signing, output).apk
        }
    }
}

fun interface BundleBuilder {
    fun build(template: File, pack: File, app: AndroidApp, signing: ApkSigning, output: File, sdk: File): File

    companion object {
        val Sdk = BundleBuilder { template, pack, app, signing, output, sdk ->
            val d8 = D8.fromSdk(sdk) ?: throw IOException("no build-tools with lib/d8.jar in ${sdk.path}")
            val signer = BundleSigner.find() ?: throw IOException("no jarsigner: run the editor on a JDK, or set JAVA_HOME to one")
            AabAssembler(d8, signer).assemble(template, pack, app, signing, output).bundle
        }
    }
}

class AndroidBuild(
    val project: Project,
    val packed: ExportResult,
    val sdkPath: String?,
    val passwords: KeystorePasswords?,
    val format: AndroidFormat = AndroidFormat.APK,
) {
    val isBundle: Boolean get() = format == AndroidFormat.AAB
}

class AndroidPackaging(
    private val builder: ApkBuilder = ApkBuilder.Sdk,
    private val templateSearch: () -> GameJarSearch = { AndroidExport.templateSearch(AndroidFormat.APK) },
    private val bundleBuilder: BundleBuilder = BundleBuilder.Sdk,
    private val bundleTemplateSearch: () -> GameJarSearch = { AndroidExport.templateSearch(AndroidFormat.AAB) },
    private val debugKeystore: () -> File = { ApkSigning.debugKeystore() },
    private val env: (String) -> String? = System::getenv,
) {
    @Suppress("TooGenericExceptionCaught")
    fun assemble(
        build: AndroidBuild,
        logger: LoggerService,
        cancellation: ExportCancellation = ExportCancellation(),
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportResult {
        val work = File(build.packed.outputDir, WORK_DIR)
        return try {
            requireUploadKeystore(build)
            val sdk = AndroidExport.sdkDir(build.sdkPath, env)
                ?: throw AndroidExportException(ExportDetail.ANDROID_SDK_MISSING, listOf(AndroidExport.sdkSearched(build.sdkPath)))
            val template = findTemplate(build)
            val steps = ExportOptions(target = ExportTarget.ANDROID).steps
            onProgress(ExportProgress(ExportStep.ASSEMBLING_APK, 0f, template.path, steps = steps))
            cancellation.check()
            work.mkdirs()
            val result = packaged(build, template, sdk, cancellation, logger)
            onProgress(ExportProgress(ExportStep.DONE, 1f, steps = steps))
            result
        } catch (_: ExportCancelledException) {
            build.packed.copy(failure = ExportFailure.CANCELLED, launcher = null)
        } catch (e: AndroidExportException) {
            failed(build, logger, e.detail, e.args)
        } catch (e: Exception) {
            failed(build, logger, ExportDetail.ANDROID_FAILED, listOf(e.message ?: e.javaClass.simpleName))
        } finally {
            work.deleteRecursively()
        }
    }

    private fun failed(
        build: AndroidBuild,
        logger: LoggerService,
        detail: ExportDetail,
        args: List<String>,
    ): ExportResult {
        logger.logEditor("Android export failed ($detail): ${args.joinToString()}", LoggerService.LogLevel.ERROR)
        return build.packed.copy(
            failure = ExportFailure.ANDROID_FAILED,
            detail = detail,
            detailArgs = args,
            launcher = null,
        )
    }

    private fun requireUploadKeystore(build: AndroidBuild) {
        if (build.isBundle && AndroidExport.usesDebugKeystore(build.project, debugKeystore())) {
            throw AndroidExportException(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE)
        }
    }

    private fun findTemplate(build: AndroidBuild): File {
        val search = if (build.isBundle) bundleTemplateSearch() else templateSearch()
        return search.jar?.takeIf { it.isFile } ?: throw AndroidExportException(
            if (build.isBundle) ExportDetail.ANDROID_BUNDLE_TEMPLATE_MISSING else ExportDetail.ANDROID_TEMPLATE_MISSING,
            listOf(search.searched.joinToString("; ") { it.path }.ifEmpty { "-" }),
        )
    }

    private fun packaged(
        build: AndroidBuild,
        template: File,
        sdk: File,
        cancellation: ExportCancellation,
        logger: LoggerService,
    ): ExportResult {
        val project = build.project
        val outputDir = build.packed.outputDir
        val work = File(outputDir, WORK_DIR)
        val projectIcon = icon(project, logger)
        val hasIcons = projectIcon == null || hasLauncherIcons(build, template, logger)
        val app = AndroidExport.app(project, projectIcon?.takeIf { hasIcons })
        val pack = File(outputDir, AssetsPacker.BIN_FILE)
        val output = if (build.isBundle) {
            val signing = AndroidExport.bundleSigning(project, build.passwords, debugKeystore())
            bundleBuilder.build(template, pack, app, signing, File(work, AndroidExport.bundleName(project)), sdk)
        } else {
            val signing = AndroidExport.signing(project, build.passwords)
            builder.build(template, pack, app, signing, File(work, AndroidExport.apkName(project)), sdk)
        }
        val built = replacePrevious(output, outputDir, cancellation)
        if (build.isBundle) writePlayIcon(project, projectIcon, outputDir, logger)
        logger.logEditor("Android export: ${built.path} (${app.packageId} ${app.versionName})", LoggerService.LogLevel.INFO)
        val iconNotice = ExportNotice(ExportWarning.ANDROID_ICON_NOT_APPLIED, listOf(template.path))
        val notices = listOfNotNull(iconNotice.takeUnless { hasIcons })
        return build.packed.copy(launcher = built, warnings = build.packed.warnings + notices)
    }

    private fun hasLauncherIcons(build: AndroidBuild, template: File, logger: LoggerService): Boolean {
        val found = if (build.isBundle) {
            AabAssembler.hasLauncherIcons(template)
        } else {
            ApkAssembler.hasLauncherIcons(template)
        }
        if (!found) {
            val why = "has no ic_launcher PNG (by path or in resources.arsc): the APK keeps its icon"
            logger.logEditor("The template APK ${template.path} $why", LoggerService.LogLevel.WARN)
        }
        return found
    }

    private fun replacePrevious(built: File, outputDir: File, cancellation: ExportCancellation): File {
        cancellation.check()
        val target = File(outputDir, built.name)
        Files.move(built.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return target
    }

    private fun writePlayIcon(project: Project, icon: ByteArray?, outputDir: File, logger: LoggerService) {
        val file = File(outputDir, AndroidExport.playIconName(project))
        file.delete()
        icon ?: return
        runCatching { file.writeBytes(PlayListing.icon(icon)) }
            .onFailure { logger.logEditor("Could not write the Play listing icon ${file.path}: ${it.message}", LoggerService.LogLevel.WARN) }
    }

    private fun icon(project: Project, logger: LoggerService): ByteArray? = runCatching {
        val packer = AssetsPacker(logger)
        packer.artFile(project, packer.art(project).iconPath)?.takeIf { it.extension.lowercase() in ICON_EXTENSIONS }?.readBytes()
    }.getOrNull()

    private companion object {
        const val WORK_DIR = ".skate-android"
        val ICON_EXTENSIONS = setOf("png", "jpg", "jpeg")
    }
}

class AdbInstaller(private val run: (List<String>) -> Pair<Int, String> = ::runTool) {

    fun adb(sdk: File): File {
        val tools = File(sdk, "platform-tools")
        return File(tools, "adb.exe").takeIf { it.isFile } ?: File(tools, "adb")
    }

    fun command(adb: File, apk: File, device: String?): List<String> = buildList {
        add(adb.path)
        device?.trim()?.takeIf { it.isNotEmpty() }?.let { add("-s"); add(it) }
        add("install")
        add("-r")
        add(apk.path)
    }

    fun install(sdk: File, apk: File, device: String? = null): String {
        if (!apk.isFile) throw IOException("no APK at ${apk.path}: export the project for Android first")
        val adb = adb(sdk)
        if (!adb.isFile) throw IOException("no adb in ${adb.parent}: install the SDK's platform-tools")
        val (exit, output) = run(command(adb, apk, device))
        if (exit != 0 || FAILURE.containsMatchIn(output)) throw IOException("adb install failed (exit $exit): ${output.trim()}")
        return output.trim()
    }

    private companion object {
        val FAILURE = Regex("^Failure", RegexOption.MULTILINE)
        const val TIMEOUT_SECONDS = 300L

        fun runTool(command: List<String>): Pair<Int, String> {
            val log = Files.createTempFile("skate-adb", ".log").toFile()
            try {
                val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start()
                if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    throw IOException("adb did not finish within $TIMEOUT_SECONDS s")
                }
                return process.exitValue() to log.readText()
            } finally {
                log.delete()
            }
        }
    }
}
