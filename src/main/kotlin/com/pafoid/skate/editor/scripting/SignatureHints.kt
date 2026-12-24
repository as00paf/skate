package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.completion.CancellationToken
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionRequest
import com.pafoid.skate.engine.scripting.completion.SignatureHelp
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

class SignatureHints(
    private val providerFor: (String) -> CompletionProvider?,
    private val executor: Executor,
) {
    var current: SignatureHelp? = null
        private set

    val isTracking: Boolean get() = tracking

    private var tracking = false
    private var pending: CompletableFuture<SignatureHelp?>? = null
    private var token: CancellationToken? = null
    private var lastText: String? = null
    private var lastCaret = -1

    fun typed(c: Char) {
        if (c == '(' || c == ',') tracking = true
    }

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
