package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.systems.CommandClock
import java.io.File

class DeleteFileConfirmation(
    private val executor: StepExecutor,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    inner class Request(val file: File, private val onConfirm: () -> Unit) {
        private val since = clockMs()
        private val lastCommand = CommandClock.value

        internal val isLastEdit: Boolean get() = CommandClock.value == lastCommand

        var users: List<String>? = null
            internal set

        val isShown: Boolean get() = users != null || clockMs() - since >= SEARCH_SHOWN_AFTER_MS

        fun confirm() {
            if (pending !== this) return
            pending = null
            onConfirm()
        }

        fun cancel() {
            if (pending === this) pending = null
        }
    }

    var pending: Request? = null
        private set

    fun request(file: File, search: () -> List<String>, onSearchFailed: (Throwable) -> Unit = {}, delete: () -> Unit) {
        if (pending != null) return
        val request = Request(file, delete)
        pending = request
        executor.background {
            val found = runCatching(search)
            executor.main {
                found.exceptionOrNull()?.let(onSearchFailed)
                val users = found.getOrDefault(emptyList())
                if (users.isEmpty()) request.confirm() else request.users = users
            }
        }
    }

    fun cancelIfLastEdit(): Boolean {
        val request = pending?.takeIf { it.isLastEdit } ?: return false
        request.cancel()
        return true
    }

    private companion object {
        const val SEARCH_SHOWN_AFTER_MS = 400L
    }
}
