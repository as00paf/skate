package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.project.PackedScenes
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptNetEntities
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Two exported games without windows: each opens only the pack's Lobby, and the host's script loads Race for everyone.
 * The scripting system opens Race from the pack after the scripts' update, not inside the load call.
 */
class PackedGameNetTest {
    private val net = InMemoryNetwork()
    private val serializer = Serializer(AssetPaths())
    private val packFiles = mapOf(
        "Assets/Scenes/Lobby.scene" to encode(networked("Lobby", LOBBY_SCRIPT)),
        "Assets/Scenes/Race.scene" to encode(networked("Race", RACE_SCRIPT)),
    )
    private val games = ArrayList<Game>()

    @AfterEach
    fun leave() = games.forEach { it.session.leave() }

    private inner class Game(name: String) {
        val events = EventSystem()
        val logs = ArrayList<String>()
        val happened = ArrayList<String>()
        val errors = ArrayList<ScriptErrorEvent>()
        val logger = LoggerService()
        val scenes = SceneManager(
            mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true),
        )
        val scripting: ScriptingSystem = ScriptingSystem(
            logger, events,
            services = ScriptServices(net = { session }),
            sceneManager = scenes,
            compileExecutor = Executor(Runnable::run),
            readBytes = { SCRIPTS[it]?.toByteArray() },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        )
        val session: NetSession = NetSession(
            NoOpPlatformServices(name),
            NetWorld(
                loadScene = scripting.requestScene,
                entities = ScriptNetEntities(NoPrefabs, { scenes.currentScene }),
            ),
            config = { NetConfig() },
            transports = NetTransports(direct = { net.createTransport() }),
            log = { logs += it },
        )

        init {
            val pack = PackedScenes(packFiles.keys.toList()) { path ->
                packFiles[path]?.let { serializer.decodeFile<Scene>(FileKind.SCENE, it) }
            }
            scripting.sceneSource = pack
            session.addListener { event, _ -> happened += event }
            events.subscribe<ScriptErrorEvent> { errors += it }
            events.subscribe<SceneAction.Changed> {
                scripting.init(it.scene)
                it.scene.isRunning = true
            }
            scenes.openScene(assertNotNull(pack.load("Lobby")))
            games += this
        }

        val sceneName: String? get() = scenes.currentScene?.name

        fun cube(): GameObject = assertNotNull(scenes.currentScene).children.single { it.name == CUBE }

        fun identity(): NetworkIdentity = assertNotNull(cube().getComponent<NetworkIdentity>())

        fun state() = "$sceneName $logs $happened ${errors.map { it.error }}"

        fun said(): List<String> = logger.logs.map { it.message.substringAfter("] ") }
    }

    private object NoPrefabs : ScriptSpawner {
        override fun prefab(reference: String): GameObject? = null
    }

    private fun encode(scene: Scene) = serializer.encodeFile(FileKind.SCENE, scene)

    private fun networked(name: String, script: String) = Scene(name).apply {
        addChild(GameObject("Director").addComponent(ScriptComponent(script)))
        addChild(
            GameObject(CUBE).addComponent(Transform()).addComponent(NetworkIdentity(authority = NetAuthority.OWNER)),
        )
    }

    private fun step(n: Int = 1) = repeat(n) {
        net.nowMs += STEP_MS
        games.forEach { it.session.fixedStep(net.nowMs) }
        games.forEach {
            it.session.frame(STEP_MS / 1000f)
            it.scripting.update(STEP_MS / 1000f)
        }
    }

    private fun stepUntil(what: String, done: () -> Boolean) {
        repeat(300) { if (!done()) step() }
        assertTrue(done(), "$what; " + games.joinToString { it.state() })
    }

    private fun startRace(): Pair<Game, Game> {
        val host = Game("host")
        assertTrue(host.session.host())
        val client = Game("client")
        assertTrue(client.session.joinAddress("192.168.1.20"))
        stepUntil("the client joined") { client.session.status == NetStatus.CONNECTED }
        host.session.shared["start"] = true
        stepUntil("everyone loaded") { SCENE_READY in host.happened }
        step(5)
        assertEquals(listOf<String?>("Race", "Race"), listOf(host.sceneName, client.sceneName))
        assertEquals(emptyList(), (host.errors + client.errors).map { it.error })
        return host to client
    }

    @Test
    fun LoadScene_ThePackedScenesObjectsReplicateAndChangeOwner() {
        val (host, client) = startRace()
        val netId = host.identity().netId
        assertTrue(netId > 0, "the host replicates the race's cube: ${host.logs}")
        assertEquals(netId, client.identity().netId)

        val hostPose = assertNotNull(host.cube().getComponent<Transform>()).translation
        val clientPose = assertNotNull(client.cube().getComponent<Transform>()).translation
        hostPose.x = 2f
        step(20)
        assertEquals(2f, clientPose.x, 1e-3f, "the client follows the host")

        assertTrue(host.session.objects.setOwner(host.cube(), 1), host.logs.toString())
        step(5)
        assertTrue(client.session.objects.isMine(client.cube()))
        repeat(20) { clientPose.x += 0.1f; step() }
        step(5)
        assertEquals(4f, hostPose.x, 1e-3f, "the host follows the new owner")
    }

    @Test
    fun LoadScene_TheNewScenesFirstScriptUpdateFindsItsObjectsReplicated() {
        val (host, client) = startRace()
        assertTrue("race owner 0" in host.said(), host.said().toString())
        assertTrue("race owner 0" in client.said(), client.said().toString())
    }

    @Test
    fun LoadScene_OfTheCurrentScene_ReloadsItFreshOnEveryPeer() {
        val (host, client) = startRace()
        val old = listOf(host, client).map { it.cube() }
        old.first().requireComponent<Transform>().translation.x = 2f
        step(20)
        host.happened.clear()

        assertTrue(host.session.loadScene("Race"))
        stepUntil("everyone loaded again") { SCENE_READY in host.happened }
        step(5)

        val cubes = listOf(host, client).map { g -> g.scenes.currentScene?.children?.singleOrNull { it.name == CUBE } }
        cubes.zip(old).forEach { (cube, before) ->
            assertNotNull(cube, "the cube is there after the reload")
            assertNotSame(before, cube)
            assertEquals(0f, cube.requireComponent<Transform>().translation.x)
        }
        assertEquals(host.identity().netId, client.identity().netId)
        assertTrue(host.identity().netId > 0)
        host.cube().requireComponent<Transform>().translation.x = 3f
        step(20)
        assertEquals(3f, client.cube().requireComponent<Transform>().translation.x, 1e-3f)
    }

    private companion object {
        const val CUBE = "Cube_1"
        const val LOBBY_SCRIPT = "Assets/Scripts/Lobby.lua"
        const val RACE_SCRIPT = "Assets/Scripts/Race.lua"
        val SCRIPTS = mapOf(
            LOBBY_SCRIPT to """
                function onUpdate(ctx, dt)
                  if ctx.net.isHost and ctx.net.shared.start then ctx.net.loadScene('Race') end
                end
            """.trimIndent(),
            RACE_SCRIPT to """
                function onCreate(ctx)
                  ctx.log.info('race owner ' .. tostring(ctx.net.owner(ctx.scene.find('$CUBE'))))
                end
            """.trimIndent(),
        )
    }
}
