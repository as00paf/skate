package com.pafoid.skate.engine.net.online

/** What `skate online sync-boards` did: the boards sent, or the first failure. */
data class BoardSyncReport(val synced: List<String>, val failure: OnlineResult.Failed? = null) {
    val ok: Boolean get() = failure == null
}

/**
 * Sends a project's board declarations to the service with the admin token: creates the game when missing, then
 * upserts every board. Boards removed from the project stay on the service (their scores too).
 */
object OnlineBoardSync {
    suspend fun sync(client: OnlineServiceClient, adminToken: String, settings: OnlineSettings): BoardSyncReport {
        val game = OnlineRequest("PUT", "/admin${client.game}", bearer = adminToken)
        var failure = client.raw(game) as? OnlineResult.Failed
        val synced = ArrayList<String>()
        for (board in settings.leaderboards) {
            if (failure != null) break
            val body = BoardUpsertBody(board.order.wire, board.minScore, board.maxScore, board.display.wire)
            val path = "/admin${client.game}/boards/${pathSegment(board.id)}"
            failure = client.raw(OnlineRequest("PUT", path, encode(BoardUpsertBody.serializer(), body), adminToken))
                as? OnlineResult.Failed
            if (failure == null) synced += board.id
        }
        return BoardSyncReport(synced, failure)
    }
}
