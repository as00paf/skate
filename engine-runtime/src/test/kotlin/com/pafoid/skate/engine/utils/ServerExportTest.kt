package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ServerExportTest {
    @TempDir
    lateinit var dir: File

    private fun jar() = File(dir, "libs/game.jar").apply {
        parentFile.mkdirs()
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write("Manifest-Version: 1.0\r\nMain-Class: Game\r\n\r\n".toByteArray())
            zip.closeEntry()
        }
    }

    private fun project(): Project {
        val scene = File(dir, "Scenes/Arena.scene").apply { parentFile.mkdirs(); writeText("{}") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        return Project(
            name = "Game",
            projectPath = file.absolutePath,
            defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
            network = NetConfig(port = 27_100, maxPlayers = 6),
        )
    }

    private fun exporter() = ProjectExporter(
        mockk<LoggerService>(relaxed = true),
        File(dir, "no-strings"),
        launcherBuilder = TestLaunchers.fakeExe(),
    ) { GameJarSearch(jar(), emptyList()) }

    @Test
    fun ServerExport_WritesTheServerFolder_WhenAskedFor() {
        val result = exporter().export(project(), ExportOptions(target = ExportTarget.LINUX, server = true))
        assertTrue(result.success, result.toString())
        val server = File(dir, "Builds/linux/server")
        assertEquals(
            setOf(ServerExport.JAR, ServerExport.WINDOWS_SCRIPT, ServerExport.UNIX_SCRIPT, ServerExport.PROPERTIES),
            server.list().orFail().toSet(),
        )
        assertEquals(4, result.serverFiles.size)
        val properties = File(server, ServerExport.PROPERTIES).readText()
        assertTrue("port=27100" in properties && "maxPlayers=6" in properties && "scene=Arena" in properties)
    }

    @Test
    fun ServerExport_IsNotWrittenByDefaultOrForPackOnly() {
        assertFalse(File(dir, "Builds/linux/server").exists())
        exporter().export(project(), ExportOptions(target = ExportTarget.LINUX))
        exporter().export(project(), ExportOptions(target = ExportTarget.PACK_ONLY, server = true))
        assertFalse(File(dir, "Builds/linux/server").exists())
        assertFalse(File(dir, "Builds/pack_only/server").exists())
    }

    @Test
    fun ServerExport_KeepsTheOperatorsPropertiesOnReExport() {
        exporter().export(project(), ExportOptions(target = ExportTarget.LINUX, server = true))
        val properties = File(dir, "Builds/linux/server/${ServerExport.PROPERTIES}").apply { writeText("port=1234\n") }
        exporter().export(project(), ExportOptions(target = ExportTarget.LINUX, server = true))
        assertEquals("port=1234\n", properties.readText())
    }

    @Test
    fun ServerExport_ScriptsRunTheServerFromTheExportFolder() {
        assertTrue("--server --config \"server\\server.properties\"" in ServerExport.windowsScript())
        val unix = ServerExport.unixScript()
        assertTrue(unix.startsWith("#!/bin/sh") && "exec java -jar \"server/skate-server.jar\" --server" in unix)
    }
}
