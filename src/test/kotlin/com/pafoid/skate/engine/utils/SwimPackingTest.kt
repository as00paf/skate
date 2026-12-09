package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.SwimSounds
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** AST-69: the swim clips are engine defaults, and an export with a swimmer packs them. */
class SwimPackingTest {
    @TempDir
    lateinit var dir: File

    private val engineRoot = File(System.getProperty("user.dir"))
    private val projectDir get() = File(dir, "Game").also { if (!it.isDirectory) ProjectLayout.create(it) }

    private fun project(swimmer: Boolean): Project {
        val ser = Serializer(AssetPaths().apply {
            projectRoot = projectDir.absoluteFile
            engineDefaults = EngineDefaultResolver(engineRoot) { projectRoot }
        })
        val scene = Scene("Main")
        if (swimmer) scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(SwimComponent()))
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(ser.encodeFile(FileKind.SCENE, scene)) }
        val file = File(projectDir, "Game.skateproject")
        val p = Project(name = "Game", projectPath = file.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        file.writeText(Serializer().encodeFile(FileKind.PROJECT, p))
        return p
    }

    private fun packedPaths(p: Project): Set<String> {
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"), engineRoot = engineRoot).pack(p, outputDir = out))
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        return Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8)).values.flatten().map { it.path }.toSet()
    }

    @Test
    fun SwimClips_AreEngineDefaults_ThatShipWithTheEngine() {
        assertEquals(SwimSounds.ALL, EngineDefaults.Sounds.SWIM)
        assertTrue(EngineDefaults.Sounds.ALL.containsAll(SwimSounds.ALL))
        assertTrue(EngineDefaults.CATALOG.containsAll(SwimSounds.ALL), "catalog defaults: copied and packed")
        val missing = SwimSounds.ALL.filterNot { File(engineRoot, "assets/" + EngineDefaults.logicalPath(it)).isFile }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun SceneWithASwimmer_PacksTheSwimSounds() {
        val paths = packedPaths(project(swimmer = true))
        assertTrue(paths.containsAll(SwimSounds.ALL), "swim sounds: ${paths.filter { "Sounds" in it }}")
    }

    @Test
    fun SceneWithoutASwimmer_DoesNotPackThem() {
        assertFalse(packedPaths(project(swimmer = false)).any { it in SwimSounds.ALL })
    }
}
