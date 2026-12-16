package com.pafoid.skate.editor

/**
 * What the editor opens at start-up, from its command line or environment (the run lane, `build.sh run editor`):
 * `--project <path>` (a `.skateproject` file or its folder), `--scene <name>` and `--play`. Each one falls back to
 * `SKATE_EDITOR_PROJECT`, `SKATE_EDITOR_SCENE` and `SKATE_EDITOR_PLAY=1`; an argument wins over the environment.
 */
data class EditorLaunch(
    val project: String? = null,
    val scene: String? = null,
    val play: Boolean = false,
    /** Arguments that were not understood (an unknown flag, or a flag missing its value); logged, then ignored. */
    val ignored: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = project == null && scene == null && !play

    companion object {
        const val PROJECT_ARG = "--project"
        const val SCENE_ARG = "--scene"
        const val PLAY_ARG = "--play"
        const val PROJECT_ENV = "SKATE_EDITOR_PROJECT"
        const val SCENE_ENV = "SKATE_EDITOR_SCENE"
        const val PLAY_ENV = "SKATE_EDITOR_PLAY"

        /** The tag at the start of every launch line in the log, which the run lane reads. */
        const val LOG_TAG = "[editor-launch]"

        val NONE = EditorLaunch()

        fun parse(args: Array<String>, env: Map<String, String>): EditorLaunch {
            var project: String? = null
            var scene: String? = null
            var play = false
            val ignored = mutableListOf<String>()
            var i = 0
            while (i < args.size) {
                val arg = args[i]
                val name = arg.substringBefore('=')
                val inline = if ('=' in arg) arg.substringAfter('=') else null
                when (name) {
                    PROJECT_ARG, SCENE_ARG -> {
                        val value = inline ?: args.getOrNull(i + 1)?.takeUnless { it.startsWith("--") }?.also { i++ }
                        when {
                            value.isNullOrBlank() -> ignored += arg
                            name == PROJECT_ARG -> project = value
                            else -> scene = value
                        }
                    }
                    PLAY_ARG -> if (inline == null || isTrue(inline)) play = true else if (!isFalse(inline)) ignored += arg
                    else -> ignored += arg
                }
                i++
            }
            return EditorLaunch(
                project = project ?: env[PROJECT_ENV]?.takeIf { it.isNotBlank() },
                scene = scene ?: env[SCENE_ENV]?.takeIf { it.isNotBlank() },
                play = play || env[PLAY_ENV]?.let(::isTrue) == true,
                ignored = ignored,
            )
        }

        private fun isTrue(value: String) = value.trim().lowercase() in setOf("1", "true", "yes")
        private fun isFalse(value: String) = value.trim().lowercase() in setOf("0", "false", "no")
    }
}
