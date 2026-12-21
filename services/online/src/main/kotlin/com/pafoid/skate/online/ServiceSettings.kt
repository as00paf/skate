package com.pafoid.skate.online

import com.pafoid.skate.online.limits.ClientIpPolicy

/**
 * The service's settings, all from environment variables (docs/online-service.md). Secrets (`DATABASE_URL`,
 * `ADMIN_TOKEN`) are set in the Render dashboard, never in the repository.
 */
data class ServiceSettings(
    val port: Int,
    val databaseUrl: String?,
    val adminToken: String?,
    val clientIp: ClientIpPolicy,
) {
    companion object {
        private const val DEFAULT_PORT = 8080

        fun fromEnv(env: Map<String, String>) = ServiceSettings(
            port = env["PORT"]?.toIntOrNull() ?: DEFAULT_PORT,
            databaseUrl = env["DATABASE_URL"]?.takeIf { it.isNotBlank() },
            adminToken = env["ADMIN_TOKEN"]?.takeIf { it.isNotBlank() },
            clientIp = ClientIpPolicy(
                header = env["CLIENT_IP_HEADER"]?.takeIf { it.isNotBlank() } ?: "X-Forwarded-For",
                trustedHops = env["TRUSTED_PROXY_HOPS"]?.toIntOrNull() ?: 1,
            ),
        )
    }
}
