package com.pafoid.skate.engine.scripting.host

import java.io.ByteArrayInputStream
import java.util.jar.JarInputStream

/**
 * Defines classes from an in-memory jar, without temporary files. Shared by precompiled scripts ([JvmScriptLoader])
 * and project modules (`JvmModuleLoader`); everything else resolves through [parent], the engine's loader.
 */
class JarBytesClassLoader(jar: ByteArray, parent: ClassLoader) : ClassLoader(parent) {
    private val classes: Map<String, ByteArray> = HashMap<String, ByteArray>().also { out ->
        JarInputStream(ByteArrayInputStream(jar)).use { input ->
            generateSequence { input.nextJarEntry }.filter { it.name.endsWith(".class") }.forEach { entry ->
                out[entry.name.removeSuffix(".class").replace('/', '.')] = input.readBytes()
            }
        }
    }

    /** Binary names of the classes this jar holds. */
    val classNames: Set<String> get() = classes.keys

    override fun findClass(name: String): Class<*> {
        val bytes = classes[name] ?: throw ClassNotFoundException(name)
        return defineClass(name, bytes, 0, bytes.size)
    }
}
