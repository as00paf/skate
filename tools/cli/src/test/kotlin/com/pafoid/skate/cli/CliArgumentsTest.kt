package com.pafoid.skate.cli

import com.pafoid.skate.engine.utils.ExportTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CliArgumentsTest {

    @Test
    fun CliArguments_NoArgsAndHelpFlagsShowHelp() {
        assertEquals(CliCommand.Help, CliArguments.parse(emptyList()))
        assertEquals(CliCommand.Help, CliArguments.parse(listOf("--help")))
        assertEquals(CliCommand.Help, CliArguments.parse(listOf("-h")))
    }

    @Test
    fun CliArguments_UsageListsAllCommands() {
        listOf("create", "validate", "pack", "export", "run").forEach {
            assertTrue(CliArguments.usage.contains("  $it "), "usage should list $it")
        }
    }

    @Test
    fun CliArguments_CreateUsesDefaultAndExplicitDirectory() {
        assertEquals(CliCommand.Create("Game", "."), CliArguments.parse(listOf("create", "Game")))
        assertEquals(CliCommand.Create("Game", "C:\\x"), CliArguments.parse(listOf("create", "Game", "--dir", "C:\\x")))
    }

    @Test
    fun CliArguments_PackTakesAStatsFlag() {
        assertEquals(CliCommand.Pack("p"), CliArguments.parse(listOf("pack", "p")))
        assertEquals(CliCommand.Pack("p", stats = true), CliArguments.parse(listOf("pack", "p", "--stats")))
        assertEquals(CliCommand.Pack("p", stats = true), CliArguments.parse(listOf("pack", "--stats", "p")))
        assertTrue(CliArguments.usage.contains("pack <project> [--stats]"))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("pack", "--stats")) }
    }

    @Test
    fun CliArguments_ExportRequiresOutput() {
        assertEquals(CliCommand.Export("p", "o"), CliArguments.parse(listOf("export", "p", "--out", "o")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("export", "p")) }
        assertEquals(CliCommand.Export("p", "o", ExportTarget.LINUX), CliArguments.parse(listOf("export", "p", "--out", "o", "--target", "linux")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("export", "p", "--out", "o", "--target", "amiga")) }
        assertEquals(
            CliCommand.Export("p", "o", ExportTarget.ANDROID, "sdk"),
            CliArguments.parse(listOf("export", "p", "--out", "o", "--target", "android", "--android-sdk", "sdk")),
        )
        assertEquals(
            CliCommand.Export("p", "o", ExportTarget.ANDROID, bundle = true),
            CliArguments.parse(listOf("export", "p", "--bundle", "--out", "o", "--target", "android")),
        )
        val noAndroid = assertFailsWith<CliParseException> { CliArguments.parse(listOf("export", "p", "--out", "o", "--bundle")) }
        assertTrue(noAndroid.message.orEmpty().contains("--target android"), noAndroid.message)
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("export", "p", "--out", "o", "--target", "linux", "--bundle")) }
    }

    @Test
    fun CliArguments_RunParsesOptionsWithDefaults() {
        assertEquals(
            CliCommand.Run("p", null, CliArguments.DEFAULT_FRAMES, CliArguments.DEFAULT_DT),
            CliArguments.parse(listOf("run", "p"))
        )
        assertEquals(
            CliCommand.Run("p", "Main", 10, 0.5f),
            CliArguments.parse(listOf("run", "p", "--scene", "Main", "--frames", "10", "--dt", "0.5"))
        )
    }

    @Test
    fun CliArguments_RunParsesTheOnlineTestOptions() {
        val run = CliArguments.parse(listOf("run", "p", "--clients", "2", "--latency", "40", "--loss", "0.1"))
        val expected = CliCommand.Run(
            "p", null, CliArguments.DEFAULT_FRAMES, CliArguments.DEFAULT_DT, clients = 2, latencyMs = 40, loss = 0.1f,
        )
        assertEquals(expected, run)
        fun refused(vararg args: String) =
            assertFailsWith<CliParseException> { CliArguments.parse(listOf("run", "p") + args) }
        refused("--clients", "0")
        refused("--clients", "1", "--loss", "2")
        refused("--clients", "1", "--latency", "-5")
        assertEquals("--latency and --loss need --clients", refused("--latency", "40").message)
    }

    @Test
    fun CliArguments_ClearBoardConfirmsOnlyWhenAsked() {
        val words = listOf("online", "clear-board", "p", "laps")
        val asked = CliArguments.parse(words).requiredOperation()
        assertEquals("online.clearBoard", asked.op)
        assertEquals("""{"board":"laps"}""", asked.args.toString())
        val confirmed = CliArguments.parse(words + "--confirm").requiredOperation()
        assertEquals("""{"board":"laps","confirm":true}""", confirmed.args.toString())
        assertFailsWith<CliParseException> { CliArguments.parse(words.dropLast(1) + "--confirm") }
    }

    @Test
    fun CliArguments_RejectsBadInput() {
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("bogus")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("validate")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("validate", "a", "b")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("pack", "p", "--nope", "x")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("run", "p", "--frames")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("run", "p", "--frames", "0")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("run", "p", "--dt", "abc")) }
    }

    @Test
    fun CliArguments_HelpOnEverySubcommandPrintsItsUsageAndExitsZero() {
        val commands = listOf(
            listOf("create"), listOf("validate"), listOf("pack"), listOf("export"), listOf("run"), listOf("test"),
            listOf("sample"), listOf("ops"), listOf("op"), listOf("batch"), listOf("ai", "update"),
            listOf("online", "sync-boards"), listOf("online", "clear-board"), listOf("version"),
        )
        commands.forEach { words ->
            val parsed = CliArguments.parse(words + "--help")
            assertTrue(parsed is CliCommand.CommandHelp, "$words --help should print usage")
            assertTrue(parsed.text.startsWith("Usage: skate ${words.first()}"), parsed.text)
            val out = java.io.ByteArrayOutputStream()
            val old = System.out
            System.setOut(java.io.PrintStream(out))
            val code = try { runCli(words + "--help") } finally { System.setOut(old) }
            assertEquals(0, code)
            assertTrue(out.toString().contains("Usage: skate"), "$words --help output")
        }
    }
}
