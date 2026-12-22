package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** An exported game packs its `strings.properties` with the engine's game tables; its keys win without a warning. */
class GameStringOverrideTest {
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val warnings get() = logger.logs.map { it.message }.filter { "several tables" in it }

    private fun packed(vararg extra: Pair<String, String>): Map<String, ByteArray> =
        File(Assets.Strings.GAME_STRINGS).listFiles { f -> f.extension == "properties" }.orFail()
            .associate { "${PackedStrings.PACK_DIR}/${it.name}" to it.readBytes() } +
            extra.associate { "${PackedStrings.PACK_DIR}/${it.first}" to it.second.toByteArray(Charsets.UTF_8) }

    @Test
    fun gameOverrideOfEngineKeys_WinsAndLogsNoDuplicate() {
        val strings = StringManager(logger).apply {
            val game = "pause.title=Paused!\nframeRate.60=60 Hz\n"
            addStrings(PackedStrings.source(packed("strings.properties" to game)))
        }

        assertEquals("Paused!", strings.getString("pause.title"))
        assertEquals("60 Hz", strings.getString("frameRate.60"))
        assertTrue(warnings.isEmpty(), warnings.joinToString("\n"))
    }

    @Test
    fun keyInTwoEngineTables_StillWarns() {
        StringManager(logger).apply {
            val engineAgain = "zz.properties" to "pause.title=Again\n"
            addStrings(PackedStrings.source(packed(engineAgain, "strings.properties" to "pause.title=Game\n")))
        }

        assertEquals(1, warnings.size, warnings.joinToString("\n"))
    }
}
