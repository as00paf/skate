package com.pafoid.skate.engine.export.android

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.scripting.host.androidUnsupportedMessage
import com.pafoid.skate.engine.scripting.host.androidUnsupportedScripts
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Builds an exported game's Android App Bundle (`.aab`, for Google Play) from the player's release bundle (the
 * template, `:android:playerBundleTemplate`) and the game's pack. The same steps as [ApkAssembler], on the bundle's
 * layout (module `base/`, proto manifest and resource table):
 *
 * 1. the app must be valid, the pack's scripts must all run on Android, and the template must not be debuggable
 *    (Google Play refuses debuggable bundles);
 * 2. the template's entries are copied without its old signature, pack or scripts; `base/manifest/AndroidManifest.xml`
 *    gets the app's identity ([ProtoManifest]), its launcher icons (from `base/resources.pb`) the app's icon, and
 *    `BundleConfig.pb` keeps `assets/game.bin` uncompressed in the APKs Google Play makes, so the player reads it in
 *    place;
 * 3. `base/assets/game.bin` and each Kotlin script's dex (`base/assets/skate/scripts/<key>.dex`) and the game module's
 *    (`base/assets/skate/code/module.dex`) are added;
 * 4. [sign] signs the bundle (a JAR signature, `jarsigner`, as Google Play requires) with the upload key.
 *
 * There is no zipalign: bundletool aligns the APKs it generates.
 */
class AabAssembler(
    private val dexScripts: (pack: File, outputDir: File) -> List<File>,
    private val sign: (input: File, output: File, signing: ApkSigning) -> Unit,
) {
    constructor(d8: D8, signer: BundleSigner) : this(ScriptDexer(d8::dex)::dexPack, signer::sign)

    class Result(val bundle: File, val scripts: Int)

    fun assemble(template: File, pack: File, app: AndroidApp, signing: ApkSigning, output: File): Result {
        app.problems().takeIf { it.isNotEmpty() }?.let { throw IOException("Cannot export to Google Play: ${it.joinToString("; ")}") }
        if (!template.isFile) throw IOException("no player bundle template at ${template.path}")
        if (!pack.isFile) throw IOException("no game pack at ${pack.path}")
        val unsupported = androidUnsupportedScripts(ApkAssembler.packPaths(pack))
        if (unsupported.isNotEmpty()) throw IOException(androidUnsupportedMessage(unsupported))

        output.absoluteFile.parentFile.mkdirs()
        val work = Files.createTempDirectory(output.absoluteFile.parentFile.toPath(), ".${output.name}.").toFile()
        try {
            val dexDir = File(work, "assets").apply { mkdirs() }
            val dex = dexScripts(pack, dexDir).sortedBy { it.path }
            val unsigned = File(work, "unsigned.aab")
            writeBundle(template, pack, dex.map { "$BASE_ASSETS/" + it.relativeTo(dexDir).invariantSeparatorsPath to it }, app, unsigned)
            output.delete()
            sign(unsigned, output, signing)
            if (!output.isFile) throw IOException("jarsigner wrote no ${output.path}")
            return Result(output, dex.size)
        } finally {
            work.deleteRecursively()
        }
    }

    internal fun writeBundle(template: File, pack: File, dex: List<Pair<String, File>>, app: AndroidApp, output: File) {
        ZipFile(template).use { zip ->
            val manifest = zip.getEntry(MANIFEST)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
                ?: throw IOException("${template.name} is not an App Bundle: it has no $MANIFEST")
            if (ProtoManifest.isDebuggable(manifest)) {
                throw IOException("the bundle template ${template.name} is debuggable, which Google Play refuses: build it with `build.sh android template`")
            }
            val icons = launcherIcons(zip)
            if (app.icon != null && icons.isEmpty()) throw IOException("the bundle template has no launcher icon (mipmap/ic_launcher PNGs)")
            val source = app.icon?.let(ExportZip::readImage)
            ZipOutputStream(output.outputStream().buffered()).use { out ->
                for (entry in zip.entries()) {
                    val name = entry.name
                    if (entry.isDirectory || isReplaced(name)) continue
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val content = when {
                        name == MANIFEST -> ProtoManifest.patch(bytes, ManifestPatch(app.packageId, app.versionCode, app.versionName, app.label))
                        name == BUNDLE_CONFIG -> BundleConfigs.keepUncompressed(bytes, "${ApkAssembler.ASSETS}/${ApkAssembler.PACK}")
                        source != null && name in icons -> ExportZip.scaledPng(source, bytes)
                        else -> bytes
                    }
                    ExportZip.put(out, name, content, stored = entry.method == ZipEntry.STORED)
                }
                ExportZip.putStored(out, "$BASE_ASSETS/${ApkAssembler.PACK}", pack)
                dex.forEach { (name, file) -> ExportZip.put(out, name, file.readBytes(), stored = false) }
            }
        }
    }

    private fun isReplaced(name: String): Boolean =
        name == "$BASE_ASSETS/${ApkAssembler.PACK}" || name.startsWith("$BASE_ASSETS/${ApkAssembler.SCRIPTS}/") ||
            name.startsWith("$BASE_ASSETS/${ApkAssembler.CODE}/") ||
            ExportZip.isOldSignature(name)

    companion object {
        const val BASE = "base"
        const val MANIFEST = "$BASE/manifest/AndroidManifest.xml"
        const val RESOURCES = "$BASE/resources.pb"
        const val BUNDLE_CONFIG = "BundleConfig.pb"
        const val BASE_ASSETS = "$BASE/${ApkAssembler.ASSETS}"

        /** The PNGs `base/resources.pb` gives `mipmap/ic_launcher`, else the `base/res/mipmap-<density>/ic_launcher.png` entries. */
        internal fun launcherIcons(zip: ZipFile): Set<String> {
            val table = zip.getEntry(RESOURCES)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
            val fromTable = table?.let { pb ->
                runCatching { ProtoResources.filePaths(pb, "mipmap", "ic_launcher") }.getOrElse { emptyList() }
            }.orEmpty().map { "$BASE/$it" }.filter { it.endsWith(".png") && zip.getEntry(it) != null }
            if (fromTable.isNotEmpty()) return fromTable.toSet()
            return zip.entries().asSequence().map { it.name }
                .filter { it.startsWith("$BASE/") && ApkAssembler.isLauncherIcon(it.removePrefix("$BASE/")) }.toSet()
        }

        fun hasLauncherIcons(template: File): Boolean =
            runCatching { ZipFile(template).use { launcherIcons(it).isNotEmpty() } }.getOrDefault(false)
    }
}

