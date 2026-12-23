package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.operations.NetTestHarness
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.online.BoardEntry
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.LeaderboardPage
import com.pafoid.skate.engine.net.online.LeaderboardSubmit
import com.pafoid.skate.engine.net.online.OnlineLeaderboards
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.net.session.NetEntities
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.NetFieldSync
import com.pafoid.skate.engine.scripting.runtime.ReplicatedFields
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.pathEchoAssets
import io.mockk.every
import io.mockk.mockk
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Online station: offline its race runs against the pacer and the time lands on the local board, labelled Local;
 * online (a host and a client over the in-process network, a fake online service) the client's Start reaches the host
 * as a message, the host moves the client's racer from the client's net input, the countdown and the replicated Racer
 * fields reach the client, and each game submits its own player's time. The panel stays whole on every ratio.
 */
class FeatureShowcaseOnlineTest {
    private val sceneText: String = run {
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns pathEchoAssets()
            every { it.logger } returns LoggerService()
        }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P/Assets/" }
        Serializer().encodeFile(FileKind.SCENE, FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs))
    }

    /** A copy of the saved showcase, as each game loads it (same guids everywhere). */
    private fun loadScene(): Scene = Serializer().decodeFile(FileKind.SCENE, sceneText)

    private val source = FeatureShowcase::class.java
        .getResourceAsStream("/templates/showcase/${FeatureShowcase.ONLINE_SCRIPT}")!!
        .bufferedReader().use { it.readText() }

    private val run = FeatureShowcase.ONLINE_RUN_ACTION
    private val start = FeatureShowcase.ONLINE_START_ACTION

    @AfterTest
    fun releaseRacer() = ReplicatedFields.unregister(FeatureShowcase.ONLINE_RACER_TYPE)

    /** The script's own input: [run] held, [start] pressed on the frames [pressStart] says. */
    private class Keys(var running: Boolean = false, val pressStart: () -> Boolean = { false }) : ScriptInput {
        override fun isKeyDown(key: Int) = false
        override fun isKeyPressed(key: Int) = false
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String) = if (name == FeatureShowcase.ONLINE_RUN_ACTION && running) 1f else 0f
        override fun isActionDown(name: String) = action(name) > 0.5f
        override fun wasActionPressed(name: String) = name == FeatureShowcase.ONLINE_START_ACTION && pressStart()
    }

    /** A client's device input, sampled by its session and sent to the host as net actions. */
    private class Device(var running: Boolean = false) : InputReader {
        override fun actionValue(name: String) = if (name == FeatureShowcase.ONLINE_RUN_ACTION && running) 1f else 0f
        override fun isActionDown(name: String) = actionValue(name) > 0.5f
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

    /** The online service, in memory: answers at once and says it is online. */
    private class FakeService(val me: String) : GameLeaderboards {
        val submitted = ArrayList<Pair<String, Long>>()
        override val isOnline = true
        override val name = me
        override fun setName(name: String, onDone: (Boolean) -> Unit) = onDone(true)
        override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) {
            submitted += board to score
            onDone(LeaderboardSubmit(ok = true, online = true, rank = 1, improved = true))
        }
        override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) {
            val sorted = submitted.filter { it.first == board }.sortedBy { it.second }.take(count)
            val entries = sorted.mapIndexed { i, (_, s) -> BoardEntry(i + 1, me, s, emptyList(), true) }
            onResult(LeaderboardPage(true, entries))
        }
        override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) =
            top(board, range, onResult)
        override fun pump() = Unit
    }

    /** One game: its scene, the station's script on its own runtime, and the replicated-field sync of its session. */
    private inner class Game(
        input: ScriptInput,
        val leaderboards: GameLeaderboards,
        session: () -> NetSession? = { null },
    ) {
        val scene = loadScene()
        val errors = mutableListOf<ScriptError>()
        private val station = scene.getAllChildren().single { it.name == FeatureShowcase.ONLINE_STATION }
        private val script = station.getComponent<ScriptComponent>()!!.also { it.init(station) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) },
            services = ScriptServices(input = input, leaderboards = { leaderboards }, net = session),
            sceneRoot = { scene },
            onError = { errors += it },
            readSource = { source },
        )
        private val fields = NetFieldSync(session, { scene })

        fun obj(name: String): GameObject = scene.getAllChildren().single { it.name == name }

        fun racerX(lane: Int) = obj(FeatureShowcase.ONLINE_RACERS[lane]).getComponent<Transform>()!!.translation.x

        fun racer(lane: Int, field: String): Double {
            val data = obj(FeatureShowcase.ONLINE_RACERS[lane]).getComponent<ScriptDataComponent>()!!
            return (data.values[field] as Number).toDouble()
        }

        fun text(name: String) = obj(name).getComponent<UITextComponent>()!!

        fun type(name: String, value: String) {
            requireNotNull(obj(name).getComponent<UITextInputComponent>()) { "$name is no text input" }.text = value
        }

        fun click(name: String) = runtime.postUiClick(obj(name))

        fun step(dt: Float) {
            runtime.update(listOf(script), dt)
            fields.step()
            leaderboards.pump()
        }
    }

    private inner class Match(private val device: Device = Device()) {
        private val config = NetConfig(maxPlayers = 2, netActions = listOf(run))
        val harness: NetTestHarness = NetTestHarness(1, config, world = ::world)
        val games: List<Game> = listOf(
            Game(Keys(), FakeService("Host")) { harness.host.session },
            Game(Keys(), FakeService("Client")) { harness.clients[0].session },
        )

        init {
            val declared = listOf("lane", "progress", "finishMs")
            ReplicatedFields.register(FeatureShowcase.ONLINE_RACER_TYPE, declared, listOf("progress", "finishMs"))
        }

        private fun world(index: Int) = NetWorld(
            loadScene = { _, opened -> opened(true); true },
            entities = object : NetEntities {
                override fun spawn(prefabId: String): GameObject? = null
                override fun despawn(go: GameObject) = Unit
                override fun sceneObjects() =
                    games[index].scene.getAllChildren().filter { it.getComponent<NetworkIdentity>() != null }
            },
            input = { if (index == 0) null else device },
        )

        fun steps(n: Int) = repeat(n) {
            val dt = 1f / 60f
            harness.advance(dt)
            harness.peers.forEachIndexed { i, peer ->
                peer.session.fixedStep(harness.nowMs)
                peer.session.frame(dt)
                games[i].step(dt)
            }
        }

        fun stop() {
            games.forEach { it.runtime.stop() }
            harness.leave()
        }
    }

    private val stationX = FeatureShowcase.AREAS.single { it.key == "online" }.center.x
    private val startX = stationX - FeatureShowcase.ONLINE_TRACK_HALF
    private val finishX = stationX + FeatureShowcase.ONLINE_TRACK_HALF

    @Test
    fun Online_Offline_RaceAgainstThePacer_TimeLandsOnTheLocalBoard() {
        val settings = OnlineSettings(leaderboards = listOf(FeatureShowcaseTemplate.ONLINE_BOARD))
        val local = OnlineLeaderboards.create(settings, directory = null, defaultName = { "Tester" })
        var frame = 0
        val keys = Keys(pressStart = { frame == 3 })
        val game = Game(keys, local)
        val dt = 1f / 60f
        fun steps(n: Int) = repeat(n) { frame++; game.step(dt) }

        steps(10)
        assertEquals("showcase.online.phase.countdown", game.text(FeatureShowcase.ONLINE_PHASE).key)
        assertEquals(listOf("3"), game.text(FeatureShowcase.ONLINE_PHASE).args)
        keys.running = true
        steps(170)
        assertEquals(startX, game.racerX(0), 1e-3f, "nobody moves during the countdown")
        steps(140) // 4 m/s: 8 m in 2 s
        assertTrue(game.racer(0, "finishMs") in 1900.0..2200.0, "lane 1's time: ${game.racer(0, "finishMs")}")
        assertEquals(finishX, game.racerX(0), 1e-3f)
        val pacer = game.racerX(1)
        assertTrue(pacer > startX + 1f && pacer < finishX, "the pacer is still running at x = $pacer")
        // The local board answers on its worker; the callback runs on the next pump.
        var waits = 0
        while (game.text(FeatureShowcase.ONLINE_ROWS[0]).key != "showcase.online.row" && waits++ < 200) {
            Thread.sleep(10)
            steps(1)
        }
        assertEquals("showcase.online.board.local", game.text(FeatureShowcase.ONLINE_BOARD_TITLE).key)
        val row = game.text(FeatureShowcase.ONLINE_ROWS[0])
        assertEquals("showcase.online.row", row.key)
        assertEquals("1", row.args[0])
        steps(150)
        assertEquals("showcase.online.phase.done", game.text(FeatureShowcase.ONLINE_PHASE).key)
        assertEquals(listOf("1"), game.text(FeatureShowcase.ONLINE_PHASE).args)
        assertEquals(listOf<ScriptError>(), game.errors)
        game.runtime.stop()
    }

    @Test
    fun Online_HostAndClient_ShareTheCountdown_ClientRunsItsLane_EachSubmitsItsOwnTime() {
        val device = Device()
        val match = Match(device)
        val harness = match.harness
        val (host, client) = match.games
        fun steps(n: Int) = match.steps(n)
        try {
            steps(2)
            host.click(FeatureShowcase.ONLINE_HOST)
            steps(2)
            client.click(FeatureShowcase.ONLINE_JOIN) // empty address field: 127.0.0.1, the project's port
            steps(60)
            assertEquals("hosting", harness.host.session.status.wireName, harness.host.logs.toString())
            assertEquals("connected", harness.clients[0].session.status.wireName, harness.clients[0].logs.toString())
            assertEquals("showcase.online.status.connected", client.text(FeatureShowcase.ONLINE_STATUS).key)
            assertEquals("showcase.online.status.hosting", host.text(FeatureShowcase.ONLINE_STATUS).key)
            assertEquals("2", host.text(FeatureShowcase.ONLINE_STATUS).args[0], "two players")

            client.click(FeatureShowcase.ONLINE_START) // a client asks the host with a message
            steps(10)
            assertEquals("showcase.online.phase.countdown", host.text(FeatureShowcase.ONLINE_PHASE).key)
            val clientPhase = client.text(FeatureShowcase.ONLINE_PHASE)
            assertEquals("showcase.online.phase.countdown", clientPhase.key, "the shared phase")
            assertEquals(listOf("3"), clientPhase.args, "the shared countdown")

            device.running = true // only the client runs; with two players there is no pacer
            steps(400)
            assertEquals(0.0, host.racer(0, "progress"), "the host did not run")
            assertTrue(host.racer(1, "finishMs") in 1900.0..2400.0, "lane 2's time: ${host.racer(1, "finishMs")}")
            assertEquals(host.racer(1, "finishMs"), client.racer(1, "finishMs"), "the replicated finishMs")
            assertEquals(finishX, client.racerX(1), 0.05f, "the client sees its racer at the finish (the Transform)")
            val clientBoard = (client.leaderboards as FakeService).submitted
            assertEquals(listOf(FeatureShowcase.ONLINE_BOARD to host.racer(1, "finishMs").toLong()), clientBoard)
            val hostBoard = (host.leaderboards as FakeService).submitted
            assertEquals(listOf<Pair<String, Long>>(), hostBoard, "the host did not finish")
            assertEquals("showcase.online.board.online", client.text(FeatureShowcase.ONLINE_BOARD_TITLE).key)
            assertEquals("showcase.online.row", client.text(FeatureShowcase.ONLINE_ROWS[0]).key)
            assertEquals(listOf<ScriptError>(), host.errors + client.errors)
        } finally {
            match.stop()
        }
    }

    @Test
    fun OnlinePanel_TypedNamesReachTheOtherGame() {
        val match = Match()
        val (host, client) = match.games
        try {
            match.steps(1)
            assertEquals(listOf("1", "Host"), host.text(FeatureShowcase.ONLINE_PLAYERS[0]).args, "offline")
            assertEquals("showcase.online.player.pacer", host.text(FeatureShowcase.ONLINE_PLAYERS[1]).key)
            host.type(FeatureShowcase.ONLINE_NAME, " Grace ")
            client.type(FeatureShowcase.ONLINE_NAME, "@da")
            host.click(FeatureShowcase.ONLINE_HOST)
            match.steps(2)
            client.type(FeatureShowcase.ONLINE_ADDRESS, "127.0.0.1")
            client.click(FeatureShowcase.ONLINE_JOIN)
            match.steps(60)
            assertEquals(listOf("Grace", "@da"), match.harness.host.session.players.all.map { it.name })
            listOf(host, client).forEach { game ->
                val rows = FeatureShowcase.ONLINE_PLAYERS.map(game::text)
                assertEquals(listOf("showcase.online.player", "showcase.online.player"), rows.map { it.key })
                assertEquals(listOf(listOf("1", "Grace"), listOf("2", "@@da")), rows.map { it.args })
            }
            assertEquals(listOf<ScriptError>(), host.errors + client.errors)
        } finally {
            match.stop()
        }
    }

    @Test
    fun OnlinePanel_ShowsTheCauseOfAFailedJoinAndOfAGameTheHostEnded() {
        val match = Match()
        val (host, client) = match.games
        fun status() = client.text(FeatureShowcase.ONLINE_STATUS).let { it.key to it.args }
        try {
            match.steps(1)
            client.click(FeatureShowcase.ONLINE_JOIN)
            match.steps(900)
            val unreachable = listOf("@showcase.online.cause.hostUnreachable", "hostUnreachable")
            assertEquals("showcase.online.status.failed" to unreachable, status())

            host.click(FeatureShowcase.ONLINE_HOST)
            match.steps(2)
            client.click(FeatureShowcase.ONLINE_JOIN)
            match.steps(60)
            assertEquals("showcase.online.status.connected" to listOf("2"), status())

            host.click(FeatureShowcase.ONLINE_LEAVE)
            match.steps(30)
            val left = listOf("@showcase.online.cause.hostLeft", "hostLeft")
            assertEquals("showcase.online.status.ended" to left, status())

            client.click(FeatureShowcase.ONLINE_LEAVE)
            match.steps(2)
            assertEquals("showcase.online.status.offline" to listOf("1"), status())
            assertEquals(listOf<ScriptError>(), host.errors + client.errors)
        } finally {
            match.stop()
        }
    }

    @Test
    fun OnlinePanel_IsHiddenAtStart_AndStaysWhole_OnAPhone4By3And32By9() {
        val scene = loadScene()
        val canvasGo = scene.demoObjects().single { it.name == FeatureShowcase.ONLINE_CANVAS }
        assertTrue(!canvasGo.getComponent<UICanvasComponent>()!!.visible, "hidden until the legend's Online button")
        val screens = listOf(
            UiScreenSize(1080, 2340, UiInsets(top = 44)), UiScreenSize(1440, 1080),
            UiScreenSize(3840, 1080), UiScreenSize(1920, 1080),
        )
        screens.forEach { size ->
            UiLayoutSystem({ size }).layoutCanvas(canvasGo, size)
            val canvas = canvasGo.getComponent<UICanvasComponent>()!!
            val root = canvas.rootRect
            val panel = canvasGo.getAllChildren().single { it.name == FeatureShowcase.ONLINE_PANEL }
            val rects = listOf(panel) + panel.children
            rects.forEach { go ->
                val r = go.getComponent<UIElementComponent>()!!.rect
                assertTrue(r.x >= root.x - 0.01f && r.right <= root.right + 0.01f && r.y >= root.y - 0.01f &&
                    r.bottom <= root.bottom + 0.01f, "$size: ${go.name} $r leaves $root")
            }
        }
    }

    @Test
    fun OnlineStation_LegendButtonOpensThePanel_AnotherAreaOrCloseHidesIt() {
        val game = Game(Keys(), FakeService("Me"))
        val canvas = game.obj(FeatureShowcase.ONLINE_CANVAS).getComponent<UICanvasComponent>()!!
        fun step() = repeat(2) { game.step(1f / 60f) }
        step()
        game.click(FeatureShowcase.focusButtonName("online"))
        step()
        assertTrue(canvas.visible, "Online in the area list opens the panel")
        game.click(FeatureShowcase.focusButtonName("coop"))
        step()
        assertTrue(!canvas.visible, "another area closes it")
        game.click(FeatureShowcase.focusButtonName("online"))
        step()
        game.click(FeatureShowcase.ONLINE_CLOSE)
        step()
        assertTrue(!canvas.visible, "Close closes it")
        game.click(FeatureShowcase.ONLINE_HOST)
        step()
        val status = game.text(FeatureShowcase.ONLINE_STATUS).key
        assertEquals("showcase.online.status.offline", status, "no session: Host is refused")
        assertEquals(listOf<ScriptError>(), game.errors)
        game.runtime.stop()
    }

    /** Clients send Run to the host, and the race's board is declared (local: the showcase sets no service URL). */
    @Test
    fun OnlineSettings_ShowcaseProjectDeclaresTheNetActionAndTheBoard() {
        val project =
            Project(name = "Showcase", projectPath = "p.skateproject", defaultScene = "", scenesPath = emptyList())
        FeatureShowcaseTemplate.configure(project)
        assertEquals(listOf(run), project.network.netActions)
        assertEquals(listOf(FeatureShowcaseTemplate.ONLINE_BOARD), project.online.leaderboards)
        assertEquals(FeatureShowcase.ONLINE_BOARD, project.online.leaderboards.single().id)
        assertTrue(!project.online.usesService, "no service: every board stays local")
        assertTrue(FeatureShowcase.inputActions().actions.map { it.id }.containsAll(listOf(run, start)))
    }

    @Test
    fun OnlineRacerProjectScript_ReplicatesProgressAndFinishMs() {
        val lua = FeatureShowcase::class.java
            .getResourceAsStream("/templates/showcase/code/${FeatureShowcase.ONLINE_RACER_SCRIPT}")!!
            .bufferedReader().use { it.readText() }
        val call = "hooks.component(\"Racer\", { lane = 1, progress = 0, finishMs = 0 }, " +
            "{ \"progress\", \"finishMs\" })"
        assertTrue(call in lua, lua)
        val scene = loadScene()
        FeatureShowcase.ONLINE_RACERS.forEach { name ->
            val racer = scene.getAllChildren().single { it.name == name }
            assertTrue(racer.getComponent<NetworkIdentity>() != null, "$name replicates")
            assertEquals(setOf("lane", "progress", "finishMs"), racer.getComponent<ScriptDataComponent>()!!.values.keys)
        }
    }
}
