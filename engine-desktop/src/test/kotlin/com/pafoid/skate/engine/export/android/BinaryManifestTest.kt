package com.pafoid.skate.engine.export.android

import com.pafoid.skate.testing.orFail
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The manifest's `package` value, read back through [BinaryManifest.attributes]. */
internal fun BinaryManifest.packageId(manifest: ByteArray): String =
    checkNotNull(attributes(manifest).single { it.element == "manifest" && it.name == "package" && it.resourceId == 0 }.string)

class BinaryManifestTest {

    private val patch = ManifestPatch("com.example.showcase", 10203, "1.2.3", "Feature Showcase")

    /** The player's manifest as aapt2 compiled it (android-debug.apk): a UTF-16 pool. */
    private val player: ByteArray = checkNotNull(javaClass.getResourceAsStream("/export/android/player-manifest.axml")).use { it.readBytes() }

    private fun List<BinaryManifest.Attribute>.value(element: String, resourceId: Int) =
        single { it.element == element && it.resourceId == resourceId }

    @Test
    fun Patch_PlayerManifest_SetsPackageVersionAndLabel() {
        assertEquals("com.pafoid.skate.player", BinaryManifest.packageId(player))

        val patched = BinaryManifest.patch(player, patch)

        val attributes = BinaryManifest.attributes(patched)
        assertEquals("com.example.showcase", BinaryManifest.packageId(patched))
        assertEquals(BinaryManifest.TYPE_INT_DEC, attributes.value("manifest", BinaryManifest.ATTR_VERSION_CODE).type)
        assertEquals(10203, attributes.value("manifest", BinaryManifest.ATTR_VERSION_CODE).data)
        assertEquals("1.2.3", attributes.value("manifest", BinaryManifest.ATTR_VERSION_NAME).string)
        assertEquals("Feature Showcase", attributes.value("application", BinaryManifest.ATTR_LABEL).string)
    }

    @Test
    fun Patch_PlayerManifest_LeavesEveryOtherAttributeAsItWas() {
        val changed = setOf(0 to "package", BinaryManifest.ATTR_VERSION_CODE to "", BinaryManifest.ATTR_VERSION_NAME to "", BinaryManifest.ATTR_LABEL to "")
        fun BinaryManifest.Attribute.isPatched() = (resourceId to if (resourceId == 0) name else "") in changed

        val before = BinaryManifest.attributes(player).filterNot { it.isPatched() }
        val after = BinaryManifest.attributes(BinaryManifest.patch(player, patch)).filterNot { it.isPatched() }

        assertEquals(before, after)
        assertTrue(after.any { it.string == "com.pafoid.skate.android.PlayerActivity" }, "the activity keeps its class name")
    }

    @Test
    fun Patch_IsRepeatable_OnItsOwnOutput() {
        val once = BinaryManifest.patch(player, patch)
        val twice = BinaryManifest.patch(once, patch.copy(packageId = "com.example.other", versionCode = 2))

        assertEquals("com.example.other", BinaryManifest.packageId(twice))
        assertEquals(2, BinaryManifest.attributes(twice).value("manifest", BinaryManifest.ATTR_VERSION_CODE).data)
    }

