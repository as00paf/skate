package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.TerrainScatterEntitySystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateContext
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * SCR-18 demo: the generated Feature Showcase project scatters crate prefabs on `[Terrain] Hills`, and the Crate Picker's
 * real Lua script detaches them through the script API when T is pressed.
 */
class FeatureShowcaseCratePickerTest {

    /** T held on this frame; nothing else. */
    private object PressT : ScriptInput {
        override fun isKeyDown(key: Int) = key == 84
        override fun isKeyPressed(key: Int) = key == 84
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String) = 0f
    }

    @Test
    fun GeneratedProject_PickerTakesEveryScatteredCrate(@TempDir dir: File) {
        val ctx = TemplateContext(dir, "P", NewProjectSettings(template = FeatureShowcaseTemplate.ID))
        FeatureShowcaseTemplate.writeFiles(ctx)
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns mockk<AssetsManager>(relaxed = true) }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = ctx.assetsDir.absolutePath + File.separator }
        val scene = FeatureShowcaseTemplate.buildScenes(ctx, prefabs).single().also { it.isRunning = true }
        assertTrue(File(ctx.assetsDir, FeatureShowcase.TERRAIN_CRATE_PREFAB_FILE).isFile)
        assertTrue("Assets/${FeatureShowcase.TERRAIN_CRATE_PREFAB_FILE}" in FeatureShowcaseTemplate.ownFiles)

        // Streaming in Play: the Hills terrain built, its prefab rule resolved from the project like the engine does.
        val hills = scene.children.single { it.name == FeatureShowcase.TERRAIN }
        // Built in one go (not streamed) headless, as FeatureShowcaseTest does; the entity system works the same.
        val terrain = hills.getComponent<TerrainComponent>()!!.apply { streaming = TerrainStreaming.OFF }
        terrain.runtime.ensureBuilt(terrain.key(42L), parallel = false)
        val failures = mutableListOf<String>()
        val scatter = TerrainScatterEntitySystem(PrefabFileResolver(Serializer(), { File(dir, it).path }) { ref, e -> failures += "$ref: $e" })
        scatter.init(scene)
        repeat(10) { scatter.update(0f) }
        val crates = scatter.spawned(terrain)
        assertEquals(emptyList(), failures)
        assertTrue(crates.isNotEmpty(), "the mound scatters crates")
        assertTrue(crates.all { it.name == FeatureShowcase.TERRAIN_CRATE && it.getComponent<ScatterItem>()!!.isRecording })
        val keys = crates.map { it.getComponent<ScatterItem>()!!.key!! }
        val heights = crates.map { it.getComponent<Transform>()!!.translation.y }

        // detach() keeps the world position: the terrain's world matrix applied, as streaming left it.
        val terrainWorldY = hills.getComponent<Transform>()!!.worldMatrix.m31()
        val picker = scene.children.single { it.name == FeatureShowcase.CRATE_PICKER }
        val component = picker.getComponent<ScriptComponent>()!!
        assertTrue(File(component.path).isFile, component.path)
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            services = ScriptServices(input = PressT),
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
        ).update(listOf(component), 1f / 60f)

        assertEquals(emptyList(), errors)
        assertTrue(logs.any { it.endsWith("took ${crates.size} crates") }, logs.toString())
        assertTrue(logs.any { it.endsWith("${FeatureShowcase.TERRAIN_CRATE_RULE} recording true detached true") }, logs.toString())
        keys.forEach { assertEquals(ScatterRecordKind.TAKEN, terrain.runtime.scatterState.record(it)?.kind, "$it") }
        crates.forEachIndexed { i, crate ->
            assertSame(scene, crate.parent)
            assertNull(crate.getComponent<ScatterItem>())
            val y = crate.getComponent<Transform>()!!.translation.y
            assertEquals(heights[i] + terrainWorldY + 2f, y, 1e-3f, "lifted 2 m")
        }
    }

}
