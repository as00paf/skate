package com.pafoid.skate.editor.operations

import java.io.File

interface GamePlayer {
    fun play(request: PlayRequest): PlayEnd

    fun writeSheet(cells: List<SheetCell>, out: File): Boolean
}

data class SheetCell(val file: File, val label: String)

data class GameLaunch(val command: List<String>, val workDir: File, val build: File)

data class PlayRequest(
    val launch: GameLaunch,
    val environment: Map<String, String>,
    val timeoutSeconds: Double,
    val stdout: File,
    val stderr: File,
    val ackFile: File? = null,
    val noAckTimeoutSeconds: Double = timeoutSeconds,
)

data class PlayEnd(val exitCode: Int?, val timedOut: Boolean, val wallSeconds: Double)
