package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class OsmEditorOnlyGuardTest {
    @Test
    fun JtsImports_OnlyUnderEditor() {
        val offenders = MainSources.files()
            .filterNot { MainSources.relative(it).startsWith("editor/") }
            .filter { file -> SourceIndex.lines(file).any { it.trimStart().startsWith("import org.locationtech.jts") } }
            .map { it.invariantSeparatorsPath }
            .toList()
        assertTrue(offenders.isEmpty(), "JTS imported outside editor/: $offenders")
    }

    @Test
    fun GameJar_ExcludesJts() {
        val build = File("build.gradle.kts").readText()
        assertTrue(Regex("""fun isEditorOnlyLib\(jarName: String\).*jts-core""").containsMatchIn(build), "gameLibsJar must skip jts-core")
    }
}
