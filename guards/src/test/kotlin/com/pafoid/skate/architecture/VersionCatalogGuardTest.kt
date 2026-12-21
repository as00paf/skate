package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Every dependency, plugin and tool version in a `build.gradle.kts` comes from a version catalog
 * (`gradle/libs.versions.toml`; the standalone online service has its own), never a literal in the script.
 * Settings plugins cannot read a catalog and are exempt.
 */
class VersionCatalogGuardTest {

    @Test
    fun BuildScripts_HaveNoLiteralVersions() {
        val problems = buildScripts().flatMap { script ->
            literalVersions(script.readText()).map { "${script.relativeTo(SourceModules.repo).invariantSeparatorsPath}: $it" }
        }
        assertEquals(emptyList<String>(), problems, "move these versions into gradle/libs.versions.toml")
    }

    @Test
    fun OnlineCatalog_SharedVersionsEqualTheEngineCatalog() {
        val engine = versions(File(SourceModules.repo, "gradle/libs.versions.toml").readText())
        val service = versions(File(SourceModules.repo, "services/online/gradle/libs.versions.toml").readText())
        val mismatches = service.filter { (key, value) -> engine[key] != null && engine[key] != value }
            .map { (key, value) -> "$key: service $value, engine ${engine[key]}" }
        assertEquals(emptyList<String>(), mismatches)
    }

    @Test
    fun LiteralVersions_FindsCoordinatesPluginsAndPropertiesOnly() {
        val script = """
            plugins {
                alias(libs.plugins.kotlin.jvm)
                id("io.gitlab.arturbosch.detekt") version "1.23.8"
                kotlin("jvm") version "2.0.21"
            }
            dependencies {
                implementation(libs.joml)
                implementation("org.luaj:luaj-jse:3.0.1")
                implementation("io.ktor:ktor-server-core:${'$'}ktorVersion")
                testRuntimeOnly("org.junit.platform:junit-platform-launcher")
                classpath(files("libs/a:b.jar"))
            }
            jacoco { toolVersion = "0.8.12" }
            android { ndkVersion = libs.versions.android.ndk.get() }
        """.trimIndent()
        assertEquals(
            listOf(
                "id(\"io.gitlab.arturbosch.detekt\") version \"1.23.8\"",
                "kotlin(\"jvm\") version \"2.0.21\"",
                "implementation(\"org.luaj:luaj-jse:3.0.1\")",
                "jacoco { toolVersion = \"0.8.12\" }",
            ),
            literalVersions(script),
        )
    }

    private fun buildScripts(): List<File> = SourceModules.repo.walkTopDown()
        .onEnter { it.name !in SKIPPED_DIRS }
        .filter { it.isFile && it.name == "build.gradle.kts" }
        .toList()

    private companion object {
        val SKIPPED_DIRS = setOf("build", ".gradle", ".git", ".idea", "node_modules", ".cxx", "graphify-out")
        val PLUGIN_VERSION = Regex("""\)\s*version\s+"[^"]+"""")
        val COORDINATE = Regex(""""[\w.-]+:[\w.-]+:[^"\s$][^"]*"""")
        val TOOL_VERSION = Regex("""\b(tool|ndk|buildTools)Version\s*=\s*"\d[^"]*"""")

        fun literalVersions(script: String): List<String> {
            val lines = script.lines().map { it.substringBefore("//").trim() }
            val plugins = lines.filter { PLUGIN_VERSION.containsMatchIn(it) }
            val rest = lines.filterNot { it in plugins }
            return plugins + rest.filter { COORDINATE.containsMatchIn(it) || TOOL_VERSION.containsMatchIn(it) }
        }

        fun versions(toml: String): Map<String, String> =
            toml.substringAfter("[versions]").substringBefore("[libraries]").lines()
                .mapNotNull { Regex("""^([\w-]+)\s*=\s*"([^"]+)"""").find(it)?.destructured }
                .associate { (key, value) -> key to value }
    }
}
