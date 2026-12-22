package com.pafoid.skate.android.host

interface EglBackend {
    val hasContext: Boolean

    fun createContext()

    fun createWindowSurface(window: Any): Boolean

    fun destroyWindowSurface()

    fun makeCurrent(): EglResult

    fun swap(): EglResult

    fun destroyContext()
}

enum class EglResult {
    OK,

    CONTEXT_LOST,

    SURFACE_LOST,
}
