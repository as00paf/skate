package com.pafoid.skate.editor.ui.windows.settings

import com.pafoid.skate.editor.tools.external.BlenderTestResult
import com.pafoid.skate.editor.tools.external.BlenderVersion

/** The Editor Settings line for a Blender Test result (EDT-66): (string key, format args) and whether it is good news. */
object BlenderTestMessage {
    fun of(result: BlenderTestResult): Pair<Pair<String, List<String>>, Boolean> = when (result) {
        is BlenderTestResult.Found ->
            ("settings.editor.blender.test.found" to listOf(result.install.version.toString(), result.install.executable.path)) to true
        is BlenderTestResult.PathUnusable ->
            ("settings.editor.blender.test.path_unusable" to listOf(result.path, BlenderVersion.MINIMUM.toString(), result.install.executable.path)) to false
        is BlenderTestResult.NotFound ->
            ("settings.editor.blender.test.not_found" to listOf(BlenderVersion.MINIMUM.toString())) to false
    }
}
