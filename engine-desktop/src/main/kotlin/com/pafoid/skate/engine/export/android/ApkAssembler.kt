package com.pafoid.skate.engine.export.android

import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.host.androidUnsupportedMessage
import com.pafoid.skate.engine.scripting.host.androidUnsupportedScripts
import com.pafoid.skate.engine.utils.Atlas
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/** An exported game's identity on Android. [icon] is an image file's bytes (PNG or JPEG); null keeps the template's. */
class AndroidApp(
    val packageId: String,
    val label: String,
    val versionCode: Int,
    val versionName: String,
    val icon: ByteArray? = null,
) {
    /** Why this app cannot be exported; empty when it can. */
    fun problems(): List<String> = buildList {
        if (!PACKAGE_ID.matches(packageId)) {
            add("package id '$packageId' must be at least two dot-separated parts of letters, digits and _, each starting with a letter")
        }
        if (label.isBlank()) add("the app name is empty")
        if (versionCode !in 1..MAX_VERSION_CODE) add("version code $versionCode must be between 1 and $MAX_VERSION_CODE")
        if (versionName.isBlank()) add("the version name is empty")
    }

    companion object {
        private val PACKAGE_ID = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

        /** Google Play's limit. */
        const val MAX_VERSION_CODE = 2_100_000_000

        /** `com.skate.<name>`: the project name's letters and digits, lower case. */
        fun defaultPackageId(projectName: String): String {
            val name = projectName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.ifEmpty { "game" }
            return "com.skate." + if (name.first().isDigit()) "g$name" else name
        }

        /** `major.minor.patch` as `major * 10000 + minor * 100 + patch` (1.2.3 is 10203); at least 1. */
        fun versionCodeOf(version: String): Int {
            val parts = version.split('.', '-', '+').take(3).map { it.toIntOrNull()?.coerceIn(0, 99) ?: 0 }
            val (major, minor, patch) = parts + List(3 - parts.size) { 0 }
            return (major.coerceAtMost(MAX_VERSION_CODE / 10_000 - 1) * 10_000 + minor * 100 + patch).coerceAtLeast(1)
        }

        /** The project's name, version and icon; the package id is the default one unless given. */
        fun of(project: Project, packageId: String = defaultPackageId(project.name), icon: ByteArray? = null) =
            AndroidApp(packageId, project.name, versionCodeOf(project.version), project.version, icon)
    }
}

/**
 * Builds an exported game's APK from the player's template APK (`:android`) and the game's pack:
 *
 * 1. the pack's scripts must all run on Android ([androidUnsupportedScripts]);
 * 2. the template's entries are copied, each compressed or stored as it was, without its old signature, pack or
 *    scripts or module; its manifest gets the app's package id, version and label ([BinaryManifest]) and its launcher
 *    icons (`mipmap/ic_launcher`, found through `resources.arsc` as release builds shorten resource paths) the app's
 *    icon, at each one's size;
 * 3. `assets/game.bin` is added stored, so the player reads it in place, and each Kotlin script's dex (`dexScripts`,
 *    `ScriptDexer.dexPack`) as `assets/skate/scripts/<key>.dex`, and the game module's as
 *    `assets/skate/code/module.dex`;
 * 4. [align] (zipalign) and [sign] (apksigner) write the APK.
 */
