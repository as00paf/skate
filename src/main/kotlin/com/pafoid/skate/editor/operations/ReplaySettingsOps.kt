package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SetIncludeVideoExportCommand
import com.pafoid.skate.editor.commands.project.SetReplayOptionsCommand
import com.pafoid.skate.editor.systems.OpenProjectWiring
import com.pafoid.skate.engine.gameplay.replay.REPLAY_EXPORT_SECONDS_RANGE
import com.pafoid.skate.engine.gameplay.replay.REPLAY_RECORD_RATE_RANGE
import com.pafoid.skate.engine.gameplay.replay.REPLAY_SECONDS_RANGE
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.render.video.VideoPreset

object ReplaySettingsOps {
    val setReplaySettings = object : Operation<ReplayOptions>(
        "project.setReplaySettings",
        "What scenes with a Replay component record and how videos of replays are exported",
        OpKind.EDIT,
        listOf(
            OpParam(
                "settings", OpParamType.JSON, required = true,
                doc = "The whole replay block, as in the .skateproject file: seconds (${span(REPLAY_SECONDS_RANGE)}) " +
                    "and recordRate (${span(REPLAY_RECORD_RATE_RANGE)}) that a scene records unless its Replay " +
                    "component sets its own, preset (${VideoPreset.entries.joinToString("|")}), hud, outputFolder " +
                    "(blank: the player's Videos folder; relative: inside it), exportSeconds " +
                    "(${span(REPLAY_EXPORT_SECONDS_RANGE)}); numbers are clamped and a missing field gets its default",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = args.decode("settings", ReplayOptions.serializer())
        override fun run(session: EditorSession, args: ReplayOptions): OpResult {
            val project = session.project
            val command = SetReplayOptionsCommand(project, args) {
                OpenProjectWiring.replayOptionsChanged(session.engine, project)
            }
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val setIncludeVideoExport = object : Operation<Boolean>(
        "project.setIncludeVideoExport",
        "Whether Windows, Linux and macOS exports ship the FFmpeg program and its notices, which H.264 replay videos " +
            "need; without it a game saves large Motion JPEG videos",
        OpKind.EDIT,
        listOf(OpParam("include", OpParamType.BOOL, required = true, doc = "true ships FFmpeg")),
    ) {
        override fun parse(args: OpArgs) =
            args.optBool("include") ?: throw OpFailure("'include' must be true or false")
        override fun run(session: EditorSession, args: Boolean) =
            session.edit(SetIncludeVideoExportCommand(session.project, args).takeUnless { it.isNoOp })
    }

    private fun span(range: ClosedFloatingPointRange<Float>) =
        "${range.start.toInt()} to ${range.endInclusive.toInt()}"

    val all: List<Operation<*>> = listOf(setReplaySettings, setIncludeVideoExport)
}
