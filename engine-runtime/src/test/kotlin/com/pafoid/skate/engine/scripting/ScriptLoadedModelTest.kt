package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.material.MaterialAsset
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ScriptLoadedModelTest {
    @TempDir
    lateinit var project: File

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
    }

    @AfterTest
    fun cleanup() = engine.destroy()

    private fun file(path: String, text: String) =
        File(project, path).apply { parentFile.mkdirs() }.writeText(text)

    /** The seat also asks for a material, which has to be read: it must not show its new model without it. */
    @Test
    fun LoadedModels_ShowOnEveryPartInTheFrameOfTheCall_AndWaitForAMaterialAskedWithThem() {
        engine.serializer.assetPaths.projectRoot = project
        val models = listOf("body", "runner").map { "Assets/Models/$it.obj" }
        models.forEach { file(it, TRIANGLE) }
        file("Assets/Materials/Gold.skmat", MaterialAsset(name = "Gold").toJson())
        file("Assets/Scripts/Sled.lua", SCRIPT)
        val (body, runner) = models.map(engine.assetsManager::loadModel)
        val old = Material(name = "old")
        val parts = listOf("Body", "Runner", "Seat").associateWith { RenderComponent(material = old) }
        val scene = Scene("Level")
        parts.forEach { (name, render) ->
            scene.addChild(GameObject(name).addComponent(Transform()).addComponent(render))
        }
        scene.addChild(
            GameObject("Sled").addComponent(Transform()).addComponent(ScriptComponent("Assets/Scripts/Sled.lua")),
        )
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
        scene.isRunning = true

        val asked = { engine.logger.logs.any { it.message.endsWith("asked") } }
        val end = System.nanoTime() + WAIT_NANOS
        while (!asked() && System.nanoTime() < end) engine.stepSimulation(FRAME)

        assertEquals(emptyList(), engine.logger.logs.map { it.message }.filter { "Sled.lua" in it && "asked" !in it })
        assertSame(body, parts.getValue("Body").model)
        assertSame(runner, parts.getValue("Runner").model)
        val seat = parts.getValue("Seat")
        assertEquals(null to old, seat.model to seat.material)

        while (seat.material === old && System.nanoTime() < end) engine.looks.update()
        assertSame(body, seat.model)
        assertEquals(File(project, "Assets/Materials/Gold.skmat").absolutePath, seat.materialPath)
    }

    private companion object {
        const val FRAME = 1f / 60f
        const val WAIT_NANOS = 20_000_000_000L
        const val TRIANGLE = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvn 0 0 1\nvt 0 0\nf 1/1/1 2/1/1 3/1/1\n"

        val SCRIPT = """
            local done
            function onUpdate(ctx, dt)
              if done then return end
              done = true
              local function part(name) return ctx.scene.find(name).getComponent("Renderer") end
              part("Body").setModel("Assets/Models/body.obj")
              part("Runner").setModel("Assets/Models/runner.obj")
              part("Seat").setModel("Assets/Models/body.obj")
              part("Seat").setMaterial("Assets/Materials/Gold.skmat")
              ctx.log.info("asked")
            end
        """.trimIndent()
    }
}
