package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.assets.serialization.writeAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.random.Random

/** A score kept for the service while it is unreachable. [at] is when it was made (epoch ms). */
@Serializable
data class PendingScore(val board: String, val score: Long, val details: List<Int> = emptyList(), val at: Long = 0)

/**
 * The player's anonymous online identity: the service's [installId] and [token] (null until the service answered
 * once), the display [name], a rename the service has not taken yet, and the scores waiting for it.
 */
@Serializable
data class OnlineIdentity(
    val installId: String? = null,
    val token: String? = null,
    val name: String? = null,
    val renamePending: Boolean = false,
    val pending: List<PendingScore> = emptyList(),
) {
    /**
     * Adds [score] to the queue. The service keeps only an install's best score per board, so only the best pending
     * score of each board is kept; past [MAX_PENDING] boards the oldest is dropped.
     */
    fun withPending(score: PendingScore, board: OnlineBoard): OnlineIdentity {
        val previous = pending.firstOrNull { it.board == score.board }
        if (previous != null && !board.better(score.score, previous.score)) return this
        val rest = pending.filter { it.board != score.board }
        return copy(pending = (rest + score).takeLast(MAX_PENDING))
    }

    fun withoutPending(score: PendingScore): OnlineIdentity = copy(pending = pending - score)

    companion object {
        const val MAX_PENDING = 50
    }
}

/**
 * [OnlineIdentity] in `online-identity.json` in [directory] (the game's folder for the OS user, not the project
 * nor a save slot); a null [directory] keeps it in memory only. An unreadable file starts a new identity.
 */
class OnlineIdentityStore(private val directory: File?, private val onError: (String) -> Unit = {}) {
    private val file get() = directory?.let { File(it, FILE_NAME) }

    fun load(): OnlineIdentity {
        val f = file?.takeIf { it.isFile } ?: return OnlineIdentity()
        return try {
            json.decodeFromString(OnlineIdentity.serializer(), f.readText())
        } catch (e: IOException) {
            onError("Online: could not read ${f.path} (${e.message}); starting a new online identity")
            OnlineIdentity()
        } catch (e: IllegalArgumentException) {
            onError("Online: ${f.path} is damaged (${e.message}); starting a new online identity")
            OnlineIdentity()
        }
    }

    fun save(identity: OnlineIdentity) {
        val f = file ?: return
        try {
            writeAtomically(f, json.encodeToString(OnlineIdentity.serializer(), identity).toByteArray(Charsets.UTF_8))
        } catch (e: IOException) {
            onError("Online: could not write ${f.path} (${e.message})")
        }
    }

    companion object {
        const val FILE_NAME = "online-identity.json"
        internal val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = false }
    }
}

/** Display names as the service accepts them: 3 to 16 letters, digits, spaces and `_ - .`, trimmed. */
object PlayerNames {
    const val MIN = 3
    const val MAX = 16
    private const val ALLOWED = " _-."
    private val SPACES = Regex("\\s+")

    /** The cleaned name, or null when the service would refuse it (its blocklist is checked there only). */
    fun clean(raw: String): String? {
        val name = raw.trim().replace(SPACES, " ")
        val ok = name.length in MIN..MAX && name.all { it.isLetterOrDigit() || it in ALLOWED }
        return name.takeIf { ok }
    }

    /** `Player-XXXX`, four characters of the join code alphabet. */
    fun random(random: Random = Random.Default): String =
        "Player-" + (1..4).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
}
