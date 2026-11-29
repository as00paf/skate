package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * Every concrete `@Serializable` subclass of `Component` or `SceneComponent` under `engine/` is registered in the
 * Serializer's polymorphic `Component` module; an unregistered one fails to save or load with the scene (QA-23, AST-51).
 */
class ComponentRegistrationGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        .resolve("src/main/kotlin/com/pafoid/skate")

    @Test
    fun Serialization_EveryConcreteSerializableComponentIsRegistered() {
        val registered = registeredNames(root.resolve("engine/assets/serialization/Serializer.kt").readText())
        val declared = Files.walk(root.resolve("engine")).use { paths ->
            paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }
                .toList()
                .flatMap { serializableComponents(it.readText()) }
        }

        // The scan itself must keep seeing the scene components (a parser regression would pass vacuously)
        assertTrue("DayNightCycleComponent" in declared && "ScenePhysicsComponent" in declared, "scene components not found by the scan: $declared")
        val missing = declared.filter { it !in registered }
        assertTrue(missing.isEmpty(), "Components missing from Serializer polymorphic module: $missing")
    }

    @Test
    fun Scan_UnregisteredSceneComponentIsReported() {
        val source = """
            @Serializable
            data class FogVolume(
                @Contextual val color: Vector3f = Vector3f(1f),
                var density: Float = 0.1f,
            ) : SceneComponent() {
                fun f() = Unit
            }
        """.trimIndent()
        val registry = "polymorphic(Component::class) { subclass(Transform::class) }"

        assertEquals(listOf("FogVolume"), serializableComponents(source).filter { it !in registeredNames(registry) })
    }

    @Test
    fun Scan_FindsEveryConcreteComponentShapeAndSkipsTheRest() {
        val source = """
            @Serializable
            class NoArgs : SceneComponent()
            @Serializable @SerialName("x")
            open class Annotated(@Transient var t: Int = 0) : Component(), Cloneable
            @Serializable
            data class Generic<T>(val list: List<Pair<Int, String>> = emptyList()) : Component() { }
            @Serializable
            abstract class Base : Component()
            @Serializable
            data class NotAComponent(val x: Int = 0)
            class NotSerializable : Component()
            @Serializable
            data class Inner(val p: Int = 0) : OtherComponent()
        """.trimIndent()

        assertEquals(listOf("NoArgs", "Annotated", "Generic"), serializableComponents(source))
    }

    @Test
    fun Registry_AcceptsSimpleAndFullyQualifiedNames() {
        val registry = """
            subclass(Transform::class)
            subclass(com.pafoid.skate.engine.ecs.components.DestructibleComponent::class)
        """.trimIndent()

        assertEquals(setOf("Transform", "DestructibleComponent"), registeredNames(registry))
    }

    companion object {
        private val SUBCLASS = Regex("""subclass\(\s*([\w.]+)::class\s*\)""")
        private val CLASS_HEADER = Regex("""@Serializable\b((?:\s*@\w+(?:\([^)]*\))?)*)\s*((?:\w+\s+)*)class\s+(\w+)(\s*<[^>{(]*>)?""")
        private val SUPERTYPE = Regex("""^\s*:\s*(?:Scene)?Component\(\)""")

        /** Simple names of the classes the Serializer registers (`subclass(X::class)` or `subclass(a.b.X::class)`). */
        fun registeredNames(registry: String): Set<String> =
            SUBCLASS.findAll(registry).map { it.groupValues[1].substringAfterLast('.') }.toSet()

        /** Concrete `@Serializable` classes in [source] whose superclass is `Component()` or `SceneComponent()`. */
        fun serializableComponents(source: String): List<String> = CLASS_HEADER.findAll(source).mapNotNull { m ->
            val modifiers = m.groupValues[2].split(Regex("\\s+"))
            if ("abstract" in modifiers || "sealed" in modifiers) return@mapNotNull null
            val afterConstructor = skipBalancedParens(source, m.range.last + 1) ?: return@mapNotNull null
            m.groupValues[3].takeIf { SUPERTYPE.containsMatchIn(source.substring(afterConstructor, minOf(source.length, afterConstructor + 200))) }
        }.toList()

        /** Index after the primary constructor's `(...)` starting at [from] (or [from] when there is none). */
        private fun skipBalancedParens(source: String, from: Int): Int? {
            var i = from
            while (i < source.length && source[i].isWhitespace()) i++
            if (i >= source.length || source[i] != '(') return from
            var depth = 0
            while (i < source.length) {
                when (source[i]) {
                    '(' -> depth++
                    ')' -> if (--depth == 0) return i + 1
                }
                i++
            }
            return null
        }
    }
}