class ApkAssembler(
    private val dexScripts: (pack: File, outputDir: File) -> List<File>,
    private val align: (input: File, output: File) -> Unit,
    private val sign: (input: File, output: File, signing: ApkSigning) -> Unit,
) {
    constructor(d8: D8, tools: ApkTools) : this(ScriptDexer(d8::dex)::dexPack, tools::align, tools::sign)

    class Result(val apk: File, val scripts: Int)

    fun assemble(template: File, pack: File, app: AndroidApp, signing: ApkSigning, output: File): Result {
        app.problems().takeIf { it.isNotEmpty() }?.let { throw IOException("Cannot export to Android: ${it.joinToString("; ")}") }
        if (!template.isFile) throw IOException("no player template APK at ${template.path}")
        if (!pack.isFile) throw IOException("no game pack at ${pack.path}")
        val unsupported = androidUnsupportedScripts(packPaths(pack))
        if (unsupported.isNotEmpty()) throw IOException(androidUnsupportedMessage(unsupported))

        output.absoluteFile.parentFile.mkdirs()
        val work = Files.createTempDirectory(output.absoluteFile.parentFile.toPath(), ".${output.name}.").toFile()
        try {
            val dexDir = File(work, "assets").apply { mkdirs() }
            val dex = dexScripts(pack, dexDir).sortedBy { it.path }
            val unaligned = File(work, "unaligned.apk")
            writeApk(template, pack, dex.map { "$ASSETS/" + it.relativeTo(dexDir).invariantSeparatorsPath to it }, app, unaligned)
            val aligned = File(work, "aligned.apk")
            align(unaligned, aligned)
            output.delete()
            sign(aligned, output, signing)
            if (!output.isFile) throw IOException("apksigner wrote no ${output.path}")
            return Result(output, dex.size)
        } finally {
            work.deleteRecursively()
        }
    }

    internal fun writeApk(template: File, pack: File, dex: List<Pair<String, File>>, app: AndroidApp, output: File) {
        ZipFile(template).use { zip ->
            val icons = launcherIcons(zip)
            if (app.icon != null && icons.isEmpty()) throw IOException("the template APK has no launcher icon (mipmap/ic_launcher PNGs)")
            val source = app.icon?.let(ExportZip::readImage)
            ExportZip.rewriteZip(zip, output, ::isReplaced, { name, bytes ->
                when {
                    name == MANIFEST -> BinaryManifest.patch(bytes, ManifestPatch(app.packageId, app.versionCode, app.versionName, app.label))
                    source != null && name in icons -> ExportZip.scaledPng(source, bytes)
                    else -> bytes
                }
            }) { out ->
                ExportZip.putStored(out, "$ASSETS/$PACK", pack)
                dex.forEach { (name, file) -> ExportZip.put(out, name, file.readBytes(), stored = true) }
            }
        }
    }

    private fun isReplaced(name: String): Boolean =
        name == "$ASSETS/$PACK" || name.startsWith("$ASSETS/$SCRIPTS/") || name.startsWith("$ASSETS/$CODE/") ||
            ExportZip.isOldSignature(name)

    companion object {
        const val MANIFEST = "AndroidManifest.xml"
        const val RESOURCES = "resources.arsc"
        const val ASSETS = "assets"
        const val PACK = "game.bin"
        const val SCRIPTS = "skate/scripts"
        const val CODE = PackedGameModule.DIR
        /**
         * The template's launcher icon PNGs: the files its resource table gives `mipmap/ic_launcher`, which a release
         * build stores under shortened paths (`res/9w.png`); without a table, the `res/mipmap-<density>/ic_launcher.png`
         * entries. Adaptive (XML) icons are left as they are.
         */
        internal fun launcherIcons(zip: ZipFile): Set<String> {
            val table = zip.getEntry(RESOURCES)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
            val fromTable = table?.let { arsc ->
                runCatching { ResourceTable.filePaths(arsc, "mipmap", "ic_launcher") }.getOrElse { emptyList() }
            }.orEmpty().filter { it.endsWith(".png") && zip.getEntry(it) != null }
            if (fromTable.isNotEmpty()) return fromTable.toSet()
            return zip.entries().asSequence().map { it.name }.filter(::isLauncherIcon).toSet()
        }

        /** Whether [template] has launcher icon PNGs an app icon can replace ([launcherIcons]). */
        fun hasLauncherIcons(template: File): Boolean =
            runCatching { ZipFile(template).use { launcherIcons(it).isNotEmpty() } }.getOrDefault(false)

        internal fun isLauncherIcon(name: String): Boolean =
            name.startsWith("res/mipmap-") && name.substringAfterLast('/') == "ic_launcher.png" && name.count { it == '/' } == 2

        /** Every path the pack holds, read from its atlas. */
        fun packPaths(pack: File): List<String> = FileChannelPackSource(pack).use { source ->
            val headerSize = ByteBuffer.wrap(source.read(0, Int.SIZE_BYTES)).int
            val atlas = Serializer().decode<Atlas>(source.read(Int.SIZE_BYTES.toLong(), headerSize).toString(Charsets.UTF_8))
            atlas.values.flatten().map { it.path }
        }
    }
}

