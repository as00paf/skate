package com.pafoid.skate.engine.export.android

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What an export changes in the template's manifest. */
data class ManifestPatch(
    val packageId: String,
    val versionCode: Int,
    val versionName: String,
    val label: String,
)

/**
 * Edits the template APK's compiled `AndroidManifest.xml` (Android's binary XML), so an export needs no `aapt2`:
 * the package id, `versionCode`, `versionName` and the application's label. Strings the patch needs are appended to
 * the string pool, and the attributes point at them; nothing else moves, so the resource map and every other
 * reference stay valid. Values that start with the template's package id and name a provider authority or a
 * permission are renamed with it, so two exported games never claim the same authority or permission.
 */
object BinaryManifest {
    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102

    private const val UTF8_FLAG = 0x100
    private const val SORTED_FLAG = 0x1
    private const val POOL_HEADER_SIZE = 28
    private const val NO_ENTRY = -1

    const val TYPE_STRING = 0x03
    const val TYPE_INT_DEC = 0x10

    // android:* attribute resource ids (android.R.attr)
    const val ATTR_LABEL = 0x01010001
    const val ATTR_NAME = 0x01010003
    const val ATTR_PERMISSION = 0x01010006
    const val ATTR_AUTHORITIES = 0x01010018
    const val ATTR_VERSION_CODE = 0x0101021b
    const val ATTR_VERSION_NAME = 0x0101021c

    private val PERMISSION_ELEMENTS = setOf("permission", "uses-permission", "permission-group", "permission-tree")

    /** An element's attribute as read: its name, resource id (0 when none) and value. */
    data class Attribute(val element: String, val name: String, val resourceId: Int, val type: Int, val data: Int, val string: String?)

    /** Every attribute of every element, in document order. */
    fun attributes(manifest: ByteArray): List<Attribute> {
        val doc = Document.read(manifest)
        return doc.elements().flatMap { e -> e.attributes.map { a -> doc.describe(e, a) } }
    }

    /** The manifest's `package` value. */
    fun packageId(manifest: ByteArray): String = attributes(manifest)
        .firstOrNull { it.element == "manifest" && it.name == "package" && it.resourceId == 0 }?.string
        ?: throw IOException("the manifest has no package attribute")

    fun patch(manifest: ByteArray, patch: ManifestPatch): ByteArray {
        val doc = Document.read(manifest)
        val elements = doc.elements()
        val root = elements.firstOrNull { doc.strings[it.name] == "manifest" } ?: throw IOException("the manifest has no <manifest> element")
        val packageAttr = root.attributes.firstOrNull { doc.attributeName(it) == "package" && doc.resourceId(it) == 0 }
            ?: throw IOException("the manifest has no package attribute")
        val oldPackage = doc.stringValue(packageAttr) ?: throw IOException("the manifest's package is not a string")

        doc.setString(packageAttr, patch.packageId)
        doc.setInt(doc.require(root, ATTR_VERSION_CODE, "versionCode"), patch.versionCode)
        doc.setString(doc.require(root, ATTR_VERSION_NAME, "versionName"), patch.versionName)
        val application = elements.firstOrNull { doc.strings[it.name] == "application" }
            ?: throw IOException("the manifest has no <application> element")
        doc.setString(doc.require(application, ATTR_LABEL, "label"), patch.label)

        for (element in elements) {
            val tag = doc.strings[element.name]
            for (attr in element.attributes) {
                val id = doc.resourceId(attr)
                val renames = id == ATTR_AUTHORITIES || id == ATTR_PERMISSION || (id == ATTR_NAME && tag in PERMISSION_ELEMENTS)
                if (!renames) continue
                val value = doc.stringValue(attr) ?: continue
                val renamed = value.split(';').joinToString(";") { renamePackage(it, oldPackage, patch.packageId) }
                if (renamed != value) doc.setString(attr, renamed)
            }
        }
        return doc.write()
    }

    internal fun renamePackage(value: String, old: String, new: String): String = when {
        value == old -> new
        value.startsWith("$old.") -> new + value.substring(old.length)
        else -> value
    }

    private class Element(val name: Int, val attributes: List<Int>)

