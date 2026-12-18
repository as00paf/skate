package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.assets.serialization.writeAtomically
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException

@Serializable
data class LocalScore(val name: String, val score: Long, val details: List<Int> = emptyList(), val at: Long = 0)

@Serializable
internal data class LocalBoardsFile(val boards: Map<String, List<LocalScore>> = emptyMap())

/**
 * The offline fallback: this device's scores per board, best [MAX_ENTRIES] kept, in `online-local-boards.json`
 * in [directory] (null: memory only). Every entry is the player's own.
 */
class LocalLeaderboards(private val directory: File?, private val onError: (String) -> Unit = {}) {
    private val file get() = directory?.let { File(it, FILE_NAME) }
    private val boards: MutableMap<String, List<LocalScore>> = load().toMutableMap()

    /** Adds [score] and saves; returns its 1-based rank, 0 when it did not make the kept entries. */
    @Synchronized
    fun add(board: OnlineBoard, score: LocalScore): Int {
        val sorted = (entries(board.id) + score).sortedWith(comparator(board)).take(MAX_ENTRIES)
        boards[board.id] = sorted
        save()
        return sorted.indexOfFirst { it === score } + 1
    }

    @Synchronized
    fun best(board: OnlineBoard): LocalScore? = entries(board.id).firstOrNull()

    @Synchronized
    fun top(board: OnlineBoard, count: Int): List<BoardEntry> = page(board, 0, count)

    /** [range] entries each side of the most recent score. */
    @Synchronized
    fun around(board: OnlineBoard, range: Int): List<BoardEntry> {
        val all = entries(board.id)
        val latest = all.withIndex().maxByOrNull { it.value.at }?.index ?: return emptyList()
        val from = maxOf(0, latest - range)
        return page(board, from, latest + range + 1 - from)
    }

    private fun page(board: OnlineBoard, from: Int, count: Int): List<BoardEntry> =
        entries(board.id).withIndex().drop(from).take(maxOf(0, count))
            .map { (i, s) -> BoardEntry(i + 1, s.name, s.score, s.details, isMe = true) }

    private fun entries(board: String): List<LocalScore> = boards[board].orEmpty()

    private fun comparator(board: OnlineBoard): Comparator<LocalScore> {
        val byScore = compareBy<LocalScore> { it.score }
        val ordered = if (board.order == BoardOrder.ASCENDING) byScore else byScore.reversed()
        return ordered.thenBy { it.at }
    }

    private fun load(): Map<String, List<LocalScore>> {
        val f = file?.takeIf { it.isFile } ?: return emptyMap()
        return try {
            OnlineIdentityStore.json.decodeFromString(LocalBoardsFile.serializer(), f.readText()).boards
        } catch (e: IOException) {
            onError("Online: could not read ${f.path} (${e.message}); local leaderboards start empty")
            emptyMap()
        } catch (e: IllegalArgumentException) {
            onError("Online: ${f.path} is damaged (${e.message}); local leaderboards start empty")
            emptyMap()
        }
    }

    private fun save() {
        val f = file ?: return
        try {
            val file = LocalBoardsFile(boards.toMap())
            val text = OnlineIdentityStore.json.encodeToString(LocalBoardsFile.serializer(), file)
            writeAtomically(f, text.toByteArray(Charsets.UTF_8))
        } catch (e: IOException) {
            onError("Online: could not write ${f.path} (${e.message})")
        }
    }

    companion object {
        const val FILE_NAME = "online-local-boards.json"
        const val MAX_ENTRIES = 100
    }
}
