package com.pafoid.skate.editor.shell

data class ShellPreset(val labelKey: String, val command: String)

object ShellPresets {

    fun all(skate: SkateLauncher, projectFile: String? = null): List<ShellPreset> {
        fun preset(name: String, vararg args: String) =
            skate.command(args.toList())?.let { ShellPreset("shell.preset.$name", it) }
        val help = preset("cli_help", "help")
        if (projectFile == null) return listOfNotNull(help)
        val project = skate.projectArgument(projectFile)
        return listOfNotNull(
            help,
            preset("cli_validate", "validate", project),
            preset("cli_run", "run", project, "--frames", "120"),
            preset("cli_pack", "pack", project),
        )
    }
}
