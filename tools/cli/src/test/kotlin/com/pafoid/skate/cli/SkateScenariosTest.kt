package com.pafoid.skate.cli

import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

@DisabledIfEnvironmentVariable(named = "GITHUB_ACTIONS", matches = "true", disabledReason = "the scenarios job does it")
class SkateScenariosTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun everyScenarioOfTheSkateTemplatePasses() {
        val settings = NewProjectSettings(SkateGameTemplate.ID, includeAiFiles = false)
        val project = TestProjects.create("SkateGame", dir, settings)
        val failures = mutableListOf<String>()
        val runner = OperationRunner(out = {}, err = { failures += it.trim() }, log = {})
        val exit = runner.call(CliArguments.parse(listOf("test", project.path)).requiredOperation())
        assertEquals(0, exit, failures.joinToString(" | ") { it.removePrefix("skate: scenario.run: ") })
    }
}