    /** The manifest's bytes, its decoded string pool and its resource map; attribute edits go to [body] in place. */
    private class Document(
        val strings: MutableList<String>,
        private val utf8: Boolean,
        private val poolFlags: Int,
        private val styleOffsets: IntArray,
        private val styleData: ByteArray,
        private val resourceIds: IntArray,
        /** Every chunk after the string pool, as read. */
        private val body: ByteArray,
    ) {
        private val bodyBuffer = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)

        fun elements(): List<Element> {
            val out = mutableListOf<Element>()
            var p = 0
            while (p + 8 <= body.size) {
                val type = bodyBuffer.getShort(p).toInt() and 0xFFFF
                val headerSize = bodyBuffer.getShort(p + 2).toInt() and 0xFFFF
                val size = bodyBuffer.getInt(p + 4)
                if (size < 8 || p + size > body.size) throw IOException("corrupt manifest chunk at ${p}")
                if (type == RES_XML_START_ELEMENT_TYPE) {
                    val ext = p + headerSize
                    val name = bodyBuffer.getInt(ext + 4)
                    val attributeStart = bodyBuffer.getShort(ext + 8).toInt() and 0xFFFF
                    val attributeSize = bodyBuffer.getShort(ext + 10).toInt() and 0xFFFF
                    val count = bodyBuffer.getShort(ext + 12).toInt() and 0xFFFF
                    out += Element(name, List(count) { i -> ext + attributeStart + i * attributeSize })
                }
                p += size
            }
            return out
        }

        fun attributeName(attr: Int): String? = strings.getOrNull(bodyBuffer.getInt(attr + 4))

        fun resourceId(attr: Int): Int = bodyBuffer.getInt(attr + 4).let { name -> if (name in resourceIds.indices) resourceIds[name] else 0 }

        fun type(attr: Int): Int = body[attr + 15].toInt() and 0xFF

        fun data(attr: Int): Int = bodyBuffer.getInt(attr + 16)

        fun stringValue(attr: Int): String? = if (type(attr) == TYPE_STRING) strings.getOrNull(data(attr)) else null

        fun describe(element: Element, attr: Int) = Attribute(
            strings[element.name], strings[bodyBuffer.getInt(attr + 4)], resourceId(attr), type(attr), data(attr), stringValue(attr),
        )

        fun require(element: Element, resourceId: Int, name: String): Int =
            element.attributes.firstOrNull { resourceId(it) == resourceId }
                ?: throw IOException("the template manifest's <${strings[element.name]}> has no android:$name")

        fun setString(attr: Int, value: String) {
            val index = strings.indexOf(value).takeIf { it >= 0 } ?: strings.size.also { strings += value }
            bodyBuffer.putInt(attr + 8, index)
            bodyBuffer.putShort(attr + 12, 8)
            body[attr + 14] = 0
            body[attr + 15] = TYPE_STRING.toByte()
            bodyBuffer.putInt(attr + 16, index)
        }

        fun setInt(attr: Int, value: Int) {
            bodyBuffer.putInt(attr + 8, NO_ENTRY)
            bodyBuffer.putShort(attr + 12, 8)
            body[attr + 14] = 0
            body[attr + 15] = TYPE_INT_DEC.toByte()
            bodyBuffer.putInt(attr + 16, value)
        }

        fun write(): ByteArray {
            val pool = writePool()
            val total = 8 + pool.size + body.size
            val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
            out.putShort(RES_XML_TYPE.toShort()).putShort(8).putInt(total)
            out.put(pool).put(body)
            return out.array()
        }

        private fun writePool(): ByteArray {
            val data = ByteArrayOutputStream()
            val offsets = IntArray(strings.size)
            strings.forEachIndexed { i, s ->
                offsets[i] = data.size()
                if (utf8) writeUtf8(data, s) else writeUtf16(data, s)
            }
            while (data.size() % 4 != 0) data.write(0)
            val stringsStart = POOL_HEADER_SIZE + 4 * (strings.size + styleOffsets.size)
            val stylesStart = if (styleOffsets.isEmpty()) 0 else stringsStart + data.size()
            val size = stringsStart + data.size() + styleData.size
            val out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            out.putShort(RES_STRING_POOL_TYPE.toShort()).putShort(POOL_HEADER_SIZE.toShort()).putInt(size)
            // Appended strings break a sorted pool's order
            out.putInt(strings.size).putInt(styleOffsets.size).putInt(poolFlags and SORTED_FLAG.inv())
            out.putInt(stringsStart).putInt(stylesStart)
            offsets.forEach(out::putInt)
            styleOffsets.forEach(out::putInt)
            out.put(data.toByteArray()).put(styleData)
            return out.array()
        }

