package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.completion.CancellationToken
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionRequest
import com.pafoid.skate.engine.scripting.completion.SignatureHelp
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * Parameter hints for the script editor. Typing `(` or `,` (or Ctrl+Shift+Space) starts tracking the call
 * the caret is in; every text or caret change then asks the script host's [CompletionProvider.signatureHelp] again on
 * [executor], so the frame never waits. The hint stays until the caret leaves the call (the provider answers null),
 * [dismiss] is called, or tracking is off.
 *
 * When the provider has no answer (an unqualified call such as `onUpdate(`), [fallbackSignatures] (labels to
 * signatures seen in completion lists) are tried through [ParameterHints].
 */
class SignatureHints(
    private val providerFor: (String) -> CompletionProvider?,
    private val executor: Executor,
) {
    /** The hint to show, or null. */
    var current: SignatureHelp? = null
        private set

    val isTracking: Boolean get() = tracking

    private var tracking = false
    private var pending: CompletableFuture<SignatureHelp?>? = null
    private var token: CancellationToken? = null
    private var lastText: String? = null
    private var lastCaret = -1

    /** Called for each typed character: `(` and `,` open or refresh the hint. */
    fun typed(c: Char) {
        if (c == '(' || c == ',') tracking = true
    }

    /** Explicit request (Ctrl+Shift+Space). */
    fun invoke() {
        tracking = true
        lastText = null
    }

    fun dismiss() {
        tracking = false
        current = null
        cancelPending()
        lastText = null
    }

    /** Once per frame with the document state; polls a finished request. */
    fun update(path: String, text: String, caret: Int, fallbackSignatures: Map<String, String> = emptyMap()) {
        if (!tracking) return
        if (text != lastText || caret != lastCaret) {
            lastText = text
            lastCaret = caret
            cancelPending()
            val cancellation = CancellationToken()
            val future = CompletableFuture<SignatureHelp?>()
            token = cancellation
            pending = future
            val request = CompletionRequest(path, text, caret.coerceIn(0, text.length), cancellation = cancellation)
            val signatures = HashMap(fallbackSignatures)
            executor.execute {
                if (future.isDone) return@execute
                future.complete(runCatching { compute(request, signatures) }.getOrNull())
            }
        }
        val request = pending ?: return
        if (!request.isDone) return
        pending = null
        val help = if (request.isCancelled) null else runCatching { request.get() }.getOrNull()
        if (help == null) dismiss() else current = help
    }

    private fun compute(request: CompletionRequest, signatures: Map<String, String>): SignatureHelp? {
        providerFor(request.path)?.signatureHelp(request)?.let { return it }
        request.cancellation.throwIfCancelled()
        val hint = ParameterHints.at(request.text, request.offset, signatures) ?: return null
        return SignatureHelp(hint.signature, hint.parameters, hint.activeIndex)
    }

    private fun cancelPending() {
        token?.cancel()
        pending?.cancel(true)
        token = null
        pending = null
    }

    companion object {
        /** `[start, end)` of [SignatureHelp.activeParameter] inside [SignatureHelp.label], or null when it is not found. */
        fun activeRange(help: SignatureHelp): IntRange? {
            val param = help.parameters.getOrNull(help.activeParameter) ?: return null
            var from = help.label.indexOf('(').coerceAtLeast(0)
            for (i in 0 until help.activeParameter) {
                val at = help.label.indexOf(help.parameters[i], from)
                if (at >= 0) from = at + help.parameters[i].length
            }
            val start = help.label.indexOf(param, from)
            return if (start < 0) null else start until start + param.length
        }
    }
}
