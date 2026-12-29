package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.utils.AssetsPacker
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PackedGameFixedUpdateTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine().apply { startHeadless() }
    private val runtime = ProjectRuntime(engine, PostProcessConfig())

    @AfterEach
    fun close() {
        runtime.reset()
        engine.destroy()
    }

    @Test
    fun ExportedGame_StepsScriptsAtTheProjectsPhysicsRate() {
        val pack = ByteArrayPackSource(exportedPack().readBytes())
        val (header, headerSize) = readFileHeader(pack)
        val atlas = checkNotNull(header) { "no header in the pack" }
        val project = checkNotNull(loadProjectAndIcon(pack, atlas, headerSize).first) { "no project in the pack" }
        GameStartup.applyPhysicsRate(engine.systemManager, project)
        assertTrue(runtime.openPacked(project, pack, atlas, headerSize))
        engine.runtimePlaying = true
        repeat(MAX_START_FRAMES) { if (fixedUpdates().isEmpty()) engine.update(FRAME) }
        val started = fixedUpdates().size

        repeat(60) { engine.update(FRAME) }

        assertEquals(List(120) { "FIXED 120 120" }, fixedUpdates().drop(started))
    }

    private fun fixedUpdates() = engine.logger.logs.map { it.message }
        .filter { "FIXED" in it }.map { "FIXED" + it.substringAfter("FIXED") }

    private fun exportedPack(): File {
        val root = File(dir, "Game").also { ProjectLayout.create(it) }
        val paths = AssetPaths().apply {
            projectRoot = root.absoluteFile
            engineDefaults = EngineDefaultResolver()
        }
        val serializer = Serializer(paths)
        File(root, SCRIPT).apply { parentFile.mkdirs() }.writeText(PROBE)
        val probe = GameObject("Probe").addComponent(Transform()).addComponent(ScriptComponent(SCRIPT))
        val scene = File(ProjectLayout.scenesDir(root), "Main.scene")
        scene.writeText(serializer.encodeFile(FileKind.SCENE, Scene("Main").apply { addChild(probe) }))
        val projectFile = File(root, "Game.skateproject")
        val project = Project(
            name = "PackedFixedUpdate",
            projectPath = projectFile.absolutePath,
            defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
            physicsFPS = 120,
        )
        projectFile.writeText(serializer.encodeFile(FileKind.PROJECT, project))
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))
        root.deleteRecursively()
        return File(out, AssetsPacker.BIN_FILE)
    }

    private companion object {
        const val FRAME = 1f / 60f
        const val MAX_START_FRAMES = 600
        const val SCRIPT = "Assets/Scripts/Probe.lua"
        val PROBE = """
            function onFixedUpdate(ctx, dt)
              local clockRate = math.floor(1 / ctx.time.fixedDeltaTime + 0.5)
              ctx.log.info('FIXED ' .. math.floor(1 / dt + 0.5) .. ' ' .. clockRate)
            end
        """.trimIndent()
    }
}
