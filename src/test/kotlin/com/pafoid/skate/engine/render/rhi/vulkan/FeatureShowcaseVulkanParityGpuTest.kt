package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.post.useSettings
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/** A new showcase area fails [Parity_CoversEveryShowcaseArea] until it gets a view here (GameEngine.md rule 8). */
class FeatureShowcaseVulkanParityGpuTest {

    private val allButDebug = { pass: String -> pass != DEBUG }
    private val everything = { _: String -> true }

    private fun area(key: String) = FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == key })

    private fun Engine.defaults() {
        renderer.renderResources.renderPasses.postProcess.useSettings(PostProcessSettings())
        sceneManager.currentScene?.getComponent<ScenePhysicsComponent>()?.debugEnabled = false
    }

    private fun view(name: String, scene: String, passes: (String) -> Boolean = allButDebug, setup: (Engine) -> Unit) =
        ParityView(name, scene, passes) { e -> e.defaults(); setup(e); if (scene == SHOWCASE) settled[name] = e.settleTerrain() }

    /** Settled terrain state by view, from the last backend rendered; compared across backends before the pixels. */
    private val settled = LinkedHashMap<String, Any?>()

    /**
     * Terrain streams on worker threads at a backend- and machine-dependent pace, so a fixed frame count could capture
     * the hill half built. Zero-length frames keep water and other timed content put.
     */
    private fun Engine.settleTerrain(): Any? {
        val terrains = sceneManager.currentScene!!.getAllComponents<TerrainComponent>()
        var stable = 0
        var last: Any? = null
        var frames = 0
        while (stable < SETTLE_FRAMES && frames < MAX_SETTLE_FRAMES) {
            update(0f)
            Thread.sleep(2)
            frames++
            val now = listOf(EngineStats.terrainGpuBytes.get(), EngineStats.terrainFarTiles.get()) +
                terrains.map { t -> t.runtime.chunks.map { it.cz * 4096 + it.cx }.toSet() }
            stable = if (now == last && EngineStats.terrainQueued.get() == 0) stable + 1 else 0
            last = now
        }
        check(stable >= SETTLE_FRAMES) { "terrain streaming did not settle in $MAX_SETTLE_FRAMES frames" }
        return last
    }

    private val special = setOf("animation", "physics", "particles")

    /** Also rendered on the GL ES backend (AND-2, `GlesShowcaseParityGpuTest`). */
    internal val views: List<ParityView> = buildList {
        add(view("main-scene", MAIN) { e ->
            // Runtime UI text (legend, HUD) from the game's string tables, as in an exported game; first view only.
            e.gameStrings.addStrings(Assets.Strings.GAME_STRINGS)
            e.look(Vector3f(6f, 4f, 8f), Vector3f(0f, 0.8f, 0f))
        })
        add(view("main-skater", MAIN) { e ->
            val skater = e.skinnedObjectPosition()
            e.look(Vector3f(skater).add(1.6f, 1.4f, 2.2f), Vector3f(skater).add(0f, 1f, 0f))
            e.animate()
        })
        // SSAO with a radius that actually samples the scene
        add(view("main-post-all", MAIN) { e ->
            e.look(Vector3f(6f, 4f, 8f), Vector3f(0f, 0.8f, 0f))
            e.renderer.renderResources.renderPasses.postProcess.useSettings(PostProcessSettings().apply {
                PostEffect.entries.forEach { setEnabled(it, true) }
                bloomIntensity = 0.5f
                ssaoRadius = 0.01f
            })
        })
        add(view("showcase-ui-overview", SHOWCASE) { it.focus(FeatureShowcase.overviewTarget()) })
        for (a in FeatureShowcase.AREAS.filter { it.key !in special }) {
            add(view("showcase-${a.key}", SHOWCASE) { it.focus(area(a.key)) })
        }
        add(view("showcase-animation", SHOWCASE) { e -> e.focus(area("animation")); e.animate() })
        add(view("showcase-physics", SHOWCASE, everything) { e ->
            e.focus(area("physics"))
            e.sceneManager.currentScene?.getComponent<ScenePhysicsComponent>()?.debugEnabled = true
        })
        // Last: the particle system stays paused after it (in edit mode it would clear the simulated particles)
        add(view("showcase-particles", SHOWCASE) { e -> e.focus(area("particles")); e.simulateParticles() })
    }

    internal fun tolerance(view: ParityView): FrameDiff.Tolerance = when (view.name) {
        "main-post-all" -> VulkanPostProcessParityGpuTest.SSAO_TOLERANCE
        "showcase-physics" -> VulkanOverlayParityGpuTest.DEBUG_TOLERANCE
        else -> VulkanGeometryParityGpuTest.TOLERANCE
    }

    private fun Engine.simulateParticles() {
        val scene = checkNotNull(sceneManager.currentScene)
        scene.getAllComponents<ParticleEmitter>().forEachIndexed { i, emitter -> emitter.seed = 1000 + i }
        val particles = checkNotNull(systemManager.getSystem<ParticleSystem>()) { "no particle system" }
        scene.isRunning = true
        try {
            repeat(90) { particles.update(1f / 60f) }
        } finally {
            scene.isRunning = false
        }
        particles.enabled = false
        check(scene.getAllComponents<ParticleEmitter>().any { it.runtime.pool.count > 0 }) { "no live particles" }
    }

    @Test
    fun Parity_CoversEveryShowcaseArea() {
        val covered = views.map { it.name.removePrefix("showcase-") }.toSet()
        assertEquals(emptyList<String>(), FeatureShowcase.AREAS.map { it.key }.filter { it !in covered }, "showcase areas without a parity view")
    }

    @Test
    @GpuTest
    fun FullFrame_EveryShowcaseAreaAndMainScene_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(File("build/qa16"))
        settled.clear()
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val glTerrain = settled.toMap()
        settled.clear()
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        assertEquals(glTerrain, settled.toMap(), "settled terrain (GPU bytes, far tiles, resident chunks) differs between backends")
        val (report, failures) = harness.compare("QA-16 full-frame parity (every pass)", views, gl, vk, ::tolerance)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

    private companion object {
        const val DEBUG = "DebugPass"
        const val SETTLE_FRAMES = 30
        const val MAX_SETTLE_FRAMES = 1500
    }
}