/**
 * Signs an App Bundle with the JDK's `jarsigner` (a JAR signature: Google Play takes no APK signature scheme on a
 * bundle). Passwords reach it through its environment ([ApkTools.STORE_PASSWORD_ENV], [ApkTools.KEY_PASSWORD_ENV]),
 * never its command line.
 */
class BundleSigner(private val jarsigner: File) {

    fun sign(input: File, output: File, signing: ApkSigning) {
        if (!signing.keystore.isFile) throw IOException("no keystore at ${signing.keystore.path}")
        val log = Files.createTempFile("skate-jarsigner", ".log").toFile()
        try {
            val builder = ProcessBuilder(command(input, output, signing)).redirectErrorStream(true).redirectOutput(log)
            builder.environment().putAll(environment(signing))
            val process = builder.start()
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw IOException("jarsigner did not finish within $TIMEOUT_SECONDS s")
            }
            if (process.exitValue() != 0) throw IOException("jarsigner failed (exit ${process.exitValue()}): ${log.readText().trim()}")
        } finally {
            log.delete()
        }
    }

    fun command(input: File, output: File, signing: ApkSigning): List<String> = listOf(
        jarsigner.path,
        "-keystore", signing.keystore.path,
        "-storepass:env", ApkTools.STORE_PASSWORD_ENV,
        "-keypass:env", ApkTools.KEY_PASSWORD_ENV,
        "-digestalg", "SHA-256",
        "-signedjar", output.path,
        input.path,
        signing.alias,
    )

    fun environment(signing: ApkSigning): Map<String, String> =
        mapOf(ApkTools.STORE_PASSWORD_ENV to String(signing.storePassword), ApkTools.KEY_PASSWORD_ENV to String(signing.keyPassword))

    companion object {
        private const val TIMEOUT_SECONDS = 300L

        /** The running JDK's `jarsigner`, else `$JAVA_HOME`'s; null when neither has one (a JRE). */
        fun find(env: (String) -> String? = System::getenv, javaHome: String? = System.getProperty("java.home")): BundleSigner? {
            val name = if (System.getProperty("os.name").orEmpty().startsWith("Windows")) "jarsigner.exe" else "jarsigner"
            return listOfNotNull(javaHome, env("JAVA_HOME"))
                .map { File(File(it, "bin"), name) }
                .firstOrNull { it.isFile }
                ?.let(::BundleSigner)
        }
    }
}

/** The images a Google Play store listing needs from the game. */
object PlayListing {
    /** Google Play's app icon: 512x512, 32-bit PNG. */
    const val ICON_SIZE = 512

    /** [icon] (PNG or JPEG bytes) as the listing's 512x512 PNG. */
    fun icon(icon: ByteArray): ByteArray = ExportZip.scaledPng(ExportZip.readImage(icon), ICON_SIZE, ICON_SIZE)
}

/**
 * `AabAssembler <template.aab> <game.bin> <out.aab> <package id> <label> <version code> <version name> <keystore>
 * <key alias> [<android sdk>]`: assembles an App Bundle signed with the keystore, whose passwords come from
 * [ApkTools.STORE_PASSWORD_ENV] and [ApkTools.KEY_PASSWORD_ENV]. The player's build uses it for its bundle test.
 */
fun main(args: Array<String>) {
    require(args.size in 9..10) {
        "usage: AabAssembler <template.aab> <game.bin> <out.aab> <package id> <label> <version code> <version name> <keystore> <key alias> [<android sdk>]"
    }
    val sdk = args.getOrNull(9)?.let(::File) ?: androidSdkDir() ?: error("no Android SDK: pass its folder or set ANDROID_HOME")
    val d8 = D8.fromSdk(sdk) ?: error("no build-tools with lib/d8.jar in $sdk")
    val signer = BundleSigner.find() ?: error("no jarsigner: run on a JDK, or set JAVA_HOME to one")
    val store = System.getenv(ApkTools.STORE_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: error("set ${ApkTools.STORE_PASSWORD_ENV}")
    val key = System.getenv(ApkTools.KEY_PASSWORD_ENV)?.takeIf { it.isNotEmpty() } ?: store
    val app = AndroidApp(args[3], args[4], args[5].toInt(), args[6])
    val signing = ApkSigning(File(args[7]), args[8], store.toCharArray(), key.toCharArray())
    val result = AabAssembler(d8, signer).assemble(File(args[0]), File(args[1]), app, signing, File(args[2]))
    LoggerService().logEngine(
        "Assembled ${result.bundle.path} (${result.bundle.length() / 1024} KiB, ${result.scripts} scripts as dex)",
        LoggerService.LogLevel.INFO,
    )
}
