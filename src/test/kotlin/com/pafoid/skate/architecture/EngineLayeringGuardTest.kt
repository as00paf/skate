package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

class EngineLayeringGuardTest {

    @Test
    fun EngineLayering_SceneDoesNotConstructBulletPhysicsDirectly() {
        val sceneFile = MainSources.path("engine/ecs/Scene.kt")
        val contents = sceneFile.readText()

        assertFalse(
            contents.contains("import com.pafoid.skate.engine.physics3d.BulletPhysics3D"),
            "Scene.kt must not directly import BulletPhysics3D. Use Physics3DFactory instead."
        )
        assertFalse(
            contents.contains("BulletPhysics3D("),
            "Scene.kt must not directly construct BulletPhysics3D. Use Physics3DFactory instead."
        )
    }

    @Test
    fun EngineLayering_OnlyPhysics3DFactoryConstructsBulletPhysics() {
        val allowed = setOf("Physics3DFactory.kt", "BulletPhysics3D.kt")
        val violations = MainSources.paths()
            .filter { it.fileName.toString() !in allowed }
            .filter { Regex("""\bBulletPhysics3D\(""").containsMatchIn(it.readText()) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only Physics3DFactory may construct BulletPhysics3D: $violations")
    }

    @Test
    fun EngineLayering_OnlyBulletBackendPackageImportsBulletTypes() {
        val violations = MainSources.paths()
            .filter { !MainSources.relative(it).startsWith("engine/physics3d/bullet/") }
            .filter { Regex("""\bcom\.jme3\.""").containsMatchIn(it.readText()) }
            .map { MainSources.relative(it) }
        assertTrue(violations.isEmpty(), "Only engine/physics3d/bullet may reference com.jme3: $violations")
    }

    @Test
    fun EngineLayering_CriticalEnginePathsDoNotImportEditorPackage() {
        val projectRoot = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        assertTrue(MainSources.dirs("engine").isNotEmpty(), "Expected engine source root to exist")
        val guardedFileNames = setOf("InputSystem.kt", "AudioSystem.kt", "SceneManager.kt")

        val guardedFiles = mutableListOf<java.nio.file.Path>()
        val violations = mutableListOf<String>()
        MainSources.paths("engine").let { paths ->
            paths
                .forEach { file ->
                    if (file.fileName.toString() !in guardedFileNames) {
                        return@forEach
                    }
                    guardedFiles.add(file)
                    file.readText()
                        .lineSequence()
                        .forEachIndexed { index, line ->
                            val trimmed = line.trimStart()
                            val isComment = trimmed.startsWith("//") || trimmed.startsWith("*")
                            if (isComment) return@forEachIndexed
                            if (trimmed.startsWith("import com.pafoid.skate.editor.")) {
                                val relativePath = projectRoot.relativize(file).invariantSeparatorsPathString
                                violations.add("$relativePath:${index + 1} -> ${line.trim()}")
                            }
                        }
                }
        }

        assertTrue(
            guardedFiles.size == guardedFileNames.size,
            "Expected to guard files ${guardedFileNames.sorted()} but found ${guardedFiles.map { it.fileName.toString() }.sorted()}"
        )
        assertTrue(
            violations.isEmpty(),
            "Engine/editor layering violation detected in guarded critical engine paths.\n" +
                violations.joinToString("\n")
        )
    }
}
