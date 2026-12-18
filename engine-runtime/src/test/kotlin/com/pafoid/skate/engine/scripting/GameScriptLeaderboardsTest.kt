package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.net.online.BoardEntry
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.LeaderboardPage
import com.pafoid.skate.engine.net.online.LeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.NoScriptLeaderboards
import com.pafoid.skate.engine.scripting.runtime.GameScriptLeaderboards
import kotlin.test.Test
import kotlin.test.assertEquals

class GameScriptLeaderboardsTest {
    /** Answers at once; [broken] throws on every call. */
    private class Engine(private val broken: Boolean = false) : GameLeaderboards {
        var entries = emptyList<BoardEntry>()
        override val isOnline get() = if (broken) error("down") else false
        override val name get() = if (broken) error("down") else "Me"
        override fun setName(name: String, onDone: (Boolean) -> Unit) = if (broken) error("down") else onDone(true)
        override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) =
            if (broken) error("down") else onDone(LeaderboardSubmit(true, false, 1, true))

        override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) =
            if (broken) error("down") else onResult(LeaderboardPage(false, entries))

        override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) =
            top(board, range, onResult)
        override fun pump() = Unit
    }

    @Test
    fun Scores_OutsideIntRange_AreClampedForScripts() {
        val engine = Engine().apply {
            entries = listOf(
                BoardEntry(1, "Big", 5_000_000_000L, emptyList(), false),
                BoardEntry(2, "Low", -5_000_000_000L, listOf(1), true),
            )
        }
        val lb = GameScriptLeaderboards({ engine }, { it() }, {})
        var scores = emptyList<Int>()

        lb.top("run", 10) { page -> scores = page.entries.map { it.score } }

        assertEquals(listOf(Int.MAX_VALUE, Int.MIN_VALUE), scores)
    }

    @Test
    fun EngineThatThrows_AnswersRefusedOrEmpty_AndWarns() {
        val warnings = mutableListOf<String>()
        val lb = GameScriptLeaderboards({ Engine(broken = true) }, { it() }, { warnings += it })
        val answers = mutableListOf<String>()

        answers += "${lb.isOnline} '${lb.name}'"
        lb.submit("run", 1) { answers += "submit ${it.ok}" }
        lb.top("run") { answers += "top ${it.entries.size}" }
        lb.aroundMe("run") { answers += "around ${it.online}" }
        lb.setName("Zed") { answers += "named $it" }

        assertEquals(listOf("false ''", "submit false", "top 0", "around false", "named false"), answers)
        assertEquals(6, warnings.size)
    }

    @Test
    fun NoLeaderboards_AnswersRefusedAndEmpty() {
        val answers = mutableListOf<String>()
        NoScriptLeaderboards.submit("run", 1) { answers += "submit ${it.ok}" }
        NoScriptLeaderboards.top("run") { answers += "top ${it.entries.size}" }
        NoScriptLeaderboards.setName("Zed") { answers += "named $it" }
        assertEquals(listOf("submit false", "top 0", "named false"), answers)
    }
}
