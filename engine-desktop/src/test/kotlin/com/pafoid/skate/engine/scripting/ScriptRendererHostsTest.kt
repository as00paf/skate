package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.loading.LookLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Scripts of every language swap the model and material of their entity, read off the main thread. */
class ScriptRendererHostsTest {
    @TempDir
    lateinit var project: File

    private val codec = FakeAssetCodec(fail = setOf("broken.obj"))
    private val jobs = JobSystem()
    private val errors = mutableListOf<String>()
    private val looks by lazy {
        val paths = AssetPaths().apply { projectRoot = project }
        LookLoader(AssetsManager(Serializer(paths), LoggerService(), codec), jobs) { errors += it }
    }
    private val oldModel = `3dModel`("old.obj")
    private val oldMaterial = Material(name = "old")
    private val render = RenderComponent(model = oldModel, material = oldMaterial)

    @AfterTest
    fun stopJobs() = jobs.destroy()

    private fun file(path: String, text: String = "x") =
        File(project, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun writeProject() {
        file(MODEL)
        file("Assets/Models/broken.obj")
        file("Assets/Textures/gold.png")
        val gold = MaterialAsset(
            textures = mapOf("baseColor" to "Assets/Textures/gold.png"),
            params = mapOf("baseColor" to listOf(1f, 0.5f, 0f, 1f)),
        )
        file(MATERIAL, gold.toJson())
    }

    private fun waitFor(vararg renders: RenderComponent, eachFrame: () -> Unit = {}) {
        val end = System.nanoTime() + WAIT_NANOS
        while (renders.any(looks::isLoading) && System.nanoTime() < end) {
            looks.update()
            eachFrame()
            Thread.sleep(1)
        }
        assertFalse(renders.any(looks::isLoading), "still loading")
    }

    private fun run(host: ScriptHost, path: String, source: String) {
        writeProject()
        val script = ScriptComponent(path)
        GameObject("Sled").addComponent(Transform()).addComponent(render).addComponent(script)
        val said = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(looks = looks),
            sceneRoot = { Scene() },
            onError = { errors += it.toString() },
            logSink = { _, message -> said += message.substringAfter("] ") },
            readSource = { source },
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors)
        assertSame(oldModel, render.model, "the old look stays while the files load")
        waitFor(render)
        runtime.update(listOf(script), 1f / 60f)

        assertEquals(emptyList(), errors)
        assertEquals(listOf("asked true", "shown $MODEL $MATERIAL"), said)
        assertEquals(File(project, MODEL).absolutePath, render.model?.path)
        assertEquals(0.25f, render.material?.baseColor?.x, "the Material facade follows the new material")
        assertTrue(Thread.currentThread().name !in codec.decodeThreads(), "decoded on ${codec.decodeThreads()}")
    }

    @Test
    fun Kotlin_SwapsModelAndMaterial() = run(
        KotlinScriptHost(), "sled.kts",
        """
        var paint: ScriptMaterial? = null
        var done = false
        onCreate { ctx ->
            paint = ctx.entity.getComponent<ScriptMaterial>()
            val r = ctx.entity.getComponent<ScriptRenderer>()!!
            r.setModel("$MODEL")
            r.setMaterial("$MATERIAL")
            ctx.log.info("asked " + r.loading)
        }
        onUpdate { ctx, _ ->
            val r = ctx.entity.getComponent<ScriptRenderer>()!!
            if (!r.loading && !done) {
                done = true
                paint!!.color = Vector4f(0.25f, 0f, 0f, 1f)
                ctx.log.info("shown " + r.model + " " + r.material)
            }
        }
        """.trimIndent(),
    )

