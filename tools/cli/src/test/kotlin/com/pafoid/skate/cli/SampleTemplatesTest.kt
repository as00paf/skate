package com.pafoid.skate.cli

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.templates.BigIslandTemplate
import com.pafoid.skate.templates.MarbleRunTemplate
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import java.io.File
import java.nio.file.Files
import kotlin.test.assertFailsWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleTemplatesTest {

    @Test
    fun Showcase_GeneratesValidProjectWithTheSharedShowcaseScene() {
        val dir = Files.createTempDirectory("skate-showcase").toFile()
        try {
            val project = SkateCliService(out = {}).createSample("feature-showcase", dir)
            val service = SkateCliService(out = {})
            val report = service.validate(project.path)
            assertTrue(report.isValid, report.toString())
            assertEquals(1, report.sceneCount)
            val stats = service.run(project.path, FeatureShowcase.SCENE_NAME, 2, 0.016f)
            assertTrue(stats.gameObjects > 40, stats.toString())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Showcase_SavedSceneKeepsEveryAreaAndTheUiOverlay() {
        val dir = Files.createTempDirectory("skate-showcase-ui").toFile()
        try {
            val project = SkateCliService(out = {}).createSample("feature-showcase", dir)
            val service = SkateCliService(out = {})
            val scene = service.loadScenes(service.loadProject(project.path)).single()
            FeatureShowcase.AREAS.forEach { area -> assertTrue(scene.children.any { it.name == "[${area.label}] Area" }, area.key) }
            val canvas = scene.children.first { it.name == "[UI] Canvas" }
            val types = canvas.getAllChildren().flatMap { it.components }.map { it::class.simpleName }
            listOf("UITextComponent", "UIImageComponent", "UIButtonComponent", "UIProgressBarComponent", "UISliderComponent")
                .forEach { assertTrue(it in types, "missing $it") }
            val legend = canvas.children.single { it.name == FeatureShowcase.LEGEND_PANEL }.children.map { it.name }
            assertTrue(FeatureShowcase.focusButtonName("vehicle") in legend, legend.toString())
            val music = scene.children.single { it.name == "[Audio] Emitter3D" }.components
                .filterIsInstance<AudioComponent>().single()
            assertTrue(music.soundFilePath.replace('\\', '/').endsWith(EngineDefaults.logicalPath(EngineDefaults.Sounds.MUSIC)!!), music.soundFilePath)
            val focus = scene.children.single { it.name == "Camera" }.components
                .filterIsInstance<CameraFocusComponent>().single()
            assertEquals(FeatureShowcase.AREAS.size + 1, focus.targets.size)
            assertEquals(FeatureShowcase.focusButtonName("vehicle"), focus.targets.single { it.name == "vehicle" }.buttonName)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun CliArguments_SampleDefaultsToCurrentDirectory() {
        assertEquals(CliCommand.Sample("."), CliArguments.parse(listOf("sample")))
        assertEquals(CliCommand.Sample("x"), CliArguments.parse(listOf("sample", "--dir", "x")))
    }

    /** TLG-20: the saved Big Island scene keeps its streamed terrain, plateau park and fast free-fly camera, and runs headless. */
    @Test
    fun BigIsland_GeneratesValidProjectWithAStreamedIslandAndAFreeFlyCamera() {
        val dir = Files.createTempDirectory("skate-big-island").toFile()
        try {
            val project = SkateCliService(out = {}).createSample(BigIslandTemplate.ID, dir)
            val service = SkateCliService(out = {})
            assertTrue(service.validate(project.path).isValid)
            val scene = service.loadScenes(service.loadProject(project.path)).single()
            assertEquals(BigIslandTemplate.SCENE_NAME, scene.name)
            val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.components.filterIsInstance<TerrainComponent>().single()
            assertEquals(TerrainStreaming.ON, terrain.streaming)
            assertEquals(4096f, terrain.sizeMetres)
            assertEquals(BigIslandTemplate.PLATEAU_HEIGHT, terrain.stamps.single().y)
            val fly = scene.children.single { it.name == BigIslandTemplate.CAMERA }.components.filterIsInstance<FreeFlyCameraComponent>().single()
            assertEquals(BigIslandTemplate.FLY_SPEED_FAST, fly.speed * fly.fastMultiplier)
            assertEquals(BigIslandTemplate.PARK.size, scene.children.count { it.name.startsWith("Park_") })
            val ocean = scene.children.single { it.name == BigIslandTemplate.OCEAN }.components.filterIsInstance<OceanComponent>().single()
            assertEquals(BigIslandTemplate.SEA_LEVEL, ocean.seaLevel, "TLG-52: the sea is saved at level 0")
            assertEquals(ShoreMask.AUTO, ocean.shoreMask, "TLG-52: its shore follows the island")
            val camera = scene.children.single { it.name == BigIslandTemplate.CAMERA }.components.filterIsInstance<CameraComponent>().single()
            assertEquals(BigIslandTemplate.FAR_PLANE, camera.farPlane, "TLG-52: the camera sees the sea to 4 km")
            service.run(project.path, null, 2, 0.016f)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun MarbleRun_GeneratesValidProjectWithThreeLevelsAMarbleAndItsScript() {
        val dir = Files.createTempDirectory("skate-marble").toFile()
        try {
            val project = SkateCliService(out = {}).createSample("marble-run", dir)
            val service = SkateCliService(out = {})
            assertTrue(service.validate(project.path).isValid)
            val scene = service.loadScenes(service.loadProject(project.path)).single()
            assertEquals(MarbleRunTemplate.SCENE_NAME, scene.name)
            val names = scene.children.map { it.name }.toSet()
            for (n in 1..MarbleRunTemplate.LEVEL_NAMES.size) {
                assertTrue("Start_$n" in names && "Goal_$n" in names, "level $n has a start and a goal")
                assertTrue(names.count { it.startsWith("Gem_${n}_") } == 3, "level $n has three gems")
            }
            assertTrue(listOf("Spikes_2_1", "Crusher_2_1", "Pusher_3_1").all { it in names }, "the hazards are there")
            assertTrue(MarbleRunTemplate.SOUND_NAMES.all { it in names })
            val marble = scene.children.single { it.name == MarbleRunTemplate.MARBLE }
            assertTrue(marble.getComponent<RigidBody3D>()!!.useCCD)
            val script = scene.children.single { it.name == MarbleRunTemplate.CONTROLLER }.getComponent<ScriptComponent>()!!
            val file = File(project.parentFile, "Assets/Scripts/${MarbleRunTemplate.SCRIPT_FILE}")
            assertTrue(script.path.endsWith(MarbleRunTemplate.SCRIPT_FILE))
            assertEquals(MarbleRunTemplate::class.java.getResource(MarbleRunTemplate.SCRIPT_RESOURCE)!!.readText(), file.readText())
            service.run(project.path, null, 2, 0.016f)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun CliArguments_SampleNameIsValidated() {
        assertEquals(CliCommand.Sample("x", "marble-run"), CliArguments.parse(listOf("sample", "marble-run", "--dir", "x")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("sample", "nope")) }
    }
}
