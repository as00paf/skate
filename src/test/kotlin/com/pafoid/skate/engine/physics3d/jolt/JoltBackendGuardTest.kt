package com.pafoid.skate.engine.physics3d.jolt

import com.pafoid.skate.architecture.MainSources
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JoltBackendGuardTest {

    private fun kotlinFiles(): List<Path> = MainSources.paths()

    @Test
    fun JoltLayering_OnlyJoltBackendPackageImportsJoltJni() {
        val violations = kotlinFiles()
            .filter { !MainSources.relative(it).startsWith("engine/physics3d/jolt/") }
            .filter { Regex("""\bcom\.github\.stephengold\.joltjni\b""").containsMatchIn(it.readText()) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only engine/physics3d/jolt may reference jolt-jni: $violations")
    }

    @Test
    fun JoltLayering_OnlyPhysics3DFactoryConstructsJoltPhysics() {
        val allowed = setOf("Physics3DFactory.kt", "JoltPhysics3D.kt")
        val violations = kotlinFiles()
            .filter { it.fileName.toString() !in allowed }
            .filter { Regex("""\bJoltPhysics3D\(""").containsMatchIn(it.readText()) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only Physics3DFactory may construct JoltPhysics3D: $violations")
    }
}
