package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.editor.systems.PlayModeController

sealed class PlayModeAction(eventName: String) : Event(eventName) {
    object Play : PlayModeAction("play_mode.play")
    object Pause : PlayModeAction("play_mode.pause")
    object TogglePause : PlayModeAction("play_mode.toggle_pause")
    object Stop : PlayModeAction("play_mode.stop")
    object TogglePlay : PlayModeAction("play_mode.toggle_play")
    object Reset : PlayModeAction("play_mode.reset")

    /** Stops Play (restoring every scene), then runs [then]: a scene change the user asked for during Play. */
    class StopThen(val then: () -> Unit) : PlayModeAction("play_mode.stop_then")
}
