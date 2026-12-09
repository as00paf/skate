package com.pafoid.skate.game

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.foliage.DensityMask
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.AssetsPacker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/**
 * ECS-44: the exported game points the foliage system at its scene ([GameStartup.useScenePath]), so the density masks
 * packed beside the scene thin its patches as in the editor.
 */
class GameFoliageMasksTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }

    /** Packs a project whose default scene has a 16 m meadow with its left half painted out; returns the output folder. */
    private fun packedMeadow(): File {
        val editor = AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() }
        val meadow = GameObject("Meadow").addComponent(Transform()).addComponent(
            FoliageComponent(areaSizeX = 16f, areaSizeZ = 16f, layers = mutableListOf(FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f))),
        )
        val scene = Scene("Main").apply { addChild(meadow) }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(Serializer(editor).encodeFile(FileKind.SCENE, scene)) }
        val mask = DensityMask(16, 16).also { m -> for (z in 0 until 16) for (x in 0 until 8) m[x, z] = 0f }
        FoliageMasks.write(File(projectDir, FoliageMasks.maskPath("Scenes/Main.scene", meadow.guid, 0)), mask)
        val projectFile = File(projectDir, "Game.skateproject")
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        projectFile.writeText(Serializer(editor).encodeFile(FileKind.PROJECT, project))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden")) // the game has only the pack
        return out
    }

    @Test
    fun ExportedGame_LoadsItsScene_AndThePackedFoliageMasksApply() {
        val bin = File(packedMeadow(), AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val game = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        // As GameMain: the project from the pack, then its default scene by the path the project names
        val project = checkNotNull(loadProjectAndIcon(bin, atlas, headerSize).first) { "no project in the pack" }
        val scene = Serializer(game).decodeFile<Scene>(FileKind.SCENE, checkNotNull(game.readText(project.defaultScene)) { "scene ${project.defaultScene} not packed" })
        scene.linkChildren()
        val patch = scene.children.single { it.name == "Meadow" }.getComponent<FoliageComponent>()!!

        val transforms = TransformSystem().also { it.init(scene) }
        val foliage = FoliageSystem(assetPaths = { game }).also { it.init(scene) }
        GameStartup.useScenePath(foliage, project)
        transforms.update(1f / 60f)
        foliage.update(1f / 60f)

        val xs = patch.runtime.cells.flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].x(it) } }
        assertTrue(xs.size > 30, "the right half keeps its plants: ${xs.size}")
        assertTrue(xs.none { it < -0.6f }, "nothing on the painted-out half: ${xs.filter { it < -0.6f }.take(5)}")
        assertEquals(project.defaultScene, foliage.scenePath)
    }
}
