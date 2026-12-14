package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class TemplatesLayeringGuardTest {

    @Test
    fun TemplatesLayering_EngineDoesNotImportTemplates() {
        val offenders = MainSources.paths("engine").filter { f ->
            Files.readAllLines(f).any { it.trimStart().startsWith("import com.pafoid.skate.templates.") }
        }.map { it.fileName.toString() }
        assertTrue(offenders.isEmpty(), "engine must not import templates: $offenders")
    }
}
