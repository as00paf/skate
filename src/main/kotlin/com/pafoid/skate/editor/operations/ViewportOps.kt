package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.SIMULATED_NOTCH_PIXELS
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.settings.aspectPresetById
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The editor viewport's view settings that change what the game looks like in captures too. */
object ViewportOps {
    /** [followProject]: back to the project's aspect; [preset] and [safeArea] null keep the current value. */
    data class AspectPreview(val preset: AspectPreset?, val followProject: Boolean, val safeArea: Boolean?)

    private const val PROJECT = "project"

    val setAspectPreview = object : Operation<AspectPreview>(
        "viewport.setAspectPreview",
        "Previews the game at a screen ratio: the editor viewport draws the largest rect of that ratio with bars, " +
            "and this session's scene.capture and scene.record images are the largest rect of that ratio in their " +
            "width x height. Optionally simulates a phone notch (a $SIMULATED_NOTCH_PIXELS px safe-area inset on the " +
            "long edge) for the game UI. " +
            "An editor view setting: the project is not changed",
        OpKind.FILE,
        listOf(
            OpParam(
                "aspect", OpParamType.STRING, required = false,
                doc = (listOf(PROJECT) + AspectPreset.entries.map { it.id }).joinToString("|") +
                    " ($PROJECT: the project's FIXED aspect, or the panel's own ratio when it has none; " +
                    "default: unchanged)",
            ),
            OpParam(
                "safeArea", OpParamType.BOOL, required = false,
                doc = "Simulate a phone notch on the phone ratios (default: unchanged)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): AspectPreview {
            val text = args.optString("aspect")
            val follow = text?.trim().equals(PROJECT, ignoreCase = true)
            val preset = if (text == null || follow) {
                null
            } else {
                aspectPresetById(text) ?: throw OpFailure(
                    "'aspect' must be one of $PROJECT, ${AspectPreset.entries.joinToString { it.id }}",
                )
            }
            return AspectPreview(preset, follow, args.json("safeArea")?.let { args.bool("safeArea", false) })
        }

        override fun run(session: EditorSession, args: AspectPreview): OpResult {
            val current = session.viewport.viewportAspect
            val next = ViewportAspect(
                preset = if (args.followProject) null else args.preset ?: current.preset,
                simulateSafeArea = args.safeArea ?: current.simulateSafeArea,
            )
            session.viewport.viewportAspect = next
            return OpResult.Ok(describe(next, session.projects.currentProject?.display?.lockedAspect ?: 0f))
        }
    }

    fun describe(preview: ViewportAspect, projectLockedAspect: Float): JsonObject = buildJsonObject {
        put("aspect", preview.preset?.id ?: PROJECT)
        put("ratio", preview.aspect(projectLockedAspect))
        put("safeArea", preview.simulateSafeArea)
    }

    val all: List<Operation<*>> = listOf(setAspectPreview)
}
