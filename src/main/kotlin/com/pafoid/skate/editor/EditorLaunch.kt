package com.pafoid.skate.editor

/**
 * What the editor opens at start-up, from its command line or environment (the run lane, `build.sh run editor`):
 * `--project <path>` (a `.skateproject` file or its folder), `--scene <name>`, `--play`, `--script <jsonl>` (a UI
 * automation script) and `--input <timeline>` (an input timeline Play plays, the `project.play` format). Each one falls
 * back to `SKATE_EDITOR_PROJECT`, `SKATE_EDITOR_SCENE`, `SKATE_EDITOR_PLAY=1`, `SKATE_EDITOR_SCRIPT` and
 * `SKATE_EDITOR_INPUT`; an argument wins over the environment.
 */
data class EditorLaunch(
    val project: String? = null,
    val scene: String? = null,
    val play: Boolean = false,
    /** A UI automation script to play once the editor is ready; null runs none. */
    val script: String? = null,
    /** An input timeline (a file) the launch project's first Play plays from its first frame; null plays none. */
    val input: String? = null,
    /** Arguments that were not understood (an unknown flag, or a flag missing its value); logged, then ignored. */
    val ignored: List<String> = emptyList(),
) {
    /** No project, scene or Play: a [script] or an [input] alone doesn't change what opens. */
    val isEmpty: Boolean get() = project == null && scene == null && !play

    companion object {
        const val PROJECT_ARG = "--project"
        const val SCENE_ARG = "--scene"
        const val PLAY_ARG = "--play"
        const val SCRIPT_ARG = "--script"
        const val INPUT_ARG = "--input"
        const val PROJECT_ENV = "SKATE_EDITOR_PROJECT"
        const val SCENE_ENV = "SKATE_EDITOR_SCENE"
        const val PLAY_ENV = "SKATE_EDITOR_PLAY"
        const val SCRIPT_ENV = "SKATE_EDITOR_SCRIPT"
        const val INPUT_ENV = "SKATE_EDITOR_INPUT"

        /** The tag at the start of every launch line in the log, which the run lane reads. */
        const val LOG_TAG = "[editor-launch]"

        val NONE = EditorLaunch()

        fun parse(args: Array<String>, env: Map<String, String>): EditorLaunch {
            var project: String? = null
            var scene: String? = null
            var script: String? = null
            var input: String? = null
            var play = false
            val ignored = mutableListOf<String>()
            var i = 0
            while (i < args.size) {
                val arg = args[i]
                val name = arg.substringBefore('=')
                val inline = if ('=' in arg) arg.substringAfter('=') else null
                when (name) {
                    PROJECT_ARG, SCENE_ARG, SCRIPT_ARG, INPUT_ARG -> {
                        val value = inline ?: args.getOrNull(i + 1)?.takeUnless { it.startsWith("--") }?.also { i++ }
                        when {
                            value.isNullOrBlank() -> ignored += arg
                            name == PROJECT_ARG -> project = value
                            name == SCRIPT_ARG -> script = value
                            name == INPUT_ARG -> input = value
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
                script = script ?: env[SCRIPT_ENV]?.takeIf { it.isNotBlank() },
                input = input ?: env[INPUT_ENV]?.takeIf { it.isNotBlank() },
                ignored = ignored,
            )
        }

        private fun isTrue(value: String) = value.trim().lowercase() in setOf("1", "true", "yes")
        private fun isFalse(value: String) = value.trim().lowercase() in setOf("0", "false", "no")
    }
}
