package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.net.session.NetGameInfo
import com.pafoid.skate.engine.net.session.NetGames
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptNetJoinOptionsTest {
    private val games = mockk<NetGames>(relaxed = true) {
        every { find(any(), any()) } answers {
            secondArg<(List<NetGameInfo>) -> Unit>()(listOf(NetGameInfo(LISTED, "Host", 1, 4, emptyMap())))
        }
        every { joinLobby(any(), any()) } returns true
    }
    private val session = mockk<NetSession>(relaxed = true) {
        every { games } returns this@ScriptNetJoinOptionsTest.games
        every { join(any(), any()) } returns true
        every { joinAddress(any(), any()) } returns true
        every { failureCause } returnsMany listOf(null, "hostUnreachable")
    }

    private fun run(host: ScriptHost, path: String, source: String) {
        val logger = LoggerService()
        val scene = Scene("Joins").apply {
            addChild(GameObject("Brain").addComponent(Transform()).addComponent(ScriptComponent(path)))
        }
        val scripts = SceneScripts(
            scene,
            readBytes = { if (it == path) source.toByteArray() else null },
            logger = logger,
            hosts = ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(net = { session }),
        )
        try {
            scene.start()
            repeat(2) { scripts.update(DT) }
            assertEquals(emptyList(), scripts.errors)
        } finally {
            scripts.close()
        }
        val said = logger.logs.map { it.message.substringAfter("] ") }
        assertTrue(said.containsAll(listOf("no cause", "cause hostUnreachable")), said.toString())
        verify(exactly = 1) {
            session.join("K7Q2XD", NAMED)
            session.join("ABC234", emptyMap())
            session.joinAddress("192.168.1.20", NAMED)
            session.joinAddress("192.168.1.21", emptyMap())
            games.joinLobby(LISTED, NAMED)
            games.joinLobby(LISTED, emptyMap())
            games.joinLobby(INVITED, NAMED)
            games.joinLobby(INVITED, emptyMap())
        }
    }

    @Test
    fun Kotlin_EveryJoinPassesItsOptions_AndTheFailureCauseIsRead() = run(KotlinJoins, "joins.fake", "")

    @Test
    fun Lua_EveryJoinPassesItsOptions_AndTheFailureCauseIsRead() = run(LuaScriptHost(), "joins.lua", LUA)

    @Test
    fun TypeScript_EveryJoinPassesItsOptions_AndTheFailureCauseIsRead() =
        TypeScriptHost().let { host ->
            try {
                run(host, "joins.ts", TS)
            } finally {
                host.close()
            }
        }

    private object KotlinJoins : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate(): Script = JoinScript()
        })
    }

    private class JoinScript : Script {
        override fun onCreate(ctx: ScriptContext) {
            val n = ctx.net
            val named = mapOf("name" to "Ada")
            ctx.log.info(if (n.failureCause == null) "no cause" else "unexpected cause")
            ctx.log.info("cause ${n.failureCause}")
            n.join("K7Q2XD", named)
            n.join("ABC234")
            n.joinAddress("192.168.1.20", named)
            n.joinAddress("192.168.1.21")
            n.findGames { games ->
                n.joinGame(games.first(), named)
                n.joinGame(games.first())
            }
            n.joinLobby("$INVITED", named)
            n.joinLobby("$INVITED")
        }
    }

    private companion object {
        const val DT = 0.016f
        const val LISTED = 109775241058543777L
        const val INVITED = 109775241058543779L
        val NAMED = mapOf<String, Any?>("name" to "Ada")

        val LUA = """
            function onCreate(ctx)
              local n = ctx.net
              ctx.log.info(n.failureCause == nil and "no cause" or "unexpected cause")
              ctx.log.info("cause " .. tostring(n.failureCause))
              n.join("K7Q2XD", { name = "Ada" })
              n.join("ABC234")
              n.joinAddress("192.168.1.20", { name = "Ada" })
              n.joinAddress("192.168.1.21")
              n.findGames(function(games)
                n.joinGame(games[1], { name = "Ada" })
                n.joinGame(games[1])
              end)
              n.joinLobby("$INVITED", { name = "Ada" })
              n.joinLobby("$INVITED")
            end
        """.trimIndent()

        val TS = """
            export function onCreate(ctx: any) {
              const n = ctx.net;
              ctx.log.info(n.failureCause === null ? "no cause" : "unexpected cause");
              ctx.log.info("cause " + n.failureCause);
              n.join("K7Q2XD", { name: "Ada" });
              n.join("ABC234");
              n.joinAddress("192.168.1.20", { name: "Ada" });
              n.joinAddress("192.168.1.21");
              n.findGames((games: any[]) => {
                n.joinGame(games[0], { name: "Ada" });
                n.joinGame(games[0]);
              });
              n.joinLobby("$INVITED", { name: "Ada" });
              n.joinLobby("$INVITED");
            }
        """.trimIndent()
    }
}
