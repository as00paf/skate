package com.pafoid.skate.editor.shell

import com.pafoid.skate.engine.utils.GameJarLocator
import java.io.File

class SkateLauncher(
    val installBin: File?,
    private val sourceRoot: File?,
    private val windows: Boolean = ShellSession.isWindows(),
) {

    fun projectArgument(projectFile: String): String = if (installBin != null) "." else projectFile

    fun command(args: List<String>): String? =
        if (installBin != null) "skate ${args.joinToString(" ")}" else sourceRoot?.let { throughGradle(it, args) }

    private fun throughGradle(root: File, args: List<String>): String {
        val gradlew = File(root, if (windows) "gradlew.bat" else "gradlew").path
        val cliArgs = args.joinToString(" ") { arg ->
            if (arg.any { it.isWhitespace() || it == '\'' }) "'" + arg.replace("'", "\\'") + "'" else arg
        }
        return "\"$gradlew\" -q -p \"${root.path}\" :tools:cli:run --args=\"$cliArgs\""
    }

    companion object {
        fun ofRunningEditor(): SkateLauncher = beside(GameJarLocator.codeSourceOf(SkateLauncher::class.java))

        fun beside(codeSource: File?, windows: Boolean = ShellSession.isWindows()): SkateLauncher {
            val bin = codeSource?.takeIf { it.isFile }?.absoluteFile?.parentFile?.resolveSibling("bin")
                ?.takeIf { File(it, if (windows) "skate.bat" else "skate").isFile }
            return SkateLauncher(bin, codeSource?.takeIf { bin == null }?.let(GameJarLocator::gradleRoot), windows)
        }
    }
}
