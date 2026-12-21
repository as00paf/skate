package com.pafoid.skate.editor.operations

interface EditorService : AutoCloseable {
    fun start()

    override fun close()
}

class EditorServices(private val services: List<EditorService>) : AutoCloseable {
    private val started = ArrayList<EditorService>()

    val running: List<EditorService> get() = started.toList()

    fun start() {
        check(started.isEmpty()) { "The editor services are already started" }
        services.forEach { service ->
            runCatching { service.start() }.onFailure { failure ->
                runCatching { close() }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
            started += service
        }
    }

    override fun close() {
        var failure: Throwable? = null
        for (service in started.asReversed()) {
            val error = runCatching { service.close() }.exceptionOrNull() ?: continue
            if (failure == null) failure = error else failure.addSuppressed(error)
        }
        started.clear()
        if (failure != null) throw failure
    }
}
