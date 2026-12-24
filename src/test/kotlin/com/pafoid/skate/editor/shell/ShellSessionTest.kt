package com.pafoid.skate.editor.shell

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShellSessionTest {

    private val win = ShellSession.isWindows()
    private val dir = File(".").absoluteFile
    private val session = ShellSession()

    private fun sleep(seconds: Int) = if (win) "ping -n ${seconds + 1} 127.0.0.1 > nul" else "sleep $seconds"

    private fun drainUntil(timeoutMs: Long, predicate: (List<ShellLine>) -> Boolean): List<ShellLine> {
        val seen = mutableListOf<ShellLine>()
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            seen += session.drain()
            if (predicate(seen)) return seen
            Thread.sleep(20)
        }
        return seen
    }

    @AfterEach
    fun stop() = session.shutdown()

    @Test
    fun `runs a command, echoes it and reports the exit code`() {
        assertTrue(session.run("echo hello shell", dir))
        assertTrue(session.await(10_000))
        val lines = session.drain()
        assertEquals(ShellLine("> echo hello shell", ShellLine.Kind.COMMAND), lines.first())
        assertTrue(lines.any { it.text.trim() == "hello shell" }, lines.toString())
        assertEquals(0, (session.status as ShellStatus.Exited).exitCode)
        assertEquals(ShellLine.Kind.INFO, lines.last().kind)
    }

    @Test
    fun `non-zero exit codes are reported as errors`() {
        session.run("exit 3", dir)
        assertTrue(session.await(10_000))
        assertEquals(3, (session.status as ShellStatus.Exited).exitCode)
        assertEquals(ShellLine.Kind.ERROR, session.drain().last().kind)
    }

    @Test
    fun `run returns at once and output streams while the command is still running`() {
        val started = System.currentTimeMillis()
        assertTrue(session.run("echo first&& ${sleep(3)}&& echo second".let { if (win) it else it.replace("&&", " &&") }, dir))
        assertTrue(System.currentTimeMillis() - started < 1000, "run blocked the caller")
        assertTrue(session.isRunning)
        val early = drainUntil(2500) { lines -> lines.any { it.text.trim() == "first" } }
        assertTrue(early.any { it.text.trim() == "first" }, "no live output: $early")
        assertTrue(session.isRunning, "should still be running when the first line arrives")
        assertFalse(session.run("echo again", dir), "only one command at a time")
        assertTrue(session.await(15_000))
    }

    @Test
    fun `cancel stops the command and its child processes`() {
        session.run(sleep(30), dir)
        Thread.sleep(500)
        val started = System.currentTimeMillis()
        session.cancel()
        assertTrue(session.await(5_000), "process tree still alive after cancel")
        assertTrue(System.currentTimeMillis() - started < 5_000)
        assertTrue(session.status is ShellStatus.Cancelled, session.status.toString())
        assertFalse(session.isRunning)
        assertTrue(session.run("echo after", dir), "a new command can run after cancelling")
        assertTrue(session.await(10_000))
    }

    @Test
    fun `blank commands do nothing and a missing shell fails cleanly`() {
        assertFalse(session.run("   ", dir))
        assertEquals(ShellStatus.Idle, session.status)

        val broken = ShellSession(shell = { listOf("definitely-not-a-shell-xyz", it) })
        assertTrue(broken.run("echo x", dir))
        assertTrue(broken.await(5_000))
        assertTrue(broken.status is ShellStatus.Failed)
        assertEquals(ShellLine.Kind.ERROR, broken.drain().last().kind)
    }

    @Test
    fun `ANSI escapes and carriage returns are stripped`() {
        assertEquals("BUILD SUCCESSFUL", ShellSession.clean("\u001B[1m\u001B[32mBUILD SUCCESSFUL\u001B[0m\r"))
    }

    @Test
    fun `accents in the output are read right, and quotes and operators keep their meaning`() {
        session.run("echo café ü", dir)
        assertTrue(session.await(10_000))
        assertTrue(session.drain().any { it.kind == ShellLine.Kind.OUTPUT && it.text.trim() == "café ü" })
        session.run("echo \"a&b\" 100%&& echo c", dir)
        assertTrue(session.await(10_000))
        val output = session.drain().filter { it.kind == ShellLine.Kind.OUTPUT }.map { it.text.trim() }
        assertEquals(listOf(if (win) "\"a&b\" 100%" else "a&b 100%", "c"), output)
        assertEquals("café", ShellSession.decode("café".toByteArray(Charsets.ISO_8859_1), Charsets.ISO_8859_1))
    }

    @Test
    fun `the install's skate runs in the working folder, with quotes and spaces`(@TempDir temp: File) {
        val bin = File(temp, "Skate Engine/bin").apply { mkdirs() }
        val project = File(temp, "Mon Été").apply { mkdirs() }
        if (win) {
            File(bin, "skate.bat").writeText("@echo off\r\necho [%~1]\r\ncd\r\n")
        } else {
            File(bin, "skate").apply { writeText("#!/bin/sh\necho \"[$1]\"\npwd\n"); setExecutable(true) }
        }
        val launcher = if (win) "\"${File(bin, "skate.bat").path}\"" else "\"${File(bin, "skate").path}\""
        for (command in listOf("skate \"a b\"", "$launcher \"a b\"")) {
            val installed = ShellSession(searchFirst = bin)
            assertTrue(installed.run(command, project))
            assertTrue(installed.await(10_000))
            val output = installed.drain().filter { it.kind == ShellLine.Kind.OUTPUT }.map { it.text }
            assertEquals(listOf("[a b]", project.path), output, command)
        }
    }
}
