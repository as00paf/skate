package com.pafoid.skate.engine.render.rhi.vulkan

/** Backend switch of the GPU tests (`--rhi vulkan|gl`); exported games pick theirs from the project settings. */
object RhiBackend {
    const val OPENGL = "opengl"
    const val VULKAN = "vulkan"

    fun selected(property: String? = System.getProperty("skate.rhi"), env: String? = System.getenv("SKATE_RHI")): String =
        (property ?: env)?.trim()?.lowercase()?.takeIf { it == VULKAN } ?: OPENGL
}
