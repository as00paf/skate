package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.assets.project.ProjectLayout

object ScriptTemplates {
    const val SCRIPTS_DIRECTORY = "${ProjectLayout.ASSETS_DIR}/Scripts"

    private const val DEFAULT_EXTENSION = "kts"
    private const val HINT =
        "Attach this script to an entity with a Script component. Saving the file hot-reloads it while playing."
    private val name = Regex("[A-Za-z_][A-Za-z0-9_\\-]*")

    private val templates = mapOf(
        DEFAULT_EXTENSION to """
            // $HINT
            onCreate { ctx ->
                ctx.log.info("script created")
            }

            onUpdate { ctx, dt ->
            }
        """,
        "lua" to """
            -- $HINT
            function onCreate(ctx)
              ctx.log.info("script created")
            end

            function onUpdate(ctx, dt)
            end
        """,
        "ts" to """
            // $HINT
            export function onCreate(ctx: any) {
              ctx.log.info("script created");
            }

            export function onUpdate(ctx: any, dt: number) {
            }
        """,
    ).mapValues { it.value.trimIndent() + "\n" }

    fun fileName(input: String): String? {
        val typed = input.trim()
        val extension = typed.substringAfterLast('.', DEFAULT_EXTENSION).lowercase()
        val base = typed.substringBeforeLast('.')
        return "$base.$extension".takeIf { base.matches(name) && extension in templates }
    }

    fun template(fileName: String): String = templates.getValue(fileName.substringAfterLast('.'))
}