        companion object {
            fun read(bytes: ByteArray): Document {
                val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                if (bytes.size < 8 || (b.getShort(0).toInt() and 0xFFFF) != RES_XML_TYPE) throw IOException("not a binary XML manifest")
                val fileHeader = b.getShort(2).toInt() and 0xFFFF
                val pool = fileHeader
                if ((b.getShort(pool).toInt() and 0xFFFF) != RES_STRING_POOL_TYPE) throw IOException("the manifest does not start with its string pool")
                val poolSize = b.getInt(pool + 4)
                val poolHeader = b.getShort(pool + 2).toInt() and 0xFFFF
                val stringCount = b.getInt(pool + 8)
                val styleCount = b.getInt(pool + 12)
                val flags = b.getInt(pool + 16)
                val stringsStart = b.getInt(pool + 20)
                val stylesStart = b.getInt(pool + 24)
                val utf8 = flags and UTF8_FLAG != 0
                val strings = MutableList(stringCount) { i ->
                    val at = pool + stringsStart + b.getInt(pool + poolHeader + 4 * i)
                    if (utf8) readUtf8(bytes, at) else readUtf16(b, at)
                }
                val styleOffsets = IntArray(styleCount) { i -> b.getInt(pool + poolHeader + 4 * (stringCount + i)) }
                val styleData = if (styleCount == 0) ByteArray(0) else bytes.copyOfRange(pool + stylesStart, pool + poolSize)

                val bodyStart = pool + poolSize
                val body = bytes.copyOfRange(bodyStart, b.getInt(4).coerceAtMost(bytes.size))
                var resourceIds = IntArray(0)
                if (body.size >= 8) {
                    val bb = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
                    if ((bb.getShort(0).toInt() and 0xFFFF) == RES_XML_RESOURCE_MAP_TYPE) {
                        val header = bb.getShort(2).toInt() and 0xFFFF
                        resourceIds = IntArray((bb.getInt(4) - header) / 4) { bb.getInt(header + 4 * it) }
                    }
                }
                return Document(strings, utf8, flags, styleOffsets, styleData, resourceIds, body)
            }

            private fun readUtf16(b: ByteBuffer, at: Int): String {
                var p = at
                var length = b.getShort(p).toInt() and 0xFFFF
                p += 2
                if (length and 0x8000 != 0) {
                    length = ((length and 0x7FFF) shl 16) or (b.getShort(p).toInt() and 0xFFFF)
                    p += 2
                }
                return CharArray(length) { b.getChar(p + 2 * it) }.concatToString()
            }

            private fun readUtf8(bytes: ByteArray, at: Int): String {
                var p = at
                // The UTF-16 length, then the UTF-8 length; each one or two bytes
                p += if (bytes[p].toInt() and 0x80 != 0) 2 else 1
                var length = bytes[p].toInt() and 0xFF
                p++
                if (length and 0x80 != 0) {
                    length = ((length and 0x7F) shl 8) or (bytes[p].toInt() and 0xFF)
                    p++
                }
                return String(bytes, p, length, Charsets.UTF_8)
            }

            private fun writeUtf16(out: ByteArrayOutputStream, s: String) {
                fun u16(v: Int) {
                    out.write(v and 0xFF)
                    out.write((v ushr 8) and 0xFF)
                }
                if (s.length > 0x7FFF) {
                    u16(0x8000 or (s.length ushr 16))
                    u16(s.length and 0xFFFF)
                } else {
                    u16(s.length)
                }
                s.forEach { u16(it.code) }
                u16(0)
            }

            private fun writeUtf8(out: ByteArrayOutputStream, s: String) {
                fun length(v: Int) {
                    if (v > 0x7F) {
                        out.write(0x80 or (v ushr 8))
                        out.write(v and 0xFF)
                    } else {
                        out.write(v)
                    }
                }
                val encoded = s.toByteArray(Charsets.UTF_8)
                if (s.length > 0x7FFF || encoded.size > 0x7FFF) throw IOException("manifest string too long: ${s.take(40)}...")
                length(s.length)
                length(encoded.size)
                out.write(encoded)
                out.write(0)
            }
        }
    }
}