/** Zip and image helpers shared by [ApkAssembler] and [AabAssembler]. */
internal object ExportZip {
    /**
     * Copies every file entry of [template] into [output] except those [skip] names, through [patch] (name, bytes),
     * keeping each entry's stored or deflated method, then lets [append] add the new entries.
     */
    internal fun rewriteZip(
        template: ZipFile,
        output: File,
        skip: (String) -> Boolean,
        patch: (String, ByteArray) -> ByteArray,
        append: (ZipOutputStream) -> Unit,
    ) {
        ZipOutputStream(output.outputStream().buffered()).use { out ->
            for (entry in template.entries()) {
                val name = entry.name
                if (entry.isDirectory || skip(name)) continue
                val bytes = template.getInputStream(entry).use { it.readBytes() }
                put(out, name, patch(name, bytes), stored = entry.method == ZipEntry.STORED)
            }
            append(out)
        }
    }

    internal fun isOldSignature(name: String): Boolean {
        if (!name.startsWith("META-INF/") || name.count { it == '/' } != 1) return false
        val file = name.substringAfter('/')
        return file == "MANIFEST.MF" || file.substringAfterLast('.', "") in SIGNATURE_EXTENSIONS
    }

    internal fun put(out: ZipOutputStream, name: String, bytes: ByteArray, stored: Boolean) {
        val entry = ZipEntry(name).apply { time = ENTRY_TIME }
        if (stored) {
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = CRC32().apply { update(bytes) }.value
        }
        out.putNextEntry(entry)
        out.write(bytes)
        out.closeEntry()
    }

    /** Streams [file] in twice: once for its CRC, which a stored entry needs first, once into the APK. */
    internal fun putStored(out: ZipOutputStream, name: String, file: File) {
        val crc = CRC32()
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                crc.update(buffer, 0, n)
            }
        }
        val entry = ZipEntry(name).apply {
            time = ENTRY_TIME
            method = ZipEntry.STORED
            size = file.length()
            compressedSize = file.length()
            this.crc = crc.value
        }
        out.putNextEntry(entry)
        file.inputStream().use { it.copyTo(out, BUFFER) }
        out.closeEntry()
    }

    internal fun readImage(bytes: ByteArray): BufferedImage =
        ImageIO.read(ByteArrayInputStream(bytes)) ?: throw IOException("the app icon is not an image ImageIO reads (PNG or JPEG)")

    /** [source] at the size of the template's icon [template]. */
    internal fun scaledPng(source: BufferedImage, template: ByteArray): ByteArray {
        val size = ImageIO.read(ByteArrayInputStream(template))?.let { it.width to it.height } ?: (source.width to source.height)
        return scaledPng(source, size.first, size.second)
    }

    internal fun scaledPng(source: BufferedImage, width: Int, height: Int): ByteArray {
        val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = scaled.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(source, 0, 0, width, height, null)
        } finally {
            g.dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(scaled, "png", it) }.toByteArray()
    }

    private const val BUFFER = 1 shl 16

    /** A fixed time, so the same inputs make the same archive (1980-02-01, after the ZIP epoch). */
    private const val ENTRY_TIME = 315_532_800_000L + 31L * 86_400_000L
    private val SIGNATURE_EXTENSIONS = setOf("SF", "RSA", "DSA", "EC")
}

/**
 * `ApkAssembler <template.apk> <game.bin> <out.apk> <package id> <label> <version code> <version name> [<android sdk>]`:
 * assembles an APK signed with the debug keystore. The player's build uses it for its export test.
 */
fun main(args: Array<String>) {
    require(args.size in 7..8) {
        "usage: ApkAssembler <template.apk> <game.bin> <out.apk> <package id> <label> <version code> <version name> [<android sdk>]"
    }
    val sdk = args.getOrNull(7)?.let(::File) ?: androidSdkDir() ?: error("no Android SDK: pass its folder or set ANDROID_HOME")
    val d8 = D8.fromSdk(sdk) ?: error("no build-tools with lib/d8.jar in $sdk")
    val tools = ApkTools.fromSdk(sdk) ?: error("no build-tools with zipalign and lib/apksigner.jar in $sdk")
    val app = AndroidApp(args[3], args[4], args[5].toInt(), args[6])
    val result = ApkAssembler(d8, tools).assemble(File(args[0]), File(args[1]), app, ApkSigning.debug(), File(args[2]))
    LoggerService().logEngine(
        "Assembled ${result.apk.path} (${result.apk.length() / 1024} KiB, ${result.scripts} scripts as dex)",
        LoggerService.LogLevel.INFO,
    )
}
