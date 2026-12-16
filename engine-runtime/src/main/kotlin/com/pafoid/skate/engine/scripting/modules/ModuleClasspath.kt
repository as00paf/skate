package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.core.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import org.joml.Vector3f
import org.joml.primitives.AABBf
import java.io.File
import java.net.JarURLConnection
import java.net.URL

/**
 * What a project's `Code/` compiles against: `:engine-runtime` and the libraries it exposes as `api`, found where the
 * running JVM loaded them (a jar in a distribution, a classes folder in a Gradle run). The editor, the desktop
 * backends, LWJGL, Bullet, Jolt, ImGui and LuaJ are not on it, so game code cannot name them.
 */
object ModuleClasspath {

    fun discover(): List<File> =
        listOf(Engine::class.java, Vector3f::class.java, AABBf::class.java, CoroutineScope::class.java, KSerializer::class.java, Json::class.java, Unit::class.java)
            .mapNotNull { type -> type.protectionDomain?.codeSource?.location?.let { File(it.toURI()) } }
            .distinct()

    /** The kotlinx.serialization compiler plugin, a runtime dependency of the editor and the CLI only; null elsewhere. */
    fun serializationPlugin(loader: ClassLoader = ModuleClasspath::class.java.classLoader): File? =
        loader.getResource(SERIALIZATION_PLUGIN_CLASS)?.let { containerOf(it, SERIALIZATION_PLUGIN_CLASS) }

    internal fun containerOf(resource: URL, resourcePath: String): File? = when (resource.protocol) {
        "jar" -> File((resource.openConnection() as JarURLConnection).jarFileURL.toURI())
        "file" -> File(resource.toURI()).path.removeSuffix(File(resourcePath).path).let(::File)
        else -> null
    }

    private const val SERIALIZATION_PLUGIN_CLASS = "org/jetbrains/kotlinx/serialization/compiler/extensions/SerializationComponentRegistrar.class"
}
