package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.input.TimelineEvent
import com.pafoid.skate.engine.input.TimelineInput
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** [GameAutomationConfig.toJson] writes what [GameAutomationConfig.parse] reads back, field for field. */
class GameAutomationConfigJsonTest {

    @Test
    fun ToJson_EveryField_RoundTripsThroughParse(@TempDir dir: File) {
        val config = GameAutomationConfig(
            seconds = 2.5,
            scene = "Level1",
            hidden = true,
            width = 640,
            height = 360,
            input = InputTimeline(
                listOf(
                    TimelineEvent(TimelineAt.Seconds(0.5f), "jump", TimelineInput.Tap),
                    TimelineEvent(TimelineAt.Frame(3), "move_x", TimelineInput.Value(-0.25f), player = 1),
                    TimelineEvent(TimelineAt.Seconds(1f), "fire", TimelineInput.Press(true)),
                ),
            ),
            logFile = File(dir, "play.log").absoluteFile,
            frameTimesFile = File(dir, "frames.txt").absoluteFile,
            track = listOf("Player", "Level/Ball"),
            trackFile = File(dir, "track.json").absoluteFile,
            savesDir = File(dir, "saves").absoluteFile,
        )

        assertEquals(config, GameAutomationConfig.parse(config.toJson()))
    }

    @Test
    fun ToJson_Defaults_RoundTripAndKeepTheProjectsWindowAndScene(@TempDir dir: File) {
        val config = GameAutomationConfig(
            seconds = 1.0,
            scene = null,
            hidden = false,
            width = null,
            height = null,
            input = null,
            logFile = File(dir, "play.log").absoluteFile,
            frameTimesFile = File(dir, "frames.txt").absoluteFile,
        )

        val json = config.toJson()

        assertEquals(config, GameAutomationConfig.parse(json))
        assertFalse("track" in json || "savesDir" in json, json)
    }

    @Test
    fun ToJson_TrackWithoutATrackFile_IsLeftOutSoTheGameCanStillParseIt(@TempDir dir: File) {
        val config = GameAutomationConfig(
            seconds = 1.0, scene = null, hidden = false, width = null, height = null, input = null,
            logFile = File(dir, "play.log").absoluteFile,
            frameTimesFile = File(dir, "frames.txt").absoluteFile,
            track = listOf("Player"),
        )

        assertEquals(config.copy(track = emptyList()), GameAutomationConfig.parse(config.toJson()))
    }
}
