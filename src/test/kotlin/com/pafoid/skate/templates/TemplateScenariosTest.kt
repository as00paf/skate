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
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SMP-12: the showcase and skate-game templates ship scenarios that `skate test` runs on the new project. */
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
        listOf(FeatureShowcaseTemplate.SCENARIOS, SkateGameTemplate.SCENARIOS).forEach { folder ->
            val index = javaClass.getResource("/templates/$folder/scenarios/${TemplateScenarios.INDEX}")!!
            val root = File(index.toURI()).parentFile
            val bundled = root.walkTopDown().filter { it.isFile && it.name != TemplateScenarios.INDEX }
                .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
            assertEquals(bundled, TemplateScenarios.files(folder).sorted(), folder)
        }
    }

    @Test
    fun `every scenario parses, plays the template's scene headless and has its image baselines`() {
        listOf(
            FeatureShowcaseTemplate.SCENARIOS to FeatureShowcaseTemplate.SCENE_NAME,
            SkateGameTemplate.SCENARIOS to SkateGameTemplate.SCENE_NAME,
        ).forEach { (folder, sceneName) ->
            written(folder).forEach { (path, scenario) ->
                assertEquals(sceneName, scenario.scene, path)
                assertTrue(scenario.frames != null && !scenario.windowed, "$path is headless")
                val checks = scenario.expect.filter { it is Expectation.Position || it is Expectation.Images }
                assertTrue(checks.isNotEmpty(), "$path checks something")
                val shots = scenario.expect.filterIsInstance<Expectation.Images>()
                    .flatMap { e -> e.shots.map(e::baseline) }
                assertTrue(shots.all(File::isFile), "$path: baselines $shots")
            }
        }
    }

    /** The island and scatter come from the project seed: a random one would change the showcase shots per project. */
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

    /**
     * A shot followed by a headless run that breaks a destructible aborts the JVM (`NEEDS CLI` in SMP-12), so shots
     * sort after every area scenario and stop before the showcase's weak crate lands (about frame 54).
     */
    @Test
    fun `showcase shots run last and stop before the first destruction`() {
        val all = written(FeatureShowcaseTemplate.SCENARIOS).sortedBy { it.first }
        val firstShot = all.indexOfFirst { it.first.startsWith("Scenarios/shots/") }
        val shots = all.drop(firstShot)
        assertTrue(firstShot > 0 && shots.all { it.first.startsWith("Scenarios/shots/") }, "shots sort last: $all")
        shots.forEach { (path, scenario) -> assertTrue(scenario.frames!! < WEAK_CRATE_LANDS, path) }
    }

    /**
     * SMP-31: showcase objects sit under their `[Area] Area` group, so a position or shot camera is an `Area/Object`
     * path from the scene root. Objects the generated scene does not hold (the OSM city, built by the template) are
     * left to the scenario runs.
     */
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

    /** [folder]'s scenarios written into a new project folder, read back by project-relative path. */
    private fun written(folder: String): List<Pair<String, Scenario>> {
        val project = File(dir, folder)
        return TemplateScenarios.write(folder, project).filter { it.endsWith(ScenarioFiles.EXTENSION) }
            .map { path -> path to ScenarioFiles.read(File(project, path), path) }
    }

    private companion object {
        const val WEAK_CRATE_LANDS = 50
    }
}
