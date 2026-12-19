package com.pafoid.skate.engine.launcher

import java.io.File
import java.util.Properties

/**
 * What a dedicated server was asked to do: `server.properties` beside the game, then the command line over it.
 * A null value keeps the project's own (its Network port and player limit, its default scene).
 */
data class ServerSettings(
    val port: Int? = null,
    val maxPlayers: Int? = null,
    val visibility: String = "public",
    val scene: String? = null,
    val name: String? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    /** The options of `NetSession.host`. */
    fun hostOptions(): Map<String, Any?> = buildMap {
        put("visibility", visibility)
        maxPlayers?.let { put("maxPlayers", it) }
        name?.let { put("name", it) }
        if (tags.isNotEmpty()) put("tags", tags)
    }

    companion object {
        const val FILE_NAME = "server.properties"
        const val CONFIG_FLAG = "--config"
        private val VISIBILITIES = setOf("public", "friends", "code")
        private val VALUE_FLAGS = setOf("--port", "--max-players", "--scene", "--name", "--visibility", CONFIG_FLAG)
        private val PORTS = 1..65_535

        /** [properties] are `port`, `maxPlayers`, `visibility`, `scene`, `name` and `tags` (`key=value,key=value`). */
        fun fromProperties(properties: Properties): ServerSettings {
            fun text(key: String) = properties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
            return ServerSettings(
                port = text("port")?.let { number("port", it, PORTS) },
                maxPlayers = text("maxPlayers")?.let { number("maxPlayers", it, 1..Int.MAX_VALUE) },
                visibility = text("visibility")?.let(::visibility) ?: "public",
                scene = text("scene"),
                name = text("name"),
                tags = parseTags(text("tags")),
            )
        }

        /** The `--config` file of [args], else `server.properties` in [dir]. */
        fun fileFor(args: List<String>, dir: File): File =
            args.indexOf(CONFIG_FLAG).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let(::File)
                ?: File(dir, FILE_NAME)

        fun read(file: File): ServerSettings {
            if (!file.isFile) return ServerSettings()
            val properties = Properties()
            file.reader(Charsets.UTF_8).use(properties::load)
            return fromProperties(properties)
        }

        /**
         * Flags: `--port N`, `--max-players N`, `--scene NAME`, `--name TEXT`, `--visibility V`, `--code`;
         * `--config FILE` names the properties file.
         */
        fun withArgs(base: ServerSettings, args: List<String>): ServerSettings {
            var result = base
            var index = 0
            while (index < args.size) {
                val flag = args[index]
                result = result.applied(flag, args.getOrNull(index + 1))
                index += if (flag in VALUE_FLAGS) 2 else 1
            }
            return result
        }

        private fun ServerSettings.applied(flag: String, next: String?): ServerSettings {
            val value by lazy { requireNotNull(next) { "$flag needs a value" } }
            return when (flag) {
                "--code" -> copy(visibility = "code")
                "--port" -> copy(port = number("port", value, PORTS))
                "--max-players" -> copy(maxPlayers = number("maxPlayers", value, 1..Int.MAX_VALUE))
                "--scene" -> copy(scene = value)
                "--name" -> copy(name = value)
                "--visibility" -> copy(visibility = visibility(value))
                else -> this
            }
        }

        private fun number(key: String, text: String, range: IntRange): Int =
            text.toIntOrNull()?.takeIf { it in range }
                ?: throw IllegalArgumentException("$key must be a number in $range, got '$text'")

        private fun visibility(text: String): String = text.lowercase().also {
            require(it in VISIBILITIES) { "visibility must be one of $VISIBILITIES, got '$text'" }
        }

        private fun parseTags(text: String?): Map<String, String> = text.orEmpty().split(',').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2).map(String::trim)
            if (parts.size == 2 && parts[0].isNotEmpty()) parts[0] to parts[1] else null
        }.toMap()
    }
}