    @Test
    fun Lua_SwapsModelAndMaterial() = run(
        LuaScriptHost(), "sled.lua",
        """
        local paint, done
        function onCreate(ctx)
          paint = ctx.entity.getComponent("Material")
          local r = ctx.entity.getComponent("Renderer")
          r.setModel("$MODEL")
          r.setMaterial("$MATERIAL")
          ctx.log.info("asked " .. tostring(r.loading))
        end
        function onUpdate(ctx, dt)
          local r = ctx.entity.getComponent("Renderer")
          if not r.loading and not done then
            done = true
            paint.color = { x = 0.25, y = 0, z = 0 }
            ctx.log.info("shown " .. r.model .. " " .. r.material)
          end
        end
        """.trimIndent(),
    )

    @Test
    fun TypeScript_SwapsModelAndMaterial() {
        val host = TypeScriptHost()
        try {
            run(
                host, "sled.ts",
                """
                let paint: any, done = false;
                export function onCreate(ctx: any) {
                  paint = ctx.entity.getComponent("Material");
                  const r = ctx.entity.getComponent("Renderer");
                  r.setModel("$MODEL");
                  r.setMaterial("$MATERIAL");
                  ctx.log.info("asked " + r.loading);
                }
                export function onUpdate(ctx: any, dt: number) {
                  const r = ctx.entity.getComponent("Renderer");
                  if (!r.loading && !done) {
                    done = true;
                    paint.color = { x: 0.25, y: 0, z: 0 };
                    ctx.log.info("shown " + r.model + " " + r.material);
                  }
                }
                """.trimIndent(),
            )
        } finally {
            host.close()
        }
    }

    @Test
    fun AWrongPath_IsReportedOnceAndKeepsTheOldLook() {
        writeProject()
        GameObject("Sled").addComponent(render)
        val wrong = mapOf("Assets/Models/none.obj" to "no such file", "Assets/Models/broken.obj" to "bad ")
        wrong.forEach { (path, reason) ->
            errors.clear()
            repeat(2) {
                looks.setModel(render, path)
                waitFor(render)
            }
            val error = errors.single()
            assertTrue("Sled" in error && path in error && reason in error, error)
        }
        errors.clear()
        looks.setMaterial(render, MODEL)
        waitFor(render)

        assertTrue(MODEL in errors.single(), "a file that is no material: $errors")
        assertSame(oldModel, render.model)
        assertSame(oldMaterial, render.material)
        assertNull(render.materialPath)
    }

    @Test
    fun ModelAndMaterial_ChangeInTheSameFrame_AndNullShowsTheModelsOwn() {
        writeProject()
        looks.setModel(render, MODEL)
        looks.setMaterial(render, MATERIAL)
        waitFor(render) { assertEquals(render.model === oldModel, render.material === oldMaterial) }
        assertNotSame(oldModel, render.model)

        looks.setMaterial(render, null)

        assertNull(render.material)
        assertNull(render.materialPath)
    }

    @Test
    fun ManyEntities_ShareOneReadAndTheirModel_ButNotTheirMaterial() {
        writeProject()
        val sleds = List(3) { RenderComponent() }
        sleds.forEach {
            looks.setModel(it, MODEL)
            looks.setMaterial(it, MATERIAL)
        }
        waitFor(*sleds.toTypedArray())

        assertEquals(1, codec.ops("decodeModel").size)
        assertEquals(1, codec.ops("decodeTexture").size)
        assertSame(sleds[0].model, sleds[1].model)
        assertNotSame(sleds[0].material, sleds[1].material)
    }

    @Test
    fun TheLastModelAskedFor_Wins() {
        writeProject()
        file("Assets/Models/other.obj")
        looks.setModel(render, MODEL)
        looks.setModel(render, "Assets/Models/other.obj")
        waitFor(render)
        repeat(SETTLE_FRAMES) {
            looks.update()
            Thread.sleep(1)
        }

        assertEquals(File(project, "Assets/Models/other.obj").absolutePath, render.model?.path)
    }

    private companion object {
        const val MODEL = "Assets/Models/sled.obj"
        const val MATERIAL = "Assets/Materials/Gold.skmat"
        const val WAIT_NANOS = 20_000_000_000L
        const val SETTLE_FRAMES = 50
    }
}
