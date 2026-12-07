package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.net.NetConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * EDT-145: the Network settings sliders keep their own value while one is dragged. The panel shared one buffer, so
 * the rows drawn after the dragged one overwrote it and the release published another row's value.
 */
class NetSliderDraftsTest {
    private val config = NetConfig()

    /** One frame of the panel: every row in drawing order, [dragged] active and moved to [dragTo]. */
    private fun NetSliderDrafts.frame(dragged: NetSettingRow?, dragTo: Int? = null): Map<NetSettingRow, Int> =
        NetSettingRow.entries.associateWith { row ->
            val buffer = buffer(row, config)
            if (row == dragged && dragTo != null) buffer[0] = dragTo
            track(row, active = row == dragged && dragTo != null)
            buffer[0]
        }

    @Test
    fun aDraggedRow_KeepsItsValueUntilRelease_WhileTheRowsAfterItAreDrawn() {
        val drafts = NetSliderDrafts()
        drafts.frame(NetSettingRow.TICK_RATE, dragTo = 60)
        drafts.frame(NetSettingRow.TICK_RATE, dragTo = 60)

        // The release frame: the slider is no longer active and nothing moves it; what it holds is what is published.
        val released = drafts.buffer(NetSettingRow.TICK_RATE, config)[0]
        assertEquals(60, released)
        assertEquals(NetSettingRow.TICK_RATE.set(config, 60), NetSettingRow.TICK_RATE.set(config, released))
    }

    @Test
    fun rowsNotBeingEdited_ShowTheConfig() {
        val drafts = NetSliderDrafts()
        val shown = drafts.frame(NetSettingRow.MAX_PLAYERS, dragTo = 3)

        NetSettingRow.entries.filter { it != NetSettingRow.MAX_PLAYERS }.forEach { assertEquals(it.get(config), shown[it], it.name) }
        assertEquals(3, shown[NetSettingRow.MAX_PLAYERS])

        // Released (deactivated): the next frame shows the config again (the published edit, once applied).
        drafts.track(NetSettingRow.MAX_PLAYERS, active = false)
        assertEquals(config.maxPlayers, drafts.buffer(NetSettingRow.MAX_PLAYERS, config)[0])
    }
}
