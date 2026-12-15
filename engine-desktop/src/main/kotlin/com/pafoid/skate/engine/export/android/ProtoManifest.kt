package com.pafoid.skate.engine.export.android

import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Paths

/**
 * Edits an App Bundle's `base/manifest/AndroidManifest.xml`, which is aapt2's proto XML (`XmlNode` in aapt2's
 * `Resources.proto`), not the binary XML of an APK: the same edits as [BinaryManifest] (package id, version code and
 * name, the application's label, provider authorities and permissions renamed with the package id).
 */
object ProtoManifest {
    // XmlNode
    private const val NODE_ELEMENT = 1

    // XmlElement
    private const val ELEMENT_NAME = 3
    private const val ELEMENT_ATTRIBUTE = 4
    private const val ELEMENT_CHILD = 5

    // XmlAttribute
    private const val ATTR_NAMESPACE = 1
    private const val ATTR_NAME_FIELD = 2
    private const val ATTR_VALUE = 3
    private const val ATTR_RESOURCE_ID = 5
    private const val ATTR_COMPILED_ITEM = 6

    // Item, String, Primitive
    private const val ITEM_STR = 2
    private const val ITEM_PRIM = 7
    private const val STRING_VALUE = 1
    private const val PRIM_INT_DECIMAL = 6
    private const val PRIM_BOOLEAN = 8

    const val ATTR_DEBUGGABLE = 0x0101000f

    private val PERMISSION_ELEMENTS = setOf("permission", "uses-permission", "permission-group", "permission-tree")

    /** An element's attribute as read: [intValue] is its compiled integer or boolean (1 or 0), when it has one. */
    data class Attribute(val element: String, val name: String, val resourceId: Int, val value: String, val intValue: Long?)

    /** Every attribute of every element, in document order. */
    fun attributes(manifest: ByteArray): List<Attribute> {
        val out = mutableListOf<Attribute>()
        fun walk(element: ProtoMessage) {
            val tag = element.string(ELEMENT_NAME).orEmpty()
            for (attr in element.messages(ELEMENT_ATTRIBUTE)) {
                val prim = attr.message(ATTR_COMPILED_ITEM)?.message(ITEM_PRIM)
                out += Attribute(
                    tag, attr.string(ATTR_NAME_FIELD).orEmpty(), resourceId(attr), attr.string(ATTR_VALUE).orEmpty(),
                    prim?.varint(PRIM_INT_DECIMAL) ?: prim?.varint(PRIM_BOOLEAN),
                )
            }
            element.messages(ELEMENT_CHILD).forEach { node -> node.message(NODE_ELEMENT)?.let(::walk) }
        }
        walk(root(manifest))
        return out
    }

    fun packageId(manifest: ByteArray): String =
        attributes(manifest).firstOrNull { it.element == "manifest" && it.name == "package" && it.resourceId == 0 }?.value
            ?: throw IOException("the bundle's manifest has no package attribute")

    /** Whether `<application android:debuggable="true">`: Google Play refuses such a bundle. */
    fun isDebuggable(manifest: ByteArray): Boolean = attributes(manifest).any {
        it.element == "application" && it.resourceId == ATTR_DEBUGGABLE && (it.intValue?.let { v -> v != 0L } ?: (it.value == "true"))
    }

    fun patch(manifest: ByteArray, patch: ManifestPatch): ByteArray {
        val node = ProtoMessage.parse(manifest)
        val root = node.message(NODE_ELEMENT)?.takeIf { it.string(ELEMENT_NAME) == "manifest" }
            ?: throw IOException("the bundle's manifest has no <manifest> element")
        val oldPackage = root.messages(ELEMENT_ATTRIBUTE).firstOrNull(::isPackage)?.string(ATTR_VALUE)
            ?: throw IOException("the bundle's manifest has no package attribute")
        val found = mutableSetOf<String>()

        fun edit(element: ProtoMessage, depth: Int) {
            val tag = element.string(ELEMENT_NAME).orEmpty()
            element.editMessages(ELEMENT_ATTRIBUTE) { attr ->
                val id = resourceId(attr)
                when {
                    depth == 0 && isPackage(attr) -> attr.also { setString(it, patch.packageId); found += "package" }
                    depth == 0 && id == BinaryManifest.ATTR_VERSION_CODE -> attr.also { setInt(it, patch.versionCode); found += "versionCode" }
                    depth == 0 && id == BinaryManifest.ATTR_VERSION_NAME -> attr.also { setString(it, patch.versionName); found += "versionName" }
                    depth == 1 && tag == "application" && id == BinaryManifest.ATTR_LABEL -> attr.also { setString(it, patch.label); found += "label" }
                    id == BinaryManifest.ATTR_AUTHORITIES || id == BinaryManifest.ATTR_PERMISSION ||
                        (id == BinaryManifest.ATTR_NAME && tag in PERMISSION_ELEMENTS) -> {
                        val value = attr.string(ATTR_VALUE) ?: return@editMessages null
                        val renamed = value.split(';').joinToString(";") { BinaryManifest.renamePackage(it, oldPackage, patch.packageId) }
                        if (renamed == value) null else attr.also { setString(it, renamed) }
                    }
                    else -> null
                }
            }
            element.editMessages(ELEMENT_CHILD) { child ->
                val childElement = child.message(NODE_ELEMENT) ?: return@editMessages null
                edit(childElement, depth + 1)
                child.also { it.setMessage(NODE_ELEMENT, childElement) }
            }
        }
        edit(root, 0)
        for (required in listOf("versionCode", "versionName", "label")) {
            if (required !in found) throw IOException("the bundle's manifest has no android:$required attribute")
        }
        node.setMessage(NODE_ELEMENT, root)
        return node.encode()
    }

