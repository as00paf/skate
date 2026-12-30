package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EngineLayeringGuardTest {

    @Test
    fun EngineLayering_OnlyPhysics3DFactoryConstructsBulletPhysics() {
        val allowed = setOf("Physics3DFactory.kt", "BulletPhysics3D.kt")
        val violations = MainSources.paths()
            .filter { it.fileName.toString() !in allowed }
            .filter { Regex("""\bBulletPhysics3D\(""").containsMatchIn(SourceIndex.text(it)) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only Physics3DFactory may construct BulletPhysics3D: $violations")
    }

    @Test
    fun EngineLayering_OnlyBulletBackendPackageImportsBulletTypes() {
        val violations = MainSources.paths()
            .filter { !MainSources.relative(it).startsWith("engine/physics3d/bullet/") }
            .filter { Regex("""\bcom\.jme3\.""").containsMatchIn(SourceIndex.text(it)) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only engine/physics3d/bullet may reference com.jme3: $violations")
    }

    @Test
    fun EngineLayering_TemplatesAddObjectsThroughAddChild() {
        val violations = MainSources.files("templates")
            .filter { Regex("""\bchildren(\.add(All)?\(|\s*\+=)""").containsMatchIn(it.readText()) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Use addChild: children.add leaves the object without a parent: $violations")
    }
}
