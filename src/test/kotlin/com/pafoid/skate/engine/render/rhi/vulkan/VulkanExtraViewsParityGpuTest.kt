package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Sprite
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.FogCycle
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

@GpuTest
class VulkanExtraViewsParityGpuTest {
    private val out = File("build/vk27").absoluteFile
    private val initialQuality = ShadowSettings.quality
    private val settled = LinkedHashMap<String, Any?>()

    @AfterEach
    fun restoreQuality() {
        ShadowSettings.quality = initialQuality
    }

    private fun view(
        name: String, scene: String, shadows: ShadowQualityLevel = ShadowQualityLevel.DEFAULT, setup: (Engine) -> Unit,
    ) = ParityView(name, scene, { it != "UiPass" && it != "DebugPass" }) { e ->
        ShadowSettings.quality = shadows
        setup(e)
    }

    private fun Engine.area(key: String) =
        focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == key }))

    private inline fun <reified T : Component> Engine.put(name: String, at: Vector3f, component: T) {
        val go = GameObject(name).addComponent(Transform(at)).addComponent(component)
        checkNotNull(sceneManager.currentScene).addChild(go)
    }

    private val views: List<ParityView> = buildList {
        add(view("cut-out-materials", SHOWCASE) { e ->
            e.area("materials")
            e.material("[Materials] Transparent").apply { alphaMode = AlphaMode.MASK; alphaCutoff = 0.3f }
            e.material("[Materials] Textured").apply {
                alphaMode = AlphaMode.MASK
                alphaCutoff = 0.5f
                baseColor.w = 0.2f
            }
        })
        for (quality in ShadowQualityLevel.entries - ShadowQualityLevel.DEFAULT) {
            add(view("shadows-${quality.name.lowercase()}", SHOWCASE, quality) { it.area("shadows") })
        }
        add(view("trails", SHOWCASE) { it.trails() })
        add(view("under-the-sea", SHOWCASE) { it.look(Vector3f(-400f, -3f, 400f), Vector3f(-400f, 10f, 400.01f)) })
        for (step in FogCycle.Step.entries - FogCycle.Step.OFF) {
            add(view("fog-${step.name.lowercase()}", SHOWCASE) { e ->
                e.area("fog")
                FogCycle.apply(checkNotNull(e.environment()) { "no environment" }, step)
            })
        }
        add(view("sprites", MAIN) { it.sprites() })
        add(view("trees-and-impostors", MAIN) { it.trees() })
        add(view("far-terrain", MAIN) { it.farTerrain() })
    }

    private fun Engine.trails() {
        val p = objectPosition(FeatureShowcase.SNOW_SLOPE)
        val snow = checkNotNull(find(FeatureShowcase.SNOW_SLOPE).getComponent<TerrainComponent>()) { "no snow terrain" }
        look(Vector3f(p.x + 0.7f, p.y + 1.6f, p.z), Vector3f(p.x, p.y, p.z - 4f))
        settleTerrain()
        val queries = SurfaceQueries().apply { addTerrain(snow.runtime, snow.effectiveLayers(), p.x, p.y, p.z) }
        for (dx in listOf(-0.25f, 0.25f)) {
            queries.stamp(p.x + dx, p.z - 5f, p.x + dx, p.z, 0.1f, 1f, TrailStampKind.WHEEL)
        }
        for (step in 1..6) queries.stamp(p.x + 0.8f, p.z - 0.7f * step, 0.14f, 1f, TrailStampKind.FOOT)
        settled["trails"] = settleTerrain()
        val tiles = snow.runtime.trails.tileCount
        check(tiles > 0) { "the stamps made no trail" }
        settled["trail tiles"] = tiles
    }

    private fun Engine.sprites() {
        look(Vector3f(0f, 1.5f, 6f), Vector3f(0f, 1.5f, 0f))
        val texture = anyTexture()
        for (i in 0 until 6) {
            val colour = Vector4f(0.2f + 0.15f * i, 1f - 0.12f * i, 0.3f + 0.1f * (i % 3), 1f)
            val sprite = Sprite(texture = if (i % 2 == 0) texture else null)
            val at = Vector3f(-2.5f + i, 1f + 0.3f * (i % 2), 0.5f * (i % 3))
            put("Sprite $i", at, SpriteRenderer(colour, sprite, zIndex = i % 2))
        }
    }

    private fun Engine.trees() {
        look(Vector3f(0f, 3f, 14f), Vector3f(0f, 2f, 0f))
        FoliageAssets.clear()
        val dir = File(out, if (device is VulkanDevice) "vulkan" else "gl").also { it.mkdirs() }
        val near = EngineDefaults.Foliage.TREE_ROUND
        val type = checkNotNull(FoliageAssets.get(near, assetsManager.paths)) { "no $near" }
        val atlas = File(dir, "tree.impostor.png")
        val baker = checkNotNull(FoliageImpostors.baker) { "no impostor baker" }
        check(baker.bake(type, atlas)) { "the impostor atlas was not baked" }
        val farOnly = type.copy(
            lods = listOf(type.effectiveLods().last().copy(minScreenSize = 100f)), impostor = atlas.path,
            cullScreenSize = 0.0005f,
        )
        val far = File(dir, "tree.skfoliage").also { it.writeText(farOnly.toJson()) }
        val patches = listOf(near to -5f, far.path to 5f).map { (path, x) ->
            val layer = FoliageLayer(foliageType = path, densityPer100m2 = 6f, minSpacing = 3f)
            FoliageComponent(areaSizeX = 8f, areaSizeZ = 8f, layers = mutableListOf(layer))
                .also { put("Trees", Vector3f(x, 0f, 0f), it) }
        }
        repeat(FOLIAGE_FRAMES) { update(0f) }
        val placed = patches.map { patch -> patch.runtime.cells.sumOf { it.instanceCount } }
        check(placed.all { it > 0 }) { "trees placed per patch: $placed" }
        settled["trees"] = placed + EngineStats.foliageInstances.get()
    }

    private fun Engine.farTerrain() {
        val terrain = TerrainComponent(
            sizeMetres = 4096f, sampleSpacing = 2f, chunkQuads = 64, heightScaleMetres = 120f,
            recipe = TerrainPreset.ISLAND.recipe(), streaming = TerrainStreaming.ON,
        )
        renderer.renderResources.renderPasses.terrain.unbudgetedUploads = true
        put("Big island", Vector3f(0f, -8f, -2100f), terrain)
        look(Vector3f(500f, 60f, -400f), Vector3f(300f, 10f, -900f))
        settled["far terrain"] = settleTerrain { terrain.runtime.macro != null }
        check(EngineStats.terrainFarTiles.get() > 0) { "no far tile was drawn" }
    }

    @Test
    fun ViewsNoShowcaseAreaShows_VulkanMatchesOpenGl() {
        val errorsBefore = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(out)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val glSettled = settled.toMap()
        settled.clear()
        val vk = harness.renderAll(
            { VulkanDevice.create().also { assertTrue(it.validation, "no Vulkan validation layer") } },
            gl = false, views,
        )
        assertEquals(glSettled, settled.toMap(), "the settled terrain, trails or trees differ between backends")
        val (report, failures) = harness.compare("VK-27 views no showcase area shows", views, gl, vk) {
            BackendParityHarness.TOLERANCE
        }
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        BackendParityHarness.assertNoValidationErrorsSince(errorsBefore)
    }

    private companion object {
        const val FOLIAGE_FRAMES = 30
    }
}
