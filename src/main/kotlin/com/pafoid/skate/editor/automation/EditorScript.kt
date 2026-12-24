package com.pafoid.skate.editor.automation

import com.pafoid.skate.engine.render.capture.RunCapture
import java.io.File
import java.io.IOException

/**
 * Reads the UI script of `--script` / `SKATE_EDITOR_SCRIPT` and makes its runner. Every line goes to [log] (the caller
 * adds [UiScriptRunner.LOG_TAG]); a script that can't be read logs why and gives no runner.
 */
object EditorScript {
    private const val JOB = "{job}"

    fun load(path: String, input: UiInput, log: (message: String, error: Boolean) -> Unit): UiScriptRunner? {
        val file = File(path)
        val script = try {
            inJob(UiScript.parse(file.readText()), System.getenv(RunCapture.ENV_DIR))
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

    internal fun inJob(script: UiScript, folder: String?): UiScript = UiScript(
        script.steps.map { step ->
            when (step) {
                is UiStep.Type -> step.copy(text = inJob(step.text, step.line, folder))
                is UiRawStep.TypeFocused -> step.copy(text = inJob(step.text, step.line, folder))
                else -> step
            }
        },
    )

    private fun inJob(text: String, line: Int, folder: String?): String {
        if (JOB !in text) return text
        if (folder.isNullOrBlank()) {
            throw UiScriptException("line $line: $JOB is the folder of a build.sh run job; there is none")
        }
        return text.replace(JOB, folder)
    }

    private fun isFailure(line: String) = line.startsWith("FAIL") || line.startsWith("failed") ||
        line.startsWith(UiScriptRunner.ERROR_PREFIX)
}
