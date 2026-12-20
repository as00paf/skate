package com.pafoid.skate.editor.automation

import java.io.File
import java.io.IOException

/**
 * Reads the UI script of `--script` / `SKATE_EDITOR_SCRIPT` and makes its runner. Every line goes to [log] (the caller
 * adds [UiScriptRunner.LOG_TAG]); a script that can't be read logs why and gives no runner.
 */
object EditorScript {
    fun load(path: String, input: UiInput, log: (message: String, error: Boolean) -> Unit): UiScriptRunner? {
        val file = File(path)
        val script = try {
            UiScript.parse(file.readText())
        } catch (e: UiScriptException) {
            log("script not run: ${file.path}: ${e.message}", true)
            null
        } catch (e: IOException) {
            log("script not run: cannot read ${file.path} (${e.message})", true)
            null
        } ?: return null
        log("script ${file.path}", false)
        UiProbe.active = true
        return UiScriptRunner(script, { UiProbe.lastFrame }, input, { UiProbe.reveal = it }) { line ->
            log(line, isFailure(line))
        }
    }

    private fun isFailure(line: String) = line.startsWith("FAIL") || line.startsWith("failed") ||
        line.startsWith(UiScriptRunner.ERROR_PREFIX)
}
