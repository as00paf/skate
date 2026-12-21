package com.pafoid.skate.online.store

import java.net.URI
import java.net.URLDecoder

/** JDBC settings from Render's `DATABASE_URL` (`postgresql://user:password@host[:port]/db`). */
data class JdbcSettings(val url: String, val user: String?, val password: String?) {
    /** Never prints the password: this goes to the log at startup. */
    override fun toString() = "JdbcSettings(url=$url, user=$user)"

    companion object {
        private const val DEFAULT_PORT = 5432

        /** Accepts `postgres://`, `postgresql://` and ready `jdbc:postgresql://` URLs. */
        fun parse(databaseUrl: String): JdbcSettings {
            val text = databaseUrl.trim()
            if (text.startsWith("jdbc:")) return JdbcSettings(text, null, null)
            val uri = URI(text)
            require(uri.scheme == "postgres" || uri.scheme == "postgresql") { "DATABASE_URL is not a postgres URL" }
            val host = requireNotNull(uri.host) { "DATABASE_URL has no host" }
            val port = if (uri.port > 0) uri.port else DEFAULT_PORT
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            val (user, password) = uri.rawUserInfo?.split(':', limit = 2).orEmpty()
                .map { URLDecoder.decode(it, Charsets.UTF_8) }.let { it.getOrNull(0) to it.getOrNull(1) }
            return JdbcSettings("jdbc:postgresql://$host:$port${uri.rawPath}$query", user, password)
        }
    }
}
