package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.jvm.impl.KJvmCompiledScript
import kotlin.script.experimental.jvmhost.loadScriptFromJar
import kotlin.script.experimental.jvmhost.saveToJar

/**
 * Compiled `.kts` jars shared by every JVM that points at [dir], so only the first JVM pays the Kotlin compiler's
 * warm-up for a given source. Opt-in through the [PROPERTY] system property (the test JVMs set it).
 *
 * Jars are keyed by the source and [fingerprint], which covers what a compiled script binds to: the script API's class
 * files, the Kotlin and JOML versions and the compile options. Any change there misses instead of loading a jar
 * compiled against another API. Several JVMs share the folder, so a jar is written to a temporary file and moved into
 * place; a jar that cannot be read is treated as a miss.
 */
internal class SharedScriptCache(val dir: File, private val fingerprint: String) {

    fun jarFor(source: String): File = File(dir, Hashing.sha256(fingerprint + "\n" + source) + ".jar")

    fun get(source: String): CompiledScript? {
        val jar = jarFor(source)
        if (!jar.isFile) return null
        return try {
            jar.loadScriptFromJar()
        } catch (_: Exception) {
            null
        }
    }

    fun store(source: String, compiled: CompiledScript) {
        val jvm = compiled as? KJvmCompiledScript ?: return
        val target = jarFor(source)
        if (target.isFile) return
        var tmp: File? = null
        try {
            dir.mkdirs()
            tmp = File.createTempFile("kts", ".tmp", dir)
            jvm.saveToJar(tmp)
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (_: Exception) {
            // Another JVM may hold the target open on Windows; its jar has the same content.
        } finally {
            tmp?.delete()
        }
    }

    companion object {
        const val PROPERTY = "skate.scripts.compileCache"

        fun configuredDir(): File? = System.getProperty(PROPERTY)?.takeIf { it.isNotBlank() }?.let(::File)

        /** Null when the script API's class files cannot be listed; the cache is then off. */
        fun create(dir: File, compileOptions: String): SharedScriptCache? =
            apiFingerprint?.let { SharedScriptCache(dir, Hashing.sha256("$it\n$compileOptions")) }

        private val apiFingerprint: String? by lazy { computeApiFingerprint() }

        private fun computeApiFingerprint(): String? = try {
            val apiPackage = SkateScript::class.java.packageName.replace('.', '/') + "/"
            val root = File(SkateScript::class.java.protectionDomain.codeSource.location.toURI())
            val classes: List<Pair<String, ByteArray>> = if (root.isDirectory) {
                File(root, apiPackage).listFiles { f -> f.extension == "class" }.orEmpty().map { it.name to it.readBytes() }
            } else {
                ZipFile(root).use { zip ->
                    zip.entries().asSequence()
                        .filter { it.name.startsWith(apiPackage) && it.name.endsWith(".class") && it.name.indexOf('/', apiPackage.length) < 0 }
                        .map { it.name.substringAfterLast('/') to zip.getInputStream(it).readBytes() }
                        .toList()
                }
            }
            if (classes.isEmpty()) {
                null
            } else {
                val joml = org.joml.Vector3f::class.java.protectionDomain.codeSource?.location?.path.orEmpty()
                val digest = MessageDigest.getInstance("SHA-256")
                digest.update("${KotlinVersion.CURRENT}\n$joml\n".toByteArray())
                classes.sortedBy { it.first }.forEach { (name, bytes) ->
                    digest.update(name.toByteArray())
                    digest.update(bytes)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        } catch (_: Exception) {
            null
        }
    }
}
