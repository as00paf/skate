package com.pafoid.skate.engine.render.rhi

import kotlinx.serialization.Serializable

/**
 * Chosen per project; the editor always uses OpenGL. An export carries it in the packed project, in
 * `game.settings.json` (which a player can edit, e.g. to fall back to OpenGL), and in `manifest.json` (metadata only,
 * nothing reads it at startup).
 */
@Serializable
enum class GraphicsBackend(val experimental: Boolean) {
    OPENGL(experimental = false),
    VULKAN(experimental = true);

    val labelKey: String get() = "lbl.graphics_backend.${name.lowercase()}"

    companion object {
        val DEFAULT = OPENGL

        /** Overrides everything else (testing, support). */
        const val SYSTEM_PROPERTY = "skate.graphicsBackend"

        /** Case-insensitive; null when blank or unknown. */
        fun parse(value: String?): GraphicsBackend? = value?.trim()?.let { v -> entries.firstOrNull { it.name.equals(v, ignoreCase = true) } }

        /** The [SYSTEM_PROPERTY], then the player's `game.settings.json`, then the project's choice. */
        fun resolve(
            project: GraphicsBackend,
            settings: GraphicsBackend?,
            property: String? = System.getProperty(SYSTEM_PROPERTY),
        ): GraphicsBackend = parse(property) ?: settings ?: project
    }
}
