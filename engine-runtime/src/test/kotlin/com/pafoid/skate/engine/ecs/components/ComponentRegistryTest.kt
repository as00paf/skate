package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.MissingComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Modifier
import java.util.jar.JarFile

/** Only for [Scan_ReportsAConcreteComponentTheRegistryLacks]: a component no registry knows. */
internal class UnregisteredScanProbe : Component()

class ComponentRegistryTest {

    @Test
    fun Completeness_EveryConcreteEngineComponentIsRegistered() {
        val declared = concreteComponents(classesRoot(Component::class.java))
        assertTrue(Transform::class.java in declared, "the scan found $declared")
        assertTrue(ScenePhysicsComponent::class.java in declared, "the scan found $declared")

        val missing = declared.filter { ComponentRegistry.builtIn.none { e -> e.type.java == it } }.map { it.name }
        assertEquals(emptyList<String>(), missing, "add these to ComponentRegistry.builtIn")
    }

    @Test
    fun Scan_ReportsAConcreteComponentTheRegistryLacks() {
        val declared = concreteComponents(classesRoot(ComponentRegistryTest::class.java))

        assertTrue(UnregisteredScanProbe::class.java in declared, "the scan found $declared")
        assertTrue(ComponentRegistry.entry(UnregisteredScanProbe::class) == null)
    }

    @Test
    fun Entries_AreUnique_AndEachFactoryMakesItsOwnType() {
        val types = ComponentRegistry.builtIn.map { it.type }
        val twice = types.groupBy { it }.filter { it.value.size > 1 }.keys
        assertEquals(emptySet<Any>(), twice, "registered twice")
        ComponentRegistry.builtIn.forEach { entry ->
            val made = entry.create?.invoke() ?: return@forEach
            assertEquals(entry.type, made::class, "${entry.type.simpleName} factory")
        }
    }

    @Test
    fun Addable_HasAFactory_CodeOnlyComponentsAreNotAddable() {
        assertTrue(ComponentRegistry.builtIn.filter { it.addable }.all { it.create != null })
        val codeOnlyTypes = listOf(
            InputStateComponent::class, NativeScriptComponent::class,
            ProjectileComponent::class, SkeletonComponent::class,
        )
        for (codeOnly in codeOnlyTypes) {
            assertEquals(false, ComponentRegistry.entry(codeOnly)?.addable, "${codeOnly.simpleName}")
        }
        assertEquals(true, ComponentRegistry.entry(Transform::class)?.addable)
        assertEquals(true, ComponentRegistry.entry(StatsComponent::class)?.addable)
        assertEquals(ComponentCategory.PHYSICS, ComponentRegistry.entry(RigidBody3D::class)?.category)
    }

    @Test
    fun NameKey_IsTheClassName() {
        assertEquals("component.BoxCollider3D", ComponentRegistry.nameKey(BoxCollider3D::class))
    }

    private companion object {
        /** The missing-component placeholder is the serializer's fallback for unknown types, never registered. */
        val NOT_REGISTERED: Set<Class<*>> = setOf(MissingComponent::class.java)

        fun classesRoot(type: Class<*>): File = File(type.protectionDomain.codeSource.location.toURI())

        /** Concrete, named `Component` subclasses under `com/pafoid/skate` in a classes directory or jar. */
        fun concreteComponents(root: File): List<Class<*>> = classNames(root).mapNotNull { name ->
            runCatching { Class.forName(name, false, Component::class.java.classLoader) }.getOrNull()
        }.filter {
            Component::class.java.isAssignableFrom(it) && !Modifier.isAbstract(it.modifiers) && !it.isInterface &&
                !it.isAnonymousClass && !it.isLocalClass && !it.isSynthetic && it !in NOT_REGISTERED
        }.sortedBy { it.name }

        fun classNames(root: File): List<String> {
            val paths = if (root.isDirectory) {
                root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toList()
            } else {
                JarFile(root).use { jar -> jar.entries().asSequence().map { it.name }.toList() }
            }
            return paths.filter { it.startsWith("com/pafoid/skate/") && it.endsWith(".class") }
                .map { it.removeSuffix(".class").replace('/', '.') }
        }
    }
}
