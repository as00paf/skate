package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetTransports
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ReplicatedFields
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptNetEntities
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `ctx.net` in Kotlin, Lua and TypeScript: a host and a client, each a scene run by the `scene.run` harness
 * ([SceneScripts]) over one in-memory network, stepped in lockstep. The host's script hosts, the client's joins by
 * address; they exchange messages, player data and shared state, the host reads the client's input, spawns objects
 * for both and the replicated fields of a `NetRacer` component travel both ways (host to client on a server-authority
 * gate, owner to host on the client's owner-authority car).
 */
class ScriptNetTest {
    private val net = InMemoryNetwork()
    private val config = NetConfig(netActions = listOf(STEER, BOOST))
    private val peers = ArrayList<Peer>()

    @BeforeEach
    fun registerRacer() {
        ScriptDataTypes.register(RACER, mapOf("lap" to 0))
        ReplicatedFields.register(RACER, listOf("lap"), listOf("lap"))
    }

    @AfterEach
    fun cleanUp() {
        peers.forEach { it.scripts.close() }
        ScriptDataTypes.unregister(RACER)
        ReplicatedFields.unregister(RACER)
    }

    /** One game: its scene, its session and its scripts; [actions] is the local player's input. */
    private inner class Peer(name: String, host: ScriptHost, path: String, source: String) {
        val logger = LoggerService()
        val actions = FakeActions()
        val scene = Scene(name).apply {
            addChild(GameObject("Brain").addComponent(Transform()).addComponent(ScriptComponent(path)))
        }
        val session = NetSession(
            NoOpPlatformServices(name),
            NetWorld(
                loadScene = { _, opened -> opened(true); true },
                entities = ScriptNetEntities(Prefabs, { scene }),
                input = { actions },
            ),
            config = { config },
            transports = NetTransports(direct = { net.createTransport() }),
        )
        val scripts = SceneScripts(
            scene,
            readBytes = { if (it == path) source.toByteArray() else null },
            logger = logger,
            hosts = ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(net = { session }),
        )

        init {
            scene.start()
            peers += this
        }

        fun said() = logger.logs.map { it.message.substringAfter("] ") }
    }

    /** `gate` spawns a server-authority object, `car` an owner-authority one; both carry a `NetRacer`. */
    private object Prefabs : ScriptSpawner {
        override fun prefab(reference: String): GameObject? {
            val authority = when (reference) {
                "gate" -> NetAuthority.SERVER
                "car" -> NetAuthority.OWNER
                else -> return null
            }
            return GameObject(reference)
                .addComponent(Transform())
                .addComponent(NetworkIdentity(prefabId = reference, authority = authority))
                .addComponent(ScriptDataComponent.create(RACER).orFail())
        }
    }

    private fun step(n: Int) = repeat(n) {
        net.nowMs += STEP_MS
        peers.forEach {
            it.session.fixedStep(net.nowMs)
            it.session.frame(STEP_MS / 1000f)
            it.scripts.update(STEP_MS / 1000f)
        }
    }

    /** Runs the scenario: the client holds boost and steers left once connected. */
    private fun play(
        host: ScriptHost,
        hostScript: Pair<String, String>,
        clientScript: Pair<String, String>,
    ): Pair<Peer, Peer> {
        val hosting = Peer("host", host, hostScript.first, hostScript.second)
        step(2)
        val client = Peer("client", host, clientScript.first, clientScript.second)
        client.actions.values[STEER] = -1f
        client.actions.held += BOOST
        step(STEPS)
        assertEquals(emptyList(), hosting.scripts.errors + client.scripts.errors)
        return hosting to client
    }

    private fun assertScenario(hosting: Peer, client: Peer, boost: String) {
        val hostSaid = hosting.said()
        val clientSaid = client.said()
        val hostWant = listOf(
            "start offline true", "hosted hosting true", "joined 1", "owners 0 1 false", "hello 1 hi", "team 1 red",
            boost, "car lap 7",
        )
        val clientWant =
            listOf("join true", "connected 1 2", "phase countdown", "grid 3,1", "welcome 0 1 b", "gate lap 3")
        assertTrue(hostSaid.containsAll(hostWant), "host said $hostSaid")
        assertTrue(clientSaid.containsAll(clientWant), "client said $clientSaid")
        assertEquals(listOf("Hostess", "Ada"), hosting.session.players.all.map { it.name }, "the join's name option")
        assertEquals("countdown", client.session.shared["phase"], "the client's own write was refused")
        assertTrue(client.session.shared.keys.any { it.startsWith("skate.fields/") }, "fields ride the shared state")
    }

    @Test
    fun Kotlin_HostsJoinsSharesStateAndReadsPlayerInput() {
        val (hosting, client) = play(FakeHost(), "host.fake" to "", "client.fake" to "")
        assertScenario(hosting, client, "boost -1.0")
    }

    @Test
    fun AFieldUpload_FromAPlayerWhoDoesNotOwnTheEntity_IsRefused() {
        val (hosting, client) = play(FakeHost(), "host.fake" to "", "client.fake" to "")
        val gate = client.scene.getAllChildren().single { it.name == "gate" }
        val netId = gate.requireComponent<NetworkIdentity>().netId
        val forged = mapOf("n" to netId, "t" to ScriptDataTypes.typeIdOf(RACER), "v" to mapOf("lap" to 50.0))
        assertTrue(client.session.messages.send("skate.fields", forged))
        step(10)
        val hostGate = hosting.scene.getAllChildren().single { it.name == "gate" }
        assertEquals(
            3.0, hostGate.requireComponent<ScriptDataComponent>().values["lap"], "the host keeps its own value",
        )
        assertEquals(3.0, gate.requireComponent<ScriptDataComponent>().values["lap"])
        assertTrue(hosting.logger.logs.any { "not its owner" in it.message }, hosting.said().toString())
    }

    @Test
    fun Lua_HostsJoinsSharesStateAndReadsPlayerInput() {
        val (hosting, client) = play(LuaScriptHost(), "host.lua" to HOST_LUA, "client.lua" to CLIENT_LUA)
        assertScenario(hosting, client, "boost -1")
    }

    @Test
    fun TypeScript_HostsJoinsSharesStateAndReadsPlayerInput() {
        val ts = TypeScriptHost()
        try {
            val (hosting, client) = play(ts, "host.ts" to HOST_TS, "client.ts" to CLIENT_TS)
            assertScenario(hosting, client, "boost -1")
        } finally {
            ts.close()
        }
    }

    @Test
    fun EngineNames_AreRefused_AndOfflineTheGameIsItsOwnHost() {
        val source = """
            function onCreate(ctx)
              ctx.log.info(ctx.net.status .. " " .. tostring(ctx.net.isHost) .. " " .. #ctx.net.players .. " " .. tostring(ctx.net.send("skate.fields", 1)))
              ctx.net.shared["skate.fields/1/NetRacer"] = { lap = 99 }
              ctx.log.info(tostring(ctx.net.shared["skate.fields/1/NetRacer"]))
            end
        """.trimIndent()
        val peer = Peer("solo", LuaScriptHost(), "solo.lua", source)
        step(1)
        assertEquals(emptyList(), peer.scripts.errors)
        assertTrue(peer.said().containsAll(listOf("offline true 1 false", "nil")), peer.said().toString())
        assertTrue(peer.said().any { "belong to the engine" in it }, peer.said().toString())
    }

    /** The scenario in Kotlin, through the same API Kotlin scripts compile against. */
    private class FakeHost : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate(): Script = if (source.path == "host.fake") HostScript() else ClientScript()
        })
    }

    private class HostScript : Script {
        var car: ScriptEntity? = null
        var boosted = false
        var lapSeen = false
        var teamSeen = false

        override fun onCreate(ctx: ScriptContext) {
            val n = ctx.net
            ctx.events.on("net.hosted") { ctx.log.info("hosted ${n.status} ${n.isHost}") }
            ctx.events.on("net.playerJoined") { p ->
                val id = ((p as Map<*, *>)["id"] as Number).toInt()
                ctx.log.info("joined $id")
                n.shared["phase"] = "countdown"
                n.shared["grid"] = listOf(3, 1)
                val gate = n.spawn("gate", 0, Vector3f(0f, 0f, 5f)).orFail()
                gate.data(RACER).orFail()["lap"] = 3
                car = n.spawn("car", id)
                ctx.log.info("owners ${n.owner(gate)} ${n.owner(car.orFail())} ${n.isMine(car.orFail())}")
            }
            ctx.events.on("net.playerChanged") { p ->
                val id = ((p as Map<*, *>)["id"] as Number).toInt()
                val team = n.player(id)?.data?.get("team")
                if (team != null && !teamSeen) {
                    teamSeen = true
                    ctx.log.info("team $id $team")
                }
            }
            n.on("hello") { from, payload ->
                ctx.log.info("hello $from ${(payload as Map<*, *>)["text"]}")
                n.send("welcome", mapOf("slot" to from, "names" to listOf("a", "b")), from)
            }
            ctx.log.info("start ${n.status} ${n.host(mapOf("maxPlayers" to 4, "name" to "Hostess"))}")
        }

        override fun onUpdate(ctx: ScriptContext, dt: Float) {
            val input = ctx.net.input(1)
            if (input != null && input.isActionDown(BOOST) && !boosted) {
                boosted = true
                ctx.log.info("boost ${input.action(STEER)}")
            }
            if (car?.data(RACER)?.get("lap") == 7.0 && !lapSeen) {
                lapSeen = true
                ctx.log.info("car lap 7")
            }
        }
    }

    private class ClientScript : Script {
        var gateSeen = false

        override fun onCreate(ctx: ScriptContext) {
            val n = ctx.net
            ctx.events.on("net.connected") {
                ctx.log.info("connected ${n.localPlayer.id} ${n.players.size}")
                n.setPlayerData("team", "red")
                n.send("hello", mapOf("text" to "hi"))
                n.shared["phase"] = "cheat"
            }
            ctx.events.on("net.shared") { p ->
                when ((p as Map<*, *>)["key"]) {
                    "phase" -> ctx.log.info("phase ${n.shared["phase"]}")
                    "grid" -> ctx.log.info("grid ${(n.shared["grid"] as List<*>).joinToString(",")}")
                }
            }
            n.on("welcome") { from, p ->
                val m = p as Map<*, *>
                ctx.log.info("welcome $from ${m["slot"]} ${(m["names"] as List<*>)[1]}")
            }
            ctx.log.info("join ${n.joinAddress("192.168.1.20", mapOf("name" to "Ada"))}")
        }

        override fun onUpdate(ctx: ScriptContext, dt: Float) {
            ctx.scene.findAll("car").filter { ctx.net.isMine(it) }.forEach { it.data(RACER).orFail()["lap"] = 7 }
            if (!gateSeen && ctx.scene.findAll("gate").any { it.data(RACER)?.get("lap") == 3.0 }) {
                gateSeen = true
                ctx.log.info("gate lap 3")
            }
        }
    }

    private class FakeActions : InputReader {
        val values = HashMap<String, Float>()
        val held = HashSet<String>()

        override fun actionValue(name: String) = values[name] ?: if (name in held) 1f else 0f
        override fun isActionDown(name: String) = name in held
        override fun wasActionPressed(name: String) = false
        override fun isContextActive(context: InputContext) = true
        override fun isKeyDown(key: Int) = false
        override fun wasKeyPressed(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = false
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    private companion object {
        const val STEER = "race.steer"
        const val BOOST = "race.boost"
        const val RACER = "NetRacer"
        const val STEP_MS = 16L
        const val STEPS = 240

        val HOST_LUA = """
            function onCreate(ctx)
              ctx.events.on("net.hosted", function() ctx.log.info("hosted " .. ctx.net.status .. " " .. tostring(ctx.net.isHost)) end)
              ctx.events.on("net.playerJoined", function(p)
                ctx.log.info("joined " .. p.id)
                ctx.net.shared.phase = "countdown"
                ctx.net.shared.grid = { 3, 1 }
                local gate = ctx.net.spawn("gate", 0, { x = 0, y = 0, z = 5 })
                gate.data("$RACER").lap = 3
                car = ctx.net.spawn("car", p.id)
                ctx.log.info("owners " .. ctx.net.owner(gate) .. " " .. ctx.net.owner(car) .. " " .. tostring(ctx.net.isMine(car)))
              end)
              ctx.events.on("net.playerChanged", function(p)
                local team = ctx.net.player(p.id).data.team
                if team and not teamSeen then teamSeen = true; ctx.log.info("team " .. p.id .. " " .. team) end
              end)
              ctx.net.on("hello", function(from, payload)
                ctx.log.info("hello " .. from .. " " .. payload.text)
                ctx.net.send("welcome", { slot = from, names = { "a", "b" } }, from)
              end)
              ctx.log.info("start " .. ctx.net.status .. " " .. tostring(ctx.net.host({ maxPlayers = 4, name = "Hostess" })))
            end
            function onUpdate(ctx, dt)
              local input = ctx.net.input(1)
              if input and input.isActionDown("$BOOST") and not boosted then
                boosted = true
                ctx.log.info("boost " .. input.action("$STEER"))
              end
              if car and car.data("$RACER").lap == 7 and not lapSeen then lapSeen = true; ctx.log.info("car lap 7") end
            end
        """.trimIndent()

        val CLIENT_LUA = """
            function onCreate(ctx)
              ctx.events.on("net.connected", function()
                ctx.log.info("connected " .. ctx.net.localPlayer.id .. " " .. #ctx.net.players)
                ctx.net.setPlayerData("team", "red")
                ctx.net.send("hello", { text = "hi" })
                ctx.net.shared.phase = "cheat"
              end)
              ctx.events.on("net.shared", function(p)
                if p.key == "phase" then ctx.log.info("phase " .. ctx.net.shared.phase) end
                if p.key == "grid" then ctx.log.info("grid " .. table.concat(ctx.net.shared.grid, ",")) end
              end)
              ctx.net.on("welcome", function(from, p) ctx.log.info("welcome " .. from .. " " .. p.slot .. " " .. p.names[2]) end)
              ctx.log.info("join " .. tostring(ctx.net.joinAddress("192.168.1.20", { name = "Ada" })))
            end
            function onUpdate(ctx, dt)
              for _, e in ipairs(ctx.scene.findAll("car")) do
                if ctx.net.isMine(e) then e.data("$RACER").lap = 7 end
              end
              for _, e in ipairs(ctx.scene.findAll("gate")) do
                if e.data("$RACER").lap == 3 and not gateSeen then gateSeen = true; ctx.log.info("gate lap 3") end
              end
            end
        """.trimIndent()

        val HOST_TS = """
            let car: any = null;
            let boosted = false, lapSeen = false, teamSeen = false;
            export function onCreate(ctx: any) {
              const n = ctx.net;
              ctx.events.on("net.hosted", () => ctx.log.info("hosted " + n.status + " " + n.isHost));
              ctx.events.on("net.playerJoined", (p: any) => {
                const id = p.id;
                ctx.log.info("joined " + id);
                n.shared.phase = "countdown";
                n.shared.grid = [3, 1];
                const gate = n.spawn("gate", 0, { x: 0, y: 0, z: 5 });
                gate.data("$RACER").lap = 3;
                car = n.spawn("car", id);
                ctx.log.info("owners " + n.owner(gate) + " " + n.owner(car) + " " + n.isMine(car));
              });
              ctx.events.on("net.playerChanged", (p: any) => {
                const id = p.id;
                const team = n.player(id).data.team;
                if (team && !teamSeen) { teamSeen = true; ctx.log.info("team " + id + " " + team); }
              });
              n.on("hello", (from: number, payload: any) => {
                ctx.log.info("hello " + from + " " + payload.text);
                n.send("welcome", { slot: from, names: ["a", "b"] }, from);
              });
              ctx.log.info("start " + n.status + " " + n.host({ maxPlayers: 4, name: "Hostess" }));
            }
            export function onUpdate(ctx: any, dt: number) {
              const input = ctx.net.input(1);
              if (input && input.isActionDown("$BOOST") && !boosted) {
                boosted = true;
                ctx.log.info("boost " + input.action("$STEER"));
              }
              if (car && car.data("$RACER").lap === 7 && !lapSeen) { lapSeen = true; ctx.log.info("car lap 7"); }
            }
        """.trimIndent()

        val CLIENT_TS = """
            let gateSeen = false;
            export function onCreate(ctx: any) {
              const n = ctx.net;
              ctx.events.on("net.connected", () => {
                ctx.log.info("connected " + n.localPlayer.id + " " + n.players.length);
                n.setPlayerData("team", "red");
                n.send("hello", { text: "hi" });
                n.shared.phase = "cheat";
              });
              ctx.events.on("net.shared", (p: any) => {
                const key = p.key;
                if (key === "phase") ctx.log.info("phase " + n.shared.phase);
                if (key === "grid") ctx.log.info("grid " + n.shared.grid.join(","));
              });
              n.on("welcome", (from: number, p: any) => ctx.log.info("welcome " + from + " " + p.slot + " " + p.names[1]));
              ctx.log.info("join " + n.joinAddress("192.168.1.20", { name: "Ada" }));
            }
            export function onUpdate(ctx: any, dt: number) {
              for (const e of ctx.scene.findAll("car")) if (ctx.net.isMine(e)) e.data("$RACER").lap = 7;
              for (const e of ctx.scene.findAll("gate")) {
                if (e.data("$RACER").lap === 3 && !gateSeen) { gateSeen = true; ctx.log.info("gate lap 3"); }
              }
            }
        """.trimIndent()
    }
}
