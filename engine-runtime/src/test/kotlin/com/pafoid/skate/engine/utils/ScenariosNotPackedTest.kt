package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The project root's `Scenarios/` (scenario files and baselines) is neither scanned nor packed. */
class ScenariosNotPackedTest {
    @TempDir
    lateinit var dir: File

    private fun file(path: String, text: String = "x") =
        File(dir, path).also { it.parentFile.mkdirs(); it.writeText(text) }

    private val scenario get() = File(dir, "Scenarios/look.scenario.json")
    private val baseline get() = File(dir, "Scenarios/look.baselines/frame-0002.png")
    private val texture get() = File(dir, "Assets/Textures/wall.png")
    private val nested get() = File(dir, "Assets/Scenarios/poster.png")

    private fun project(): Project {
        file("Scenarios/look.scenario.json", "{}")
        file("Scenarios/look.baselines/frame-0002.png")
        file("Assets/Textures/wall.png")
        file("Assets/Scenarios/poster.png")
        val projectFile = file("Game.skateproject", "{}")
        return Project(
            name = "Game", projectPath = projectFile.absolutePath, defaultScene = "", scenesPath = emptyList(),
        )
    }

    @Test
    fun Scan_WritesNoMetaUnderScenarios() {
        project()
        val registry = AssetRegistry(dir).also { it.scan() }

        assertFalse(AssetMeta.sidecarOf(scenario).exists())
        assertFalse(AssetMeta.sidecarOf(baseline).exists())
        assertNull(registry.resolve("Scenarios/look.scenario.json"))
        assertNull(registry.resolve("Scenarios/look.baselines/frame-0002.png"))
        assertNotNull(registry.resolve("Assets/Textures/wall.png"))
    }

    @Test
    fun Scan_KeepsAScenariosFolderBelowTheRoot() {
        project()
        val registry = AssetRegistry(dir).also { it.scan() }

        assertTrue(AssetMeta.sidecarOf(nested).exists())
        assertNotNull(registry.resolve("Assets/Scenarios/poster.png"))
    }

    @Test
    fun Scan_SkipsScenariosWhateverItsCase() {
        file("scenarios/look.scenario.json", "{}")
        AssetRegistry(dir).scan()

        assertFalse(AssetMeta.sidecarOf(File(dir, "scenarios/look.scenario.json")).exists())
    }

    @Test
    fun FullPack_HasNoScenarioFiles() {
        val files = AssetsPacker(LoggerService()).selectFiles(project(), onlyReferenced = false)
            .map { it.canonicalFile }

        assertFalse(scenario.canonicalFile in files, "$files")
        assertFalse(baseline.canonicalFile in files, "$files")
        assertTrue(texture.canonicalFile in files, "$files")
        assertTrue(nested.canonicalFile in files, "$files")
    }

    @Test
    fun ScenariosDir_IsOnlyTheRootOne() {
        assertTrue(AssetRegistry.isScenariosDir(File(dir, "Scenarios"), dir))
        assertFalse(AssetRegistry.isScenariosDir(File(dir, "Assets/Scenarios"), dir))
        assertEquals("Scenarios", AssetRegistry.SCENARIOS_DIR)
    }
}
