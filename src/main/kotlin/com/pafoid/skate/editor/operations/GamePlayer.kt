package com.pafoid.skate.editor.operations

import java.io.File

/**
 * Runs the real game for `project.play` (docs/design/CLI-5.md, "project.play"): the exported game's own entry point in
 * a **child process**, so a crash or a hang never takes down the CLI or the MCP server. The implementation lives
 * outside `editor/operations` (`editor.capture.ProcessGamePlayer`): its contact sheet uses Java2D, which operations
 * do not import. Tests pass a fake.
 */
interface GamePlayer {
    /**
     * Starts [request]'s command with its environment, waits until the game exits or its timeout passes (then kills it
     * and every process it started), and writes its stdout and stderr to the request's files.
     */
    fun play(request: PlayRequest): PlayEnd

    /** Writes a contact sheet of [cells] (PNG or JPEG files, each labelled) to [out]; false when no cell could be read. */
    fun writeSheet(cells: List<SheetCell>, out: File): Boolean
}

/** One image of a `project.play` contact sheet. */
data class SheetCell(val file: File, val label: String)

/** How to start a game build: [command] run in [workDir]. [build] is the folder or file the command plays. */
data class GameLaunch(val command: List<String>, val workDir: File, val build: File)

/**
 * One game run; [environment] is added to this process's. A game that reads the automation file creates [ackFile]
 * (its log) at start and quits on its own: it is killed only after [timeoutSeconds]. A build that never creates it
 * does not read the file and never quits: it is stopped after [noAckTimeoutSeconds].
 */
data class PlayRequest(
    val launch: GameLaunch,
    val environment: Map<String, String>,
    val timeoutSeconds: Double,
    val stdout: File,
    val stderr: File,
    val ackFile: File? = null,
    val noAckTimeoutSeconds: Double = timeoutSeconds,
)

/**
 * How a game run ended: [exitCode] is null when the game was killed after the timeout ([timedOut]). [wallSeconds]
 * is the time from start to exit or kill.
 */
data class PlayEnd(val exitCode: Int?, val timedOut: Boolean, val wallSeconds: Double)
