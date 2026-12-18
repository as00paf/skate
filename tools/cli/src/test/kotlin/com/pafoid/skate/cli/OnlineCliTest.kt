package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.OnlineOps
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `skate online sync-boards` (online.syncBoards) and `skate op project.setOnlineSettings`. */
class OnlineCliTest {
    private val dir = Files.createTempDirectory("skate-online").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Parse_OnlineSyncBoards_IsAnAliasOfTheOperation() {
        assertEquals(CliCommand.OnlineSyncBoards("P"), CliArguments.parse(listOf("online", "sync-boards", "P")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("online")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("online", "push", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("online", "sync-boards")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("online", "sync-boards", "P", "--token", "x")) }
        assertTrue(CliArguments.usage.contains("  online sync-boards <project>"))

        val call = CliCommand.OnlineSyncBoards("P").operationCall()!!
        assertEquals(OnlineOps.syncBoards.id, call.op)
        assertEquals("P", call.project)
        assertTrue(call.args.isEmpty(), "the admin token is never an argument")
    }

    private fun setOnline(project: File, settings: String) =
        runCli(listOf("op", "project.setOnlineSettings", project.path, "--settings", settings), runner)

    @Test
    fun SetOnlineSettings_IsSaved_AndSyncBoardsExplainsAProjectWithoutAService() {
        val project = TestProjects.create("Demo", dir, NewProjectSettings(EmptyTemplate.ID)).parentFile

        assertEquals(1, runCli(listOf("online", "sync-boards", project.path), runner))
        assertTrue(err.any { "serviceUrl" in it }, err.joinToString())

        val settings = """{"serviceUrl":"https://online.example.com","gameId":"demo",""" +
            """"leaderboardBackend":"service","leaderboards":[{"id":"laps","order":"ascending","display":"timeMs"}]}"""
        assertEquals(0, setOnline(project, settings), err.joinToString())
        val text = project.listFiles()!!.single { it.extension == "skateproject" }.readText()
        assertTrue("online.example.com" in text && "\"laps\"" in text, text)

        err.clear()
        assertEquals(1, setOnline(project, """{"serviceUrl":"nope","gameId":"demo"}"""))
        assertTrue(err.any { "SERVICE_URL_INVALID" in it }, err.joinToString())
    }
}
