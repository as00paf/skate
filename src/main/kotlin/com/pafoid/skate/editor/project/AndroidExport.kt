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
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportNotice
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportWarning
import com.pafoid.skate.engine.utils.GameJarLocator
import com.pafoid.skate.engine.utils.GameJarSearch
import com.pafoid.skate.engine.utils.JPackageLauncher
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** A project keystore's passwords, typed in the Export window or read from the environment; never saved. */
class KeystorePasswords(val store: CharArray, val key: CharArray = store) {
    companion object {
        /** [ApkTools.STORE_PASSWORD_ENV], and [ApkTools.KEY_PASSWORD_ENV] when the key has its own; null without the first. */
        fun fromEnvironment(env: (String) -> String? = System::getenv): KeystorePasswords? {
            val store = env(ApkTools.STORE_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: return null
            val key = env(ApkTools.KEY_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: store
            return KeystorePasswords(store.toCharArray(), key.toCharArray())
        }
    }
}

/** What an Android export builds: an APK to install on a device, or an App Bundle to upload to Google Play. */
enum class AndroidFormat {
    APK, AAB;

    /** The player template this format is built from, found beside the game jars. */
    val templateName: String get() = if (this == AAB) AndroidExport.BUNDLE_TEMPLATE_NAME else GameJarLocator.ANDROID_TEMPLATE_NAME
}

/** The machine side of an Android export: where the SDK and the player's templates are, and the app's identity. */
object AndroidExport {
    /** Where an unset SDK preference looks, in order. */
    const val SDK_SEARCH = "%ANDROID_HOME%; %ANDROID_SDK_ROOT%; %LOCALAPPDATA%\\Android\\Sdk"

    /** The player's release App Bundle (`:android:playerBundleTemplate`), beside the template APK. */
    const val BUNDLE_TEMPLATE_NAME = "skate-player.aab"

    /** The preference when set (null if it is no folder), else the SDK Android Studio installs. */
    fun sdkDir(configured: String?, env: (String) -> String? = System::getenv): File? {
        val path = configured?.trim().orEmpty()
        return if (path.isNotEmpty()) File(path).takeIf { it.isDirectory } else androidSdkDir(env)
    }

    fun sdkSearched(configured: String?): String = configured?.trim()?.takeIf { it.isNotEmpty() } ?: SDK_SEARCH

    fun templateSearch(format: AndroidFormat = AndroidFormat.APK): GameJarSearch =
        ExportWizard.gameJarLocator { null }.locate(format.templateName)

    fun apkName(project: Project): String = JPackageLauncher.exeName(project.name) + ".apk"

    fun bundleName(project: Project): String = JPackageLauncher.exeName(project.name) + ".aab"

    /** The 512x512 store listing icon written next to the `.aab` ([PlayListing.icon]). */
    fun playIconName(project: Project): String = JPackageLauncher.exeName(project.name) + "-play-icon.png"

    fun packageId(project: Project): String =
        project.android.packageId.trim().ifEmpty { AndroidApp.defaultPackageId(project.name) }

    fun app(project: Project, icon: ByteArray? = null): AndroidApp = AndroidApp.of(project, packageId(project), icon)

    /** A relative keystore path is the project folder's. */
    fun keystoreFile(project: Project): File? {
        val path = project.android.keystorePath.trim().ifEmpty { return null }
        return File(path).takeIf { it.isAbsolute } ?: File(project.getProjectDirectory(), path)
    }

    /** The debug keystore unless the project has its own, which needs [passwords]. */
    fun signing(project: Project, passwords: KeystorePasswords?): ApkSigning {
        val keystore = keystoreFile(project) ?: return ApkSigning.debug()
        val alias = project.android.keyAlias.trim().ifEmpty { throw IOException("the project keystore has no key alias (Project Settings > Android)") }
        passwords ?: throw IOException("no password for the keystore ${keystore.path}: type it in the Export window, or set ${ApkTools.STORE_PASSWORD_ENV}")
        return ApkSigning(keystore, alias, passwords.store, passwords.key)
    }

    /** True when the project has no keystore of its own, or its keystore is the debug one: Google Play refuses both. */
    fun usesDebugKeystore(project: Project, debugKeystore: File = ApkSigning.debugKeystore()): Boolean {
        val keystore = keystoreFile(project) ?: return true
        return sameFile(keystore, debugKeystore) || project.android.keyAlias.trim() == ApkSigning.DEBUG_ALIAS
    }

    /** [signing] for an App Bundle: the project's upload key, never the debug keystore. */
    fun bundleSigning(project: Project, passwords: KeystorePasswords?, debugKeystore: File = ApkSigning.debugKeystore()): ApkSigning {
        if (usesDebugKeystore(project, debugKeystore)) throw AndroidExportException(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE)
        return signing(project, passwords)
    }

    private fun sameFile(a: File, b: File): Boolean =
        runCatching { a.canonicalFile == b.canonicalFile }.getOrDefault(a.absoluteFile == b.absoluteFile)
}

/** An Android export refusal the wizard shows translated: [detail]'s key, filled with [args]. */
class AndroidExportException(val detail: ExportDetail, val args: List<String> = emptyList()) : IOException(detail.key)

/** Builds and signs the APK with the SDK's d8, zipalign and apksigner. */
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

/** Builds and signs the App Bundle with the SDK's d8 and the JDK's jarsigner. */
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

/**
 * Turns a packed Android export ([ExportResult] of the pack) into `<output>/<name>.apk`, or for [AndroidFormat.AAB]
 * `<output>/<name>.aab` and its store listing icon; the file is the result's [ExportResult.launcher].
 */
class AndroidPackaging(
    private val builder: ApkBuilder = ApkBuilder.Sdk,
    private val templateSearch: () -> GameJarSearch = { AndroidExport.templateSearch(AndroidFormat.APK) },
    private val bundleBuilder: BundleBuilder = BundleBuilder.Sdk,
    private val bundleTemplateSearch: () -> GameJarSearch = { AndroidExport.templateSearch(AndroidFormat.AAB) },
    private val debugKeystore: () -> File = { ApkSigning.debugKeystore() },
    private val env: (String) -> String? = System::getenv,
) {
    fun assemble(
        project: Project,
        packed: ExportResult,
        sdkPath: String?,
        passwords: KeystorePasswords?,
        logger: LoggerService,
        format: AndroidFormat = AndroidFormat.APK,
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportResult {
        val failWith = { detail: ExportDetail, args: List<String> ->
            logger.logEditor("Android export failed ($detail): ${args.joinToString()}", LoggerService.LogLevel.ERROR)
            packed.copy(failure = ExportFailure.ANDROID_FAILED, detail = detail, detailArgs = args, launcher = null)
        }
        val fail = { detail: ExportDetail, arg: String -> failWith(detail, listOf(arg)) }
        val bundle = format == AndroidFormat.AAB
        if (bundle && AndroidExport.usesDebugKeystore(project, debugKeystore())) return failWith(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE, emptyList())
        val sdk = AndroidExport.sdkDir(sdkPath, env) ?: return fail(ExportDetail.ANDROID_SDK_MISSING, AndroidExport.sdkSearched(sdkPath))
        val search = if (bundle) bundleTemplateSearch() else templateSearch()
        val searched = search.searched.joinToString("; ") { it.path }.ifEmpty { "-" }
        val template = search.jar?.takeIf { it.isFile }
            ?: return fail(if (bundle) ExportDetail.ANDROID_BUNDLE_TEMPLATE_MISSING else ExportDetail.ANDROID_TEMPLATE_MISSING, searched)
        onProgress(ExportProgress(ExportStep.ASSEMBLING_APK, 0f, template.path))
        return try {
            val notices = mutableListOf<ExportNotice>()
            val projectIcon = icon(project, logger)
            val icon = projectIcon?.takeIf {
                (if (bundle) AabAssembler.hasLauncherIcons(template) else ApkAssembler.hasLauncherIcons(template)).also { found ->
                    if (!found) {
                        logger.logEditor("The template APK ${template.path} has no ic_launcher PNG (by path or in resources.arsc): the APK keeps its icon", LoggerService.LogLevel.WARN)
                        notices += ExportNotice(ExportWarning.ANDROID_ICON_NOT_APPLIED, listOf(template.path))
                    }
                }
            }
            val app = AndroidExport.app(project, icon)
            val pack = File(packed.outputDir, AssetsPacker.BIN_FILE)
            val built = if (bundle) {
                val output = File(packed.outputDir, AndroidExport.bundleName(project))
                bundleBuilder.build(template, pack, app, AndroidExport.bundleSigning(project, passwords, debugKeystore()), output, sdk)
                    .also { writePlayIcon(project, projectIcon, packed.outputDir, logger) }
            } else {
                val output = File(packed.outputDir, AndroidExport.apkName(project))
                builder.build(template, pack, app, AndroidExport.signing(project, passwords), output, sdk)
            }
            logger.logEditor("Android export: ${built.path} (${app.packageId} ${app.versionName})", LoggerService.LogLevel.INFO)
            onProgress(ExportProgress(ExportStep.DONE, 1f))
            packed.copy(launcher = built, warnings = packed.warnings + notices)
        } catch (e: AndroidExportException) {
            failWith(e.detail, e.args)
        } catch (e: Exception) {
            fail(ExportDetail.ANDROID_FAILED, e.message ?: e.javaClass.simpleName)
        }
    }

    /** Google Play's 512x512 listing icon from the project's icon; none when the project keeps the engine's. */
    private fun writePlayIcon(project: Project, icon: ByteArray?, outputDir: File, logger: LoggerService) {
        val file = File(outputDir, AndroidExport.playIconName(project))
        file.delete()
        icon ?: return
        runCatching { file.writeBytes(PlayListing.icon(icon)) }
            .onFailure { logger.logEditor("Could not write the Play listing icon ${file.path}: ${it.message}", LoggerService.LogLevel.WARN) }
    }

    /** The project's PNG or JPEG icon; null keeps the template's (an engine default or another format). */
    private fun icon(project: Project, logger: LoggerService): ByteArray? = runCatching {
        val packer = AssetsPacker(logger)
        packer.artFile(project, packer.art(project).iconPath)?.takeIf { it.extension.lowercase() in ICON_EXTENSIONS }?.readBytes()
    }.getOrNull()

    private companion object {
        val ICON_EXTENSIONS = setOf("png", "jpg", "jpeg")
    }
}

/** `adb install -r`, on the one device or emulator connected, or on [device] (a serial from `adb devices`). */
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

    /** adb's output; throws with it when the install fails. */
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
