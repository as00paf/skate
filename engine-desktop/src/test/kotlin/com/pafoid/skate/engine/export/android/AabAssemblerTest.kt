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
import java.util.concurrent.TimeUnit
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

/** The bundle manifest's `package` value, read back through [ProtoManifest.attributes]. */
private fun ProtoManifest.packageId(manifest: ByteArray): String =
    checkNotNull(attributes(manifest).single { it.element == "manifest" && it.name == "package" && it.resourceId == 0 }.value)

/**
 * The App Bundle export. The fixtures `player-bundle-*.pb` are the release player bundle's manifest,
 * resource table and bundle config, as AGP 8.13 wrote them (`build.sh android template`, 2026-12-14).
 */
class AabAssemblerTest {

    @TempDir
    lateinit var dir: File

    private val manifest = resource("player-bundle-manifest.pb")
    private val resources = resource("player-bundle-resources.pb")
    private val config = resource("player-bundle-config.pb")
    private val app = AndroidApp("com.example.showcase", "Feature Showcase", 10203, "1.2.3")
    private val calls = mutableListOf<String>()

    private val assembler = AabAssembler(
        dexScripts = { pack, out ->
            calls += "dex ${pack.name}"
            listOf(File(out, "skate/scripts/abc.dex").apply { parentFile.mkdirs(); writeText("dex of ${pack.name}") })
        },
        sign = { input, output, signing -> calls += "sign ${signing.alias}"; input.copyTo(output) },
    )

    private val upload = ApkSigning(File("upload.p12"), "upload", "x".toCharArray())

    @Test
    fun ProtoMessage_RoundTripsTheBundleFilesByteForByte() {
        for (bytes in listOf(manifest, resources, config)) {
            assertContentEquals(bytes, ProtoMessage.parse(bytes).encode())
        }
    }

    @Test
    fun ProtoManifest_ReadsThePlayerBundle() {
        assertEquals("com.pafoid.skate.player", ProtoManifest.packageId(manifest))
        assertFalse(ProtoManifest.isDebuggable(manifest))
        val attrs = ProtoManifest.attributes(manifest)
        assertEquals(1L, attrs.single { it.resourceId == BinaryManifest.ATTR_VERSION_CODE }.intValue)
        assertEquals("Skate", attrs.single { it.element == "application" && it.resourceId == BinaryManifest.ATTR_LABEL }.value)
        assertEquals(37L, attrs.single { it.name == "targetSdkVersion" }.intValue)
    }

    @Test
    fun ProtoManifest_Patch_SetsIdentity_KeepsEverythingElse() {
        val patched = ProtoManifest.patch(manifest, ManifestPatch(app.packageId, app.versionCode, app.versionName, app.label))

        assertEquals("com.example.showcase", ProtoManifest.packageId(patched))
        val before = ProtoManifest.attributes(manifest)
        val after = ProtoManifest.attributes(patched)
        assertEquals(before.size, after.size)
        val code = after.single { it.resourceId == BinaryManifest.ATTR_VERSION_CODE }
        assertEquals("10203" to 10203L, code.value to code.intValue)
        assertEquals("1.2.3", after.single { it.resourceId == BinaryManifest.ATTR_VERSION_NAME }.value)
        assertEquals("Feature Showcase", after.single { it.element == "application" && it.resourceId == BinaryManifest.ATTR_LABEL }.value)
        val changed = setOf("package", "versionCode", "versionName", "label")
        assertEquals(before.filter { it.name !in changed }, after.filter { it.name !in changed }, "every other attribute stays")
        assertEquals("com.pafoid.skate.android.PlayerActivity", after.single { it.element == "activity" && it.name == "name" }.value)
    }

    @Test
    fun ProtoManifest_Patch_RenamesAuthoritiesAndPermissions_ReplacesACompiledLabel() {
        val old = "com.pafoid.skate.player"
        val doc = element(
            "manifest",
            attr("package", old),
            attr("versionCode", "1", BinaryManifest.ATTR_VERSION_CODE, intItem(1)),
            attr("versionName", "0.1", BinaryManifest.ATTR_VERSION_NAME),
            children = listOf(
                element("permission", attr("name", "$old.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", BinaryManifest.ATTR_NAME)),
                element("uses-permission", attr("name", "android.permission.VIBRATE", BinaryManifest.ATTR_NAME)),
                element(
                    "application",
                    attr("label", "@string/app_name", BinaryManifest.ATTR_LABEL, refItem(0x7f0e0001)),
                    attr("debuggable", "true", ProtoManifest.ATTR_DEBUGGABLE, boolItem(true)),
                    children = listOf(element("provider", attr("authorities", "$old.androidx-startup;other", BinaryManifest.ATTR_AUTHORITIES))),
                ),
            ),
        )
        assertTrue(ProtoManifest.isDebuggable(doc))

        val attrs = ProtoManifest.attributes(ProtoManifest.patch(doc, ManifestPatch("com.example.game", 7, "7.0", "Game")))

        assertEquals("com.example.game.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", attrs.single { it.element == "permission" }.value)
        assertEquals("android.permission.VIBRATE", attrs.single { it.element == "uses-permission" }.value)
        assertEquals("com.example.game.androidx-startup;other", attrs.single { it.element == "provider" }.value)
        assertEquals("Game", attrs.single { it.name == "label" }.value)
        val label = ProtoMessage.parse(ProtoManifest.patch(doc, ManifestPatch("com.example.game", 7, "7.0", "Game")))
            .message(1).orFail().messages(5)[2].message(1).orFail().messages(4)[0]
        assertEquals("Game", label.message(6)?.message(2)?.string(1), "the compiled reference became the string")
        assertFalse(label.message(6).orFail().has(1))
    }

