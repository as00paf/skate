package com.pafoid.skate.engine.launcher

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class ServerSettingsTest {
    private fun properties(vararg pairs: Pair<String, String>) =
        Properties().apply { pairs.forEach { (k, v) -> setProperty(k, v) } }

    @Test
    fun ServerSettings_ReadsThePropertiesFile() {
        val settings = ServerSettings.fromProperties(
            properties(
                "port" to "27020",
                "maxPlayers" to "8",
                "visibility" to "Code",
                "scene" to "Arena",
                "name" to "EU 1",
                "tags" to "mode=race, region=eu",
            ),
        )
        val tags = mapOf("mode" to "race", "region" to "eu")
        assertEquals(ServerSettings(27020, 8, "code", "Arena", "EU 1", tags), settings)
    }

    @Test
    fun ServerSettings_BlankValuesKeepTheProjectsOwn() {
        assertEquals(ServerSettings(), ServerSettings.fromProperties(properties("port" to " ", "scene" to "")))
    }

    @Test
    fun ServerSettings_FlagsOverrideTheFile() {
        val base = ServerSettings(port = 27020, maxPlayers = 8)
        val args = listOf("--server", "--port", "27030", "--code", "--scene", "Lobby")
        assertEquals(
            ServerSettings(port = 27030, maxPlayers = 8, visibility = "code", scene = "Lobby"),
            ServerSettings.withArgs(base, args),
        )
    }

    @Test
    fun ServerSettings_RejectsBadValues() {
        val bad = IllegalArgumentException::class.java
        assertThrows(bad) { ServerSettings.withArgs(ServerSettings(), listOf("--port", "99999")) }
        assertThrows(bad) { ServerSettings.withArgs(ServerSettings(), listOf("--port")) }
        assertThrows(bad) { ServerSettings.fromProperties(properties("visibility" to "secret")) }
    }

    @Test
    fun ServerSettings_MissingFileIsTheDefaults() {
        assertEquals(ServerSettings(), ServerSettings.read(File("does-not-exist/server.properties")))
    }

    @Test
    fun ServerSettings_HostOptionsCarryOnlyWhatIsSet() {
        assertEquals(mapOf<String, Any?>("visibility" to "public"), ServerSettings().hostOptions())
        val set = ServerSettings(maxPlayers = 4, visibility = "code", name = "n", tags = mapOf("a" to "b"))
        assertEquals(
            mapOf("visibility" to "code", "maxPlayers" to 4, "name" to "n", "tags" to mapOf("a" to "b")),
            set.hostOptions(),
        )
    }
}
