package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.net.NetConfig
import java.io.File

/**
 * The dedicated server an export writes next to the game: `server/` holds the game jar to run with `--server`, the
 * launch scripts and `server.properties`. The scripts start in the export folder so a loose `game.bin` is found.
 * An existing `server.properties` is kept: the operator edits it.
 */
object ServerExport {
    const val DIR = "server"
    const val JAR = "skate-server.jar"
    const val WINDOWS_SCRIPT = "start-server.bat"
    const val UNIX_SCRIPT = "start-server.sh"
    const val PROPERTIES = "server.properties"

    /** The files written, [jar] copied as [JAR]. */
    fun write(outputDir: File, jar: File, network: NetConfig, defaultScene: String): List<File> {
        val dir = File(outputDir, DIR).apply { mkdirs() }
        val files = listOf(
            jar.copyTo(File(dir, JAR), overwrite = true),
            File(dir, WINDOWS_SCRIPT).apply { writeText(windowsScript().replace("\n", "\r\n")) },
            File(dir, UNIX_SCRIPT).apply {
                writeText(unixScript())
                setExecutable(true, false)
            },
        )
        val properties = File(dir, PROPERTIES)
        if (!properties.exists()) properties.writeText(propertiesTemplate(network, defaultScene))
        return files + properties
    }

    fun windowsScript(): String = """
        |@echo off
        |cd /d "%~dp0.."
        |java -jar "$DIR\$JAR" --server --config "$DIR\$PROPERTIES" %*
        |
    """.trimMargin()

    fun unixScript(): String = """
        |#!/bin/sh
        |cd "${'$'}(dirname "${'$'}0")/.." || exit 1
        |exec java -jar "$DIR/$JAR" --server --config "$DIR/$PROPERTIES" "${'$'}@"
        |
    """.trimMargin()

    fun propertiesTemplate(network: NetConfig, defaultScene: String): String = """
        |# Dedicated server settings. Flags on the command line win: --port, --max-players, --scene, --name,
        |# --visibility, --code.
        |# UDP port the server listens on (forward it on your router for a public server).
        |port=${network.port}
        |# Players at most (the game allows ${network.maxPlayers}).
        |maxPlayers=${network.maxPlayers}
        |# public, friends or code: with code, the server prints a join code players type to join.
        |visibility=public
        |# The scene the server starts in (file name without extension); empty is the game's start scene.
        |scene=${File(defaultScene.replace('\\', '/')).nameWithoutExtension}
        |# Name shown in game lists.
        |name=
        |# Tags for game lists: key=value,key=value
        |tags=
        |
    """.trimMargin()
}