    private fun root(manifest: ByteArray): ProtoMessage =
        ProtoMessage.parse(manifest).message(NODE_ELEMENT) ?: throw IOException("the bundle's manifest has no root element")

    private fun resourceId(attr: ProtoMessage): Int = attr.varint(ATTR_RESOURCE_ID)?.toInt() ?: 0

    private fun isPackage(attr: ProtoMessage) =
        attr.string(ATTR_NAME_FIELD) == "package" && attr.string(ATTR_NAMESPACE).isNullOrEmpty() && resourceId(attr) == 0

    /** The text, and a compiled string in place of any compiled value (a reference to a string resource, say). */
    private fun setString(attr: ProtoMessage, value: String) {
        attr.setString(ATTR_VALUE, value)
        if (attr.has(ATTR_COMPILED_ITEM)) {
            val item = ProtoMessage().apply { setMessage(ITEM_STR, ProtoMessage().apply { setString(STRING_VALUE, value) }) }
            attr.setMessage(ATTR_COMPILED_ITEM, item)
        }
    }

    private fun setInt(attr: ProtoMessage, value: Int) {
        attr.setString(ATTR_VALUE, value.toString())
        val item = ProtoMessage().apply { setMessage(ITEM_PRIM, ProtoMessage().apply { setVarint(PRIM_INT_DECIMAL, value.toLong()) }) }
        attr.setMessage(ATTR_COMPILED_ITEM, item)
    }
}

/** An App Bundle module's `resources.pb` (aapt2's proto `ResourceTable`). */
object ProtoResources {
    /** The module-relative files (`res/mipmap-hdpi-v4/ic_launcher.png`) the resource [type]/[name] points to, in every configuration. */
    fun filePaths(table: ByteArray, type: String, name: String): List<String> {
        val out = mutableListOf<String>()
        for (pkg in ProtoMessage.parse(table).messages(2)) {
            for (t in pkg.messages(3).filter { it.string(2) == type }) {
                for (entry in t.messages(3).filter { it.string(2) == name }) {
                    for (config in entry.messages(6)) {
                        config.message(2)?.message(4)?.message(5)?.string(1)?.let { out += it }
                    }
                }
            }
        }
        return out
    }
}

/** An App Bundle's `BundleConfig.pb`: which files bundletool keeps uncompressed in the APKs it makes. */
object BundleConfigs {
    private const val COMPRESSION = 3
    private const val UNCOMPRESSED_GLOB = 1

    fun uncompressedGlobs(config: ByteArray): List<String> =
        ProtoMessage.parse(config).message(COMPRESSION)?.strings(UNCOMPRESSED_GLOB).orEmpty()

    /** Whether [path] (module-relative, `assets/game.bin`) matches one of the bundle's uncompressed globs. */
    fun isUncompressed(config: ByteArray, path: String): Boolean = uncompressedGlobs(config).any { glob ->
        runCatching { FileSystems.getDefault().getPathMatcher("glob:$glob").matches(Paths.get(path)) }.getOrDefault(false)
    }

    /** [config] with [path] kept uncompressed: unchanged when a glob already covers it, else with [path] added as one. */
    fun keepUncompressed(config: ByteArray, path: String): ByteArray {
        if (isUncompressed(config, path)) return config
        val message = ProtoMessage.parse(config)
        val compression = message.message(COMPRESSION) ?: ProtoMessage()
        compression.addString(UNCOMPRESSED_GLOB, path)
        message.setMessage(COMPRESSION, compression)
        return message.encode()
    }
}
