package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.LanAddresses
import com.pafoid.skate.engine.net.session.JoinCodeService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Join codes over the Skate online service, for sessions without Steam lobbies: `ctx.net.host` with
 * `visibility = "code"` publishes a code there and `ctx.net.join(code)` looks it up.
 */
object OnlineJoinCodes {
    /**
     * One scope for every run: a session's last request (taking its code off the service on leave) runs after the
     * session ended, so the scope is never cancelled. Its threads are the IO pool's daemons.
     */
    private val sharedScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    }

    /**
     * The join code service of [settings], or null when they configure no service (players then join by address,
     * or through Steam lobbies). Hosting authenticates with [tokens], the install token of the run's online identity
     * ([Online.installToken]); looking a code up needs none.
     */
    fun create(
        settings: OnlineSettings = OnlineConfig.settings,
        tokens: InstallTokens = RunTokens,
        http: (String) -> OnlineHttp = { url -> HttpOnlineHttp(url) },
        scope: CoroutineScope = sharedScope,
        lanAddresses: () -> List<String> = LanAddresses::local,
    ): JoinCodeService? {
        if (!settings.usesService) return null
        val resolver = ServiceJoinCodeResolver(http(settings.serviceUrl), settings.gameId, tokens)
        return JoinCodeService(resolver, scope, lanAddresses)
    }
}

private object RunTokens : InstallTokens {
    override suspend fun token(): String? = Online.installToken()

    override suspend fun renew(refused: String): String? = Online.renewToken(refused)
}
