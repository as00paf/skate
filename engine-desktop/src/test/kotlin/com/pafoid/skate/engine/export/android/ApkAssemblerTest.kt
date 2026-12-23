package com.pafoid.skate.engine.export.android

import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.utils.AssetInfo
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ApkAssemblerTest {

    @TempDir
    lateinit var dir: File

    private val manifest = checkNotNull(javaClass.getResourceAsStream("/export/android/player-manifest.axml")).use { it.readBytes() }
    private val app = AndroidApp("com.example.showcase", "Feature Showcase", 10203, "1.2.3")
    private val calls = mutableListOf<String>()

    /** Dexes nothing real: one file per call, named after the pack. */
    private val assembler = ApkAssembler(
        dexScripts = { pack, out ->
            calls += "dex ${pack.name}"
            listOf(File(out, "skate/scripts/abc.dex").apply { parentFile.mkdirs(); writeText("dex of ${pack.name}") })
        },
        align = { input, output -> calls += "align"; input.copyTo(output) },
        sign = { input, output, signing -> calls += "sign ${signing.alias}"; input.copyTo(output) },
    )

    @Test
    fun Assemble_CopiesTheTemplate_PatchesItsManifest_AddsPackAndDex() {
        val template = template()
        val pack = pack(mapOf("Assets/Scenes/Main.scene" to "{}".toByteArray()))
        val out = File(dir, "out/showcase.apk")

        val result = assembler.assemble(template, pack, app, ApkSigning.debug(File(dir, "debug.keystore")), out)

        assertEquals(1, result.scripts)
        assertEquals(listOf("dex game.bin", "align", "sign androiddebugkey"), calls)
        ZipFile(out).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertEquals(
                listOf("AndroidManifest.xml", "classes.dex", "lib/x86_64/libgame.so", "resources.arsc", "kotlin/kotlin.kotlin_builtins",
                    "res/mipmap-hdpi-v4/ic_launcher.png", "META-INF/services/x", "assets/game.bin", "assets/skate/scripts/abc.dex"),
                names,
            )
            assertEquals("com.example.showcase", BinaryManifest.packageId(zip.bytes("AndroidManifest.xml")))
            assertContentEquals(pack.readBytes(), zip.bytes("assets/game.bin"))
            assertEquals("dex of game.bin", zip.bytes("assets/skate/scripts/abc.dex").decodeToString())
            assertContentEquals(ICON_BYTES, zip.bytes("res/mipmap-hdpi-v4/ic_launcher.png"), "no app icon: the template's stays")
            for (stored in listOf("classes.dex", "lib/x86_64/libgame.so", "resources.arsc", "assets/game.bin", "assets/skate/scripts/abc.dex")) {
                assertEquals(ZipEntry.STORED, zip.getEntry(stored).method, stored)
            }
            assertEquals(ZipEntry.DEFLATED, zip.getEntry("kotlin/kotlin.kotlin_builtins").method)
        }
        assertEquals(listOf("showcase.apk"), out.parentFile.list().orFail().toList(), "the work files are gone")
    }

    @Test
    fun Assemble_ReplacesAnOldPackAndOldScripts() {
        val template = template(
            extra = mapOf(
                "assets/game.bin" to "old".toByteArray(),
                "assets/skate/scripts/old.dex" to "old".toByteArray(),
                "assets/skate/code/module.dex" to "old".toByteArray(),
            ),
        )
        val out = File(dir, "a.apk")

        assembler.assemble(template, pack(emptyMap()), app, ApkSigning.debug(File(dir, "k")), out)

        ZipFile(out).use { zip ->
            assertEquals(listOf("assets/game.bin", "assets/skate/scripts/abc.dex"), zip.entries().asSequence().map { it.name }.filter { it.startsWith("assets/") }.toList())
        }
    }

    @Test
    fun Assemble_WithIcon_ScalesItToEachTemplateIcon() {
        val icon = png(512, 512)
        val out = File(dir, "a.apk")

        assembler.assemble(template(), pack(emptyMap()), AndroidApp(app.packageId, app.label, 1, "1", icon), ApkSigning.debug(File(dir, "k")), out)

        ZipFile(out).use { zip ->
            val image = assertNotNull(ImageIO.read(ByteArrayInputStream(zip.bytes("res/mipmap-hdpi-v4/ic_launcher.png"))))
            assertEquals(72 to 72, image.width to image.height)
            assertEquals(0xFF2080C0.toInt(), image.getRGB(36, 36))
        }
    }

    @Test
    fun Assemble_WithIcon_ReplacesTheShortenedIconsTheResourceTableNames() {
        val arsc = checkNotNull(javaClass.getResourceAsStream("/export/android/player-release.arsc")).use { it.readBytes() }
        val sizes = mapOf("res/9w.png" to 48, "res/yn.png" to 72, "res/FS.png" to 96, "res/RJ.png" to 144, "res/o-.png" to 192)
        val other = png(10, 10)
        val template = template(icon = false, arsc = arsc, extra = sizes.mapValues { (_, size) -> blankPng(size) } + ("res/Ab.png" to other))
        val out = File(dir, "a.apk")

        assembler.assemble(template, pack(emptyMap()), AndroidApp(app.packageId, app.label, 1, "1", png(512, 512)), ApkSigning.debug(File(dir, "k")), out)

        ZipFile(out).use { zip ->
            for ((name, size) in sizes) {
                val image = assertNotNull(ImageIO.read(ByteArrayInputStream(zip.bytes(name))), name)
                assertEquals(size to size, image.width to image.height, name)
                assertEquals(0xFF2080C0.toInt(), image.getRGB(size / 2, size / 2), "$name is not the app icon")
            }
            assertContentEquals(other, zip.bytes("res/Ab.png"), "a resource the table does not name as the icon stays")
            assertContentEquals(arsc, zip.bytes("resources.arsc"))
        }
    }

    @Test
    fun HasLauncherIcons_NamedOrThroughTheResourceTable() {
        assertTrue(ApkAssembler.hasLauncherIcons(template()), "res/mipmap-hdpi-v4/ic_launcher.png")
        assertFalse(ApkAssembler.hasLauncherIcons(template(icon = false)))
        val arsc = checkNotNull(javaClass.getResourceAsStream("/export/android/player-release.arsc")).use { it.readBytes() }
        assertTrue(ApkAssembler.hasLauncherIcons(template(icon = false, arsc = arsc, extra = mapOf("res/yn.png" to ICON_BYTES))), "shortened")
        assertFalse(ApkAssembler.hasLauncherIcons(template(icon = false, arsc = arsc)), "the table names files the APK lacks")
        assertFalse(ApkAssembler.hasLauncherIcons(File(dir, "missing.apk")))
    }

    @Test
    fun Assemble_TypeScriptInThePack_FailsBeforeWriting() {
        val pack = pack(mapOf("Assets/Scripts/b.ts" to ByteArray(1), "Assets/Scripts/a.js" to ByteArray(1), "Assets/Scripts/c.lua" to ByteArray(1)))
        val out = File(dir, "a.apk")

        val error = assertFailsWith<IOException> { assembler.assemble(template(), pack, app, ApkSigning.debug(File(dir, "k")), out) }

        assertTrue(
            error.message.orFail().startsWith("Android games cannot run TypeScript or JavaScript scripts"),
            error.message,
        )
        assertTrue(error.message.orFail().endsWith("Assets/Scripts/a.js, Assets/Scripts/b.ts"), error.message)
        assertTrue(calls.isEmpty())
        assertFalse(out.exists())
    }

    @Test
    fun Assemble_TypeScriptProjectScript_FailsBeforeWriting() {
        val pack = pack(mapOf("Code/Hud.ts" to ByteArray(1), "Code/Coins.lua" to ByteArray(1)))
        val out = File(dir, "a.apk")

        val error = assertFailsWith<IOException> { assembler.assemble(template(), pack, app, ApkSigning.debug(File(dir, "k")), out) }

        assertTrue(error.message.orFail().endsWith(": Code/Hud.ts"), error.message)
        assertTrue(calls.isEmpty())
        assertFalse(out.exists())
    }

    @Test
    fun Assemble_BadPackageId_Fails() {
        val error = assertFailsWith<IOException> {
            assembler.assemble(template(), pack(emptyMap()), AndroidApp("showcase", "S", 1, "1"), ApkSigning.debug(File(dir, "k")), File(dir, "a.apk"))
        }
        assertTrue(error.message.orFail().contains("package id 'showcase'"), error.message)
    }

    @Test
    fun Assemble_IconWithoutTemplateIcons_Fails() {
        val template = template(icon = false)
        val error = assertFailsWith<IOException> {
            assembler.assemble(template, pack(emptyMap()), AndroidApp(app.packageId, "S", 1, "1", png(8, 8)), ApkSigning.debug(File(dir, "k")), File(dir, "a.apk"))
        }
        assertTrue(error.message.orFail().contains("no launcher icon"), error.message)
    }

    @Test
    fun AndroidApp_Problems() {
        assertEquals(emptyList(), app.problems())
        assertEquals(4, AndroidApp("1a.b", " ", 0, "").problems().size)
        assertEquals(1, AndroidApp("a.b", "x", AndroidApp.MAX_VERSION_CODE + 1, "1").problems().size)
        assertTrue(AndroidApp("a.b-c", "x", 1, "1").problems().single().contains("package id"))
    }

    @Test
    fun AndroidApp_Defaults() {
        assertEquals("com.skate.featureshowcase", AndroidApp.defaultPackageId("Feature Showcase!"))
        assertEquals("com.skate.g3dgame", AndroidApp.defaultPackageId("3D Game"))
        assertEquals("com.skate.game", AndroidApp.defaultPackageId("ïï"))
        assertEquals(10203, AndroidApp.versionCodeOf("1.2.3"))
        assertEquals(20000, AndroidApp.versionCodeOf("2"))
        assertEquals(10000, AndroidApp.versionCodeOf("1.0.0-beta"))
        assertEquals(1, AndroidApp.versionCodeOf("dev"))
    }

    @Test
    fun IsLauncherIcon_OnlyMipmapIcLauncherPngs() {
        assertTrue(ApkAssembler.isLauncherIcon("res/mipmap-xxhdpi-v4/ic_launcher.png"))
        assertFalse(ApkAssembler.isLauncherIcon("res/mipmap-anydpi-v26/ic_launcher.xml"))
        assertFalse(ApkAssembler.isLauncherIcon("res/drawable/ic_launcher.png"))
        assertFalse(ApkAssembler.isLauncherIcon("res/mipmap-hdpi/ic_launcher_round.png"))
    }

    @Test
    fun DebugKeystore_UsesAndroidUserHome_ElseHome() {
        assertEquals(File("/u/debug.keystore"), ApkSigning.debugKeystore({ if (it == "ANDROID_USER_HOME") "/u" else null }, "/h"))
        assertEquals(File("/h/.android/debug.keystore"), ApkSigning.debugKeystore({ null }, "/h"))
    }

    @Test
    fun SignCommand_PasswordsComeFromTheEnvironment() {
        val tools = ApkTools(File("zipalign"), File("apksigner.jar"), java = File("java"))
        val signing = ApkSigning(File("k.jks"), "key", "store-secret".toCharArray(), "key-secret".toCharArray())

        val command = tools.signCommand(File("in.apk"), File("out.apk"), signing)

        assertFalse(command.any { "secret" in it }, command.toString())
        assertEquals("env:${ApkTools.STORE_PASSWORD_ENV}", command[command.indexOf("--ks-pass") + 1])
        assertEquals(mapOf(ApkTools.STORE_PASSWORD_ENV to "store-secret", ApkTools.KEY_PASSWORD_ENV to "key-secret"), tools.signEnvironment(signing))
        assertEquals(listOf("--out", "out.apk", "in.apk"), command.takeLast(3))
    }

    @Test
    fun ApkToolsFromSdk_NewestBuildToolsWithBothTools() {
        val zipalign = if (System.getProperty("os.name").startsWith("Windows")) "zipalign.exe" else "zipalign"
        listOf("35.0.0", "36.0.0", "37.0.0").forEach { v -> File(dir, "build-tools/$v/lib/apksigner.jar").apply { parentFile.mkdirs() }.writeText("") }
        listOf("35.0.0", "36.0.0").forEach { v -> File(dir, "build-tools/$v/$zipalign").writeText("") }

        val tools = assertNotNull(ApkTools.fromSdk(dir))

        val command = tools.signCommand(File("i"), File("o"), ApkSigning.debug(File("k")))
        assertEquals(File(dir, "build-tools/36.0.0/lib/apksigner.jar").path, command[2])
    }

    private fun ZipFile.bytes(name: String): ByteArray = getInputStream(assertNotNull(getEntry(name), name)).use { it.readBytes() }

    private fun template(icon: Boolean = true, extra: Map<String, ByteArray> = emptyMap(), arsc: ByteArray = ByteArray(40)): File {
        val file = File(dir, "template.apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray, stored: Boolean) {
                val e = ZipEntry(name)
                if (stored) {
                    e.method = ZipEntry.STORED
                    e.size = bytes.size.toLong()
                    e.compressedSize = bytes.size.toLong()
                    e.crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(e)
                zip.write(bytes)
                zip.closeEntry()
            }
            put("AndroidManifest.xml", manifest, stored = false)
            put("classes.dex", "dex\n035".toByteArray(), stored = true)
            put("lib/x86_64/libgame.so", ByteArray(100), stored = true)
            put("resources.arsc", arsc, stored = true)
            put("kotlin/kotlin.kotlin_builtins", ByteArray(500), stored = false)
            if (icon) put("res/mipmap-hdpi-v4/ic_launcher.png", ICON_BYTES, stored = false)
            put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0".toByteArray(), stored = false)
            put("META-INF/CERT.SF", ByteArray(4), stored = false)
            put("META-INF/CERT.RSA", ByteArray(4), stored = false)
            put("META-INF/services/x", "y".toByteArray(), stored = false)
            extra.forEach { (name, bytes) -> put(name, bytes, stored = true) }
        }
        return file
    }

    private fun blankPng(size: Int): ByteArray =
        ByteArrayOutputStream().also { ImageIO.write(BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()

    private fun png(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, 0xFF2080C0.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    /** A game.bin as the export writes it: the atlas size, the atlas, then the entries. */
    private fun pack(entries: Map<String, ByteArray>): File {
        val inputs = entries.map { (path, bytes) -> PackInput(path, path, FileType.UNKNOWN.name, bytes) }
        val result = PackBuilder.build("Test", inputs)
        val atlas = Atlas()
        result.manifest.entries.forEach { e ->
            val extension = File(e.path).extension
            atlas[extension] = atlas[extension].orEmpty() + AssetInfo(FileType.UNKNOWN, e.path, e.position, e.storedSize, e.rawSize, e.compressed, e.sha256)
        }
        val encoded = Serializer().encode(atlas).toByteArray(Charsets.UTF_8)
        return File(dir, "game.bin").apply {
            writeBytes(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(encoded.size).array() + encoded + result.data)
        }
    }

    private companion object {
        val ICON_BYTES: ByteArray = ByteArrayOutputStream().also {
            ImageIO.write(BufferedImage(72, 72, BufferedImage.TYPE_INT_ARGB), "png", it)
        }.toByteArray()
    }
}
