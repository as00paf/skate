package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The online service (services/online) is a standalone server, not engine code. Engine tests load it in-process
 * to check the engine's client against the real service, but no module's main code may depend on it: a
 * shipped game would carry Ktor, Netty, Postgres and the service's own classes.
 *
 * - No Kotlin file under any module's `src/main` imports `com.pafoid.skate.online`.
 * - In every module's `build.gradle.kts`, the service and the Ktor libraries are declared only on test
 *   configurations (`testImplementation`, `testRuntimeOnly`, ...); `testFixtures*` would hand them to other modules.
 * - The catalog's `ktor` version equals the service build's `ktorVersion` (that build cannot read the catalog).
 */
class OnlineServiceTestOnlyGuardTest {

    @Test
    fun MainSources_NeverImportTheOnlineService() {
        val offenders = SourceModules.all.flatMap { module ->
            val main = File(SourceModules.repo, SourceModules.path(module, "src/main"))
            main.walkTopDown().filter { it.isFile && it.extension == "kt" }
                .filter { file -> file.useLines { lines -> lines.any { SERVICE_IMPORT.containsMatchIn(it) } } }
                .map { it.relativeTo(SourceModules.repo).invariantSeparatorsPath }
                .toList()
        }
        assertEquals(emptyList<String>(), offenders, "main code must not use the online service (tests only)")
    }

    @Test
    fun BuildScripts_DeclareTheServiceOnTestConfigurationsOnly() {
        val problems = SourceModules.all.flatMap { module ->
            val script = File(SourceModules.repo, SourceModules.path(module, "build.gradle.kts"))
            val name = SourceModules.path(module, script.name)
            if (script.isFile) nonTestDeclarations(script.readText()).map { "$name: $it" } else emptyList()
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun KtorVersion_MatchesTheServiceBuild() {
        val catalog = catalogKtor(File(SourceModules.repo, "gradle/libs.versions.toml").readText())
        val service = serviceKtor(File(SourceModules.repo, "services/online/build.gradle.kts").readText())
        assertNotNull(service, "services/online/build.gradle.kts: no `val ktorVersion = \"...\"`")
        assertEquals(service, catalog, "gradle/libs.versions.toml ktor must equal services/online's ktorVersion")
    }

    @Test
    fun NonTestDeclarations_NameMainAndFixtureUsesOnly() {
        val script = """
            dependencies {
                testImplementation("com.pafoid.skate.online:online")
                testRuntimeOnly(libs.ktor.server.netty)
                implementation(libs.ktor.server.netty)
                testFixturesApi("com.pafoid.skate.online:online")
                // implementation("com.pafoid.skate.online:online") in a comment
                implementation(libs.netty.transport)
            }
        """.trimIndent()
        val expected = listOf(
            "implementation(libs.ktor.server.netty)",
            "testFixturesApi(\"com.pafoid.skate.online:online\")",
        )
        assertEquals(expected, nonTestDeclarations(script))
    }

    @Test
    fun VersionReaders_FindBothVersions() {
        assertEquals("3.0.1", catalogKtor("kotlin = \"2.0.21\"\nktor = \"3.0.1\"\n"))
        assertEquals(null, catalogKtor("ktor-x = \"1\"\n"))
        assertEquals("3.0.1", serviceKtor("val ktorVersion = \"3.0.1\"\n"))
    }

    private companion object {
        val SERVICE_IMPORT = Regex("""^\s*import\s+com\.pafoid\.skate\.online\.""")

        /** The service or a Ktor library: `"com.pafoid.skate.online:..."`, `"io.ktor:..."`, `libs.ktor...`. */
        val SERVICE_DEP = Regex(""""com\.pafoid\.skate\.online:|"io\.ktor:|\blibs\.ktor\.""")
        val CONFIGURATION = Regex("""^\s*(\w+)\s*\(""")

        fun nonTestDeclarations(script: String): List<String> = script.lines()
            .map { it.substringBefore("//").trim() }
            .filter { SERVICE_DEP.containsMatchIn(it) }
            .filterNot { line ->
                val conf = CONFIGURATION.find(line)?.groupValues?.get(1).orEmpty()
                conf.startsWith("test") && !conf.startsWith("testFixtures")
            }

        fun catalogKtor(toml: String): String? =
            Regex("""(?m)^ktor\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1)

        fun serviceKtor(script: String): String? =
            Regex("""val\s+ktorVersion\s*=\s*"([^"]+)"""").find(script)?.groupValues?.get(1)
    }
}