    @Test
    fun ProtoManifest_Patch_WithoutVersionName_Fails() {
        val doc = element("manifest", attr("package", "a.b"), attr("versionCode", "1", BinaryManifest.ATTR_VERSION_CODE))
        val error = assertFailsWith<IOException> { ProtoManifest.patch(doc, ManifestPatch("c.d", 1, "1", "x")) }
        assertTrue(error.message.orFail().contains("versionName"), error.message)
    }

    @Test
    fun ProtoResources_FindsTheLauncherIcons() {
        assertEquals(
            listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi").map { "res/mipmap-$it-v4/ic_launcher.png" },
            ProtoResources.filePaths(resources, "mipmap", "ic_launcher"),
        )
        assertEquals(emptyList(), ProtoResources.filePaths(resources, "mipmap", "ic_launcher_round"))
    }

    @Test
    fun BundleConfigs_GameBinStaysUncompressed() {
        assertTrue(BundleConfigs.isUncompressed(config, "assets/game.bin"), "AGP's `**[bB][iI][nN]` glob (noCompress \"bin\")")
        assertContentEquals(config, BundleConfigs.keepUncompressed(config, "assets/game.bin"))

        val bare = ProtoMessage().apply { setMessage(1, ProtoMessage().apply { setString(2, "1.18.1") }) }.encode()
        assertFalse(BundleConfigs.isUncompressed(bare, "assets/game.bin"))
        val kept = BundleConfigs.keepUncompressed(bare, "assets/game.bin")
        assertEquals(listOf("assets/game.bin"), BundleConfigs.uncompressedGlobs(kept))
        assertTrue(BundleConfigs.isUncompressed(kept, "assets/game.bin"))
    }

    @Test
    fun Assemble_CopiesTheTemplate_PatchesItsManifest_AddsPackAndDex() {
        val pack = pack(mapOf("Assets/Scenes/Main.scene" to "{}".toByteArray()))
        val out = File(dir, "out/showcase.aab")

        val result = assembler.assemble(template(), pack, app, upload, out)

        assertEquals(1, result.scripts)
        assertEquals(listOf("dex game.bin", "sign upload"), calls)
        ZipFile(out).use { zip ->
            assertEquals(
                listOf("BundleConfig.pb", "base/manifest/AndroidManifest.xml", "base/resources.pb", "base/dex/classes.dex",
                    "base/lib/x86_64/libgame.so", "base/res/mipmap-hdpi-v4/ic_launcher.png", "base/root/kotlin/kotlin.kotlin_builtins",
                    "base/assets/game.bin", "base/assets/skate/scripts/abc.dex"),
                zip.entries().asSequence().map { it.name }.toList(),
                "the old signature, pack and scripts are gone",
            )
            assertEquals("com.example.showcase", ProtoManifest.packageId(zip.bytes(AabAssembler.MANIFEST)))
            assertContentEquals(pack.readBytes(), zip.bytes("base/assets/game.bin"))
            assertEquals(ZipEntry.STORED, zip.getEntry("base/assets/game.bin").method)
            assertEquals("dex of game.bin", zip.bytes("base/assets/skate/scripts/abc.dex").decodeToString())
            assertContentEquals(config, zip.bytes("BundleConfig.pb"))
            assertContentEquals(ICON_BYTES, zip.bytes("base/res/mipmap-hdpi-v4/ic_launcher.png"), "no app icon: the template's stays")
        }
        assertEquals(listOf("showcase.aab"), out.parentFile.list().orFail().toList(), "the work files are gone")
    }

    @Test
    fun Assemble_WithIcon_ReplacesTheIconsTheResourceTableNames() {
        val sizes = mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192)
            .mapKeys { "base/res/mipmap-${it.key}-v4/ic_launcher.png" }
        val template = template(icon = false, extra = sizes.mapValues { (_, size) -> blankPng(size) })
        val out = File(dir, "a.aab")

