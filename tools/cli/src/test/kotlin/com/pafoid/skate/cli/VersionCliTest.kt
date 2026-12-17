package com.pafoid.skate.cli

import com.pafoid.skate.engine.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class VersionCliTest {

    @Test
    fun VersionCli_ParsesVersionAndFlag() {
        assertEquals(CliCommand.Version, CliArguments.parse(listOf("--version")))
        assertEquals(CliCommand.Version, CliArguments.parse(listOf("version")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("--version", "extra")) }
    }

    @Test
    fun VersionCli_PrintsTheEngineVersionAloneAndExitsZero() {
        val out = ByteArrayOutputStream()
        val previous = System.out
        val code = try {
            System.setOut(PrintStream(out, true, Charsets.UTF_8))
            runCli(listOf("--version"))
        } finally {
            System.setOut(previous)
        }
        assertEquals(0, code)
        assertEquals(BuildConfig.ENGINE_VERSION, out.toString(Charsets.UTF_8).trim())
    }

    @Test
    fun VersionCli_HelpListsIt() {
        assertTrue(CliArguments.usage.contains("--version"), "skate help should list --version")
    }
}