    @Test
    fun Patch_RenamesAuthoritiesAndPermissionsUnderThePackage_NotClassNames() {
        for (utf8 in listOf(false, true)) {
            val manifest = TestManifest(utf8).build(
                "manifest" to listOf(TestManifest.Attr("package", 0, "com.old.app"), TestManifest.Attr("versionCode", BinaryManifest.ATTR_VERSION_CODE, int = 1),
                    TestManifest.Attr("versionName", BinaryManifest.ATTR_VERSION_NAME, "0.1")),
                "permission" to listOf(TestManifest.Attr("name", BinaryManifest.ATTR_NAME, "com.old.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")),
                "uses-permission" to listOf(TestManifest.Attr("name", BinaryManifest.ATTR_NAME, "com.old.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")),
                "uses-permission" to listOf(TestManifest.Attr("name", BinaryManifest.ATTR_NAME, "android.permission.VIBRATE")),
                "application" to listOf(TestManifest.Attr("label", BinaryManifest.ATTR_LABEL, "Skate")),
                "activity" to listOf(TestManifest.Attr("name", BinaryManifest.ATTR_NAME, "com.old.app.MainActivity")),
                "provider" to listOf(
                    TestManifest.Attr("name", BinaryManifest.ATTR_NAME, "androidx.startup.InitializationProvider"),
                    TestManifest.Attr("authorities", BinaryManifest.ATTR_AUTHORITIES, "com.old.app.androidx-startup;com.old.application.files"),
                ),
            )

            val attributes = BinaryManifest.attributes(BinaryManifest.patch(manifest, patch))

            val names = attributes.filter { it.resourceId == BinaryManifest.ATTR_NAME }.map { it.element to it.string }
            assertEquals(
                listOf(
                    "permission" to "com.example.showcase.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
                    "uses-permission" to "com.example.showcase.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
                    "uses-permission" to "android.permission.VIBRATE",
                    "activity" to "com.old.app.MainActivity",
                    "provider" to "androidx.startup.InitializationProvider",
                ),
                names, "utf8=$utf8",
            )
            assertEquals("com.example.showcase.androidx-startup;com.old.application.files", attributes.value("provider", BinaryManifest.ATTR_AUTHORITIES).string)
            assertEquals("Feature Showcase", attributes.value("application", BinaryManifest.ATTR_LABEL).string)
            assertEquals("1.2.3", attributes.value("manifest", BinaryManifest.ATTR_VERSION_NAME).string)
        }
    }

    @Test
    fun Patch_KeepsNonAsciiLabels() {
        for (utf8 in listOf(false, true)) {
            val manifest = TestManifest(utf8).build(
                "manifest" to listOf(TestManifest.Attr("package", 0, "a.b"), TestManifest.Attr("versionCode", BinaryManifest.ATTR_VERSION_CODE, int = 1),
                    TestManifest.Attr("versionName", BinaryManifest.ATTR_VERSION_NAME, "1")),
                "application" to listOf(TestManifest.Attr("label", BinaryManifest.ATTR_LABEL, "x")),
            )
            val label = "Planche à roulettes — スケート " + "é".repeat(200)

            val patched = BinaryManifest.patch(manifest, patch.copy(label = label))

            assertEquals(label, BinaryManifest.attributes(patched).value("application", BinaryManifest.ATTR_LABEL).string, "utf8=$utf8")
        }
    }

    @Test
    fun Patch_TemplateWithoutVersionName_Fails() {
        val manifest = TestManifest(false).build(
            "manifest" to listOf(TestManifest.Attr("package", 0, "a.b"), TestManifest.Attr("versionCode", BinaryManifest.ATTR_VERSION_CODE, int = 1)),
            "application" to listOf(TestManifest.Attr("label", BinaryManifest.ATTR_LABEL, "x")),
        )
        val error = assertFailsWith<IOException> { BinaryManifest.patch(manifest, patch) }
        assertTrue(error.message.orFail().contains("versionName"), error.message)
    }

    @Test
    fun Patch_NotBinaryXml_Fails() {
        assertFailsWith<IOException> { BinaryManifest.patch("<manifest/>".toByteArray(), patch) }
    }

    @Test
    fun RenamePackage_OnlyTheWholePackageOrItsChildren() {
        assertEquals("n.p", BinaryManifest.renamePackage("o.p", "o.p", "n.p"))
        assertEquals("n.p.X", BinaryManifest.renamePackage("o.p.X", "o.p", "n.p"))
        assertEquals("o.px", BinaryManifest.renamePackage("o.px", "o.p", "n.p"))
    }
}

/**
 * Writes Android binary XML as aapt2 does, for the patcher's tests: the string pool (attribute names with a resource
 * id first, then the rest), the resource map, the android namespace and flat elements (each ends before the next).
 */
