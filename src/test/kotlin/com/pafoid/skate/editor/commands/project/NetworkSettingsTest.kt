package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.ui.windows.project.NetSettingRow
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.withMaxPlayers
import com.pafoid.skate.engine.net.withTickRate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** NET-08: Project Settings > Network. */
class NetworkSettingsTest {
    @TempDir
    lateinit var dir: File

    @AfterEach
    fun reset() {
        NetSettings.config = NetConfig()
    }

    private fun project(path: String = "P/P.skateproject") = Project(name = "P", projectPath = path, defaultScene = "Main.scene", scenesPath = emptyList())

    @Test
    fun NewProject_HasTheEngineDefaults() {
        assertEquals(NetConfig(), project().network)
    }

    @Test
    fun Command_AppliesToTheProjectAndNetSettings_AndUndoes() {
        val project = project()
        val config = NetConfig().withTickRate(30).withMaxPlayers(8)
        val command = SetNetConfigCommand(project, config)

        command.execute()
        assertEquals(config, project.network)
        assertEquals(config, NetSettings.config)

        command.undo()
        assertEquals(NetConfig(), project.network)
        assertEquals(NetConfig(), NetSettings.config)
    }

    @Test
    fun Command_SameConfig_IsNoOp() {
        assertTrue(SetNetConfigCommand(project(), NetConfig()).isNoOp)
    }

    @Test
    fun Project_SavesAndReadsTheNetworkSettings() {
        val serializer = Serializer()
        val file = File(dir, "P.skateproject")
        val config = NetConfig().withTickRate(120).withMaxPlayers(32)
        file.writeText(serializer.encodeFile(FileKind.PROJECT, project(file.absolutePath).apply { network = config }))

        assertEquals(config, ProjectFileReader.read(serializer, file).network)
    }

    @Test
    fun Rows_EveryValueInRangeGivesAValidConfig_AndResetRestoresTheDefault() {
        val start = NetConfig(tickRate = 30, snapshotRate = 10, maxPlayers = 4)
        NetSettingRow.entries.forEach { row ->
            for (value in listOf(row.range.first, row.range.last, row.range.first - 1, row.range.last + 1)) {
                val edited = row.set(start, value)
                assertEquals(value.coerceIn(row.range), row.get(edited), "${row.key} = $value")
            }
            assertEquals(row.get(NetConfig()), row.get(row.reset(row.set(start, row.range.last))), row.key)
        }
    }
}
