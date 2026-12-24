package com.pafoid.skate.build

import com.pafoid.skate.engine.utils.GameJarLocator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

@Tag("gamejar")
class GameJarServicesTest {

    @ParameterizedTest
    @ValueSource(strings = [GameJarLocator.PREFERRED_NAME, GameJarLocator.LINUX_NAME, GameJarLocator.MACOS_NAME])
    fun `a game jar lists both script language providers`(name: String) {
        val file = "$SERVICES/com.oracle.truffle.api.provider.TruffleLanguageProvider"
        val providers = services(gameJar(name))[file].orEmpty()
        assertTrue(
            providers.containsAll(
                listOf(
                    "com.oracle.truffle.js.lang.JavaScriptLanguageProvider",
                    "com.oracle.truffle.regex.RegexLanguageProvider",
                ),
            ),
            "$name: $providers",
        )
    }

    @ParameterizedTest
    @ValueSource(strings = [GameJarLocator.PREFERRED_NAME, GameJarLocator.LINUX_NAME, GameJarLocator.MACOS_NAME])
    fun `a game jar keeps every service entry of its classpath`(name: String) {
        val list = checkNotNull(System.getProperty("skate.gameJar.classpath")) { "run by the testGameJar task only" }
        val sources = File(list).readLines().map(::File).filter { it.isDirectory || it.extension == "jar" }
        assertTrue(sources.any { it.name.startsWith("regex-") }, "the classpath list has the GraalJS jars: $sources")
        val packed = services(gameJar(name))
        val lost = sources.flatMap { source ->
            services(source).flatMap { (file, entries) ->
                (entries - packed[file].orEmpty()).map { "$file: $it (${source.name})" }
            }
        }
        assertEquals(emptyList<String>(), lost, "$name lost service entries")
    }

    @ParameterizedTest
    @ValueSource(strings = [GameJarLocator.PREFERRED_NAME, GameJarLocator.LINUX_NAME, GameJarLocator.MACOS_NAME])
    fun `a game jar runs a TypeScript script`(name: String) {
        val testClasses = File(GameJarScriptProbe::class.java.protectionDomain.codeSource.location.toURI())
        val output = File.createTempFile("game-jar-probe", ".log")
        try {
            val process = ProcessBuilder(
                File(System.getProperty("java.home"), "bin/java").path, "-cp",
                listOf(gameJar(name), testClasses).joinToString(File.pathSeparator) { it.absolutePath },
                GameJarScriptProbe::class.java.name,
            ).redirectErrorStream(true).redirectOutput(output).start()
            val ended = process.waitFor(PROBE_LIMIT_S, TimeUnit.SECONDS)
            if (!ended) process.destroyForcibly().waitFor()
            val text = output.readText()
            assertTrue(ended, "$name: the probe hung\n$text")
            assertTrue(GameJarScriptProbe.EXPECTED in text.lines(), "$name:\n$text")
            assertEquals(0, process.exitValue(), text)
        } finally {
            output.delete()
        }
    }

    private fun gameJar(name: String) = File(System.getProperty("user.dir"), "build/libs/$name")

    private fun services(source: File): Map<String, Set<String>> =
        if (source.isDirectory) {
            File(source, SERVICES).walkTopDown().filter { it.isFile }
                .associate { it.relativeTo(source).invariantSeparatorsPath to providers(it.readText()) }
        } else {
            ZipFile(source).use { jar ->
                jar.entries().asSequence().filter { it.name.startsWith("$SERVICES/") && !it.isDirectory }
                    .associate { it.name to providers(jar.getInputStream(it).readBytes().decodeToString()) }
            }
        }

    private fun providers(text: String): Set<String> =
        text.lines().map { it.substringBefore('#').trim() }.filterTo(LinkedHashSet()) { it.isNotEmpty() }

    private companion object {
        const val SERVICES = "META-INF/services"
        const val PROBE_LIMIT_S = 120L
    }
}
