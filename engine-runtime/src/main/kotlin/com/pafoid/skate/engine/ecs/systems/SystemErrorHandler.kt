package com.pafoid.skate.engine.ecs.systems

/** The lifecycle call of a [System] that threw. */
enum class SystemStage(val callName: String) {
    INIT("init"),
    START("start"),
    UPDATE("update"),
    FIXED_UPDATE("fixedUpdate"),
    RENDER("render"),
    INVALIDATE_CACHE("invalidateCache"),
    DESTROY("destroy"),
}

/** What [SystemManager] does with a system after its [SystemErrorHandler] saw an exception. */
enum class SystemErrorAction {
    /** The system is disabled and gets no further calls but [System.destroy] until it is removed. */
    DISABLE,

    /** The exception is dropped and the system keeps running. */
    CONTINUE,
}

/**
 * Receives the exceptions of a system registered with one ([SystemManager.addSystem]), so code the engine does not
 * trust (project modules, scripts) runs as a plain system: no wrapper, so `getSystem<T>()` and `runsAfter`/
 * `runsBefore` see its real type. A system without a handler lets its exceptions propagate as before.
 * An exception the handler itself throws propagates.
 */
fun interface SystemErrorHandler {
    fun onError(system: System, stage: SystemStage, error: Throwable): SystemErrorAction
}
