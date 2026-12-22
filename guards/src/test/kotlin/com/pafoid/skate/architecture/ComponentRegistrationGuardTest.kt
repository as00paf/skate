package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ComponentRegistrationGuardTest {

    @Test
    fun Serialization_EveryConcreteSerializableComponentIsRegistered() {
        val engine = MainSources.texts("engine").map { it.second }
        val registry = MainSources.path("engine/ecs/components/ComponentRegistry.kt")
        val registered = registeredNames(SourceIndex.text(registry))
        val declared = engine.flatMap { serializableComponents(it) }

        assertTrue("DayNightCycleComponent" in declared && "ScenePhysicsComponent" in declared, "scene components not found by the scan: $declared")
        val missing = declared.filter { it !in registered }
        assertTrue(missing.isEmpty(), "Components missing from ComponentRegistry.builtIn: $missing")
    }

    @Test
    fun Serialization_EngineRegistersNoComponentAsAGameComponent() {
        val offenders = MainSources.texts("engine").filter { factoryRegistrations(it.second) > 0 }
            .map { MainSources.relative(it.first) }
        assertTrue(
            offenders.isEmpty(),
            "engine components belong in ComponentRegistry.builtIn, not ComponentRegistry.register: $offenders",
        )
    }

    @Test
    fun Scan_CountsFactoryRegistrations_NotTheModuleHookCall() {
        val source = """
            ComponentRegistry.register { SkateStateComponent() }
            ComponentRegistry.register<SkateComboComponent>  { SkateComboComponent() }
            ComponentRegistry.register(type, serializer, create)
        """.trimIndent()

        assertEquals(2, factoryRegistrations(source))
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
        val registry = "listOf(component<Transform>(GENERAL) { Transform() })"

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
            component<Transform>(GENERAL) { Transform() },
            component<com.pafoid.skate.engine.ecs.components.DestructibleComponent>(PHYSICS) { DestructibleComponent() },
            Entry(ScriptDataComponent::class, ScriptDataComponentSerializer, SCRIPTING, addable = false) { ScriptDataComponent() },
        """.trimIndent()

        assertEquals(setOf("Transform", "DestructibleComponent", "ScriptDataComponent"), registeredNames(registry))
    }

    companion object {
        private val FACTORY_REGISTRATION = Regex("""ComponentRegistry\.register\s*(<[^>]*>\s*)?\{""")
        private val REGISTERED = Regex("""component<\s*([\w.]+)\s*>\(|Entry\(\s*([\w.]+)::class""")
        private val CLASS_HEADER = Regex("""@Serializable\b((?:\s*@\w+(?:\([^)]*\))?)*)\s*((?:\w+\s+)*)class\s+(\w+)(\s*<[^>{(]*>)?""")
        private val SUPERTYPE = Regex("""^\s*:\s*(?:Scene)?Component\(\)""")

        fun registeredNames(registry: String): Set<String> =
            REGISTERED.findAll(registry)
                .map { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.substringAfterLast('.') }
                .toSet()

        fun factoryRegistrations(source: String): Int = FACTORY_REGISTRATION.findAll(source).count()

        fun serializableComponents(source: String): List<String> = CLASS_HEADER.findAll(source).mapNotNull { m ->
            val modifiers = m.groupValues[2].split(Regex("\\s+"))
            if ("abstract" in modifiers || "sealed" in modifiers) return@mapNotNull null
            val afterConstructor = skipBalancedParens(source, m.range.last + 1) ?: return@mapNotNull null
            m.groupValues[3].takeIf { SUPERTYPE.containsMatchIn(source.substring(afterConstructor, minOf(source.length, afterConstructor + 200))) }
        }.toList()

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