class TestManifest(private val utf8: Boolean) {
    class Attr(val name: String, val resourceId: Int, val string: String? = null, val int: Int? = null)

    fun build(vararg elements: Pair<String, List<Attr>>): ByteArray {
        val attrs = elements.flatMap { it.second }
        val ids = attrs.filter { it.resourceId != 0 }.distinctBy { it.name }.map { it.name to it.resourceId }
        val strings = (ids.map { it.first } + "android" + NS + elements.map { it.first } + attrs.filter { it.resourceId == 0 }.map { it.name } +
            attrs.mapNotNull { it.string }).distinct().toMutableList()
        fun index(s: String) = strings.indexOf(s)

        val body = ByteArrayOutputStream()
        fun chunk(type: Int, headerSize: Int, payload: ByteArray) {
            val b = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(type.toShort()).putShort(headerSize.toShort()).putInt(8 + payload.size).put(payload)
            body.write(b.array())
        }
        fun le(size: Int, fill: ByteBuffer.() -> Unit) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

        chunk(0x0180, 8, le(4 * ids.size) { ids.forEach { putInt(it.second) } })
        chunk(0x0100, 16, le(16) { putInt(1).putInt(-1).putInt(index("android")).putInt(index(NS)) })
        for ((tag, list) in elements) {
            chunk(0x0102, 16, le(8 + 20 + 20 * list.size) {
                putInt(1).putInt(-1) // line, comment
                putInt(-1).putInt(index(tag)).putShort(20).putShort(20).putShort(list.size.toShort()).putShort(0).putShort(0).putShort(0)
                list.forEach { a ->
                    putInt(if (a.resourceId != 0) index(NS) else -1).putInt(index(a.name))
                    if (a.string != null) {
                        putInt(index(a.string)).putShort(8).put(0).put(BinaryManifest.TYPE_STRING.toByte()).putInt(index(a.string))
                    } else {
                        putInt(-1).putShort(8).put(0).put(BinaryManifest.TYPE_INT_DEC.toByte()).putInt(a.int ?: 0)
                    }
                }
            })
            chunk(0x0103, 16, le(16) { putInt(1).putInt(-1).putInt(-1).putInt(index(tag)) })
        }
        chunk(0x0101, 16, le(16) { putInt(1).putInt(-1).putInt(index("android")).putInt(index(NS)) })

        val data = ByteArrayOutputStream()
        val offsets = strings.map { s ->
            data.size().also {
                if (utf8) {
                    val bytes = s.toByteArray(Charsets.UTF_8)
                    lengthUtf8(data, s.length)
                    lengthUtf8(data, bytes.size)
                    data.write(bytes)
                    data.write(0)
                } else {
                    data.write(le(2) { putShort(s.length.toShort()) })
                    s.forEach { c -> data.write(le(2) { putChar(c) }) }
                    data.write(byteArrayOf(0, 0))
                }
            }
        }
        while (data.size() % 4 != 0) data.write(0)
        val stringsStart = 28 + 4 * strings.size
        val pool = le(stringsStart + data.size()) {
            putShort(1).putShort(28).putInt(stringsStart + data.size())
            putInt(strings.size).putInt(0).putInt(if (utf8) 0x100 else 0).putInt(stringsStart).putInt(0)
            offsets.forEach { putInt(it) }
            put(data.toByteArray())
        }
        return le(8 + pool.size + body.size()) {
            putShort(3).putShort(8).putInt(8 + pool.size + body.size())
            put(pool).put(body.toByteArray())
        }
    }

    private fun lengthUtf8(out: ByteArrayOutputStream, v: Int) {
        if (v > 0x7F) {
            out.write(0x80 or (v ushr 8))
            out.write(v and 0xFF)
        } else {
            out.write(v)
        }
    }

    private companion object {
        const val NS = "http://schemas.android.com/apk/res/android"
    }
}
