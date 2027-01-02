package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit

class TemporaryFoldersTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun ExtractedEngineFile_IsGoneWithItsFolders_WhenTheProgramEnds() {
        val temp = File(dir, "temp").apply { mkdirs() }
        val log = File(dir, "probe.log")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java,
            "-Djava.io.tmpdir=${temp.path}",
            "-cp",
            System.getProperty("java.class.path"),
            ExtractionProbe::class.java.name,
        ).redirectErrorStream(true).redirectOutput(log).start()

        assertTrue(process.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS), "the probe timed out")

        assertEquals(0, process.exitValue(), log.readText())
        val extracted = File(log.readLines().last())
        assertTrue(extracted.startsWith(temp) && extracted.parentFile.parentFile != temp, "no subfolder: $extracted")
        assertEquals(emptyList<String>(), temp.list().orEmpty().toList())
    }

    object ExtractionProbe {
        @JvmStatic
        fun main(args: Array<String>) {
            val file = EngineDefaultResolver(File("no-engine")).resolve(EngineDefaults.Shaders.DEFAULT_3D)
            check(file != null && file.isFile) { "nothing was extracted" }
            println(file.path)
        }
    }

    private companion object {
        const val PROBE_TIMEOUT_SECONDS = 60L
    }
}
