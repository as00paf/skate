package com.pafoid.skate.build

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The editor's distribution ships the CLI and the MCP server as bin/skate and bin/skate-mcp, the engine's
 * assets/ beside lib/ (where EngineRoot looks), and bin/add-to-path, which puts bin/ on the user's PATH.
 */
class EditorDistributionBuildTest {

    private val root = File(System.getProperty("user.dir"))
    private val build = File(root, "build.gradle.kts").readText()

    private fun mainClassOf(module: String): String =
        Regex("""mainClass\.set\("([^"]+)"\)""").find(File(root, "$module/build.gradle.kts").readText())!!.groupValues[1]

    @Test
    fun `the editor's launcher is skate-editor, in a folder still named skate`() {
        assertTrue("applicationName = \"skate-editor\"" in build, "bin/skate belongs to the CLI")
        assertTrue("distributionBaseName.set(\"skate\")" in build)
    }

    @Test
    fun `the launchers run the CLI's and the MCP server's main classes`() {
        assertTrue("\"skate\" to (\":tools:cli\" to \"${mainClassOf("tools/cli")}\")" in build, "bin/skate")
        assertTrue("\"skate-mcp\" to (\":tools:mcp\" to \"${mainClassOf("tools/mcp")}\")" in build, "bin/skate-mcp")
        assertTrue("from(scripts) { into(\"bin\") }" in build)
        assertTrue("from(runtime) { into(\"lib\") }" in build)
    }

    @Test
    fun `the engine's assets sit beside lib, where EngineRoot finds them`() {
        val dir = EngineDefaults.REPO_ASSETS_DIR
        assertTrue("from(layout.projectDirectory.dir(\"$dir\")) { into(\"$dir\") }" in build)
    }

    @Test
    fun `add-to-path ships for Windows and Unix`() {
        val bin = File(root, "src/dist/bin")
        val cmd = File(bin, "add-to-path.cmd").readText()
        assertTrue("add-to-path.ps1" in cmd, "the .cmd runs the PowerShell script beside it")
        val sh = File(bin, "add-to-path.sh").readText()
        for (name in listOf("skate", "skate-mcp", "skate-editor")) assertTrue(name in sh, "add-to-path.sh links $name")
    }

    /** On a scratch registry key, never the real PATH: adds bin once, keeps %VARIABLES%, replaces an older Skate bin. */
    @Test
    fun `add-to-path ps1 adds the bin once and replaces an older install`() {
        assumeTrue(System.getProperty("os.name").lowercase().startsWith("windows"), "PowerShell and the registry")
        // The real path: a CI runner's TEMP is an 8.3 short path (RUNNER~1), and the script writes the long one.
        val tmp = Files.createTempDirectory("skate-path").toRealPath().toFile()
        val key = "HKCU:\\Software\\SkateTest-${UUID.randomUUID()}"
        try {
            val old = File(tmp, "old/bin").apply { mkdirs() }
            File(old, "skate-mcp.bat").writeText("")
            File(old, "skate-editor.bat").writeText("")
            val bin = File(tmp, "Skate/bin").apply { mkdirs() }
            ps("New-Item -Path '$key' -Force | Out-Null; " +
                "Set-ItemProperty -Path '$key' -Name Path -Value '%SystemRoot%\\system32;${old.path}' -Type ExpandString")

            val added = addToPath(bin, key)
            assertTrue("Added to the PATH" in added, added)
            assertTrue("Removed an older Skate install" in added, added)
            assertEquals("%SystemRoot%\\system32;${bin.absoluteFile.normalize().path}", rawPath(key))
            assertEquals("ExpandString", ps("(Get-Item -Path '$key').GetValueKind('Path')").trim())

            val again = addToPath(bin, key)
            assertTrue("Already on the PATH" in again, again)
            assertEquals("%SystemRoot%\\system32;${bin.absoluteFile.normalize().path}", rawPath(key))
        } finally {
            ps("Remove-Item -Path '$key' -Recurse -Force -ErrorAction SilentlyContinue")
            tmp.deleteRecursively()
        }
    }

    private fun rawPath(key: String) = ps("(Get-Item -Path '$key').GetValue('Path', '', 'DoNotExpandEnvironmentNames')").trim()

    private fun addToPath(bin: File, key: String): String =
        run(listOf("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File",
            File(root, "src/dist/bin/add-to-path.ps1").path, "-Bin", bin.path, "-Key", key))

    private fun ps(command: String): String = run(listOf("powershell", "-NoProfile", "-Command", command))

    private fun run(command: List<String>): String {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "powershell timed out")
        assertEquals(0, process.exitValue(), output)
        return output
    }
}
