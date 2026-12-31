package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.CaptureViewSpec
import com.pafoid.skate.editor.operations.Expectation
import com.pafoid.skate.editor.operations.Scenario
import com.pafoid.skate.editor.operations.ScenarioFiles
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TemplateScenariosTest {
    @TempDir
    lateinit var dir: File

    private fun scenarios(folder: String) =
        TemplateScenarios.files(folder).filter { it.endsWith(ScenarioFiles.EXTENSION) }

    @Test
    fun `every Feature Showcase area has a scenario`() {
        val areas = scenarios(FeatureShowcaseTemplate.SCENARIOS).filter { it.startsWith("areas/") }
            .map { it.removePrefix("areas/").removeSuffix(ScenarioFiles.EXTENSION) }.toSet()
        val missing = FeatureShowcase.AREAS.map { it.key }.filterNot { it in areas }
        assertTrue(missing.isEmpty(), "areas without a scenario: $missing")
    }

    @Test
    fun `the index lists every bundled file, and only those`() {
        listOf(
            FeatureShowcaseTemplate.SCENARIOS, SkateGameTemplate.SCENARIOS, RacingTemplate.SCENARIOS,
            FpsArenaTemplate.SCENARIOS,
        ).forEach { folder ->
            val index = javaClass.getResource("/templates/$folder/scenarios/${TemplateScenarios.INDEX}").orFail()
            val root = File(index.toURI()).parentFile
            val bundled = root.walkTopDown().filter { it.isFile && it.name != TemplateScenarios.INDEX }
                .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
            assertEquals(bundled, TemplateScenarios.files(folder).sorted(), folder)
        }
    }

    @Test
    fun `every scenario parses, plays the template's scene headless and has its image baselines`() {
        listOf(
            FeatureShowcaseTemplate.SCENARIOS to listOf(FeatureShowcaseTemplate.SCENE_NAME),
            SkateGameTemplate.SCENARIOS to listOf(SkateGameTemplate.SCENE_NAME),
            RacingTemplate.SCENARIOS to listOf(RacingTemplate.SCENE_NAME),
            FpsArenaTemplate.SCENARIOS to FpsArenaTemplate.sceneNames,
        ).forEach { (folder, scenes) ->
            written(folder).forEach { (path, scenario) ->
                assertTrue(scenario.scene in scenes, "$path plays ${scenario.scene}")
                assertTrue(scenario.frames != null && !scenario.windowed, "$path is headless")
                val checks = scenario.expect.filter { it is Expectation.Position || it is Expectation.Images }
                assertTrue(checks.isNotEmpty(), "$path checks something")
                val shots = scenario.expect.filterIsInstance<Expectation.Images>()
                    .flatMap { e -> e.shots.map(e::baseline) }
                assertTrue(shots.all(File::isFile), "$path: baselines $shots")
            }
        }
    }

    @Test
    fun `every showcase project has the same random seed`() {
        repeat(2) {
            val file = File(dir, "p.skateproject").path
            val project = Project(name = "Showcase", projectPath = file, defaultScene = "", scenesPath = emptyList())
            project.randomSeed = it.toLong()
            FeatureShowcaseTemplate.configure(project)
            assertEquals(FeatureShowcaseTemplate.RANDOM_SEED, project.randomSeed)
        }
    }

    @Test
    fun `showcase shots run last and stop before the first destruction`() {
        val all = written(FeatureShowcaseTemplate.SCENARIOS).sortedBy { it.first }
        val firstShot = all.indexOfFirst { it.first.startsWith("Scenarios/shots/") }
        val shots = all.drop(firstShot)
        assertTrue(firstShot > 0 && shots.all { it.first.startsWith("Scenarios/shots/") }, "shots sort last: $all")
        shots.forEach { (path, scenario) -> assertTrue(scenario.frames.orFail() < WEAK_CRATE_LANDS, path) }
    }

    @Test
    fun `every showcase scenario path names an object where the generated scene holds it`() {
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns blankAssets() }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        fun find(path: String) = path.split('/').fold<String, GameObject?>(scene) { node, name ->
            node?.children?.firstOrNull { it.name == name }
        }
        fun pathOf(name: String): String? {
            fun walk(go: GameObject, prefix: String): String? =
                go.children.firstNotNullOfOrNull { c ->
                    "$prefix${c.name}".takeIf { c.name == name } ?: walk(c, "$prefix${c.name}/")
                }
            return walk(scene, "")
        }
        val paths = written(FeatureShowcaseTemplate.SCENARIOS).flatMap { (file, scenario) ->
            scenario.expect.filterIsInstance<Expectation.Position>().map { file to it.entity } +
                scenario.expect.filterIsInstance<Expectation.Images>().flatMap { it.shots }
                    .mapNotNull { (it.view as? CaptureViewSpec.Camera)?.path }.map { file to it }
        }
        assertTrue(paths.size > 50, "positions found: ${paths.size}")
        val wrong = paths.filter { (_, path) -> find(path) == null && pathOf(path.substringAfterLast('/')) != null }
            .map { (file, path) -> "$file: $path is at ${pathOf(path.substringAfterLast('/'))}" }
        assertEquals(emptyList<String>(), wrong)
    }

    private fun written(folder: String): List<Pair<String, Scenario>> {
        val project = File(dir, folder)
        return TemplateScenarios.write(folder, project).filter { it.endsWith(ScenarioFiles.EXTENSION) }
            .map { path -> path to ScenarioFiles.read(File(project, path), path) }
    }

    private companion object {
        const val WEAK_CRATE_LANDS = 50
    }
}
