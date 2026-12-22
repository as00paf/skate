package com.pafoid.skate.engine.scripting.modules

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.util.jar.JarInputStream

/** What [ModuleClassScan] reads from one class file: names in internal form (`a/b/C`). */
internal class ModuleClassInfo(
    val name: String,
    val superName: String?,
    val interfaces: List<String>,
    val isAbstract: Boolean,
    val isInterface: Boolean,
    /** Class names the bytecode links to: class constants and type descriptors, not string literals. */
    val referencedNames: List<String>,
)

/**
 * Reads the class files of a compiled module without loading them: no class loader, so no static initializer of
 * user code runs while the editor checks it.
 */
internal object ModuleClassScan {

    fun readJar(jar: ByteArray): List<ModuleClassInfo> =
        JarInputStream(ByteArrayInputStream(jar)).use { input ->
            generateSequence { input.nextJarEntry }
                .filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF/") }
                .map { read(input.readBytes()) }
                .toList()
        }

    fun read(bytes: ByteArray): ModuleClassInfo {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        require(input.readInt() == MAGIC) { "not a class file" }
        input.readUnsignedShort()
        input.readUnsignedShort()
        val count = input.readUnsignedShort()
        val utf8 = arrayOfNulls<String>(count)
        val classIndex = IntArray(count)
        val stringTargets = HashSet<Int>()
        var i = 1
        while (i < count) {
            when (val tag = input.readUnsignedByte()) {
                TAG_UTF8 -> utf8[i] = input.readUTF()
                TAG_CLASS -> classIndex[i] = input.readUnsignedShort()
                TAG_STRING -> stringTargets += input.readUnsignedShort()
                TAG_INTEGER, TAG_FLOAT, TAG_FIELD, TAG_METHOD, TAG_INTERFACE_METHOD, TAG_NAME_AND_TYPE,
                TAG_DYNAMIC, TAG_INVOKE_DYNAMIC -> input.skipNBytes(4)
                TAG_LONG, TAG_DOUBLE -> {
                    input.skipNBytes(8)
                    i++
                }
                TAG_METHOD_HANDLE -> input.skipNBytes(3)
                TAG_METHOD_TYPE, TAG_MODULE, TAG_PACKAGE -> input.skipNBytes(2)
                else -> throw IllegalArgumentException("unknown constant pool tag $tag")
            }
            i++
        }
        fun className(): String =
            requireNotNull(utf8[classIndex[input.readUnsignedShort()]]) { "a class entry has no name" }
        val access = input.readUnsignedShort()
        val name = className()
        val superIndex = input.readUnsignedShort()
        val superName = if (superIndex == 0) null else utf8[classIndex[superIndex]]
        val interfaces = List(input.readUnsignedShort()) { className() }
        val referenced = utf8.filterIndexed { index, _ -> index !in stringTargets }.filterNotNull()
        return ModuleClassInfo(
            name = name,
            superName = superName,
            interfaces = interfaces,
            isAbstract = access and ACC_ABSTRACT != 0,
            isInterface = access and ACC_INTERFACE != 0,
            referencedNames = referenced,
        )
    }

    /**
     * The module's entry points: concrete, named classes that implement [entryType] (internal form) directly or
     * through other classes of the module. Anonymous classes (`Outer$1`) do not count.
     */
    fun entryPoints(classes: List<ModuleClassInfo>, entryType: String): List<ModuleClassInfo> {
        val byName = classes.associateBy { it.name }
        fun implements(info: ModuleClassInfo, seen: MutableSet<String>): Boolean {
            if (!seen.add(info.name)) return false
            val supers = listOfNotNull(info.superName) + info.interfaces
            return entryType in supers || supers.any { s -> byName[s]?.let { implements(it, seen) } == true }
        }
        return classes.filter { !it.isAbstract && !it.isInterface && !isAnonymous(it.name) && implements(it, HashSet()) }
            .sortedBy { it.name }
    }

    /** Per class, the forbidden package prefixes (internal form) its bytecode links to. */
    fun forbiddenReferences(classes: List<ModuleClassInfo>, forbidden: List<String>): Map<String, List<String>> =
        classes.associate { info ->
            info.name to forbidden.filter { prefix -> info.referencedNames.any { prefix in it } }
        }.filterValues { it.isNotEmpty() }

    private fun isAnonymous(name: String): Boolean = name.substringAfterLast('$', "x").all { it.isDigit() }

    private const val MAGIC = 0xCAFEBABE.toInt()
    private const val ACC_INTERFACE = 0x0200
    private const val ACC_ABSTRACT = 0x0400
    private const val TAG_UTF8 = 1
    private const val TAG_INTEGER = 3
    private const val TAG_FLOAT = 4
    private const val TAG_LONG = 5
    private const val TAG_DOUBLE = 6
    private const val TAG_CLASS = 7
    private const val TAG_STRING = 8
    private const val TAG_FIELD = 9
    private const val TAG_METHOD = 10
    private const val TAG_INTERFACE_METHOD = 11
    private const val TAG_NAME_AND_TYPE = 12
    private const val TAG_METHOD_HANDLE = 15
    private const val TAG_METHOD_TYPE = 16
    private const val TAG_DYNAMIC = 17
    private const val TAG_INVOKE_DYNAMIC = 18
    private const val TAG_MODULE = 19
    private const val TAG_PACKAGE = 20
}