        assembler.assemble(template, pack(emptyMap()), AndroidApp(app.packageId, app.label, 1, "1", png(512, 512)), upload, out)

        ZipFile(out).use { zip ->
            for ((name, size) in sizes) {
                val image = assertNotNull(ImageIO.read(ByteArrayInputStream(zip.bytes(name))), name)
                assertEquals(size to size, image.width to image.height, name)
                assertEquals(0xFF2080C0.toInt(), image.getRGB(size / 2, size / 2), "$name is not the app icon")
            }
        }
        assertTrue(AabAssembler.hasLauncherIcons(template))
        assertFalse(AabAssembler.hasLauncherIcons(template(icon = false, table = false)))
    }

    @Test
    fun Assemble_DebuggableTemplate_Fails() {
        val debuggable = element(
            "manifest", attr("package", "a.b"),
            children = listOf(element("application", attr("debuggable", "true", ProtoManifest.ATTR_DEBUGGABLE, boolItem(true)))),
        )
        val error = assertFailsWith<IOException> {
            assembler.assemble(template(manifestBytes = debuggable), pack(emptyMap()), app, upload, File(dir, "a.aab"))
        }
        assertTrue(error.message.orFail().contains("debuggable"), error.message)
        assertFalse(File(dir, "a.aab").exists())
    }

    @Test
    fun Assemble_AnApkAsTemplate_Fails() {
        val apk = File(dir, "t.apk").apply { ZipOutputStream(outputStream()).use { it.putNextEntry(ZipEntry("AndroidManifest.xml")); it.closeEntry() } }
        val error = assertFailsWith<IOException> { assembler.assemble(apk, pack(emptyMap()), app, upload, File(dir, "a.aab")) }
        assertTrue(error.message.orFail().contains("not an App Bundle"), error.message)
    }

    @Test
    fun Assemble_TypeScriptInThePack_FailsBeforeWriting() {
        val pack = pack(mapOf("Assets/Scripts/b.ts" to ByteArray(1)))
        val error = assertFailsWith<IOException> { assembler.assemble(template(), pack, app, upload, File(dir, "a.aab")) }
        assertTrue(
            error.message.orFail().startsWith("Android games cannot run TypeScript or JavaScript scripts"),
            error.message,
        )
        assertTrue(calls.isEmpty())
    }

    @Test
    fun BundleSigner_CommandKeepsPasswordsOffTheCommandLine() {
        val signer = BundleSigner(File("jarsigner"))
        val signing = ApkSigning(File("k.p12"), "upload", "store-secret".toCharArray(), "key-secret".toCharArray())

        val command = signer.command(File("in.aab"), File("out.aab"), signing)

        assertFalse(command.any { "secret" in it }, command.toString())
        assertEquals(ApkTools.STORE_PASSWORD_ENV, command[command.indexOf("-storepass:env") + 1])
        assertEquals(listOf("-signedjar", "out.aab", "in.aab", "upload"), command.takeLast(4))
        assertEquals(mapOf(ApkTools.STORE_PASSWORD_ENV to "store-secret", ApkTools.KEY_PASSWORD_ENV to "key-secret"), signer.environment(signing))
    }

    /** jarsigner signs with a throwaway upload key the test makes with keytool; `jarsigner -verify` accepts the result. */
    @Test
    fun BundleSigner_SignsWithAnUploadKey_VerifiesWithJarsigner() {
        val signer = assertNotNull(BundleSigner.find(), "the test JVM is a JDK with jarsigner")
        val bin = File(System.getProperty("java.home"), "bin")
        val keytool = File(bin, if (File(bin, "keytool.exe").isFile) "keytool.exe" else "keytool")
        val keystore = File(dir, "upload.p12")
        run(
            listOf(keytool.path, "-genkeypair", "-keystore", keystore.path, "-storetype", "PKCS12", "-alias", "upload",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "1", "-dname", "CN=Skate test upload key",
                "-storepass:env", "P", "-keypass:env", "P"),
            mapOf("P" to TEST_PASSWORD),
        )
        val unsigned = File(dir, "unsigned.aab")
        assembler.writeBundle(template(), pack(emptyMap()), emptyList(), app, unsigned)
        val signed = File(dir, "signed.aab")

        signer.sign(unsigned, signed, ApkSigning(keystore, "upload", TEST_PASSWORD.toCharArray()))

        ZipFile(signed).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertTrue("META-INF/UPLOAD.SF" in names && "META-INF/UPLOAD.RSA" in names, names.toString())
        }
        val jarsigner = File(bin, if (File(bin, "jarsigner.exe").isFile) "jarsigner.exe" else "jarsigner")
        val verify = run(listOf(jarsigner.path, "-verify", signed.path), emptyMap())
        assertTrue("jar verified" in verify, verify)
    }

    @Test
    fun BundleSigner_Find_FallsBackToJavaHome_NullWithoutJarsigner() {
        assertEquals(null, BundleSigner.find(env = { null }, javaHome = dir.path))
        val name = if (System.getProperty("os.name").startsWith("Windows")) "jarsigner.exe" else "jarsigner"
        File(dir, "jdk/bin/$name").apply { parentFile.mkdirs() }.writeText("")
        val signer = assertNotNull(BundleSigner.find(env = { if (it == "JAVA_HOME") File(dir, "jdk").path else null }, javaHome = dir.path))
        assertEquals(File(dir, "jdk/bin/$name").path, signer.command(File("i"), File("o"), upload).first())
    }

    @Test
    fun PlayListing_IconIs512Png() {
        val icon = ImageIO.read(ByteArrayInputStream(PlayListing.icon(png(64, 32))))
        assertEquals(512 to 512, icon.width to icon.height)
        assertEquals(0xFF2080C0.toInt(), icon.getRGB(256, 256))
    }

    private fun run(command: List<String>, env: Map<String, String>): String {
        val builder = ProcessBuilder(command).redirectErrorStream(true)
        builder.environment().putAll(env)
        val process = builder.start()
        val output = process.inputStream.readBytes().decodeToString()
        assertTrue(process.waitFor(120, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), output)
        return output
    }

    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/export/android/$name")).use { it.readBytes() }

    private fun ZipFile.bytes(name: String): ByteArray = getInputStream(assertNotNull(getEntry(name), name)).use { it.readBytes() }

    private fun template(
        icon: Boolean = true,
        table: Boolean = true,
        extra: Map<String, ByteArray> = emptyMap(),
        manifestBytes: ByteArray = manifest,
    ): File {
        val file = File(dir, "template-${System.nanoTime()}.aab")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray, stored: Boolean = false) {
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
            put("BundleConfig.pb", config)
            put(AabAssembler.MANIFEST, manifestBytes)
            if (table) put(AabAssembler.RESOURCES, resources)
            put("base/dex/classes.dex", "dex\n035".toByteArray())
            put("base/lib/x86_64/libgame.so", ByteArray(100))
            if (icon) put("base/res/mipmap-hdpi-v4/ic_launcher.png", ICON_BYTES)
            put("base/root/kotlin/kotlin.kotlin_builtins", ByteArray(500))
            put("base/assets/game.bin", "old".toByteArray(), stored = true)
            put("base/assets/skate/scripts/old.dex", "old".toByteArray())
            put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0".toByteArray())
            put("META-INF/UPLOAD.SF", ByteArray(4))
            put("META-INF/UPLOAD.RSA", ByteArray(4))
            extra.forEach { (name, bytes) -> put(name, bytes) }
        }
        return file
    }

    private fun element(name: String, vararg attributes: ProtoMessage, children: List<ByteArray> = emptyList()): ByteArray {
        val element = ProtoMessage().apply {
            setString(3, name)
            attributes.forEach { fields += ProtoMessage.Field(4, ProtoMessage.LENGTH, bytes = it.encode()) }
            children.forEach { fields += ProtoMessage.Field(5, ProtoMessage.LENGTH, bytes = it) }
        }
        return ProtoMessage().apply { setMessage(1, element) }.encode()
    }

    private fun attr(name: String, value: String, resourceId: Int = 0, compiled: ProtoMessage? = null) = ProtoMessage().apply {
        if (resourceId != 0) setString(1, "http://schemas.android.com/apk/res/android")
        setString(2, name)
        setString(3, value)
        if (resourceId != 0) setVarint(5, resourceId.toLong())
        compiled?.let { setMessage(6, it) }
    }

    private fun intItem(value: Int) = ProtoMessage().apply { setMessage(7, ProtoMessage().apply { setVarint(6, value.toLong()) }) }
    private fun boolItem(value: Boolean) = ProtoMessage().apply { setMessage(7, ProtoMessage().apply { setVarint(8, if (value) 1 else 0) }) }
    private fun refItem(id: Int) = ProtoMessage().apply { setMessage(1, ProtoMessage().apply { setVarint(2, id.toLong()) }) }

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
        /** The throwaway test key's password: the keystore lives in the test's temp folder only. */
        const val TEST_PASSWORD = "skate-test-only"

        val ICON_BYTES: ByteArray = ByteArrayOutputStream().also {
            ImageIO.write(BufferedImage(72, 72, BufferedImage.TYPE_INT_ARGB), "png", it)
        }.toByteArray()
    }
}
